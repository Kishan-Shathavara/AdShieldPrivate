package com.kishan.adshield.browser

import android.annotation.SuppressLint
import android.os.Build
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView

/**
 * Hardened WebSettings configuration for AdShield's Protected Web Shield.
 *
 * Configures the WebView to:
 * 1. Allow multi-window tab creation so [android.webkit.WebChromeClient.onCreateWindow] receives all pop-up intents.
 * 2. Prohibit arbitrary JavaScript from opening pop-up windows without explicit user gesture.
 * 3. Enforce strict HTTPS/mixed-content policies.
 * 4. Disable local file access vectors to prevent path-traversal attacks.
 * 5. In [sandboxMode], disable JS, DOM/DB storage, caching, and third-party cookies for inspecting quarantined links.
 */
object ProtectedWebSettings {

    @SuppressLint("SetJavaScriptEnabled")
    fun configure(webView: WebView, sandboxMode: Boolean = false) {
        webView.settings.apply {
            // In strict sandbox mode (quarantined link inspection), disable scripting and persistent storage.
            javaScriptEnabled = !sandboxMode

            // Multi-window support: Required for intercepting target="_blank" and window.open()
            setSupportMultipleWindows(true)

            // Block automated pop-ups triggered without user interaction
            javaScriptCanOpenWindowsAutomatically = false

            // Storage & Caching
            domStorageEnabled = !sandboxMode
            cacheMode = if (sandboxMode) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT

            // Security Hardening
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            allowFileAccess = false
            allowContentAccess = false

            // Viewport & Rendering
            useWideViewPort = true
            loadWithOverviewMode = true
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false

            // Safe Browsing (always available since minSdk is 29)
            safeBrowsingEnabled = true
        }
        try {
            val cm = CookieManager.getInstance()
            cm.setAcceptThirdPartyCookies(webView, false)
            // Restore acceptCookie when leaving sandboxMode (CookieManager is process-global).
            cm.setAcceptCookie(!sandboxMode)
        } catch (_: Exception) {}
    }
}
