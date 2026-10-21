package com.kishan.adshield.data

import android.content.Context
import com.kishan.adshield.util.AdShieldPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

object BlocklistManager {
    private val blockedDomains = ConcurrentHashMap.newKeySet<String>()
    private val whitelistedDomains = ConcurrentHashMap.newKeySet<String>()

    // Domains that must never be blocked to prevent breaking core Android OS, video playback or connectivity
    private val safeSystemAllowlist = setOf(
        "google.com", "www.google.com", "googleapis.com", "gstatic.com",
        "connectivitycheck.gstatic.com", "connectivitycheck.android.com", "clients3.google.com",
        "play.google.com", "android.clients.google.com",
        "youtube.com", "www.youtube.com", "m.youtube.com", "ytimg.com", "ggpht.com",
        "googlevideo.com", "github.com", "raw.githubusercontent.com",
        "whatsapp.net", "whatsapp.com", "telegram.org"
    )

    // Comprehensive initial seeds for mobile ad networks, telemetry and trackers
    private val defaultSeedDomains = listOf(
        // Google & DoubleClick
        "googleads.g.doubleclick.net", "pagead2.googlesyndication.com", "adservice.google.com",
        "tpc.googlesyndication.com", "app-measurement.com", "analytics.google.com",
        "ad.doubleclick.net", "static.doubleclick.net", "m.doubleclick.net",
        "mediavisor.doubleclick.net", "adclick.g.doubleclick.net", "admob.com", "media.admob.com",
        // Facebook / Meta Audience Network
        "ads.facebook.com", "an.facebook.com", "pixel.facebook.com",
        // Twitter / X & LinkedIn
        "ads-api.twitter.com", "advertising.twitter.com", "ads.linkedin.com",
        // TikTok / ByteDance / Pangle
        "ads.tiktok.com", "analytics.tiktok.com", "log.byteoversea.com", "toblog.ctobsnssdk.com",
        "pangle-ads.com", "ads.pangle.io", "api-access.pangolin-sdk-toutiao.com",
        // Unity Ads
        "unityads.unity3d.com", "adserver.unityads.unity3d.com", "auction.unityads.unity3d.com",
        "config.unityads.unity3d.com", "webview.unityads.unity3d.com", "events.mz.unity3d.com",
        // AppLovin & MoPub
        "applovin.com", "rt.applovin.com", "d.applovin.com", "a.applovin.com", "ms.applovin.com",
        "ads.mopub.com", "ads.mp.mydas.mobi",
        // InMobi
        "ads.inmobi.com", "config.inmobi.com", "telemetry.inmobi.com",
        // Vungle / Liftoff
        "ads.vungle.com", "api.vungle.com", "events.liftoff.io",
        // ironSource & Supersonic
        "supersonicads-a.akamaihd.net", "init.supersonicads.com", "outcome-ssp.supersonicads.com",
        // Mintegral
        "setting.mintegral.net", "analytics.mintegral.net",
        // Chartboost
        "ads.chartboost.com", "live.chartboost.com", "da.chartboost.com",
        // AdColony
        "adc3-launch.adcolony.com", "events3alt.adcolony.com", "wd.adcolony.com",
        // Amazon Ads
        "amazon-adsystem.com", "aax-us-east.amazon-adsystem.com", "c.amazon-adsystem.com", "s.amazon-adsystem.com",
        // Ad Exchanges & Native
        "outbrain.com", "widgets.outbrain.com", "taboola.com", "trc.taboola.com",
        "criteo.com", "dis.criteo.com", "gum.criteo.com", "bidswitch.net",
        "rubiconproject.com", "fastlane.rubiconproject.com", "openx.net",
        "pubmatic.com", "ads.pubmatic.com", "adnxs.com", "ib.adnxs.com",
        "smartadserver.com", "ads.yahoo.com", "analytics.yahoo.com", "gemini.yahoo.com",
        "scorecardresearch.com", "sb.scorecardresearch.com", "b.scorecardresearch.com",
        // Telemetry & Tracking SDKs
        "flurry.com", "data.flurry.com", "branch.io", "api.branch.io", "api2.branch.io",
        "adjust.com", "app.adjust.com", "appsflyer.com", "t.appsflyer.com", "events.appsflyer.com",
        "mixpanel.com", "api.mixpanel.com", "decide.mixpanel.com",
        "amplitude.com", "api.amplitude.com", "segment.io", "api.segment.io",
        "braze.com", "sdk.iad-01.braze.com", "onesignal.com", "clevertap.com", "moengage.com",
        "e.crashlytics.com", "settings.crashlytics.com", "crashlyticsreports-pa.googleapis.com",
        "ingest.sentry.io",
        // Spotify In-App Ad, Telemetry & Tracking Endpoints
        "ads-fa.spotify.com", "audio-fa.scdn.co", "video-fa.scdn.co",
        "adeventtracker.spotify.com", "analytics.spotify.com", "log.spotify.com",
        "crashdump.spotify.com", "omgm.spotify.com", "audio-fa.spotify.com",
        "adstudio.spotify.com", "heads4-ak.spotify.com.edgesuite.net"
    )

