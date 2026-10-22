package com.kishan.adshield.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.app.NotificationCompat
import com.kishan.adshield.R
import com.kishan.adshield.data.AppDatabase
import com.kishan.adshield.data.DnsLog
import com.kishan.adshield.util.AdShieldPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class YouTubeAdSkipService : AccessibilityService() {

    companion object {
        val isServiceEnabledFlow = MutableStateFlow(false)
    }

    private enum class AdCenterState {
        IDLE,
        WAITING_FOR_BLOCK,    // Ad Center detected; 3s delay posted to click Block
        BLOCK_CLICKED,        // Block was clicked; waiting for confirmation popup to appear
        WAITING_FOR_CONTINUE, // Confirmation popup visible; 2s delay posted to click Continue
        WAITING_FOR_CLOSE     // Continue clicked; 2s delay posted to dismiss sheet
    }

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val mainHandler = Handler(Looper.getMainLooper())
    private var lastSkipTimestamp = 0L
    private var lastInfoClickTime = 0L
    private var isAudioMutedByAdShield = false
    private var previousVolume = -1

    // State machine – all writes happen on the main thread (AccessibilityService callbacks + mainHandler)
    private var adCenterState = AdCenterState.IDLE
    private var stateEnterTime = 0L

    // Pending runnables – stored so we can cancel them and avoid stacking duplicates
    private var pendingBlockRunnable: Runnable? = null
    private var pendingContinueRunnable: Runnable? = null
    private var pendingCloseRunnable: Runnable? = null

    // Auto-recovery timeout: if a state stalls this long, reset to IDLE
    private val STATE_TIMEOUT_MS = 15_000L

    private val skipButtonIds = listOf(
        "com.google.android.youtube:id/skip_ad_button",
        "com.google.android.youtube:id/modern_skip_ad_button",
        "com.google.android.youtube:id/ad_progress_text",
        "com.google.android.youtube:id/countdown_skip_ad_button",
        "com.google.android.youtube:id/skip_ad_button_container",
        "com.google.android.youtube:id/companion_ad_close_button",
        "com.google.android.youtube:id/close_button"
    )

    private val skipTexts = listOf(
        "Skip", "Skip ad", "Skip ads", "Skip Ad", "Skip Ads",
        "Skip in", "Skip advertisement", "Close", "Dismiss", "Close ad", "No thanks"
    )

    private val adInfoButtonIds = listOf(
        "com.google.android.youtube:id/ad_info_button",
        "com.google.android.youtube:id/info_button",
        "com.google.android.youtube:id/about_this_ad_button",
        "com.google.android.youtube:id/ad_choices_button"
    )

    private var isDisablingSelf = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        isDisablingSelf = false
        isServiceEnabledFlow.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val eventPkg = event?.packageName?.toString() ?: ""

        // 1. Check if a bypassed app (e.g. iMobile, banking apps) was launched:
        if (isDisablingSelf) return
        if (eventPkg.isNotEmpty() && AdShieldPreferences.isAutoDisableAccessibilityEnabled(applicationContext)) {
            val bypassed = AdShieldPreferences.getBypassedApps(applicationContext)
            if (bypassed.contains(eventPkg)) {
                isDisablingSelf = true
                Log.w("YouTubeAdSkipService", "Bypassed app launched: $eventPkg. Auto-disabling Accessibility to protect banking security.")
                val appLabel = try {
                    val appInfo = packageManager.getApplicationInfo(eventPkg, 0)
                    packageManager.getApplicationLabel(appInfo).toString()
                } catch (_: Exception) {
                    eventPkg
                }
                showReenableNotification(appLabel)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    disableSelf()
                }
                return
            }
        }

        // 2. Fast-path filter: if not one of our supported media players, ignore immediately to conserve battery
        val isSupportedMediaApp = eventPkg.contains("youtube") || eventPkg.contains("spotify") ||
                eventPkg.contains("twitch") || eventPkg.contains("soundcloud")
        if (eventPkg.isNotEmpty() && !isSupportedMediaApp) {
            return
        }

        val allRoots = getAllActiveRoots(event)
        if (allRoots.isEmpty()) return

        val pkg = if (eventPkg.isNotEmpty()) eventPkg else allRoots.firstOrNull()?.packageName?.toString() ?: ""
        val appName = when {
            pkg.contains("spotify") -> "Spotify"
            pkg.contains("twitch") -> "Twitch"
            pkg.contains("soundcloud") -> "SoundCloud"
            pkg.contains("youtube") -> "YouTube"
            else -> "Media Player"
        }

        // 1. YouTube "My Ad Centre" Auto-Blocker with fast-path + state machine:
        //    TYPE_WINDOW_STATE_CHANGED fires the instant a new bottom sheet appears —
        //    use it to trigger detection immediately without waiting for other event types.
        //    Flow: IDLE -> WAITING_FOR_BLOCK (600ms) -> BLOCK_CLICKED
        //               -> WAITING_FOR_CONTINUE (600ms) -> WAITING_FOR_CLOSE (400ms) -> IDLE
        if (AdShieldPreferences.isYtAdCenterBlockEnabled(applicationContext)) {
            // Fast-path: on window state change from YouTube, run Ad Center detection first
            // before any other processing. This gives the earliest possible trigger.
            val isWindowChange = event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
            if (isWindowChange && pkg.contains("youtube") || adCenterState != AdCenterState.IDLE) {
                if (processMyAdCenter(allRoots, pkg)) {
                    return
                }
            } else if (processMyAdCenter(allRoots, pkg)) {
                return
            }
        }

        // 2. Standard Skip Ad buttons across all roots
        for (root in allRoots) {
            for (id in skipButtonIds) {
                val nodes = root.findAccessibilityNodeInfosByViewId(id)
                for (node in nodes) {
                    if (clickNode(node)) {
                        logAdSkip("Skipped $appName Ad", appName, pkg)
                        unmuteAudioIfMuted()
                        return
                    }
                }
            }

            for (text in skipTexts) {
                val nodes = findNodesByTextOrDesc(root, text, exactMatch = true)
                for (node in nodes) {
                    if (clickNode(node)) {
                        logAdSkip("Skipped $appName Ad ('$text')", appName, pkg)
                        unmuteAudioIfMuted()
                        return
                    }
                }
            }
        }

        // 3. Optional unskippable ad helper: tap ⓘ info icon to trigger My Ad Center if playing an unskippable ad
        val primaryRoot = rootInActiveWindow ?: allRoots.firstOrNull()
        if (primaryRoot != null && pkg.contains("youtube") && AdShieldPreferences.isYtAdCenterBlockEnabled(applicationContext)) {
            val now = System.currentTimeMillis()
            if (now - lastInfoClickTime > 5000 && isYouTubeAdPlaying(primaryRoot) && adCenterState == AdCenterState.IDLE) {
                for (id in adInfoButtonIds) {
                    val nodes = primaryRoot.findAccessibilityNodeInfosByViewId(id)
                    for (node in nodes) {
                        if (clickNode(node)) {
                            lastInfoClickTime = now
                            return
                        }
                    }
                }
                val infoNodes = findNodesByTextOrDesc(primaryRoot, "Why this ad", exactMatch = false) +
                                findNodesByTextOrDesc(primaryRoot, "About this ad", exactMatch = false) +
                                findNodesByTextOrDesc(primaryRoot, "Ad choices", exactMatch = false)
                for (node in infoNodes) {
                    if (clickNode(node)) {
                        lastInfoClickTime = now
                        return
                    }
                }
            }
        }

        // 4. Handle Auto-Mute during unskippable ads (YouTube, Spotify, Twitch, SoundCloud)
        if (primaryRoot != null && AdShieldPreferences.isYtAutoMuteEnabled(applicationContext)) {
            handleAdAudioMute(primaryRoot, appName, pkg)
        }
    }

    /**
     * State-machine for the complete YouTube My Ad Center flow.
     *
     * Timing (tuned to match YouTube bottom-sheet animation ~300ms):
     *   IDLE
     *    └─ Ad Center visible + Block button present
     *        └─ WAITING_FOR_BLOCK  → 600 ms → click Block
     *            └─ BLOCK_CLICKED  (wait for confirmation on next event OR immediately if visible)
     *                └─ Confirmation visible ("Stop seeing this ad?" / Continue+Cancel)
     *                    └─ WAITING_FOR_CONTINUE  → 600 ms → click Continue
     *                        └─ WAITING_FOR_CLOSE  → 400 ms → dismiss sheet
     *                            └─ IDLE
     *    Total happy-path: ~1.6 seconds (was ~7 seconds)
     *
     * Guarantees:
     *  • Only ONE postDelayed callback per step (deduplication via pending Runnables).
     *  • State never goes backward once advanced.
     *  • Auto-recovery if any step stalls > STATE_TIMEOUT_MS.
     *  • Returns true while busy so the outer skip-button logic does not interfere.
     *  • After Block is clicked, immediately checks for confirmation popup — no extra
     *    event cycle needed if it already appeared.
     */
    private fun processMyAdCenter(allRoots: List<AccessibilityNodeInfo>, pkg: String): Boolean {
        val now = System.currentTimeMillis()

        // Auto-recover if stuck
        if (adCenterState != AdCenterState.IDLE && now - stateEnterTime > STATE_TIMEOUT_MS) {
            resetAdCenterState()
        }

        // ---- States with a pending delay: just keep blocking the outer handler ----
        when (adCenterState) {
            AdCenterState.WAITING_FOR_BLOCK,
            AdCenterState.WAITING_FOR_CLOSE -> return true

            AdCenterState.BLOCK_CLICKED,
            AdCenterState.WAITING_FOR_CONTINUE -> {
                // Check whether the confirmation popup has appeared yet
                val isConfirmationVisible = allRoots.any { root ->
                    findNodesByTextOrDesc(root, "Stop seeing this ad", exactMatch = false).isNotEmpty() ||
                    (findNodesByTextOrDesc(root, "Continue", exactMatch = true).isNotEmpty() &&
                     findNodesByTextOrDesc(root, "Cancel", exactMatch = true).isNotEmpty())
                }
                // Only schedule Continue once, when we first see the confirmation
                if (isConfirmationVisible && adCenterState == AdCenterState.BLOCK_CLICKED) {
                    adCenterState = AdCenterState.WAITING_FOR_CONTINUE
                    stateEnterTime = now
                    logAdSkipDirect("Detected confirmation popup - waiting 2s before clicking Continue", "YouTube", pkg)
                    scheduleClickContinue(pkg)
                }
                return true
            }

            AdCenterState.IDLE -> { /* fall through to detection */ }
        }

        // ---- STEP 1: Detect "My Ad Centre" bottom sheet ----
        val isAdCenterPresent = allRoots.any { root ->
            findNodesByTextOrDesc(root, "My Ad Centre", exactMatch = false).isNotEmpty() ||
            findNodesByTextOrDesc(root, "My Ad Center", exactMatch = false).isNotEmpty() ||
            findNodesByTextOrDesc(root, "Customise more of your ads", exactMatch = false).isNotEmpty() ||
            findNodesByTextOrDesc(root, "Customize more of your ads", exactMatch = false).isNotEmpty() ||
            findNodesByTextOrDesc(root, "About this advertiser", exactMatch = false).isNotEmpty() ||
            findNodesByTextOrDesc(root, "Why you're seeing this ad", exactMatch = false).isNotEmpty()
        }

        if (!isAdCenterPresent) return false

        val hasBlockButton = allRoots.any { root ->
            findNodesByTextOrDesc(root, "Block", exactMatch = true).isNotEmpty()
        }

        if (!hasBlockButton) return false

        // Deduplicate: only schedule if not already waiting
        if (pendingBlockRunnable != null) return true

        adCenterState = AdCenterState.WAITING_FOR_BLOCK
        stateEnterTime = now
        logAdSkipDirect("Detected 'My Ad Centre' - scrolling sheet & clicking Block", "YouTube", pkg)

        val blockRunnable = Runnable {
            pendingBlockRunnable = null
            val currentRoots = getAllActiveRoots()

            // Find the Block node (exists in tree even when off-screen in the sheet)
            var blockNode: AccessibilityNodeInfo? = null
            outer@ for (root in currentRoots) {
                for (node in findNodesByTextOrDesc(root, "Block", exactMatch = true)) {
                    blockNode = node
                    break@outer
                }
            }

            // Scroll it into view — handles cases where Block is below the fold
            if (blockNode != null) {
                scrollNodeIntoView(blockNode)
            } else {
                // Node not yet inflated — scroll sheet to reveal it
                scrollActiveSheet(currentRoots)
            }

            // After scroll animation settles, find and click Block
            mainHandler.postDelayed({
                val retryRoots = getAllActiveRoots()
                var clicked = false
                outer@ for (root in retryRoots) {
                    for (node in findNodesByTextOrDesc(root, "Block", exactMatch = true)) {
                        if (clickNode(node)) {
                            logAdSkipDirect("Auto-Blocked YouTube Ad: Clicked 'Block'", "YouTube", pkg)
                            clicked = true
                            break@outer
                        }
                    }
                }
                if (clicked) {
                    adCenterState = AdCenterState.BLOCK_CLICKED
                    stateEnterTime = System.currentTimeMillis()
                    // Immediately check if confirmation popup already appeared
                    val confirmRoots = getAllActiveRoots()
                    val alreadyVisible = confirmRoots.any { root ->
                        findNodesByTextOrDesc(root, "Stop seeing this ad", exactMatch = false).isNotEmpty() ||
                        (findNodesByTextOrDesc(root, "Continue", exactMatch = true).isNotEmpty() &&
                         findNodesByTextOrDesc(root, "Cancel", exactMatch = true).isNotEmpty())
                    }
                    if (alreadyVisible) {
                        adCenterState = AdCenterState.WAITING_FOR_CONTINUE
                        stateEnterTime = System.currentTimeMillis()
                        logAdSkipDirect("Confirmation visible - clicking Continue in 600ms", "YouTube", pkg)
                        scheduleClickContinue(pkg)
                    }
                    // Otherwise BLOCK_CLICKED waits; next TYPE_WINDOW_STATE_CHANGED triggers Continue
                } else {
                    // Block still not clickable after scroll — reset
                    resetAdCenterState()
                }
            }, 400L)
        }
        pendingBlockRunnable = blockRunnable
        mainHandler.postDelayed(blockRunnable, 400L)  // 400ms: enough for sheet animation (~300ms)
        return true
    }

    /**
     * Schedules the Continue click with scroll-into-view + one retry pass.
     * Handles dialogs where Continue is off-screen or requires scrolling.
     */
    private fun scheduleClickContinue(pkg: String) {
        if (pendingContinueRunnable != null) return
        val runnable = Runnable {
            pendingContinueRunnable = null
            val currentRoots = getAllActiveRoots()

            // First pass: try direct click
            var continueNode: AccessibilityNodeInfo? = null
            var clicked = false
            outer@ for (root in currentRoots) {
                for (node in findNodesByTextOrDesc(root, "Continue", exactMatch = true)) {
                    continueNode = node
                    if (clickNode(node)) {
                        logAdSkipDirect("Auto-Blocked YouTube Ad: Clicked 'Continue'", "YouTube", pkg)
                        unmuteAudioIfMuted()
                        clicked = true
                        break@outer
                    }
                    break@outer  // found but not clickable yet — will scroll
                }
            }

            if (clicked) {
                adCenterState = AdCenterState.WAITING_FOR_CLOSE
                stateEnterTime = System.currentTimeMillis()
                scheduleCloseAdCenter(pkg)
                return@Runnable
            }

            // Click failed — scroll Continue into view and retry
            if (continueNode != null) scrollNodeIntoView(continueNode)
            else scrollActiveSheet(currentRoots)

            mainHandler.postDelayed({
                val retryRoots = getAllActiveRoots()
                var retryClicked = false
                outer@ for (root in retryRoots) {
                    for (node in findNodesByTextOrDesc(root, "Continue", exactMatch = true)) {
                        if (clickNode(node)) {
                            logAdSkipDirect("Auto-Blocked YouTube Ad: Clicked 'Continue' (after scroll)", "YouTube", pkg)
                            unmuteAudioIfMuted()
                            retryClicked = true
                            break@outer
                        }
                    }
                }
                if (retryClicked) {
                    adCenterState = AdCenterState.WAITING_FOR_CLOSE
                    stateEnterTime = System.currentTimeMillis()
                    scheduleCloseAdCenter(pkg)
                } else {
                    resetAdCenterState() // Dialog disappeared; ad ended on its own
                }
            }, 400L)
        }
        pendingContinueRunnable = runnable
        mainHandler.postDelayed(runnable, 600L)
    }

    /** Schedules the close/dismiss of the Ad Center sheet with a 400ms delay. Deduplicates automatically. */
    private fun scheduleCloseAdCenter(pkg: String) {
        if (pendingCloseRunnable != null) return
        val runnable = Runnable {
            pendingCloseRunnable = null
            dismissAllAdModals()
            logAdSkipDirect("Auto-Blocked YouTube Ad: Closed 'My Ad Centre'", "YouTube", pkg)
            resetAdCenterState()
        }
        pendingCloseRunnable = runnable
        mainHandler.postDelayed(runnable, 400L)
    }

    /** Cancels all pending callbacks and resets the state machine to IDLE. */
    private fun resetAdCenterState() {
        pendingBlockRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingContinueRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingCloseRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingBlockRunnable = null
        pendingContinueRunnable = null
        pendingCloseRunnable = null
        adCenterState = AdCenterState.IDLE
        stateEnterTime = 0L
    }

    private fun dismissAllAdModals() {
        val roots = getAllActiveRoots()
        for (root in roots) {
            // ID-based close first (most reliable, no false positives on captions/subtitles)
            val closeIds = listOf(
                "com.google.android.youtube:id/close_button",
                "com.google.android.youtube:id/dismiss_button",
                "com.google.android.youtube:id/cancel_button",
                "com.google.android.gms:id/close_button"
            )
            for (id in closeIds) {
                val nodes = root.findAccessibilityNodeInfosByViewId(id)
                for (node in nodes) {
                    if (clickNode(node)) return
                }
            }

            // Text-based close with exact match to avoid "Close captions" etc.
            val closeCandidates = findNodesByTextOrDesc(root, "Close", exactMatch = true) +
                                  findNodesByTextOrDesc(root, "Dismiss", exactMatch = true) +
                                  findNodesByTextOrDesc(root, "Done", exactMatch = true)
            for (node in closeCandidates) {
                if (clickNode(node)) return
            }
        }
        // Do NOT call GLOBAL_ACTION_BACK – it can unexpectedly navigate out of YouTube.
    }

    /**
     * Dual-strategy clicker:
     * 1. Traverses up the hierarchy attempting Accessibility ACTION_CLICK.
     * 2. If rejected/unsupported, dispatches a real hardware touch tap at the view's center coordinates!
     */
    private fun clickNode(node: AccessibilityNodeInfo?): Boolean {
        if (node == null) return false

        // 1. Accessibility Action Click
        var curr: AccessibilityNodeInfo? = node
        var depth = 0
        while (curr != null && depth < 6) {
            if (curr.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                return true
            }
            curr = curr.parent
            depth++
        }

        // 2. Hardware Gesture Tap Fallback at screen coordinates
        val rect = Rect()
        node.getBoundsInScreen(rect)
        if (rect.width() > 0 && rect.height() > 0) {
            val cx = rect.centerX().toFloat()
            val cy = rect.centerY().toFloat()
            if (cx > 0f && cy > 0f) {
                return dispatchTouchClick(cx, cy)
            }
        }

        return false
    }

    private fun dispatchTouchClick(x: Float, y: Float): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val path = Path().apply {
                moveTo(x, y)
            }
            val stroke = GestureDescription.StrokeDescription(path, 0, 60)
            val gesture = GestureDescription.Builder()
                .addStroke(stroke)
                .build()
            return dispatchGesture(gesture, null, null)
        }
        return false
    }

    // -------------------------------------------------------------------------
    // Scroll helpers — guarantee Block / Continue buttons are reachable without
    // any manual user touch or swipe interaction.
    // -------------------------------------------------------------------------

    /**
     * Brings a node into the visible area using all available strategies:
     * 1. ACTION_SCROLL_INTO_VIEW directly on the node.
     * 2. Walk the parent hierarchy for the first scrollable ancestor → ACTION_SCROLL_FORWARD.
     * 3. Scan all active roots for any scrollable container → ACTION_SCROLL_FORWARD.
     * 4. Gesture swipe-up as the last resort.
     */
    private fun scrollNodeIntoView(node: AccessibilityNodeInfo): Boolean {
        // 1. Direct scroll-into-view (most reliable, no layout assumptions)
        if (node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN.id)) return true

        // 2. Scrollable ancestor
        var ancestor: AccessibilityNodeInfo? = node.parent
        var depth = 0
        while (ancestor != null && depth < 10) {
            if (ancestor.isScrollable) {
                if (ancestor.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) return true
            }
            ancestor = ancestor.parent
            depth++
        }

        // 3. Any scrollable in the active roots
        val roots = getAllActiveRoots()
        for (root in roots) {
            val scrollable = findFirstScrollable(root)
            if (scrollable?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) == true) return true
        }

        // 4. Gesture swipe-up fallback
        return performScrollGestureUp()
    }

    /**
     * Scrolls whatever bottom sheet / dialog is currently open to reveal content
     * below the fold. Used when the target node is not yet in the accessibility tree.
     */
    private fun scrollActiveSheet(roots: List<AccessibilityNodeInfo> = getAllActiveRoots()) {
        for (root in roots) {
            val scrollable = findFirstScrollable(root)
            if (scrollable?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) == true) return
        }
        performScrollGestureUp()
    }

    /** Recursively finds the first scrollable node in the accessibility tree. */
    private fun findFirstScrollable(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isScrollable) return node
        for (i in 0 until node.childCount) {
            val found = findFirstScrollable(node.getChild(i))
            if (found != null) return found
        }
        return null
    }

    /**
     * Dispatches a swipe-up gesture through the lower-center of the screen.
     * Scrolls a bottom sheet's content downward, revealing items below the fold.
     * Duration 350 ms — fast enough to not interfere with subsequent taps.
     */
    private fun performScrollGestureUp(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        val dm = resources.displayMetrics
        val cx     = dm.widthPixels  / 2f
        val startY = dm.heightPixels * 0.72f
        val endY   = dm.heightPixels * 0.30f
        val path = Path().apply {
            moveTo(cx, startY)
            lineTo(cx, endY)
        }
        val stroke  = GestureDescription.StrokeDescription(path, 0L, 350L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGesture(gesture, null, null)
    }

    /**
     * Recursively traverses accessibility tree checking text and contentDescription.
     */
    private fun findNodesByTextOrDesc(root: AccessibilityNodeInfo?, query: String, exactMatch: Boolean): List<AccessibilityNodeInfo> {
        if (root == null) return emptyList()
        val results = mutableListOf<AccessibilityNodeInfo>()
        fun scan(node: AccessibilityNodeInfo?) {
            if (node == null) return
            val text = node.text?.toString()?.trim() ?: ""
            val desc = node.contentDescription?.toString()?.trim() ?: ""
            val matched = if (exactMatch) {
                text.equals(query, ignoreCase = true) || desc.equals(query, ignoreCase = true)
            } else {
                text.contains(query, ignoreCase = true) || desc.contains(query, ignoreCase = true)
            }
            if (matched) {
                results.add(node)
            }
            for (i in 0 until node.childCount) {
                scan(node.getChild(i))
            }
        }
        scan(root)
        return results
    }

    private fun getAllActiveRoots(event: AccessibilityEvent? = null): List<AccessibilityNodeInfo> {
        val roots = LinkedHashSet<AccessibilityNodeInfo>()
        event?.source?.let { roots.add(it) }
        rootInActiveWindow?.let { roots.add(it) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            try {
                windows?.forEach { win ->
                    win.root?.let { roots.add(it) }
                }
            } catch (e: Exception) {}
        }
        return roots.toList()
    }

    private fun isYouTubeAdPlaying(rootNode: AccessibilityNodeInfo): Boolean {
        val indicators = listOf("Sponsored", "Ad 1 of", "Ad 2 of", "Visit advertiser")
        for (indicator in indicators) {
            val nodes = findNodesByTextOrDesc(rootNode, indicator, exactMatch = false)
            if (nodes.isNotEmpty()) return true
        }
        return false
    }

    private fun handleAdAudioMute(rootNode: AccessibilityNodeInfo, appName: String, pkg: String) {
        val isAdPlaying = isYouTubeAdPlaying(rootNode) ||
                          findNodesByTextOrDesc(rootNode, "Commercial Break", exactMatch = false).isNotEmpty() ||
                          findNodesByTextOrDesc(rootNode, "Advertisement", exactMatch = false).isNotEmpty()

        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (isAdPlaying && !isAudioMutedByAdShield) {
            previousVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
            isAudioMutedByAdShield = true
            logAdSkip(
                detail = "Auto-Muted $appName Ad Audio",
                appName = appName,
                pkgName = if (pkg.isNotEmpty()) pkg else "streaming.media"
            )
        } else if (!isAdPlaying && isAudioMutedByAdShield) {
            unmuteAudioIfMuted()
        }
    }

    private fun unmuteAudioIfMuted() {
        if (isAudioMutedByAdShield) {
            val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            if (previousVolume >= 0) {
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, previousVolume, 0)
            }
            isAudioMutedByAdShield = false
            previousVolume = -1
        }
    }

    /**
     * Throttled log (1 500 ms cooldown) for high-frequency skip events.
     * Use logAdSkipDirect() for My Ad Center step events that have their own timing.
     */
    private fun logAdSkip(detail: String, appName: String, pkgName: String) {
        val now = System.currentTimeMillis()
        if (now - lastSkipTimestamp < 1500) return
        lastSkipTimestamp = now
        logAdSkipDirect(detail, appName, pkgName)
    }

    /** Unthrottled log – safe to use from postDelayed callbacks. */
    private fun logAdSkipDirect(detail: String, appName: String, pkgName: String) {
        scope.launch {
            try {
                AppDatabase.getInstance(applicationContext).dao().insertLog(
                    DnsLog(
                        domain = detail,
                        appName = appName,
                        packageName = pkgName,
                        isBlocked = true,
                        reason = "ACCESSIBILITY-SKIP"
                    )
                )
            } catch (e: Exception) {}
        }
    }

    private fun showReenableNotification(appLabel: String) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channelId = "adshield_accessibility_security_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "AdShield Security Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notifies when Accessibility is paused for banking security"
                setShowBadge(true)
            }
            manager.createNotificationChannel(channel)
        }
        val settingsIntent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val pendingIntent = PendingIntent.getActivity(
            this, 101, settingsIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("YouTube Skipper Paused for $appLabel")
            .setContentText("Accessibility paused for banking security. Tap to re-enable when finished.")
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        manager.notify(2027, notification)
    }

    override fun onInterrupt() {
        resetAdCenterState()
        unmuteAudioIfMuted()
    }

    override fun onDestroy() {
        resetAdCenterState()
        unmuteAudioIfMuted()
        isServiceEnabledFlow.value = false
        super.onDestroy()
    }
}
