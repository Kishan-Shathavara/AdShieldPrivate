package com.kishan.adshield.security

import android.content.Context
import android.net.Uri
import android.util.LruCache
import com.kishan.adshield.data.BlocklistManager

/**
 * High-speed multi-stage classifier orchestrating local threat feeds,
 * DNS blocklists, and heuristic evaluations.
 */
object ThreatClassifier {

    data class ThreatVerdict(
        val isMalicious: Boolean,
        val threatType: String,
        val details: String,
        val riskScore: Int,
        val targetUrl: String
    ) {
        companion object {
            fun clean(url: String) = ThreatVerdict(
                isMalicious = false,
                threatType = "CLEAN",
                details = "Target link is verified clean",
                riskScore = 0,
                targetUrl = url
            )
        }
    }

    private val verdictCache = LruCache<String, ThreatVerdict>(500)

    fun evaluate(context: Context, uri: Uri): ThreatVerdict {
        val urlString = uri.toString()
        val host = uri.host?.lowercase() ?: return ThreatVerdict.clean(urlString)

        // 1. Check LRU Cache
        verdictCache.get(urlString)?.let { return it }

        // 2. Check Local Threat Intelligence & Blocklists.
        // DomainDecision enforces userAllowed > userBlocked > SAFE_SYSTEM_ALLOWLIST > auto > seeds > feeds > heuristic,
        // so user block rules always take precedence over built-in allowlists.
        val blocklistResult = BlocklistManager.evaluateDomain(context, host)
        if (blocklistResult.first) {
            val verdict = ThreatVerdict(
                isMalicious = true,
                threatType = "Known Threat / Ad-Malware Network",
                details = "Domain is flagged by threat intelligence feed (${blocklistResult.second})",
                riskScore = 95,
                targetUrl = urlString
            )
            verdictCache.put(urlString, verdict)
            return verdict
        }

        // 3. Check Phishing & Typosquatting Heuristics
        val heuristicVerdict = PhishingHeuristic.analyze(uri)
        if (heuristicVerdict.isSuspicious) {
            val verdict = ThreatVerdict(
                isMalicious = true,
                threatType = heuristicVerdict.threatType,
                details = heuristicVerdict.details,
                riskScore = heuristicVerdict.riskScore,
                targetUrl = urlString
            )
            verdictCache.put(urlString, verdict)
            return verdict
        }

        // 4. Stage-2 On-Device ML Risk Scorer (100% offline; skipped for built-in safe allowlist)
        if (com.kishan.adshield.util.AdShieldPreferences.isHeuristicAiEnabled(context) &&
            !com.kishan.adshield.data.DomainDecision.isSafeAllowlisted(host)
        ) {
            val mlAssessment = OnDeviceRiskModel.scoreUrl(
                urlString,
                threshold = com.kishan.adshield.util.AdShieldPreferences.getMlUrlThreshold(context)
            )
            if (mlAssessment.isHighRisk) {
                val verdict = ThreatVerdict(
                    isMalicious = true,
                    threatType = "On-Device ML Risk Detection",
                    details = mlAssessment.summary("Suspicious domain/URL structure"),
                    riskScore = mlAssessment.riskScore,
                    targetUrl = urlString
                )
                verdictCache.put(urlString, verdict)
                return verdict
            }
        }

        val clean = ThreatVerdict.clean(urlString)
        verdictCache.put(urlString, clean)
        return clean
    }

    fun clearCache() {
        verdictCache.evictAll()
    }
}
