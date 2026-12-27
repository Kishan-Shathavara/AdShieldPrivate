package com.kishan.adshield.security

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.util.Log
import com.kishan.adshield.browser.WebShieldActivity
import com.kishan.adshield.data.BlocklistManager
import com.kishan.adshield.util.AdShieldPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Global Intent Proxy for system-wide link interception.
 *
 * Captures external VIEW intents for http/https URLs across all Android applications.
 * Evaluates the destination against threat feeds and phishing heuristics before any browser
 * or network rendering engine executes it.
 */
class LinkGuardianActivity : Activity() {

    companion object {
        private const val TAG = "LinkGuardianActivity"
        private val ALLOWED_SCHEMES = setOf("http", "https")

        fun isWebScheme(uri: Uri): Boolean =
            uri.scheme?.lowercase() in ALLOWED_SCHEMES && !uri.host.isNullOrBlank()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val targetUri = intent?.data

        // Strictly reject non-web schemes (prevents exported intent-redirection via file://, content://, intent://, etc.)
        if (targetUri == null || !isWebScheme(targetUri)) {
            Log.w(TAG, "Rejected non-web or malformed URI: ${targetUri?.scheme}")
            finish()
            return
        }

        // If user disabled Link Guardian, pass through directly
        if (!AdShieldPreferences.isLinkGuardianEnabled(this)) {
            forwardToRealBrowser(targetUri)
            finish()
            return
        }

        val appContext = applicationContext
        val callerPkg = referrer?.host.orEmpty()

        scope.launch {
            val verdict = try {
                withContext(Dispatchers.IO) {
                    // Ensure feeds and custom rules are loaded on cold-start before evaluating
                    if (!BlocklistManager.isInitialized()) {
                        BlocklistManager.initialize(appContext)
                    }
                    ThreatClassifier.evaluate(appContext, targetUri)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error evaluating link", e)
                null
            }

            if (verdict?.isMalicious == true) {
                Log.w(TAG, "Malicious link intercepted: $targetUri (${verdict.threatType})")
                SecurityNotifier.notifyThreat(appContext, targetUri, verdict, sourcePackage = callerPkg)
                QuarantineActivity.start(this@LinkGuardianActivity, targetUri, verdict)
            } else {
                Log.d(TAG, "Link verified clean: $targetUri")
                forwardToRealBrowser(targetUri)
            }
            finish()
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun forwardToRealBrowser(uri: Uri) {
        if (!isWebScheme(uri)) return

        val browserIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
        }

        val pm = packageManager
        val resolvedTargets = pm.queryIntentActivities(browserIntent, PackageManager.MATCH_DEFAULT_ONLY)

        // Find installed browser packages excluding AdShield itself to prevent infinite loops
        val realBrowser = resolvedTargets.firstOrNull { it.activityInfo.packageName != packageName }
            ?: pm.queryIntentActivities(browserIntent, 0).firstOrNull { it.activityInfo.packageName != packageName }

        if (realBrowser != null) {
            browserIntent.setClassName(realBrowser.activityInfo.packageName, realBrowser.activityInfo.name)
            try {
                startActivity(browserIntent)
                return
            } catch (e: Exception) {
                Log.e(TAG, "Failed launching real browser", e)
            }
        }

        // Fallback: If no third-party browser is available, open inside AdShield's WebShieldActivity
        try {
            val fallbackIntent = Intent(this, WebShieldActivity::class.java).apply {
                putExtra(WebShieldActivity.EXTRA_URL, uri.toString())
            }
            startActivity(fallbackIntent)
        } catch (_: Exception) {}
    }
}
