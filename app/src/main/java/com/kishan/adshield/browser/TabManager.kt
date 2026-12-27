package com.kishan.adshield.browser

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Manages the lifecycle of WebView tabs, handling provisional background tab allocation,
 * ghost tab timeout watchdogs, and leak-free destruction.
 */
class TabManager(
    private val context: Context,
    private val listener: TabListener,
    private val sandboxMode: Boolean = false
) {
    companion object {
        private const val TAG = "TabManager"
        private const val PROVISIONAL_WATCHDOG_TIMEOUT_MS = 3500L
    }

    interface TabListener {
        fun onTabCreated(tab: TabItem)
        fun onTabPromoted(tab: TabItem)
        fun onTabClosed(tabId: String, reason: String, blockedUrl: String?)
        fun onActiveTabChanged(activeTab: TabItem?)
    }

    data class TabItem(
        val id: String,
        val webView: WebView,
        @Volatile var isProvisional: Boolean,
        val parentTabId: String?,
        val createdAt: Long = System.currentTimeMillis()
    ) {
        var title: String = "New Tab"
        var progress: Int = 0
    }

    private val tabs = ConcurrentHashMap<String, TabItem>()
    private val watchdogs = ConcurrentHashMap<String, Runnable>()
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    var activeTab: TabItem? = null
        private set

    val tabCount: Int get() = tabs.size

    fun getAllTabs(): List<TabItem> = tabs.values.toList()

    /**
     * Creates the primary foreground tab.
     */
    fun createInitialTab(initialUrl: String? = null): TabItem {
        val tabId = UUID.randomUUID().toString()
        val webView = createConfiguredWebView()
        val tab = TabItem(id = tabId, webView = webView, isProvisional = false, parentTabId = null)

        tabs[tabId] = tab
        activeTab = tab

        listener.onTabCreated(tab)
        listener.onActiveTabChanged(tab)

        if (!initialUrl.isNullOrBlank()) {
            webView.loadUrl(initialUrl)
        }

        return tab
    }

    /**
     * Creates a provisional tab spawned via window.open() or target="_blank".
     * Stays in the background until verified as clean navigation.
     */
    fun createProvisionalTab(parentTabId: String?): TabItem {
        val tabId = UUID.randomUUID().toString()
        val webView = createConfiguredWebView()
        val tab = TabItem(id = tabId, webView = webView, isProvisional = true, parentTabId = parentTabId)

        tabs[tabId] = tab

        // Start ghost tab watchdog to prevent unpopulated tabs from hanging
        val watchdog = Runnable {
            val candidate = tabs[tabId]
            if (candidate != null && candidate.isProvisional) {
                val currentUrl = candidate.webView.url
                if (currentUrl.isNullOrBlank() || currentUrl == "about:blank") {
                    Log.d(TAG, "Ghost tab watchdog triggered for tab: $tabId")
                    closeTab(tabId, "Provisional tab timed out (unpopulated)", currentUrl)
                }
            }
        }
        watchdogs[tabId] = watchdog
        mainHandler.postDelayed(watchdog, PROVISIONAL_WATCHDOG_TIMEOUT_MS)

        listener.onTabCreated(tab)
        return tab
    }

    /**
     * Promotes a provisional tab to full active status once its destination is validated.
     */
    fun promoteTab(tabId: String) {
        val tab = tabs[tabId] ?: return
        if (tab.isProvisional) {
            tab.isProvisional = false
            cancelWatchdog(tabId)
            activeTab = tab
            listener.onTabPromoted(tab)
            listener.onActiveTabChanged(tab)
            Log.d(TAG, "Tab $tabId promoted to active foreground")
        }
    }

    /**
     * Safely closes and destroys a tab, tearing down WebView state.
     */
    fun closeTab(tabId: String, reason: String, blockedUrl: String? = null) {
        cancelWatchdog(tabId)
        val tab = tabs.remove(tabId) ?: return

        mainHandler.post {
            safelyDestroyWebView(tab.webView)
        }

        // If the closed tab was the active tab, restore parent or latest remaining tab
        if (activeTab?.id == tabId) {
            val fallback = tab.parentTabId?.let { tabs[it] } ?: tabs.values.firstOrNull { !it.isProvisional }
            activeTab = fallback
            listener.onActiveTabChanged(fallback)
        }

        listener.onTabClosed(tabId, reason, blockedUrl)
        Log.i(TAG, "Tab $tabId closed ($reason)")
    }

    fun selectTab(tabId: String) {
        val tab = tabs[tabId] ?: return
        if (!tab.isProvisional) {
            activeTab = tab
            listener.onActiveTabChanged(tab)
        }
    }

    private fun cancelWatchdog(tabId: String) {
        watchdogs.remove(tabId)?.let { mainHandler.removeCallbacks(it) }
    }

    private fun createConfiguredWebView(): WebView {
        val webView = WebView(context)
        ProtectedWebSettings.configure(webView, sandboxMode = sandboxMode)
        return webView
    }

    fun isTabProvisional(tabId: String): Boolean = tabs[tabId]?.isProvisional ?: false

    /**
     * Strict lifecycle cleanup sequence to prevent memory leaks and dangling handlers.
     */
    private fun safelyDestroyWebView(webView: WebView) {
        try {
            webView.stopLoading()
            (webView.parent as? ViewGroup)?.removeView(webView)
            (webView.webViewClient as? ShieldWebViewClient)?.dispose()
            webView.webViewClient = WebViewClient()
            webView.webChromeClient = WebChromeClient()
            webView.clearHistory()
            webView.clearMatches()
            webView.loadUrl("about:blank")
            webView.onPause()
            webView.removeAllViews()
            webView.destroy()
        } catch (e: Exception) {
            Log.e(TAG, "Error destroying WebView", e)
        }
    }

    fun destroyAll() {
        watchdogs.values.forEach { mainHandler.removeCallbacks(it) }
        watchdogs.clear()
        tabs.values.forEach { safelyDestroyWebView(it.webView) }
        tabs.clear()
        activeTab = null
    }
}
