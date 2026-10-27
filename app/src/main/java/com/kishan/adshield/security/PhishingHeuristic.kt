package com.kishan.adshield.security

import android.net.Uri
import java.net.IDN
import kotlin.math.min

/**
 * Heuristic analyzer for identifying zero-day phishing, IDN homograph spoofing,
 * brand typosquatting, and suspicious URL structures on-device without remote telemetry.
 */
object PhishingHeuristic {

    data class HeuristicVerdict(
        val isSuspicious: Boolean,
        val threatType: String,
        val details: String,
        val riskScore: Int // 0 to 100
    ) {
        companion object {
            val CLEAN = HeuristicVerdict(false, "CLEAN", "No heuristic risk detected", 0)
        }
    }

    // High-value targets frequently spoofed in credential-harvesting attacks
    private val PROTECTED_BRANDS = mapOf(
        "paypal" to listOf("paypal.com", "paypal.me"),
        "google" to listOf("google.com", "accounts.google.com"),
        "apple" to listOf("apple.com", "icloud.com", "appleid.apple.com"),
        "microsoft" to listOf("microsoft.com", "live.com", "office.com", "outlook.com"),
        "amazon" to listOf("amazon.com", "amazon.co.uk", "amazon.de"),
        "netflix" to listOf("netflix.com"),
        "facebook" to listOf("facebook.com", "fb.com", "meta.com"),
        "instagram" to listOf("instagram.com"),
        "whatsapp" to listOf("whatsapp.com"),
        "telegram" to listOf("telegram.org", "t.me"),
        "chase" to listOf("chase.com"),
        "bankofamerica" to listOf("bankofamerica.com"),
        "wellsfargo" to listOf("wellsfargo.com"),
        "binance" to listOf("binance.com"),
        "coinbase" to listOf("coinbase.com"),
        "metamask" to listOf("metamask.io")
    )

    // Keywords often appended to phishing hostnames or paths
    private val SENSITIVE_KEYWORDS = setOf(
        "login", "signin", "sign-in", "log-in", "verify", "verification",
        "authenticate", "wallet", "seed-phrase", "recovery", "secure",
        "update-account", "billing-problem", "suspend", "kyc", "unlock"
    )

    // TLDs with disproportionately high scam/abuse ratios
    private val HIGH_RISK_TLDS = setOf(
        "top", "xyz", "work", "click", "gq", "cf", "ml", "fit", "link",
        "rest", "cam", "live", "buzz", "icu", "surf", "monster", "bar"
    )

    // Regex for checking raw IPv4 host
    private val IPV4_REGEX = Regex("^\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}$")

    fun analyze(uri: Uri): HeuristicVerdict = analyze(uri.toString())