    // Real-Time Intelligent Ad & Tracker Heuristic Pattern
    private val heuristicAdRegex = Regex(
        "(^|\\.)(ad|ads|adserver|adservice|adsystem|adtrack|adverts|telemetry|track|tracker|tracking|metrics|pixel|stat|stats|analytics|banner|banners|sponsor|sponsors|popads|clicktrack|crashlytics|app-measurement|doubleclick|googlesyndication|admob|inmobi|applovin|unityads|vungle|chartboost|branch|adjust|appsflyer|criteo|taboola|outbrain|pubmatic|rubiconproject|openx|smartadserver|scorecardresearch|flurry|clevertap|moengage|braze|onesignal|sentry)([0-9_-]*)"
    )

    private val defaultSources = listOf(
        BlocklistSource("https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts", "StevenBlack Unified Hosts"),
        BlocklistSource("https://adaway.org/hosts.txt", "AdAway Official Hosts"),
        BlocklistSource("https://pgl.yoyo.org/adservers/serverlist.php?hostformat=hosts&showintro=0&mimetype=plaintext", "Peter Lowe's Yoyo Adservers")
    )

    suspend fun initialize(context: Context) = withContext(Dispatchers.IO) {
        blockedDomains.addAll(defaultSeedDomains)

        // Seed default sources into Room database if empty
        val dao = AppDatabase.getInstance(context).dao()
        val existingSources = dao.getAllSourcesSync()
        if (existingSources.isEmpty()) {
            defaultSources.forEach { dao.insertSource(it) }
        }

        val cacheFile = File(context.filesDir, "hosts_master_cache.txt")
        if (cacheFile.exists()) {
            cacheFile.forEachLine { line ->
                val clean = line.trim()
                if (clean.isNotEmpty()) blockedDomains.add(clean)
            }
        }
        reloadCustomRules(context)
    }

    suspend fun reloadCustomRules(context: Context) = withContext(Dispatchers.IO) {
        val rules = AppDatabase.getInstance(context).dao().getAllRulesSync()
        whitelistedDomains.clear()
        rules.forEach { rule ->
            val d = rule.domain.lowercase().trim()
            if (rule.isBlocked) {
                blockedDomains.add(d)
            } else {
                whitelistedDomains.add(d)
            }
        }
    }

