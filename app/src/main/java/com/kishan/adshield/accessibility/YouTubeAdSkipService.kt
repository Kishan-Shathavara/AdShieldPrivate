package com.kishan.adshield.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Path
import android.graphics.Rect
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.app.NotificationCompat
import com.kishan.adshield.R
import com.kishan.adshield.data.AppDatabase
import com.kishan.adshield.data.DnsLog
import com.kishan.adshield.receiver.ReenableReceiver
import com.kishan.adshield.network.AirplaneModeToggler
import com.kishan.adshield.network.NetworkResetMonitor
import com.kishan.adshield.network.NetworkResetPolicy
import com.kishan.adshield.util.AdShieldPreferences
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * Skips / blocks ads in YouTube, YouTube Music, Spotify, Twitch and SoundCloud.
 *
 * Design rules (all deliberate):
 *  - The service only receives events from the media apps (+ the user's bypassed apps, solely to
 *    detect a banking app opening). The package filter is set in the XML config and refreshed at runtime.
 *  - It only ever reads windows that belong to a media app.
 *  - One tree walk per (throttled) event instead of dozens, which keeps CPU/battery use low.
 *  - Plain-text matches ("Skip") are acted on only while an ad is actually detected.
 *  - Audio is muted with ADJUST_MUTE/UNMUTE (the user's volume level is never overwritten) and a
 *    watchdog always restores it, even if you leave the app mid-ad.
 */
class YouTubeAdSkipService : AccessibilityService() {

    companion object {
        private const val TAG = "YouTubeAdSkipService"
        val isServiceEnabledFlow = MutableStateFlow(false)
        @Volatile
        var instance: YouTubeAdSkipService? = null

        private const val MIN_EVENT_INTERVAL_MS = 400L
        private const val MAX_NODES = 500
        private const val MAX_DEPTH = 45
        private const val STATE_TIMEOUT_MS = 15_000L
        private const val MUTE_WATCHDOG_MS = 6_000L
        private const val INFO_CLICK_COOLDOWN_MS = 5_000L
        private const val COMPANION_COOLDOWN_MS = 1_200L
        private const val INTERSTITIAL_COOLDOWN_MS = 1_500L
        private const val DUMP_INTERVAL_MS = 2_000L
        private const val NOTIFICATION_ID_REENABLE = 2027
    }

    private enum class AdCenterState { IDLE, WAITING_FOR_BLOCK, BLOCK_CLICKED, WAITING_FOR_CONTINUE, WAITING_FOR_CLOSE }

    private class Entry(val node: AccessibilityNodeInfo, val id: String?, val text: String, val desc: String)

    /** One walk over the media-app windows; owns every node it touched so they can be recycled together. */
    private class Snapshot(val entries: List<Entry>, private val owned: List<AccessibilityNodeInfo>) {
        private fun matches(e: Entry, q: String, exact: Boolean) =
            if (exact) e.text.equals(q, true) || e.desc.equals(q, true)
            else e.text.contains(q, true) || e.desc.contains(q, true)

        fun byDescSuffix(suffixes: List<String>): List<Entry> =
            entries.filter { e -> e.desc.isNotEmpty() && suffixes.any { e.desc.endsWith(it, ignoreCase = true) } }
        fun byId(ids: List<String>): List<Entry> = entries.filter { it.id != null && ids.contains(it.id) }
        fun byText(queries: List<String>, exact: Boolean): List<Entry> =
            entries.filter { e -> queries.any { q -> matches(e, q, exact) } }
        fun hasText(queries: List<String>, exact: Boolean) = entries.any { e -> queries.any { q -> matches(e, q, exact) } }

        @Suppress("DEPRECATION")
        fun recycle() {
            for (n in owned) try { n.recycle() } catch (_: Exception) {}
        }
    }

    private val scope = CoroutineScope(
        Dispatchers.IO + SupervisorJob() + CoroutineExceptionHandler { _, e -> Log.w(TAG, "background task failed: ${e.message}") }
    )
    private val mainHandler = Handler(Looper.getMainLooper())
    private val adCenterToken = Any()
    private val airplaneToggleToken = Any()
    private var airplaneToggleInFlight = false

    private var lastProcessed = 0L
    private var lastSkipLog = 0L
    private var lastInfoClick = 0L
    private var lastCompanionClick = 0L
    private var lastDump = 0L
    private var lastInterstitialClick = 0L
    private val shortsLimiter = SwipeLimiter()
    private val metaLimiter = SwipeLimiter(minGapMs = 1_200L, maxInShortWindow = 5, maxInLongWindow = 12)
    private var metaEnabled = false
    private var interstitialEnabled = false
    private var isDisablingSelf = false
    private var bypassedPackages: Set<String> = emptySet()

    // Audio
    private var mutedByUs = false
    private val muteWatchdog = Runnable { unmuteIfMuted() }

    // My Ad Center state machine (main thread only)
    private var adCenterState = AdCenterState.IDLE
    private var stateEnterTime = 0L
    private var blockScheduled = false
    private var continueScheduled = false
    private var closeScheduled = false

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        refreshBypassedPackages()
        applyPackageFilter()
    }

    // ------------------------------------------------------------------ lifecycle

    override fun onServiceConnected() {
        super.onServiceConnected()
        isDisablingSelf = false
        Selectors.loadFromDisk(applicationContext)
        refreshBypassedPackages()
        applyPackageFilter()
        AdShieldPreferences.registerListener(applicationContext, prefListener)
        instance = this
        isServiceEnabledFlow.value = true
        NetworkResetMonitor.syncWithPreferences(applicationContext)
    }

    private fun refreshBypassedPackages() {
        metaEnabled = AdShieldPreferences.isMetaSkipEnabled(applicationContext)
        interstitialEnabled = AdShieldPreferences.isCenterAdCloserEnabled(applicationContext)
        bypassedPackages = if (AdShieldPreferences.isAutoDisableAccessibilityEnabled(applicationContext))
            AdShieldPreferences.getBypassedApps(applicationContext) else emptySet()
    }

    /** Restricts delivery to media apps (+ bypassed apps, only so a banking launch can be noticed). */
    private fun applyPackageFilter() {
        try {
            val info = serviceInfo ?: return
            if (interstitialEnabled) {
                // Listen across user apps to dismiss center-screen / interstitial ads
                info.packageNames = null
            } else {
                val meta = if (metaEnabled) Selectors.META_PACKAGES else emptySet()
                info.packageNames = (Selectors.MEDIA_PACKAGES + meta + bypassedPackages).toTypedArray()
            }
            serviceInfo = info
        } catch (e: Exception) {
            Log.w(TAG, "could not update package filter: ${e.message}")
        }
    }

    override fun onInterrupt() {
        resetAdCenterState()
        unmuteIfMuted()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        cleanup()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        cleanup()
        scope.cancel()
        super.onDestroy()
    }

    private fun cleanup() {
        try { AdShieldPreferences.unregisterListener(applicationContext, prefListener) } catch (e: Exception) {
            Log.w(TAG, "unregisterListener failed: ${e.message}")
        }
        mainHandler.removeCallbacksAndMessages(airplaneToggleToken)
        airplaneToggleInFlight = false
        resetAdCenterState()
        unmuteIfMuted()
        if (instance === this) instance = null
        isServiceEnabledFlow.value = false
    }

    // ------------------------------------------------------------------ events

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || isDisablingSelf) return
        val pkg = event.packageName?.toString() ?: return
        val isStateChange = event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED

        // A bypassed (e.g. banking) app came to the foreground: step aside.
        if (isStateChange && bypassedPackages.contains(pkg)) {
            handleBypassedAppLaunch(pkg)
            return
        }

        if (Selectors.isSystemOrExcluded(pkg)) return
        if (!Selectors.isSupported(pkg, metaEnabled, interstitialEnabled)) return

        // Throttle high-frequency content-change events; window changes are always processed.
        val now = SystemClock.uptimeMillis()
        if (!isStateChange && now - lastProcessed < MIN_EVENT_INTERVAL_MS) return
        lastProcessed = now

        val roots = mediaRoots()
        if (roots.isEmpty()) return
        val snap = capture(roots)
        try {
            processSnapshot(snap, pkg)
        } catch (e: Exception) {
            Log.w(TAG, "process error: ${e.message}")
        } finally {
            snap.recycle()
        }
    }

    private fun handleBypassedAppLaunch(pkg: String) {
        isDisablingSelf = true
        Log.w(TAG, "Bypassed app in foreground - disabling accessibility service")
        val label = try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        } catch (_: Exception) { "a protected app" }
        showReenableNotification(label)
        unmuteIfMuted()
        disableSelf()
    }

    private fun processSnapshot(snap: Snapshot, pkg: String) {
        val cfg = Selectors.current
        val appName = Selectors.appName(pkg)
        val isYt = Selectors.isYouTube(pkg)

        if ((isYt || Selectors.isMeta(pkg)) && AdShieldPreferences.isSelectorDumpEnabled(applicationContext)) dumpSelectors(snap, pkg)

        // Facebook / Instagram (opt-in): scroll past sponsored posts, nothing else.
        if (Selectors.isMeta(pkg)) {
            skipMetaSponsored(snap, pkg)
            return
        }

        // Center-screen & interstitial ad closer (across supported apps and YouTube)
        if (interstitialEnabled && handleInterstitialAd(snap, pkg)) return

        if (!Selectors.isYouTube(pkg) && !Selectors.MEDIA_PACKAGES.contains(pkg)) return

        // 1. YouTube "My Ad Center" auto-blocker
        if (isYt && AdShieldPreferences.isYtAdCenterBlockEnabled(applicationContext)) {
            if (processMyAdCenter(snap, pkg)) return
        }
        if (adCenterState != AdCenterState.IDLE) return

        val adPlaying = isAdPlaying(snap, pkg)

        // 2-pre. Companion banners / cards under the player
        if (isYt && AdShieldPreferences.isYtCompanionCloseEnabled(applicationContext) && closeCompanionAd(snap, pkg)) return

        // 2a. Skip buttons by view id (specific enough to be safe at any time)
        for (e in snap.byId(cfg.skipIds)) {
            if (clickNode(e.node)) {
                logAdSkip("Skipped $appName Ad", appName, pkg)
                unmuteIfMuted()
                return
            }
        }
        // 2b. Skip buttons by text - when ad is playing or text explicitly matches skip
        if (adPlaying) {
            val skipCandidates = snap.entries.filter { e ->
                val t = e.text
                val d = e.desc
                cfg.skipTexts.any { q ->
                    (t.isNotEmpty() && t.contains(q, ignoreCase = true) && t.length <= 40) ||
                    (d.isNotEmpty() && d.contains(q, ignoreCase = true) && d.length <= 40)
                }
            }
            for (e in skipCandidates) {
                if (clickNode(e.node)) {
                    logAdSkip("Skipped $appName Ad ('${e.text.ifEmpty { e.desc }}')", appName, pkg)
                    unmuteIfMuted()
                    return
                }
            }
        }

        // 2c. Shorts ads: swipe to the next Short
        if (isYt && AdShieldPreferences.isYtShortsSkipEnabled(applicationContext) && skipShortsAd(snap, pkg)) return

        // 3. Unskippable-ad helper: open the (i) menu so the My Ad Center flow can run
        if (adPlaying && isYt && AdShieldPreferences.isYtAdCenterBlockEnabled(applicationContext)) {
            val now = SystemClock.uptimeMillis()
            if (now - lastInfoClick > INFO_CLICK_COOLDOWN_MS) {
                val candidates = snap.byId(cfg.infoButtonIds) + snap.byText(cfg.infoButtonTexts, exact = false)
                for (e in candidates) {
                    if (clickNode(e.node)) {
                        lastInfoClick = now
                        return
                    }
                }
            }
        }

        // 4. Auto-mute during unskippable ads
        if (AdShieldPreferences.isYtAutoMuteEnabled(applicationContext)) {
            handleAdAudioMute(adPlaying, appName, pkg)
        }
    }

    /**
     * Scrolls the feed / Reels pager forward when a VISIBLE "Sponsored" label is on screen.
     * Deliberately uses ONLY the accessibility scroll action of a vertical list/pager ancestor:
     * no touch gestures and no clicks, so it can never tap an ad or trigger a Story "swipe up" link.
     */
    private fun skipMetaSponsored(snap: Snapshot, pkg: String) {
        val cfg = Selectors.current
        val label = (snap.byText(cfg.metaAdTexts, exact = true) + snap.byDescSuffix(cfg.metaAdDescSuffixes))
            .firstOrNull { it.node.isVisibleToUser } ?: return
        if (!metaLimiter.tryAcquire(SystemClock.uptimeMillis())) return
        if (scrollVerticalForwardFrom(label.node)) {
            val name = Selectors.appName(pkg)
            logAdSkip("Scrolled past a sponsored $name post", name, pkg)
        }
    }

    /** Finds the nearest ancestor that supports vertical "scroll down" and performs it. */
    private fun scrollVerticalForwardFrom(node: AccessibilityNodeInfo): Boolean {
        val down = AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN
        var cur: AccessibilityNodeInfo? = node.parent
        var depth = 0
        var done = false
        while (cur != null && depth < 16 && !done) {
            if (cur.isScrollable && cur.actionList.any { it.id == down.id } && cur.performAction(down.id)) done = true
            val next = if (done) null else cur.parent
            recycleQuietly(cur)
            cur = next
            depth++
        }
        cur?.let { recycleQuietly(it) }
        return done
    }

    /** Closes a companion banner/card if its dismiss control is on screen. */
    private fun closeCompanionAd(snap: Snapshot, pkg: String): Boolean {
        val cfg = Selectors.current
        val now = SystemClock.uptimeMillis()
        if (now - lastCompanionClick < COMPANION_COOLDOWN_MS) return false
        val candidates = snap.byId(cfg.companionCloseIds) + snap.byText(cfg.companionCloseTexts, exact = true)
        for (e in candidates) {
            if (e.node.isVisibleToUser && clickNode(e.node)) {
                lastCompanionClick = now
                logAdSkip("Closed ${Selectors.appName(pkg)} companion ad banner", Selectors.appName(pkg), pkg)
                return true
            }
        }
        return false
    }

    /**
     * Only acts when (a) the Shorts player is on screen, (b) a VISIBLE ad marker is present and
     * (c) the rate limiter allows it, then swipes up to the next Short.
     */
    private fun skipShortsAd(snap: Snapshot, pkg: String): Boolean {
        val cfg = Selectors.current
        if (snap.byId(cfg.shortsContainerIds).isEmpty()) return false // not in Shorts
        val marker = (snap.byId(cfg.shortsAdIds) + snap.byText(cfg.shortsAdTexts, exact = true))
            .any { it.node.isVisibleToUser }
        if (!marker) return false
        if (!shortsLimiter.tryAcquire(SystemClock.uptimeMillis())) return false
        val ok = performNextShortGesture()
        if (ok) logAdSkip("Swiped past a Shorts ad", Selectors.appName(pkg), pkg)
        return ok
    }

    private fun performNextShortGesture(): Boolean {
        val dm = resources.displayMetrics
        val path = Path().apply {
            moveTo(dm.widthPixels * 0.5f, dm.heightPixels * 0.78f)
            lineTo(dm.widthPixels * 0.5f, dm.heightPixels * 0.22f)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 180L))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    /**
     * Diagnostic aid (off by default): prints what is visible in the YouTube window so selectors can be
     * updated when YouTube changes its UI. View it with:  adb logcat -s AdShieldDump
     * Uses Log.w because release builds strip Log.d/v/i.
     */
    private fun dumpSelectors(snap: Snapshot, pkg: String) {
        val now = SystemClock.uptimeMillis()
        if (now - lastDump < DUMP_INTERVAL_MS) return
        lastDump = now
        val sb = StringBuilder("--- $pkg ---\n")
        var n = 0
        val meta = Selectors.isMeta(pkg)
        for (e in snap.entries) {
            if (!e.node.isVisibleToUser) continue
            if (meta) {
                // Facebook/Instagram show private content (messages): only ever print ids and "sponsor" labels.
                val t = if (e.text.contains("sponsor", true)) e.text.take(40) else ""
                val d = if (e.desc.contains("sponsor", true)) e.desc.take(60) else ""
                if (e.id == null && t.isEmpty() && d.isEmpty()) continue
                sb.append(e.id ?: "-").append(" | ").append(t).append(" | ").append(d).append('\n')
            } else {
                if (e.id == null && e.text.length > 40 && e.desc.length > 40) continue
                sb.append(e.id ?: "-").append(" | ").append(e.text.take(40)).append(" | ").append(e.desc.take(40)).append('\n')
            }
            if (++n >= 80) break
        }
        Log.w("AdShieldDump", sb.toString())
    }

    private fun isAdPlaying(snap: Snapshot, pkg: String): Boolean {
        val cfg = Selectors.current
        if (snap.byId(cfg.adIndicatorIds).isNotEmpty()) return true
        if (Selectors.isYouTube(pkg)) {
            if (snap.hasText(cfg.adIndicatorTextsYoutube, false)) return true
            return snap.entries.any { e ->
                val t = e.text
                val d = e.desc
                (t.startsWith("Ad ") || t.startsWith("Ad ·") || t.startsWith("Ad •") ||
                 t.equals("Ad", ignoreCase = true) || t.equals("Sponsored", ignoreCase = true) ||
                 d.contains("sponsored", ignoreCase = true) || d.startsWith("Ad ", ignoreCase = true))
            }
        }
        return snap.hasText(cfg.adIndicatorTextsOther, false)
    }

    /** Closes an interstitial or center-screen dialog ad if its dismiss control is on screen. */
    private fun handleInterstitialAd(snap: Snapshot, pkg: String): Boolean {
        val cfg = Selectors.current
        val now = SystemClock.uptimeMillis()
        if (now - lastInterstitialClick < INTERSTITIAL_COOLDOWN_MS) return false

        // 1. By ID
        for (e in snap.byId(cfg.interstitialCloseIds)) {
            if (clickNode(e.node)) {
                lastInterstitialClick = now
                val label = resolveAppLabel(pkg)
                logAdSkip("Dismissed center-screen ad in $label", label, pkg)
                return true
            }
        }

        // 2. By text or description
        for (e in snap.byText(cfg.interstitialCloseTexts, exact = true)) {
            if (isDismissCandidate(e.node) && clickNode(e.node)) {
                lastInterstitialClick = now
                val label = resolveAppLabel(pkg)
                logAdSkip("Dismissed center-screen ad in $label ('${e.text.ifEmpty { e.desc }}')", label, pkg)
                return true
            }
        }
        return false
    }

    private fun resolveAppLabel(pkg: String): String = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (_: Exception) {
        Selectors.appName(pkg)
    }

    private fun isDismissCandidate(node: AccessibilityNodeInfo): Boolean {
        val rect = Rect()
        node.getBoundsInScreen(rect)
        val dm = resources.displayMetrics
        if (rect.width() <= 0 || rect.height() <= 0) return false
        val isCompact = rect.width() <= (dm.widthPixels * 0.45f) && rect.height() <= (dm.heightPixels * 0.25f)
        val inDismissZone = rect.top <= (dm.heightPixels * 0.35f) || rect.bottom >= (dm.heightPixels * 0.80f)
        val t = node.text?.toString()?.trim().orEmpty()
        val isSymbol = t == "✕" || t == "X" || t == "×" || t == "x" || t == "✖"
        return isCompact && (inDismissZone || isSymbol)
    }

    // ------------------------------------------------------------------ tree access

    /** Windows belonging to a supported media / active target app are read. */
    private fun mediaRoots(): List<AccessibilityNodeInfo> {
        val out = ArrayList<AccessibilityNodeInfo>(2)
        try {
            windows?.forEach { w ->
                val r = w.root
                if (r != null) {
                    if (Selectors.isSupported(r.packageName?.toString(), metaEnabled, interstitialEnabled)) out.add(r) else recycleQuietly(r)
                }
                @Suppress("DEPRECATION") try { w.recycle() } catch (_: Exception) {}
            }
        } catch (_: Exception) {
        }
        if (out.isEmpty()) {
            val r = rootInActiveWindow
            if (r != null) {
                if (Selectors.isSupported(r.packageName?.toString(), metaEnabled, interstitialEnabled)) out.add(r) else recycleQuietly(r)
            }
        }
        return out
    }

    @Suppress("DEPRECATION")
    private fun recycleQuietly(n: AccessibilityNodeInfo) { try { n.recycle() } catch (_: Exception) {} }

    private fun capture(roots: List<AccessibilityNodeInfo>): Snapshot {
        val entries = ArrayList<Entry>(128)
        val owned = ArrayList<AccessibilityNodeInfo>(256)
        owned.addAll(roots)
        var budget = MAX_NODES

        fun walk(node: AccessibilityNodeInfo, depth: Int) {
            if (budget <= 0 || depth > MAX_DEPTH) return
            budget--
            val text = node.text?.toString()?.trim().orEmpty()
            val desc = node.contentDescription?.toString()?.trim().orEmpty()
            val id = node.viewIdResourceName
            if (text.isNotEmpty() || desc.isNotEmpty() || id != null) entries.add(Entry(node, id, text, desc))
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                owned.add(child)
                walk(child, depth + 1)
            }
        }
        for (r in roots) walk(r, 0)
        return Snapshot(entries, owned)
    }

    private fun <T> withFresh(block: (Snapshot) -> T): T? {
        val roots = mediaRoots()
        if (roots.isEmpty()) return null
        val snap = capture(roots)
        return try { block(snap) } finally { snap.recycle() }
    }

    // ------------------------------------------------------------------ My Ad Center

    private fun isConfirmationVisible(snap: Snapshot): Boolean {
        val cfg = Selectors.current
        return snap.hasText(cfg.confirmMarkers, false) ||
            (snap.hasText(cfg.continueTexts, true) && snap.hasText(cfg.cancelTexts, true))
    }

    /** @return true while the Ad Center flow is busy (so the generic skip logic must not interfere). */
    private fun processMyAdCenter(snap: Snapshot, pkg: String): Boolean {
        val cfg = Selectors.current
        val now = SystemClock.uptimeMillis()

        if (adCenterState != AdCenterState.IDLE && now - stateEnterTime > STATE_TIMEOUT_MS) resetAdCenterState()

        when (adCenterState) {
            AdCenterState.WAITING_FOR_BLOCK, AdCenterState.WAITING_FOR_CLOSE -> return true
            AdCenterState.BLOCK_CLICKED, AdCenterState.WAITING_FOR_CONTINUE -> {
                if (adCenterState == AdCenterState.BLOCK_CLICKED && isConfirmationVisible(snap)) {
                    adCenterState = AdCenterState.WAITING_FOR_CONTINUE
                    stateEnterTime = now
                    scheduleClickContinue(pkg)
                }
                return true
            }
            AdCenterState.IDLE -> {}
        }

        if (!snap.hasText(cfg.adCenterMarkers, false)) return false
        if (!snap.hasText(cfg.blockTexts, true)) return false
        if (blockScheduled) return true

        blockScheduled = true
        adCenterState = AdCenterState.WAITING_FOR_BLOCK
        stateEnterTime = now
        logAdSkipDirect("Detected 'My Ad Centre' - clicking Block", "YouTube", pkg)

        postStep(400L) {
            blockScheduled = false
            // Bring Block into view (it can sit below the fold of the sheet)
            withFresh { s ->
                val target = s.byText(Selectors.current.blockTexts, true).firstOrNull()
                if (target != null) scrollNodeIntoView(target.node) else scrollActiveSheet(s)
            }
            postStep(400L) {
                var clicked = false
                var confirmNow = false
                withFresh { s ->
                    for (e in s.byText(Selectors.current.blockTexts, true)) {
                        if (clickNode(e.node)) { clicked = true; break }
                    }
                }
                if (clicked) {
                    logAdSkipDirect("Auto-Blocked YouTube Ad: Clicked 'Block'", "YouTube", pkg)
                    adCenterState = AdCenterState.BLOCK_CLICKED
                    stateEnterTime = SystemClock.uptimeMillis()
                    withFresh { s -> confirmNow = isConfirmationVisible(s) }
                    if (confirmNow) {
                        adCenterState = AdCenterState.WAITING_FOR_CONTINUE
                        scheduleClickContinue(pkg)
                    }
                    // else BLOCK_CLICKED waits for the next window event to show the confirmation
                } else {
                    resetAdCenterState()
                }
            }
        }
        return true
    }

    private fun scheduleClickContinue(pkg: String) {
        if (continueScheduled) return
        continueScheduled = true
        postStep(600L) {
            continueScheduled = false
            var clicked = false
            var found: AccessibilityNodeInfo? = null
            withFresh { s ->
                for (e in s.byText(Selectors.current.continueTexts, true)) {
                    found = e.node
                    if (clickNode(e.node)) { clicked = true }
                    break
                }
                if (!clicked) {
                    val f = found
                    if (f != null) scrollNodeIntoView(f) else scrollActiveSheet(s)
                }
            }
            if (clicked) {
                onContinueClicked(pkg)
                return@postStep
            }
            postStep(400L) {
                var retry = false
                withFresh { s ->
                    for (e in s.byText(Selectors.current.continueTexts, true)) {
                        if (clickNode(e.node)) { retry = true; break }
                    }
                }
                if (retry) onContinueClicked(pkg) else resetAdCenterState() // dialog vanished: ad ended
            }
        }
    }

    private fun onContinueClicked(pkg: String) {
        logAdSkipDirect("Auto-Blocked YouTube Ad: Clicked 'Continue'", "YouTube", pkg)
        unmuteIfMuted()
        adCenterState = AdCenterState.WAITING_FOR_CLOSE
        stateEnterTime = SystemClock.uptimeMillis()
        if (closeScheduled) return
        closeScheduled = true
        postStep(400L) {
            closeScheduled = false
            withFresh { s -> dismissAdModals(s) }
            logAdSkipDirect("Auto-Blocked YouTube Ad: Closed 'My Ad Centre'", "YouTube", pkg)
            resetAdCenterState()
        }
    }

    private fun dismissAdModals(snap: Snapshot) {
        val cfg = Selectors.current
        for (e in snap.byId(cfg.closeIds)) if (clickNode(e.node)) return
        for (e in snap.byText(cfg.closeTexts, exact = true)) if (clickNode(e.node)) return
        // Never GLOBAL_ACTION_BACK: it can navigate out of the app.
    }

    private fun postStep(delayMs: Long, block: () -> Unit) {
        mainHandler.postAtTime({
            try { block() } catch (e: Exception) { Log.w(TAG, "step error: ${e.message}"); resetAdCenterState() }
        }, adCenterToken, SystemClock.uptimeMillis() + delayMs)
    }

    private fun resetAdCenterState() {
        mainHandler.removeCallbacksAndMessages(adCenterToken) // cancels every pending step, nothing can fire after a reset
        blockScheduled = false
        continueScheduled = false
        closeScheduled = false
        adCenterState = AdCenterState.IDLE
        stateEnterTime = 0L
    }

    // ------------------------------------------------------------------ clicking & scrolling

    /**
     * 1) ACTION_CLICK on the node or at most five ancestors (for nested containers like ModernSkipAdButton).
     * 2) Direct clickable child check if the node is a container.
     * 3) Real tap gesture at the node centre, only if the node is on screen (needs canPerformGestures).
     */
    private fun clickNode(node: AccessibilityNodeInfo?): Boolean {
        if (node == null) return false
        var cur: AccessibilityNodeInfo? = node
        var owned = false
        var depth = 0
        var done = false
        while (cur != null && depth <= 5 && !done) {
            if (cur.isClickable && cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)) done = true
            val next = if (done) null else cur.parent
            if (owned) recycleQuietly(cur)
            cur = next
            owned = true
            depth++
        }
        if (cur != null && owned) recycleQuietly(cur)
        if (done) return true

        // Also check if any direct child is clickable (if node is a container)
        try {
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                if (child.isClickable && child.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    recycleQuietly(child)
                    return true
                }
                recycleQuietly(child)
            }
        } catch (_: Exception) {}

        val rect = Rect()
        node.getBoundsInScreen(rect)
        val dm = resources.displayMetrics
        val cx = rect.centerX().toFloat()
        val cy = rect.centerY().toFloat()
        if (rect.width() > 0 && rect.height() > 0 && cx > 0f && cy > 0f && cx < dm.widthPixels && cy < dm.heightPixels) {
            return dispatchTouchClick(cx, cy)
        }
        return false
    }

    private fun dispatchTouchClick(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 60))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    private fun scrollNodeIntoView(node: AccessibilityNodeInfo): Boolean {
        if (node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN.id)) return true
        var ancestor: AccessibilityNodeInfo? = node.parent
        var depth = 0
        while (ancestor != null && depth < 10) {
            if (ancestor.isScrollable && ancestor.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) {
                recycleQuietly(ancestor)
                return true
            }
            val next = ancestor.parent
            recycleQuietly(ancestor)
            ancestor = next
            depth++
        }
        ancestor?.let { recycleQuietly(it) }
        return performScrollGestureUp()
    }

    private fun scrollActiveSheet(snap: Snapshot) {
        // The snapshot only keeps nodes with text/ids; look for any scrollable among them first.
        for (e in snap.entries) {
            if (e.node.isScrollable && e.node.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) return
            var p: AccessibilityNodeInfo? = e.node.parent
            var d = 0
            while (p != null && d < 6) {
                if (p.isScrollable && p.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) { recycleQuietly(p); return }
                val n = p.parent
                recycleQuietly(p)
                p = n
                d++
            }
            p?.let { recycleQuietly(it) }
            break // one probe is enough; fall back to the gesture
        }
        performScrollGestureUp()
    }

    private fun performScrollGestureUp(): Boolean {
        val dm = resources.displayMetrics
        val path = Path().apply {
            moveTo(dm.widthPixels / 2f, dm.heightPixels * 0.72f)
            lineTo(dm.widthPixels / 2f, dm.heightPixels * 0.30f)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 350L))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    // ------------------------------------------------------------------ audio

    private fun handleAdAudioMute(adPlaying: Boolean, appName: String, pkg: String) {
        if (adPlaying) {
            mainHandler.removeCallbacks(muteWatchdog)
            mainHandler.postDelayed(muteWatchdog, MUTE_WATCHDOG_MS) // restores audio if events stop (app closed mid-ad)
            if (!mutedByUs) {
                val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
                try {
                    if (!am.isStreamMute(AudioManager.STREAM_MUSIC)) { // never touch audio the user muted themselves
                        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0)
                        mutedByUs = true
                        logAdSkip("Auto-Muted $appName Ad Audio", appName, pkg)
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "mute failed: ${e.message}")
                }
            }
        } else if (mutedByUs) {
            unmuteIfMuted()
        }
    }

    private fun unmuteIfMuted() {
        mainHandler.removeCallbacks(muteWatchdog)
        if (!mutedByUs) return
        mutedByUs = false
        try {
            (getSystemService(Context.AUDIO_SERVICE) as AudioManager)
                .adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0)
        } catch (e: Exception) {
            Log.w(TAG, "unmute failed: ${e.message}")
        }
    }

    // ------------------------------------------------------------------ logging

    private fun logAdSkip(detail: String, appName: String, pkgName: String) {
        val now = SystemClock.uptimeMillis()
        if (now - lastSkipLog < 1500) return
        lastSkipLog = now
        logAdSkipDirect(detail, appName, pkgName)
    }

    private fun logAdSkipDirect(detail: String, appName: String, pkgName: String) {
        scope.launch {
            try {
                AppDatabase.getInstance(applicationContext).dao().insertLog(
                    DnsLog(domain = detail, appName = appName, packageName = pkgName, isBlocked = true, reason = "ACCESSIBILITY-SKIP")
                )
            } catch (_: Exception) {
            }
        }
    }

    // ------------------------------------------------------------------ notification

    private fun showReenableNotification(appLabel: String) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channelId = "adshield_accessibility_security_channel"
        manager.createNotificationChannel(
            NotificationChannel(channelId, "AdShield Security Alerts", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Notifies when the ad skipper steps aside for a protected app"
                setShowBadge(true)
            }
        )
        val canSelfEnable = AccessibilityToggler.canWriteSecureSettings(applicationContext)
        val pendingIntent = if (canSelfEnable) {
            // One tap re-enables the service directly (no Settings trip, no notification trampoline).
            PendingIntent.getBroadcast(
                this, 102, Intent(this, ReenableReceiver::class.java).setAction(ReenableReceiver.ACTION_REENABLE),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        } else {
            PendingIntent.getActivity(
                this, 101,
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        }
        val text = if (canSelfEnable) "Skipper paused for security. Tap to turn it back on."
        else "Skipper paused for security. Tap to re-enable in Accessibility settings."
        val notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("YouTube Skipper paused for $appLabel")
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_stat_adshield)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        try { manager.notify(NOTIFICATION_ID_REENABLE, notification) } catch (e: Exception) {
            Log.w(TAG, "reenable notification failed: ${e.message}")
        }
    }

    // ------------------------------------------------------------------ airplane mode Settings toggle

    /**
     * Opens the device's Connection & sharing / Airplane mode Settings screen directly via
     * [Settings.ACTION_AIRPLANE_MODE_SETTINGS] (fallback: [Settings.ACTION_WIRELESS_SETTINGS]),
     * finds the Airplane/Aeroplane/Flight mode toggle row (preferring the actual checkable Switch
     * over any toolbar title), flips it when its state differs from [enable], verifies via
     * Settings.Global, then presses Back to return.
     *
     * Avoids pulling down Control Center / notification shade entirely (works cleanly on MIUI
     * devices like POCO X2 where left/right swipes open different panels).
     */
    fun toggleAirplaneModeTile(enable: Boolean, onResult: (Boolean, String) -> Unit) {
        mainHandler.post {
            if (isDisablingSelf) {
                onResult(false, "Accessibility service is paused")
                return@post
            }
            if (AirplaneModeToggler.isAirplaneModeOn(applicationContext) == enable) {
                onResult(true, if (enable) "Airplane Mode already ON" else "Airplane Mode already OFF")
                return@post
            }
            if (airplaneToggleInFlight) {
                onResult(false, "Airplane Mode toggle already in progress")
                return@post
            }
            airplaneToggleInFlight = true
            val opened = openAirplaneSettings(Settings.ACTION_AIRPLANE_MODE_SETTINGS) ||
                openAirplaneSettings(Settings.ACTION_WIRELESS_SETTINGS)
            if (!opened) {
                airplaneToggleInFlight = false
                onResult(false, "Could not open Airplane Mode settings")
                return@post
            }
            attemptToggleAirplaneInSettings(enable, attempt = 0, triedWirelessFallback = false, onResult = onResult)
        }
    }

    private fun openAirplaneSettings(action: String): Boolean {
        return try {
            val intent = Intent(action).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
            }
            startActivity(intent)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Could not launch $action: ${e.message}")
            false
        }
    }

    private fun attemptToggleAirplaneInSettings(
        enable: Boolean,
        attempt: Int,
        triedWirelessFallback: Boolean,
        onResult: (Boolean, String) -> Unit
    ) {
        val delayMs = if (attempt == 0) 750L else 550L
        mainHandler.postDelayed({
            if (!airplaneToggleInFlight) return@postDelayed

            if (AirplaneModeToggler.isAirplaneModeOn(applicationContext) == enable) {
                finishAirplaneToggle(true, "Airplane Mode ${if (enable) "ON" else "OFF"}", onResult)
                return@postDelayed
            }

            val hit = tryClickAirplaneSwitchInSettings(enable)
            if (hit.alreadyInDesiredState) {
                finishAirplaneToggle(true, "Airplane Mode ${if (enable) "ON" else "OFF"}", onResult)
                return@postDelayed
            }
            if (hit.clicked) {
                mainHandler.postDelayed({
                    val ok = AirplaneModeToggler.isAirplaneModeOn(applicationContext) == enable
                    if (ok) {
                        finishAirplaneToggle(true, "Airplane Mode ${if (enable) "ON" else "OFF"}", onResult)
                    } else if (hit.bounds != null && !hit.usedGestureTap) {
                        // Some OEM switch wrappers accept ACTION_CLICK without flipping; tap center once.
                        val tapped = tapCenter(hit.bounds)
                        mainHandler.postDelayed({
                            val okAfterTap = AirplaneModeToggler.isAirplaneModeOn(applicationContext) == enable
                            val msg = when {
                                okAfterTap -> "Airplane Mode ${if (enable) "ON" else "OFF"}"
                                tapped -> "Tapped switch (${hit.detail}) but Airplane Mode did not change"
                                else -> "Switch found (${hit.detail}) but tap failed"
                            }
                            finishAirplaneToggle(okAfterTap, msg, onResult)
                        }, airplaneToggleToken, 650L)
                    } else {
                        finishAirplaneToggle(false, "Clicked (${hit.detail}) but Airplane Mode did not change", onResult)
                    }
                }, airplaneToggleToken, 600L)
                return@postDelayed
            }

            when {
                attempt == 0 -> {
                    attemptToggleAirplaneInSettings(enable, attempt = 1, triedWirelessFallback = triedWirelessFallback, onResult = onResult)
                }
                !triedWirelessFallback -> {
                    // Fallback to Connection & sharing / Wireless settings page.
                    openAirplaneSettings(Settings.ACTION_WIRELESS_SETTINGS)
                    attemptToggleAirplaneInSettings(enable, attempt = 2, triedWirelessFallback = true, onResult = onResult)
                }
                attempt < 3 -> {
                    attemptToggleAirplaneInSettings(enable, attempt = 3, triedWirelessFallback = true, onResult = onResult)
                }
                else -> {
                    finishAirplaneToggle(
                        false,
                        "Airplane mode switch not found in Settings (${hit.detail})",
                        onResult
                    )
                }
            }
        }, airplaneToggleToken, delayMs)
    }

    private fun finishAirplaneToggle(ok: Boolean, message: String, onResult: (Boolean, String) -> Unit) {
        airplaneToggleInFlight = false
        try {
            performGlobalAction(GLOBAL_ACTION_BACK)
        } catch (e: Exception) {
            Log.w(TAG, "GLOBAL_ACTION_BACK failed: ${e.message}")
        }
        onResult(ok, message)
    }

    private fun tapCenter(bounds: Rect): Boolean {
        if (bounds.isEmpty || bounds.centerX() <= 0 || bounds.centerY() <= 0) return false
        return try {
            val path = Path().apply {
                moveTo(bounds.centerX().toFloat(), bounds.centerY().toFloat())
            }
            val gesture = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0L, 80L))
                .build()
            dispatchGesture(gesture, null, null)
        } catch (_: Exception) {
            false
        }
    }

    private data class SettingsHit(
        val clicked: Boolean,
        val alreadyInDesiredState: Boolean,
        val usedGestureTap: Boolean,
        val bounds: Rect?,
        val detail: String
    )

    @Suppress("DEPRECATION")
    private fun tryClickAirplaneSwitchInSettings(enable: Boolean): SettingsHit {
        val winRoots = mutableListOf<AccessibilityNodeInfo>()
        try {
            val wList = windows
            if (wList != null) {
                for (w in wList) {
                    val r = w.root ?: continue
                    val pkg = r.packageName?.toString()?.lowercase()
                    if (pkg == null || pkg.contains("settings")) {
                        winRoots.add(r)
                    } else {
                        try { r.recycle() } catch (_: Exception) {}
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "windows inspection failed: ${e.message}")
        }
        if (winRoots.isEmpty()) {
            try { rootInActiveWindow?.let { winRoots.add(it) } } catch (e: Exception) {
                Log.w(TAG, "rootInActiveWindow failed: ${e.message}")
            }
        }

        val owned = ArrayList<AccessibilityNodeInfo>()
        val candidates = ArrayList<AccessibilityNodeInfo>()
        var visited = 0
        var lastPkg = "none"
        try {
            val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
            for (r in winRoots) {
                owned.add(r)
                lastPkg = r.packageName?.toString() ?: lastPkg
                queue.add(r to 0)
            }
            while (queue.isNotEmpty() && visited < 800) {
                val (node, depth) = queue.removeFirst()
                visited++
                val text = node.text?.toString()?.trim()
                val desc = node.contentDescription?.toString()?.trim()
                val labelMatch =
                    (desc != null && desc.length <= 45 && NetworkResetPolicy.isAirplaneTileLabel(desc)) ||
                        (text != null && text.length <= 35 && NetworkResetPolicy.isAirplaneTileLabel(text))
                if (labelMatch) {
                    candidates.add(node)
                }
                if (depth < 30) {
                    for (i in 0 until node.childCount) {
                        val c = try { node.getChild(i) } catch (_: Exception) { null } ?: continue
                        owned.add(c)
                        queue.add(c to depth + 1)
                    }
                }
            }

            if (candidates.isEmpty()) {
                return SettingsHit(false, false, false, null, "$visited nodes in $lastPkg")
            }

            // Pass 1: strongly prefer a row containing an actual checkable Switch/CheckBox/ToggleButton.
            for (cand in candidates) {
                val switchNode = findCheckableInRow(cand, owned)
                if (switchNode != null && switchNode.isEnabled) {
                    if (switchNode.isChecked == enable) {
                        return SettingsHit(false, true, false, null, "switch already ${if (enable) "ON" else "OFF"}")
                    }
                    val bounds = Rect()
                    switchNode.getBoundsInScreen(bounds)
                    val label = cand.text?.toString() ?: cand.contentDescription?.toString() ?: "switch"
                    if (switchNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                        return SettingsHit(true, false, false, bounds, label)
                    }
                    val rowClickable = findClickableSelfOrAncestor(cand, owned, maxSteps = 5)
                    if (rowClickable != null && rowClickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                        rowClickable.getBoundsInScreen(bounds)
                        return SettingsHit(true, false, false, bounds, label)
                    }
                    val tapped = tapCenter(bounds)
                    return SettingsHit(tapped, false, tapped, bounds, label)
                }
            }

            // Pass 2: fallback to a clickable non-toolbar row matching the Airplane/Aeroplane label.
            for (cand in candidates) {
                val clickable = findClickableSelfOrAncestor(cand, owned, maxSteps = 5) ?: continue
                val cls = clickable.className?.toString()?.lowercase() ?: ""
                if (cls.contains("toolbar") || cls.contains("actionbar")) continue
                val bounds = Rect()
                clickable.getBoundsInScreen(bounds)
                val label = cand.text?.toString() ?: cand.contentDescription?.toString() ?: "row"
                // Skip tiny top action-bar buttons (likely Back or Title).
                if (bounds.bottom <= (resources.displayMetrics.heightPixels * 0.12f)) continue
                if (clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    return SettingsHit(true, false, false, bounds, label)
                }
                val tapped = tapCenter(bounds)
                return SettingsHit(tapped, false, tapped, bounds, label)
            }

            return SettingsHit(false, false, false, null, "${candidates.size} label(s) matched, no switch in $lastPkg")
        } catch (e: Exception) {
            Log.w(TAG, "Error toggling Airplane mode in Settings: ${e.message}")
            return SettingsHit(false, false, false, null, "error: ${e.message}")
        } finally {
            for (n in owned) {
                try { n.recycle() } catch (_: Exception) {}
            }
        }
    }

    /** Walks up to the enclosing row container and looks for a checkable Switch/CheckBox descendant. */
    private fun findCheckableInRow(
        node: AccessibilityNodeInfo,
        owned: MutableList<AccessibilityNodeInfo>
    ): AccessibilityNodeInfo? {
        if (node.isCheckable) return node
        var row = try { node.parent } catch (_: Exception) { null }
        var up = 0
        while (row != null && up < 4) {
            owned.add(row)
            val found = findCheckableDescendant(row, owned, maxDepth = 4, maxNodes = 25)
            if (found != null) return found
            row = try { row.parent } catch (_: Exception) { null }
            up++
        }
        return null
    }

    private fun findCheckableDescendant(
        root: AccessibilityNodeInfo,
        owned: MutableList<AccessibilityNodeInfo>,
        maxDepth: Int,
        maxNodes: Int
    ): AccessibilityNodeInfo? {
        val q = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        q.add(root to 0)
        var seen = 0
        while (q.isNotEmpty() && seen < maxNodes) {
            val (cur, d) = q.removeFirst()
            seen++
            if (cur !== root && cur.isCheckable) return cur
            val cls = cur.className?.toString()?.lowercase() ?: ""
            if (cur !== root && (cls.contains("switch") || cls.contains("togglebutton") || cls.contains("checkbox"))) {
                return cur
            }
            if (d < maxDepth) {
                for (i in 0 until cur.childCount) {
                    val c = try { cur.getChild(i) } catch (_: Exception) { null } ?: continue
                    owned.add(c)
                    q.add(c to d + 1)
                }
            }
        }
        return null
    }

    private fun findClickableSelfOrAncestor(
        node: AccessibilityNodeInfo,
        owned: MutableList<AccessibilityNodeInfo>,
        maxSteps: Int = 5
    ): AccessibilityNodeInfo? {
        if (node.isClickable && node.isEnabled) return node
        var curr = try { node.parent } catch (_: Exception) { null }
        var steps = 0
        while (curr != null && steps < maxSteps) {
            owned.add(curr)
            if (curr.isClickable && curr.isEnabled) return curr
            curr = try { curr.parent } catch (_: Exception) { null }
            steps++
        }
        return null
    }
}
