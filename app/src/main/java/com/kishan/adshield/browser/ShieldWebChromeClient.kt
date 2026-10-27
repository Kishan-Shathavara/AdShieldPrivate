package com.kishan.adshield.browser

import android.content.Context
import android.os.Message
import android.util.Log
import android.webkit.WebChromeClient
import android.webkit.WebView

/**
 * WebChromeClient that intercepts target="_blank" and window.open() calls,
 * creating provisional tabs managed by [TabManager].
 */
class ShieldWebChromeClient(
    private val context: Context,
    private val currentTabId: String,
    private val tabManager: TabManager,
    private val onTitleChanged: ((title: String) -> Unit)? = null,
    private val onProgressChanged: ((progress: Int) -> Unit)? = null
) : WebChromeClient() {

    companion object {
        private const val TAG = "ShieldWebChromeClient"
    }

    override fun onCreateWindow(
        view: WebView?,
        isDialog: Boolean,
        isUserGesture: Boolean,
        resultMsg: Message?
    ): Boolean {
        if (resultMsg == null) return false
        Log.d(TAG, "onCreateWindow requested from tab $currentTabId (userGesture=$isUserGesture, isDialog=$isDialog)")

        // 1. Allocate a provisional background tab
        val provisionalTab = tabManager.createProvisionalTab(parentTabId = currentTabId)

        // 2. Wire up clients to the provisional WebView so all subsequent navigations are guarded
        val newWebView = provisionalTab.webView
        newWebView.webChromeClient = ShieldWebChromeClient(
            context = context,
            currentTabId = provisionalTab.id,
            tabManager = tabManager,
            onTitleChanged = onTitleChanged,
            onProgressChanged = onProgressChanged
        )

        newWebView.webViewClient = ShieldWebViewClient(
            context = context,
            tabId = provisionalTab.id,
            tabManager = tabManager,
            isProvisional = true
        )

        // 3. Transport the window request into the newly created WebView
        val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
        transport.webView = newWebView
        resultMsg.sendToTarget()

        return true
    }

    override fun onCloseWindow(window: WebView?) {
        super.onCloseWindow(window)
        Log.d(TAG, "onCloseWindow received for tab $currentTabId")
        tabManager.closeTab(currentTabId, "JavaScript window.close() requested")
    }

    override fun onProgressChanged(view: WebView?, newProgress: Int) {
        super.onProgressChanged(view, newProgress)
        val tab = tabManager.getAllTabs().firstOrNull { it.id == currentTabId }
        tab?.progress = newProgress
        if (tabManager.activeTab?.id == currentTabId) {
            onProgressChanged?.invoke(newProgress)
        }
    }

    override fun onReceivedTitle(view: WebView?, title: String?) {
        super.onReceivedTitle(view, title)
        val tab = tabManager.getAllTabs().firstOrNull { it.id == currentTabId }
        if (!title.isNullOrBlank()) {
            tab?.title = title
            if (tabManager.activeTab?.id == currentTabId) {
                onTitleChanged?.invoke(title)
            }
        }
    }
}
