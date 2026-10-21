package com.kishan.adshield.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Path
import android.graphics.Rect
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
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
        WAITING_FOR_BLOCK,
        WAITING_FOR_CONTINUE,
        WAITING_FOR_CLOSE
    }

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val mainHandler = Handler(Looper.getMainLooper())
    private var lastSkipTimestamp = 0L
    private var lastInfoClickTime = 0L
    private var isAudioMutedByAdShield = false
    private var previousVolume = -1

    private var adCenterState = AdCenterState.IDLE
    private var stateEnterTime = 0L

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

    override fun onServiceConnected() {
        super.onServiceConnected()
        isServiceEnabledFlow.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val allRoots = getAllActiveRoots(event)
        if (allRoots.isEmpty()) return

        val pkg = event?.packageName?.toString() ?: allRoots.firstOrNull()?.packageName?.toString() ?: ""
        val appName = when {
            pkg.contains("spotify") -> "Spotify"
            pkg.contains("twitch") -> "Twitch"
            pkg.contains("soundcloud") -> "SoundCloud"
            pkg.contains("youtube") -> "YouTube"
            else -> "Media Player"
        }

        // 1. YouTube "My Ad Centre" Auto-Blocker with requested delays:
        //    - Detect My Ad Center -> Wait 3s -> Click Block
        //    - Detect Confirmation Popup -> Wait 2s -> Click Continue
        //    - After Continue -> Wait 2s -> Close My Ad Center
        if (AdShieldPreferences.isYtAdCenterBlockEnabled(applicationContext)) {
            if (processMyAdCenter(allRoots, pkg)) {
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
     * Handles the complete YouTube My Ad Center flow with delays:
     * - Detect "My Ad Centre" -> Wait 3s -> Click "Block"
     * - Detect Confirmation Popup ("Stop seeing this ad?") -> Wait 2s -> Click "Continue"
     * - After Continue -> Wait 2s -> Click Close / Dismiss "My Ad Centre"
     */
    private fun processMyAdCenter(allRoots: List<AccessibilityNodeInfo>, pkg: String): Boolean {
        val now = System.currentTimeMillis()

        // Auto-recover state if stuck for more than 12 seconds
        if (adCenterState != AdCenterState.IDLE && now - stateEnterTime > 12000L) {
            adCenterState = AdCenterState.IDLE
        }

        // -------------------------------------------------------------------
        // STEP 2: Detect Confirmation Popup ("Stop seeing this ad?" / "Continue")
        // Wait 2 sec and click "Continue"
        // -------------------------------------------------------------------
        val isConfirmationVisible = allRoots.any { root ->
            findNodesByTextOrDesc(root, "Stop seeing this ad", exactMatch = false).isNotEmpty() ||
            (findNodesByTextOrDesc(root, "Continue", exactMatch = true).isNotEmpty() &&
             findNodesByTextOrDesc(root, "Cancel", exactMatch = true).isNotEmpty())
        }

        if (isConfirmationVisible) {
            if (adCenterState != AdCenterState.WAITING_FOR_CONTINUE && adCenterState != AdCenterState.WAITING_FOR_CLOSE) {
                adCenterState = AdCenterState.WAITING_FOR_CONTINUE
                stateEnterTime = now
                logAdSkip("Detected confirmation popup - waiting 2s before clicking Continue", "YouTube", pkg)

                mainHandler.postDelayed({
                    val currentRoots = getAllActiveRoots()
                    for (root in currentRoots) {
                        val continueNodes = findNodesByTextOrDesc(root, "Continue", exactMatch = true)
                        for (node in continueNodes) {
                            if (clickNode(node)) {
                                logAdSkip("Auto-Blocked YouTube Ad: Clicked 'Continue' after 2s delay", "YouTube", pkg)
                                unmuteAudioIfMuted()
                                adCenterState = AdCenterState.WAITING_FOR_CLOSE
                                stateEnterTime = System.currentTimeMillis()

                                // STEP 3: Wait 2 sec and click to close My Ad Center button
                                mainHandler.postDelayed({
                                    dismissAllAdModals()
                                    logAdSkip("Auto-Blocked YouTube Ad: Closed 'My Ad Centre' after 2s delay", "YouTube", pkg)
                                    adCenterState = AdCenterState.IDLE
                                }, 2000L)
                                return@postDelayed
                            }
                        }
                    }
                }, 2000L)
                return true
            }
            return true
        }

        // -------------------------------------------------------------------
        // STEP 1: Detect "My Ad Centre" Bottom Sheet
        // Wait 3 sec and click "Block" button
        // -------------------------------------------------------------------
        val isAdCenterPresent = allRoots.any { root ->
            findNodesByTextOrDesc(root, "My Ad Centre", exactMatch = false).isNotEmpty() ||
            findNodesByTextOrDesc(root, "My Ad Center", exactMatch = false).isNotEmpty() ||
            findNodesByTextOrDesc(root, "Customise more of your ads", exactMatch = false).isNotEmpty() ||
            findNodesByTextOrDesc(root, "Customize more of your ads", exactMatch = false).isNotEmpty() ||
            findNodesByTextOrDesc(root, "About this advertiser", exactMatch = false).isNotEmpty() ||
            findNodesByTextOrDesc(root, "Why you're seeing this ad", exactMatch = false).isNotEmpty()
        }

        if (isAdCenterPresent && adCenterState == AdCenterState.IDLE) {
            val hasBlockButton = allRoots.any { root ->
                findNodesByTextOrDesc(root, "Block", exactMatch = true).isNotEmpty()
            }
            if (hasBlockButton) {
                adCenterState = AdCenterState.WAITING_FOR_BLOCK
                stateEnterTime = now
                logAdSkip("Detected 'My Ad Centre' - waiting 3s before clicking Block", "YouTube", pkg)

                mainHandler.postDelayed({
                    val currentRoots = getAllActiveRoots()
                    for (root in currentRoots) {
                        val blockNodes = findNodesByTextOrDesc(root, "Block", exactMatch = true)
                        for (node in blockNodes) {
                            if (clickNode(node)) {
                                logAdSkip("Auto-Blocked YouTube Ad: Clicked 'Block' after 3s delay", "YouTube", pkg)
                                adCenterState = AdCenterState.IDLE
                                return@postDelayed
                            }
                        }
                    }
                    adCenterState = AdCenterState.IDLE
                }, 3000L)
                return true
            }
        }

        return adCenterState != AdCenterState.IDLE
    }

    private fun dismissAllAdModals() {
        val roots = getAllActiveRoots()
        for (root in roots) {
            val closeCandidates = findNodesByTextOrDesc(root, "Close", exactMatch = false) +
                                  findNodesByTextOrDesc(root, "Dismiss", exactMatch = false) +
                                  findNodesByTextOrDesc(root, "Done", exactMatch = true)
            for (node in closeCandidates) {
                if (clickNode(node)) return
            }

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
        }

        // Back action cleanly dismisses any Android Dialog / BottomSheet
        performGlobalAction(GLOBAL_ACTION_BACK)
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

    private fun logAdSkip(detail: String, appName: String, pkgName: String) {
        val now = System.currentTimeMillis()
        if (now - lastSkipTimestamp < 1500) return
        lastSkipTimestamp = now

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

    override fun onInterrupt() {
        unmuteAudioIfMuted()
    }

    override fun onDestroy() {
        unmuteAudioIfMuted()
        isServiceEnabledFlow.value = false
        super.onDestroy()
    }
}
