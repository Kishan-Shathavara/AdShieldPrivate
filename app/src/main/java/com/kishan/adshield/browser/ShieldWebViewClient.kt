package com.kishan.adshield.browser

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.kishan.adshield.data.AppDatabase
import com.kishan.adshield.data.BlocklistManager
import com.kishan.adshield.data.DnsLog
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.ByteArrayInputStream

/**
 * Core WebViewClient for the Auto-Closing Pop-up & Redirect Shield.
 *
 * Responsibilities:
 * 1. Evaluates main-frame destinations against AdShield's seed lists, feeds, user rules, and heuristic toggle.
 * 2. Auto-closes provisional pop-up tabs instantly upon ad detection (checks live provisional status).
 * 3. Halts same-window redirect attacks without destroying the user's active browsing session.
 * 4. Sinkholes secondary ad/tracker subresources in shouldInterceptRequest without closing the page.
 */
class ShieldWebViewClient(
    private val context: Context,
    private val tabId: String,
    private val tabManager: TabManager,
    private val isProvisionalProvider: () -> Boolean,
    private val onSameWindowRedirectBlocked: ((domain: String, reason: String) -> Unit)? = null,
    private val onUrlChanged: ((url: String) -> Unit)? = null
) : WebViewClient() {

    companion object {
        private const val TAG = "ShieldWebViewClient"
        private val SAFE_EXTERNAL_SCHEMES = setOf("mailto", "tel", "sms")
    }

    private val redirectHistory = mutableListOf<String>()
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, _ -> }
    )

    fun dispose() {
        scope.cancel()
    }

    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
        super.onPageStarted(view, url, favicon)
        if (!url.isNullOrBlank() && tabManager.activeTab?.id == tabId) {
            onUrlChanged?.invoke(url)
        }
    }

    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
        val url = request?.url ?: return false
        val scheme = url.scheme?.lowercase() ?: ""
        val urlString = url.toString()
        val host = url.host?.lowercase() ?: ""
        val provisional = isProvisionalProvider()

        // Handle external non-web schemes (allowlisted & user-gesture gated only)
        if (scheme != "http" && scheme != "https") {
            return handleExternalScheme(url, hasGesture = request.hasGesture(), provisional = provisional)
        }

        redirectHistory.add(urlString)
        Log.d(TAG, "Navigating tab $tabId (provisional=$provisional) to: $urlString")

        // 1. Evaluate domain with AdShield's Filter Engine (respects user whitelist & heuristic setting)
        val decision = evaluateUrl(host)

        if (decision.first) {
            val reason = decision.second
            Log.w(TAG, "Blocked intrusive redirect: $host ($reason)")
            logBlockedQuery(host, reason)

            if (provisional) {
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
        if (provisional) {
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
        // BlocklistManager uses DomainDecision: userAllowed > userBlocked > SAFE_SYSTEM_ALLOWLIST > auto > seeds > feeds > heuristic (if enabled).
        return BlocklistManager.evaluateDomain(context, host)
    }

    private fun handleExternalScheme(uri: Uri, hasGesture: Boolean, provisional: Boolean): Boolean {
        val scheme = uri.scheme?.lowercase().orEmpty()
        // Never allow dangerous schemes (file, content, javascript, intent, etc.) or background auto-launches.
        if (scheme !in SAFE_EXTERNAL_SCHEMES || !hasGesture || provisional) {
            Log.w(TAG, "Blocked external scheme launch: $scheme (gesture=$hasGesture, provisional=$provisional)")
            if (provisional) {
                tabManager.closeTab(tabId, "Blocked external scheme: $scheme")
            }
            return true
        }
        return try {
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            true
        }
    }

    private fun logBlockedQuery(domain: String, reason: String) {
        val appContext = context.applicationContext
        scope.launch {
            try {
                val dao = AppDatabase.getInstance(appContext).dao()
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