    /**
     * Evaluates domain against safe allowlist, custom whitelists, master blocklist, and heuristic AI.
     * Returns Pair<isBlocked, Reason>
     */
    fun evaluateDomain(context: Context, domain: String): Pair<Boolean, String> {
        val clean = domain.lowercase().trimEnd('.')

        // 1. Check system and user whitelist
        if (safeSystemAllowlist.contains(clean) || whitelistedDomains.contains(clean)) {
            return Pair(false, "ALLOWED")
        }

        // 2. Direct match in blocklist
        if (blockedDomains.contains(clean)) {
            return Pair(true, "BLOCKLIST")
        }

        // 3. Subdomain hierarchy check (e.g., ads.example.com -> example.com)
        var parts = clean.split(".")
        while (parts.size >= 2) {
            val candidate = parts.joinToString(".")
            if (safeSystemAllowlist.contains(candidate) || whitelistedDomains.contains(candidate)) {
                return Pair(false, "ALLOWED")
            }
            if (blockedDomains.contains(candidate)) {
                return Pair(true, "BLOCKLIST")
            }
            parts = parts.drop(1)
        }

        // 4. Intelligent Real-Time Ad & Tracker Detection
        if (AdShieldPreferences.isHeuristicAiEnabled(context) && heuristicAdRegex.containsMatchIn(clean)) {
            // Auto-block and dynamically register in rules
            blockedDomains.add(clean)
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    AppDatabase.getInstance(context).dao().insertRule(
                        CustomRule(domain = clean, isBlocked = true, source = "AUTO-DETECTED")
                    )
                } catch (_: Exception) {}
            }
            return Pair(true, "AI-DETECTED")
        }

        return Pair(false, "ALLOWED")
    }

    fun isBlocked(context: Context, domain: String): Boolean {
        return evaluateDomain(context, domain).first
    }

    fun getRuleCount(): Int = blockedDomains.size

    /**
     * Syncs comprehensive host lists from all enabled blocklist sources.
     * Saves merged unique list to local cache for instant zero-lag startup.
     */
    suspend fun syncAllRemoteHosts(context: Context): Int = withContext(Dispatchers.IO) {
        val dao = AppDatabase.getInstance(context).dao()
        var sources = dao.getAllSourcesSync()
        if (sources.isEmpty()) {
            defaultSources.forEach { dao.insertSource(it) }
            sources = dao.getAllSourcesSync()
        }

        val cacheFile = File(context.filesDir, "hosts_master_cache.txt")
        val newlyFetched = HashSet<String>()

        for (source in sources) {
            if (!source.isEnabled) continue
            var sourceCount = 0
            try {
                val url = URL(source.url)
                val conn = url.openConnection() as HttpURLConnection
                conn.connectTimeout = 12000
                conn.readTimeout = 20000
                conn.setRequestProperty("User-Agent", "AdShield-Android/2.2")

                BufferedReader(InputStreamReader(conn.inputStream)).use { reader ->
                    reader.forEachLine { line ->
                        val trimmed = line.trim()
                        if (trimmed.startsWith("0.0.0.0 ") || trimmed.startsWith("127.0.0.1 ")) {
                            val parts = trimmed.split(Regex("\\s+"))
                            if (parts.size >= 2) {
                                val host = parts[1].lowercase().trim()
                                if (host != "0.0.0.0" && host != "127.0.0.1" && host != "localhost" && host.contains(".")) {
                                    newlyFetched.add(host)
                                    sourceCount++
                                }
                            }
                        } else if (!trimmed.startsWith("#") && trimmed.contains(".") && !trimmed.contains(" ") && !trimmed.contains("/")) {
                            newlyFetched.add(trimmed.lowercase())
                            sourceCount++
                        }
                    }
                }
                dao.updateSourceRuleCount(source.url, sourceCount, System.currentTimeMillis())
            } catch (_: Exception) {
                // Continue with remaining sources if one source is unreachable
            }
        }

        if (newlyFetched.isNotEmpty()) {
            blockedDomains.addAll(newlyFetched)
            cacheFile.bufferedWriter().use { writer ->
                for (domain in blockedDomains) {
                    writer.write(domain)
                    writer.newLine()
                }
            }
            AdShieldPreferences.setLastSyncTime(context, System.currentTimeMillis())
        }
        blockedDomains.size
    }
}
