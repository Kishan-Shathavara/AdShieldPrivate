package com.kishan.adshield.browser

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.kishan.adshield.data.AdHeuristic
import com.kishan.adshield.data.AppDatabase
import com.kishan.adshield.data.BlocklistManager
import com.kishan.adshield.data.DnsLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.ByteArrayInputStream

/**
 * Core WebViewClient for the Auto-Closing Pop-up & Redirect Shield.
 *
 * Responsibilities:
 * 1. Evaluates main-frame destinations against AdShield's seed lists, ABP rules, and heuristics.
 * 2. Auto-closes provisional pop-up tabs instantly upon ad detection.
 * 3. Halts same-window redirect attacks without destroying the user's active browsing session.
 * 4. Sinkholes secondary ad/tracker subresources in shouldInterceptRequest without closing the page.
 */
class ShieldWebViewClient(
    private val context: Context,
    private val tabId: String,
    private val tabManager: TabManager,
    private val isProvisional: Boolean,
    private val onSameWindowRedirectBlocked: ((domain: String, reason: String) -> Unit)? = null
) : WebViewClient() {

    companion object {
        private const val TAG = "ShieldWebViewClient"
    }

    private val redirectHistory = mutableListOf<String>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
        val url = request?.url ?: return false
        val scheme = url.scheme?.lowercase() ?: ""
        val urlString = url.toString()
        val host = url.host?.lowercase() ?: ""

        // Handle external non-web schemes (tel, mailto, market, intent)
        if (scheme != "http" && scheme != "https") {
            return handleExternalScheme(view, url)
        }

        redirectHistory.add(urlString)
        Log.d(TAG, "Navigating tab $tabId (provisional=$isProvisional) to: $urlString")

        // 1. Evaluate domain with AdShield's Filter Engine
        val decision = evaluateUrl(host)

        if (decision.first) {
            val reason = decision.second
            Log.w(TAG, "Blocked intrusive redirect: $host ($reason)")
            logBlockedQuery(host, reason)

            if (isProvisional) {
                // AUTO-CLOSE: Provisional pop-up tab landed on an ad -> Terminate immediately
                tabManager.closeTab(
                    tabId = tabId,
                    reason = "Pop-up ad blocked: $host ($reason)",
                    blockedUrl = urlString
                )
            } else {
                // SAME-WINDOW REDIRECT HIJACKING DEFENSE:
                // Stop the redirect and preserve current browsing page
                view?.stopLoading()
                if (view?.canGoBack() == true) {
                    view.goBack()
                }
                onSameWindowRedirectBlocked?.invoke(host, reason)
            }
            return true // Consume navigation; do not load the ad
        }

        // 2. Navigation is clean: If this tab was provisional, promote it to active status
        if (isProvisional) {
            tabManager.promoteTab(tabId)
        }

        return false // Proceed with normal page loading
    }

    override fun shouldInterceptRequest(
        view: WebView?,
        request: WebResourceRequest?
    ): WebResourceResponse? {
        val url = request?.url ?: return null
        val host = url.host?.lowercase() ?: return null

        // Only evaluate subresources (images, scripts, iframes)
        if (request.isForMainFrame == false) {
            val decision = evaluateUrl(host)
            if (decision.first) {
                // Sinkhole subresource: Return empty 200 OK response with 0 bytes
                return WebResourceResponse(
                    "text/plain",
                    "UTF-8",
                    ByteArrayInputStream(ByteArray(0))
                )
            }
        }

        return super.shouldInterceptRequest(view, request)
    }

    private fun evaluateUrl(host: String): Pair<Boolean, String> {
        if (host.isBlank()) return Pair(false, "ALLOWED")

        // 1. Check BlocklistManager (Seeds, User Rules, Local Feeds)
        val result = BlocklistManager.evaluateDomain(context, host)
        if (result.first) {
            return result
        }

        // 2. Check AdHeuristic pattern matcher
        if (AdHeuristic.looksLikeAd(host)) {
            return Pair(true, "AI-HEURISTIC")
        }

        return Pair(false, "ALLOWED")
    }

    private fun handleExternalScheme(@Suppress("UNUSED_PARAMETER") view: WebView?, uri: Uri): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_VIEW, uri)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            if (isProvisional) {
                tabManager.closeTab(tabId, "Handled external application scheme")
            }
            true
        } catch (_: Exception) {
            if (isProvisional) {
                tabManager.closeTab(tabId, "Unsupported external scheme")
            }
            true
        }
    }

    private fun logBlockedQuery(domain: String, reason: String) {
        scope.launch {
            try {
                val dao = AppDatabase.getInstance(context).dao()
                dao.insertLog(
                    DnsLog(
                        domain = domain,
                        isBlocked = true,
                        appName = "Browser Web Shield",
                        reason = "POPUP-SHIELD: $reason"
                    )
                )
            } catch (_: Exception) {}
        }
    }
}
