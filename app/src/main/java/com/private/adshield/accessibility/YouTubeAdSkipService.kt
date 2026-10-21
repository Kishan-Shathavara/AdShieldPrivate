package com.private.adshield.accessibility

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.private.adshield.data.AppDatabase
import com.private.adshield.data.DnsLog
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

    private val skipButtonIds = listOf(
        "com.google.android.youtube:id/skip_ad_button",
        "com.google.android.youtube:id/modern_skip_ad_button",
        "com.google.android.youtube:id/ad_progress_text"
    )

    private val skipTexts = listOf("Skip", "Skip ad", "Skip ads", "Skip Ad", "Skip Ads")

    override fun onServiceConnected() {
        super.onServiceConnected()
        isServiceEnabledFlow.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val rootNode = rootInActiveWindow ?: return

        // 1. Search by known YouTube Skip Button Resource IDs
        for (id in skipButtonIds) {
            val nodes = rootNode.findAccessibilityNodeInfosByViewId(id)
            for (node in nodes) {
                if (clickNodeOrParent(node)) {
                    logYouTubeSkip("Skipped YouTube Video Ad (ID match)")
                    return
                }
            }
        }

        // 2. Search by visible button text ("Skip ad", "Skip")
        for (text in skipTexts) {
            val nodes = rootNode.findAccessibilityNodeInfosByText(text)
            for (node in nodes) {
                val nodeText = node.text?.toString()?.trim() ?: ""
                if (skipTexts.any { it.equals(nodeText, ignoreCase = true) }) {
                    if (clickNodeOrParent(node)) {
                        logYouTubeSkip("Skipped YouTube Video Ad ('$nodeText')")
                        return
                    }
                }
            }
        }
    }

    private fun clickNodeOrParent(node: AccessibilityNodeInfo?): Boolean {
        var current = node
        var depth = 0
        while (current != null && depth < 4) {
            if (current.isClickable) {
                val clicked = current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                if (clicked) return true
            }
            current = current.parent
            depth++
        }
        return false
    }

    private fun logYouTubeSkip(detail: String) {
        val now = System.currentTimeMillis()
        if (now - lastSkipTimestamp < 2500) return // Debounce duplicate events
        lastSkipTimestamp = now

        scope.launch {
            AppDatabase.getInstance(applicationContext).dao().insertLog(
                DnsLog(
                    domain = detail,
                    appName = "YouTube",
                    packageName = "com.google.android.youtube",
                    isBlocked = true,
                    type = "YOUTUBE"
                )
            )
        }
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        isServiceEnabledFlow.value = false
        super.onDestroy()
    }
}
