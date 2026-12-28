package com.kishan.adshield.data

import android.content.Context
import android.util.Log
import com.kishan.adshield.util.AdShieldPreferences
import com.kishan.adshield.util.Http
import com.kishan.adshield.worker.BlocklistSyncWorker
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Decides whether a DNS name is blocked.
 *
 * Data model (all rebuilt from scratch - nothing is ever "appended forever"):
 *   seeds        built-in list (SeedDomains.kt)
 *   feeds        one cleaned file per ENABLED source in filesDir/blocklists/, loaded into a compact DomainSet
 *   userBlocked  custom rules with source USER and isBlocked
 *   userAllowed  custom rules that whitelist (always win)
 *   auto         rules auto-detected by [AdHeuristic] (stored in Room so you can review/delete them)
 *
 * Precedence while walking from the full name up to its registrable parent (most specific first):
 *   userAllowed > userBlocked > built-in safe allowlist > auto-detected > seeds > feeds
 */
object BlocklistManager {
    private const val TAG = "BlocklistManager"
    private const val MAX_FEED_BYTES = 120L * 1024 * 1024
    private const val USER_AGENT = "AdShield-Android/3.0"

    @Volatile
    private var snapshot = MatchSets.EMPTY
    private val mutex = Mutex()
    @Volatile private var initialized = false
    fun isInitialized(): Boolean = initialized
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, e -> Log.w(TAG, "background task failed: ${e.message}") }
    )
    private val persistedHeuristic = ConcurrentHashMap.newKeySet<String>()

    /** HaGeZi Pop-Up Ads (~48k domains of pop-up / pop-under / redirect ad infrastructure). Verified reachable; adblock syntax. */
    private val POPUP_SOURCE = BlocklistSource(
        "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/adblock/popupads.txt",
        "HaGeZi Pop-Up & Redirect Ads"
    )
    private const val PRESETS_VERSION = 2

    private val defaultSources = listOf(
        BlocklistSource("https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts", "StevenBlack Unified Hosts"),
        BlocklistSource("https://adaway.org/hosts.txt", "AdAway Official Hosts"),
        BlocklistSource("https://pgl.yoyo.org/adservers/serverlist.php?hostformat=hosts&showintro=0&mimetype=plaintext", "Peter Lowe's Yoyo Adservers"),
        POPUP_SOURCE
    )


    // ------------------------------------------------------------------ files

    private fun feedDir(context: Context) = File(context.filesDir, "blocklists").apply { mkdirs() }

    private fun feedFile(context: Context, url: String): File {
        val md = MessageDigest.getInstance("SHA-1").digest(url.toByteArray())
        val name = md.joinToString("") { "%02x".format(it) }.take(16)
        return File(feedDir(context), "$name.txt")
    }

    // ------------------------------------------------------------------ lifecycle

    /** Idempotent. Safe to call from the UI, the VPN service and the worker. */
    suspend fun initialize(context: Context) = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (initialized) return@withLock
            val app = context.applicationContext
            val dao = AppDatabase.getInstance(app).dao()
            val existing = dao.getAllSourcesSync()
            var needsSync = false
            if (existing.isEmpty()) {
                defaultSources.forEach { dao.insertSource(it) }
                AdShieldPreferences.setPresetsVersion(app, PRESETS_VERSION)
            } else if (AdShieldPreferences.getPresetsVersion(app) < PRESETS_VERSION) {
                // Existing install: offer the new pop-up list once (if you delete it later it stays deleted).
                if (existing.none { it.url == POPUP_SOURCE.url }) dao.insertSource(POPUP_SOURCE)
                AdShieldPreferences.setPresetsVersion(app, PRESETS_VERSION)
                needsSync = true
            }

            // The pre-3.0 merged cache was polluted with auto-detected/removed rules. Discard it
            // and re-download clean per-source lists.
            val legacy = File(app.filesDir, "hosts_master_cache.txt")
            if (legacy.exists()) { legacy.delete(); needsSync = true }

            rebuildFeedsLocked(app)
            reloadRulesLocked(app)
            initialized = true

            if (needsSync || snapshot.feed.size == 0) BlocklistSyncWorker.runImmediateSync(app)
        }
    }

    suspend fun reloadCustomRules(context: Context) = withContext(Dispatchers.IO) {
        mutex.withLock { reloadRulesLocked(context.applicationContext) }
    }

    /** Re-reads the cleaned files of all ENABLED sources (call after toggling/removing a source). */
    suspend fun rebuildFeeds(context: Context) = withContext(Dispatchers.IO) {
        mutex.withLock { rebuildFeedsLocked(context.applicationContext) }
    }

    suspend fun deleteSourceData(context: Context, url: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val app = context.applicationContext
            feedFile(app, url).delete()
            rebuildFeedsLocked(app)
        }
    }

    private suspend fun reloadRulesLocked(app: Context) {
        val rules = AppDatabase.getInstance(app).dao().getAllRulesSync()
        val ub = HashSet<String>(); val ua = HashSet<String>(); val auto = HashSet<String>()
        for (r in rules) {
            val d = r.domain.lowercase().trim().trimEnd('.')
            if (d.isEmpty()) continue
            when {
                !r.isBlocked -> ua.add(d)
                r.source == "AUTO-DETECTED" -> auto.add(d)
                else -> ub.add(d)
            }
        }
        val s = snapshot
        snapshot = MatchSets(s.feed, ub, ua, auto) // atomic swap - no window with an empty whitelist
        persistedHeuristic.clear()
        persistedHeuristic.addAll(auto)
        try { com.kishan.adshield.security.ThreatClassifier.clearCache() } catch (_: Throwable) {}
    }

    private suspend fun rebuildFeedsLocked(app: Context) {
        val sources = AppDatabase.getInstance(app).dao().getAllSourcesSync()
        val builder = DomainSet.Builder()
        for (src in sources) {
            if (!src.isEnabled) continue
            val f = feedFile(app, src.url)
            if (!f.exists()) continue
            try {
                f.bufferedReader().useLines { lines -> lines.forEach { l -> if (l.isNotEmpty()) builder.add(l) } }
            } catch (e: Exception) {
                Log.w(TAG, "Could not read ${f.name}: ${e.message}")
            }
        }
        val s = snapshot
        snapshot = MatchSets(builder.build(), s.userBlocked, s.userAllowed, s.auto)
        try { com.kishan.adshield.security.ThreatClassifier.clearCache() } catch (_: Throwable) {}
    }

    // ------------------------------------------------------------------ evaluation (hot path)

    /** Returns Pair<isBlocked, reason> where reason is BLOCKLIST, AI-DETECTED or ALLOWED. */
    fun evaluateDomain(context: Context, domain: String): Pair<Boolean, String> {
        val snap = snapshot
        val result = DomainDecision.decide(
            domain,
            snap,
            AdShieldPreferences.isHeuristicAiEnabled(context),
            mlDomainThreshold = AdShieldPreferences.getMlDomainThreshold(context)
        )

        if (result.blocked && result.reason == "AI-DETECTED") {
            val clean = DomainDecision.normalize(domain)
            // First sighting of a heuristic hit (not yet a stored rule): persist it so you can review/delete it.
            if (!snap.auto.contains(clean) && persistedHeuristic.add(clean)) {
                val app = context.applicationContext
                scope.launch {
                    try {
                        // IGNORE: never overwrite an existing (e.g. whitelist) rule for this domain
                        AppDatabase.getInstance(app).dao()
                            .insertRuleIgnore(CustomRule(domain = clean, isBlocked = true, source = "AUTO-DETECTED"))
                    } catch (e: Exception) {
                        Log.w(TAG, "Failed to persist auto-detected rule $clean: ${e.message}")
                    }
                }
            }
        }
        return Pair(result.blocked, result.reason)
    }

    fun isBlocked(context: Context, domain: String) = evaluateDomain(context, domain).first

    fun getRuleCount(): Int {
        val s = snapshot
        return DomainDecision.SEEDS.size + s.feed.size + s.userBlocked.size + s.auto.size
    }

    // ------------------------------------------------------------------ presets

    /**
     * Adds (if needed) and enables/disables a feed in one step. Enabling downloads it right away;
     * disabling just rebuilds the in-memory set (the downloaded file is kept for quick re-enable).
     */
    suspend fun setPresetEnabled(context: Context, url: String, name: String, enabled: Boolean) {
        val app = context.applicationContext
        val dao = AppDatabase.getInstance(app).dao()
        val existing = dao.getAllSourcesSync().firstOrNull { it.url == url }
        if (enabled) {
            dao.insertSource(existing?.copy(isEnabled = true) ?: BlocklistSource(url = url, name = name, isEnabled = true))
            BlocklistSyncWorker.runImmediateSync(app)
        } else if (existing != null) {
            dao.insertSource(existing.copy(isEnabled = false))
            rebuildFeeds(app)
        }
    }

    // ------------------------------------------------------------------ sync

    data class SyncReport(
        val totalRules: Int,
        val succeeded: Int,
        val failed: Int
    )

    /**
     * Downloads every enabled source over HTTPS into its own cleaned file (atomic temp+rename; a failed
     * download keeps the previous copy), then rebuilds the in-memory set. Returns the total rule count.
     */
    suspend fun syncAllRemoteHosts(context: Context): Int =
        syncAllRemoteHostsDetailed(context).totalRules

    /** Same as [syncAllRemoteHosts], returning per-source success/failure counts for UI feedback. */
    suspend fun syncAllRemoteHostsDetailed(context: Context): SyncReport = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val dao = AppDatabase.getInstance(app).dao()
        var sources = dao.getAllSourcesSync()
        if (sources.isEmpty()) {
            defaultSources.forEach { dao.insertSource(it) }
            sources = dao.getAllSourcesSync()
        }

        var succeeded = 0
        var failed = 0
        for (source in sources) {
            if (!source.isEnabled) continue
            val count = downloadSource(app, source.url)
            if (count > 0) {
                dao.updateSourceRuleCount(source.url, count, System.currentTimeMillis())
                succeeded++
            } else {
                failed++
            }
        }
        mutex.withLock {
            rebuildFeedsLocked(app)
            initialized = true
        }
        if (succeeded > 0) AdShieldPreferences.setLastSyncTime(app, System.currentTimeMillis())
        // Same sync also refreshes the optional remote selectors.json (so the manual Sync button applies it at once)
        com.kishan.adshield.accessibility.Selectors.refreshFromRemote(app)
        SyncReport(totalRules = getRuleCount(), succeeded = succeeded, failed = failed)
    }

    /** @return number of valid domains written, or -1 on failure. */
    private fun downloadSource(app: Context, url: String): Int {
        if (!AdShieldPreferences.isValidHttpsUrl(url)) return -1 // invalid or cleartext feeds are refused
        val target = feedFile(app, url)
        val tmp = File(target.parentFile, target.name + ".tmp")
        return try {
            val req = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
            Http.feeds.newCall(req).execute().use { resp ->
                val body = resp.body
                if (!resp.isSuccessful) return -1
                val src = body.source()
                var bytes = 0L
                var count = 0
                tmp.bufferedWriter().use { w ->
                    while (true) {
                        val line = src.readUtf8Line() ?: break
                        bytes += line.length + 1
                        if (bytes > MAX_FEED_BYTES) { count = -1; break }
                        val d = HostsParser.parseLine(line) ?: continue
                        w.write(d); w.newLine(); count++
                    }
                }
                if (count > 0 && tmp.renameTo(target)) count else { tmp.delete(); -1 }
            }
        } catch (e: Exception) {
            tmp.delete()
            Log.w(TAG, "Sync failed for $url: ${e.message}")
            -1
        }
    }
}
