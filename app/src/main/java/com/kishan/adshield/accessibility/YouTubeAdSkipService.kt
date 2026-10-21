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

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val mainHandler = Handler(Looper.getMainLooper())
    private var lastSkipTimestamp = 0L
    private var lastAdCenterBlockTime = 0L
    private var lastAdCenterContinueTime = 0L
    private var lastInfoClickTime = 0L
    private var isAudioMutedByAdShield = false
    private var previousVolume = -1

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

        // 1. YouTube "My Ad Centre" Auto-Blocker: Process all active windows & dialogs
        if (AdShieldPreferences.isYtAdCenterBlockEnabled(applicationContext)) {
            for (root in allRoots) {
                if (processMyAdCenter(root, pkg)) {
                    return
                }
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
            if (now - lastInfoClickTime > 4000 && isYouTubeAdPlaying(primaryRoot)) {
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
     * Handles the complete YouTube My Ad Center flow:
     * - If confirmation modal "Stop seeing this ad?" is visible: Click "Continue", then auto-close.
     * - If main "My Ad Centre" modal is visible: Click "Block".
     */
    private fun processMyAdCenter(root: AccessibilityNodeInfo, pkg: String): Boolean {
        val now = System.currentTimeMillis()

        // -------------------------------------------------------------------
        // STEP 1: Handle Confirmation Modal ("Stop seeing this ad?" -> "Continue")
        // -------------------------------------------------------------------
        val continueNodes = findNodesByTextOrDesc(root, "Continue", exactMatch = true)
        if (continueNodes.isNotEmpty()) {
            val hasStopSeeingAd = findNodesByTextOrDesc(root, "Stop seeing this ad", exactMatch = false).isNotEmpty()
            val hasCancel = findNodesByTextOrDesc(root, "Cancel", exactMatch = true).isNotEmpty()

            if (hasStopSeeingAd || hasCancel) {
                for (node in continueNodes) {
                    if (clickNode(node)) {
                        lastAdCenterContinueTime = now
                        logAdSkip("Auto-Blocked YouTube Ad: Confirmed 'Continue'", "YouTube", pkg)
                        unmuteAudioIfMuted()

                        // Automatically close My Ad Centre modal after confirmation
                        mainHandler.postDelayed({
                            dismissAllAdModals()
                        }, 300)
                        return true
                    }
                }
            }
        }

        // -------------------------------------------------------------------
        // STEP 2: Handle My Ad Centre Main Sheet ("Block")
        // -------------------------------------------------------------------
        val isAdCenterPresent = findNodesByTextOrDesc(root, "My Ad Centre", exactMatch = false).isNotEmpty() ||
                                findNodesByTextOrDesc(root, "My Ad Center", exactMatch = false).isNotEmpty() ||
                                findNodesByTextOrDesc(root, "Customise more of your ads", exactMatch = false).isNotEmpty() ||
                                findNodesByTextOrDesc(root, "Customize more of your ads", exactMatch = false).isNotEmpty() ||
                                findNodesByTextOrDesc(root, "About this advertiser", exactMatch = false).isNotEmpty() ||
                                findNodesByTextOrDesc(root, "Why you're seeing this ad", exactMatch = false).isNotEmpty()

        if (isAdCenterPresent) {
            val blockNodes = findNodesByTextOrDesc(root, "Block", exactMatch = true)
            for (node in blockNodes) {
                if (now - lastAdCenterBlockTime > 1000) {
                    if (clickNode(node)) {
                        lastAdCenterBlockTime = now
                        logAdSkip("Auto-Blocked YouTube Ad: Clicked 'Block' in My Ad Centre", "YouTube", pkg)
                        return true
                    }
                }
            }
        }

        return false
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