    fun analyze(url: String): HeuristicVerdict {
        val javaUri = try { java.net.URI(url) } catch (_: Exception) { null }
        val host = (javaUri?.host ?: url.substringAfter("://").substringBefore('/').substringBefore('?')).lowercase()
        val path = (javaUri?.path ?: "/" + url.substringAfter("://").substringAfter('/', "").substringBefore('?')).lowercase()
        val query = (javaUri?.query ?: if (url.contains('?')) url.substringAfter('?') else "").lowercase()

        if (host.isBlank()) return HeuristicVerdict.CLEAN

        // 1. Raw IPv4 Address in Host
        if (IPV4_REGEX.matches(host)) {
            val hasSensitiveKeywords = SENSITIVE_KEYWORDS.any { path.contains(it) || query.contains(it) }
            return if (hasSensitiveKeywords) {
                HeuristicVerdict(
                    isSuspicious = true,
                    threatType = "IP-Based Phishing",
                    details = "Host is a raw IP address serving credential authentication forms",
                    riskScore = 95
                )
            } else {
                HeuristicVerdict(
                    isSuspicious = true,
                    threatType = "Direct IP Endpoint",
                    details = "Link accesses an unverified raw IP address instead of a domain name",
                    riskScore = 60
                )
            }
        }

        // 2. Punycode / IDN Homograph Attack Detection (e.g. xn--gogle-qqa.com)
        if (host.startsWith("xn--") || host.contains(".xn--")) {
            val unicodeDomain = try {
                IDN.toUnicode(host)
            } catch (_: Exception) { host }

            if (containsMixedCyrillicLatinScripts(unicodeDomain)) {
                return HeuristicVerdict(
                    isSuspicious = true,
                    threatType = "IDN Homograph Spoofing",
                    details = "Domain uses deceptive lookalike Unicode characters: $unicodeDomain",
                    riskScore = 98
                )
            }
        }

        // 3. Brand Typosquatting / Impersonation Check (Levenshtein Distance)
        val labels = host.split('.')
        for (label in labels) {
            for ((brand, officialDomains) in PROTECTED_BRANDS) {
                val isOfficial = officialDomains.any { host == it || host.endsWith(".$it") }
                if (isOfficial) continue

                // Check exact substring impersonation (e.g., paypal-security-update.com)
                if (label.contains(brand) && label != brand) {
                    val containsKeyword = SENSITIVE_KEYWORDS.any { label.contains(it) || path.contains(it) }
                    if (containsKeyword) {
                        return HeuristicVerdict(
                            isSuspicious = true,
                            threatType = "Brand Impersonation Phishing",
                            details = "Target domain embeds '$brand' with credential keywords: $host",
                            riskScore = 92
                        )
                    }
                }

                // Check Levenshtein typosquatting (e.g. paypa1, g00gle, b1nance)
                val distance = levenshteinDistance(label, brand)
                if (distance in 1..2 && label.length >= brand.length - 1 && label.length <= brand.length + 2) {
                    return HeuristicVerdict(
                        isSuspicious = true,
                        threatType = "Typosquatting Phishing",
                        details = "Target label '$label' closely mimics protected brand '$brand'",
                        riskScore = 90
                    )
                }
            }
        }

        // 4. High-Risk TLD + Sensitive Auth Keywords Correlation
        val tld = host.substringAfterLast('.', "")
        if (HIGH_RISK_TLDS.contains(tld)) {
            val keywordHit = SENSITIVE_KEYWORDS.firstOrNull { host.contains(it) || path.contains(it) || query.contains(it) }
            if (keywordHit != null) {
                return HeuristicVerdict(
                    isSuspicious = true,
                    threatType = "Suspicious Domain Structure",
                    details = "High-abuse TLD (.$tld) combined with sensitive authentication action ('$keywordHit')",
                    riskScore = 80
                )
            }
        }

        // 5. Excessive Subdomain Depth (Subdomain Phishing on free hosting)
        if (labels.size >= 5) {
            val keywordHit = SENSITIVE_KEYWORDS.firstOrNull { host.contains(it) || path.contains(it) }
            if (keywordHit != null) {
                return HeuristicVerdict(
                    isSuspicious = true,
                    threatType = "Multi-Tier Phishing Funnel",
                    details = "Excessive subdomain hierarchy embedding credential keyword '$keywordHit'",
                    riskScore = 75
                )
            }
        }

        return HeuristicVerdict.CLEAN
    }

    /**
     * Detects if a domain mixes Cyrillic or Greek glyphs with Latin characters,
     * a hallmark of visual spoofing attacks.
     */
    private fun containsMixedCyrillicLatinScripts(str: String): Boolean {
        var hasLatin = false
        var hasCyrillicOrGreek = false

        for (c in str) {
            val block = Character.UnicodeBlock.of(c)
            if (block == Character.UnicodeBlock.BASIC_LATIN || block == Character.UnicodeBlock.LATIN_1_SUPPLEMENT) {
                if (c.isLetter()) hasLatin = true
            } else if (block == Character.UnicodeBlock.CYRILLIC || block == Character.UnicodeBlock.GREEK) {
                hasCyrillicOrGreek = true
            }
            if (hasLatin && hasCyrillicOrGreek) return true
        }
        return false
    }

    /**
     * Standard iterative Levenshtein distance algorithm.
     */
    fun levenshteinDistance(s1: String, s2: String): Int {
        val dp = Array(s1.length + 1) { IntArray(s2.length + 1) }
        for (i in 0..s1.length) dp[i][0] = i
        for (j in 0..s2.length) dp[0][j] = j

        for (i in 1..s1.length) {
            for (j in 1..s2.length) {
                val cost = if (s1[i - 1] == s2[j - 1]) 0 else 1
                dp[i][j] = min(
                    dp[i - 1][j] + 1, // deletion
                    min(
                        dp[i][j - 1] + 1, // insertion
                        dp[i - 1][j - 1] + cost // substitution
                    )
                )
            }
        }
        return dp[s1.length][s2.length]
    }
}
