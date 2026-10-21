package com.kishan.adshield.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.media.AudioManager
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
    private var lastSkipTimestamp = 0L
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
            else -> "Media Player"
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

        // 3. Handle Auto-Mute during unskippable ads (YouTube, Spotify, Twitch, SoundCloud)
        if (AdShieldPreferences.isYtAutoMuteEnabled(applicationContext)) {
            handleAdAudioMute(rootNode, appName, pkg)
        }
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
