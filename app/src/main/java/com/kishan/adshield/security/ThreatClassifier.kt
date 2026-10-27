package com.kishan.adshield.security

import android.content.Context
import android.net.Uri
import android.util.LruCache
import com.kishan.adshield.data.BlocklistManager
import com.kishan.adshield.data.DomainDecision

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

        // 2. Safe Allowlist Check (Never block essential services)
        if (DomainDecision.SAFE_SYSTEM_ALLOWLIST.any { host == it || host.endsWith(".$it") }) {
            val cleanVerdict = ThreatVerdict.clean(urlString)
            verdictCache.put(urlString, cleanVerdict)
            return cleanVerdict
        }

        // 3. Check Local Threat Intelligence & Blocklists (Seeds, Feeds, User Rules)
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

        // 4. Check Phishing & Typosquatting Heuristics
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

        val clean = ThreatVerdict.clean(urlString)
        verdictCache.put(urlString, clean)
        return clean
    }

    fun clearCache() {
        verdictCache.evictAll()
    }
}
