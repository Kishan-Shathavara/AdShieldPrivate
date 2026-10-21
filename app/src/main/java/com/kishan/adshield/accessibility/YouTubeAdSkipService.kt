package com.kishan.adshield.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.media.AudioManager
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

    private val adCenterBlockTexts = listOf(
        "Block", "Block ad", "Block this ad", "Stop seeing this ad"
    )

    private val adInfoButtonIds = listOf(
        "com.google.android.youtube:id/ad_info_button",
        "com.google.android.youtube:id/info_button",
        "com.google.android.youtube:id/about_this_ad_button",
        "com.google.android.youtube:id/ad_choices_button"
    )

    private val adInfoTexts = listOf(
        "Why this ad?", "Why this ad", "About this ad", "Ad info", "Ad choices"
    )

    override fun onServiceConnected() {
        super.onServiceConnected()
        isServiceEnabledFlow.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val rootNode = rootInActiveWindow ?: return
        val pkg = rootNode.packageName?.toString() ?: ""
        val appName = when {
            pkg.contains("spotify") -> "Spotify"
            pkg.contains("twitch") -> "Twitch"
            pkg.contains("soundcloud") -> "SoundCloud"
            pkg.contains("youtube") -> "YouTube"
            pkg.contains("gms") -> "Google Services"
            else -> "Media Player"
        }

        // 0. Handle YouTube "My Ad Centre" Block -> Continue -> Close flow
        if (AdShieldPreferences.isYtAdCenterBlockEnabled(applicationContext)) {
            if (handleMyAdCenterFlow(rootNode, pkg)) {
                return
            }
        }

        // 1. Check for Skip Buttons by View ID
        for (id in skipButtonIds) {
            val nodes = rootNode.findAccessibilityNodeInfosByViewId(id)
            for (node in nodes) {
                if (clickNodeOrParent(node)) {
                    logAdSkip("Skipped $appName Ad", appName, pkg)
                    unmuteAudioIfMuted()
                    return
                }
            }
        }

        // 2. Check for Skip Buttons by Text or Content Description
        for (text in skipTexts) {
            val nodes = rootNode.findAccessibilityNodeInfosByText(text)
            for (node in nodes) {
                val nodeText = node.text?.toString()?.trim() ?: ""
                val desc = node.contentDescription?.toString()?.trim() ?: ""
                if (skipTexts.any { it.equals(nodeText, ignoreCase = true) || it.equals(desc, ignoreCase = true) }) {
                    if (clickNodeOrParent(node)) {
                        logAdSkip("Skipped $appName Ad ('${if (nodeText.isNotEmpty()) nodeText else desc}')", appName, pkg)
                        unmuteAudioIfMuted()
                        return
                    }
                }
            }
        }

        // 3. For unskippable YouTube ads, optionally tap info icon to trigger My Ad Center auto-block flow
        if (pkg.contains("youtube") && AdShieldPreferences.isYtAdCenterBlockEnabled(applicationContext)) {
            val now = System.currentTimeMillis()
            if (now - lastInfoClickTime > 4000 && isYouTubeAdPlaying(rootNode)) {
                for (id in adInfoButtonIds) {
                    val nodes = rootNode.findAccessibilityNodeInfosByViewId(id)
                    for (node in nodes) {
                        if (clickNodeOrParent(node)) {
                            lastInfoClickTime = now
                            return
                        }
                    }
                }
                for (infoText in adInfoTexts) {
                    val nodes = rootNode.findAccessibilityNodeInfosByText(infoText)
                    for (node in nodes) {
                        val desc = node.contentDescription?.toString()?.trim() ?: ""
                        val text = node.text?.toString()?.trim() ?: ""
                        if (adInfoTexts.any { it.equals(desc, ignoreCase = true) || it.equals(text, ignoreCase = true) }) {
                            if (clickNodeOrParent(node)) {
                                lastInfoClickTime = now
                                return
                            }
                        }
                    }
                }
            }
        }

        // 4. Handle Auto-Mute during unskippable ads (YouTube, Spotify, Twitch, SoundCloud)
        if (AdShieldPreferences.isYtAutoMuteEnabled(applicationContext)) {
            handleAdAudioMute(rootNode, appName, pkg)
        }
    }

    private fun handleMyAdCenterFlow(rootNode: AccessibilityNodeInfo, pkg: String): Boolean {
        // Step 1: Detect Confirmation Dialog: "Stop seeing this ad?" -> Click "Continue"
        val continueNodes = rootNode.findAccessibilityNodeInfosByText("Continue")
        if (continueNodes.isNotEmpty()) {
            val hasConfirmDialog = rootNode.findAccessibilityNodeInfosByText("Stop seeing this ad?").isNotEmpty() ||
                                   rootNode.findAccessibilityNodeInfosByText("Cancel").isNotEmpty()

            if (hasConfirmDialog) {
                for (node in continueNodes) {
                    val text = node.text?.toString()?.trim() ?: ""
                    if (text.equals("Continue", ignoreCase = true)) {
                        if (clickNodeOrParent(node)) {
                            logAdSkip("Auto-Blocked Ad: Confirmed 'Continue'", "YouTube", pkg)
                            unmuteAudioIfMuted()

                            // Auto-dismiss "My Ad Centre" modal after clicking Continue
                            mainHandler.postDelayed({
                                dismissMyAdCenter(rootInActiveWindow)
                            }, 350)
                            return true
                        }
                    }
                }
            }
        }

        // Step 2: Detect "My Ad Centre" / "My Ad Center" bottom sheet -> Click "Block"
        val isAdCenterPresent = rootNode.findAccessibilityNodeInfosByText("My Ad Centre").isNotEmpty() ||
                                rootNode.findAccessibilityNodeInfosByText("My Ad Center").isNotEmpty() ||
                                rootNode.findAccessibilityNodeInfosByText("Customise more of your ads").isNotEmpty() ||
                                rootNode.findAccessibilityNodeInfosByText("Customize more of your ads").isNotEmpty() ||
                                rootNode.findAccessibilityNodeInfosByText("About this advertiser").isNotEmpty()

        if (isAdCenterPresent) {
            val blockNodes = rootNode.findAccessibilityNodeInfosByText("Block")
            for (node in blockNodes) {
                val text = node.text?.toString()?.trim() ?: ""
                val desc = node.contentDescription?.toString()?.trim() ?: ""
                if (adCenterBlockTexts.any { it.equals(text, ignoreCase = true) || it.equals(desc, ignoreCase = true) }) {
                    val now = System.currentTimeMillis()
                    if (now - lastAdCenterBlockTime > 1200) {
                        lastAdCenterBlockTime = now
                        if (clickNodeOrParent(node)) {
                            logAdSkip("Auto-Blocked Ad: Clicked 'Block' in My Ad Centre", "YouTube", pkg)
                            return true
                        }
                    }
                }
            }
        }

        return false
    }

    private fun dismissMyAdCenter(rootNode: AccessibilityNodeInfo?) {
        val root = rootNode ?: rootInActiveWindow
        if (root == null) {
            performGlobalAction(GLOBAL_ACTION_BACK)
            return
        }

        // 1. Try finding close button by contentDescription or text (e.g. 'X' icon)
        val closeCandidates = listOf("Close", "Dismiss", "Close My Ad Centre", "Close My Ad Center", "Done")
        for (ct in closeCandidates) {
            val nodes = root.findAccessibilityNodeInfosByText(ct)
            for (node in nodes) {
                val desc = node.contentDescription?.toString()?.trim() ?: ""
                val text = node.text?.toString()?.trim() ?: ""
                if (closeCandidates.any { it.equals(desc, ignoreCase = true) || it.equals(text, ignoreCase = true) }) {
                    if (clickNodeOrParent(node)) return
                }
            }
        }

        // 2. Try common YouTube close button IDs
        val closeIds = listOf(
            "com.google.android.youtube:id/close_button",
            "com.google.android.youtube:id/dismiss_button",
            "com.google.android.youtube:id/cancel_button",
            "com.google.android.gms:id/close_button"
        )
        for (id in closeIds) {
            val nodes = root.findAccessibilityNodeInfosByViewId(id)
            for (node in nodes) {
                if (clickNodeOrParent(node)) return
            }
        }

        // 3. Fallback: simulate Android Back button to dismiss bottom sheet
        performGlobalAction(GLOBAL_ACTION_BACK)
    }

    private fun isYouTubeAdPlaying(rootNode: AccessibilityNodeInfo): Boolean {
        val indicators = listOf("Sponsored", "Ad 1 of", "Ad 2 of", "Visit advertiser")
        for (indicator in indicators) {
            val nodes = rootNode.findAccessibilityNodeInfosByText(indicator)
            if (nodes.isNotEmpty()) return true
        }
        return false
    }

    private fun handleAdAudioMute(rootNode: AccessibilityNodeInfo, appName: String, pkg: String) {
        val adIndicators = listOf(
            "Ad", "Sponsored", "Ad 1 of", "Ad 2 of",
            "Advertisement", "Commercial Break", "Commercial break"
        )
        var isAdPlaying = false

        for (indicator in adIndicators) {
            val nodes = rootNode.findAccessibilityNodeInfosByText(indicator)
            if (nodes.isNotEmpty()) {
                isAdPlaying = true
                break
            }
        }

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

    private fun clickNodeOrParent(node: AccessibilityNodeInfo?): Boolean {
        var current = node
        var depth = 0
        while (current != null && depth < 5) {
            if (current.isClickable) {
                val clicked = current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                if (clicked) return true
            }
            current = current.parent
            depth++
        }
        return false
    }

    private fun logAdSkip(detail: String, appName: String, pkgName: String) {
        val now = System.currentTimeMillis()
        if (now - lastSkipTimestamp < 2000) return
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
