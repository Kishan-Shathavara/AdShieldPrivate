package com.kishan.adshield.browser

import android.annotation.SuppressLint
import android.os.Build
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
 */
object ProtectedWebSettings {

    @SuppressLint("SetJavaScriptEnabled")
    fun configure(webView: WebView) {
        webView.settings.apply {
            // Enable JavaScript for modern web application functionality
            javaScriptEnabled = true

            // Multi-window support: Required for intercepting target="_blank" and window.open()
            setSupportMultipleWindows(true)

            // Block automated pop-ups triggered without user interaction
            javaScriptCanOpenWindowsAutomatically = false

            // Storage & Caching
            domStorageEnabled = true
            databaseEnabled = true
            cacheMode = WebSettings.LOAD_DEFAULT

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

            // Safe Browsing (API 26+)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                safeBrowsingEnabled = true
            }
        }
    }
}
