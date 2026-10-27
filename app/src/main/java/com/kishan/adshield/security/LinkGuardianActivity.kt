package com.kishan.adshield.security

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.util.Log
import com.kishan.adshield.browser.WebShieldActivity
import com.kishan.adshield.util.AdShieldPreferences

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
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val targetUri = intent.data

        if (targetUri == null) {
            finish()
            return
        }

        // If user disabled Link Guardian, pass through directly
        if (!AdShieldPreferences.isLinkGuardianEnabled(this)) {
            forwardToRealBrowser(targetUri)
            finish()
            return
        }

        try {
            val verdict = ThreatClassifier.evaluate(this, targetUri)

            if (verdict.isMalicious) {
                Log.w(TAG, "Malicious link intercepted: $targetUri (${verdict.threatType})")
                SecurityNotifier.notifyThreat(this, targetUri, verdict)
                QuarantineActivity.start(this, targetUri, verdict)
            } else {
                Log.d(TAG, "Link verified clean: $targetUri")
                forwardToRealBrowser(targetUri)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error evaluating link", e)
            forwardToRealBrowser(targetUri)
        }

        finish()
    }

    private fun forwardToRealBrowser(uri: Uri) {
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
