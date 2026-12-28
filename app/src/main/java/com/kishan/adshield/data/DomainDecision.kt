package com.kishan.adshield.data

/** The mutable inputs of a decision (replaced atomically by BlocklistManager). */
class MatchSets(
    val feed: DomainSet,
    val userBlocked: Set<String>,
    val userAllowed: Set<String>,
    val auto: Set<String>
) {
    companion object {
        val EMPTY = MatchSets(DomainSet.EMPTY, emptySet(), emptySet(), emptySet())
    }
}

/**
 * Pure blocking logic (no Android dependencies, fully unit-tested).
 *
 * 1) Your own rules (whitelist / block) are applied first, walking from the full name up to its
 *    registrable parent - the most specific rule wins and nothing built-in can override it.
 * 2) Then the built-in lists, same walk, at every level: safe allowlist > auto-detected > seeds > feeds.
 * 3) Finally, if nothing matched, the optional whole-label ad heuristic.
 */
object DomainDecision {

    data class Result(val blocked: Boolean, val reason: String)

    val ALLOWED = Result(false, "ALLOWED")
    private val BLOCKLIST = Result(true, "BLOCKLIST")
    private val AI = Result(true, "AI-DETECTED")

    /**
     * Never blocked at any level (suffix semantics): Android connectivity checks, push (FCM), Play,
     * YouTube playback, WhatsApp/Telegram. Checked BEFORE seeds and feeds at every level, so a bad
     * feed entry can't break these.
     */
    val SAFE_SYSTEM_ALLOWLIST: Set<String> = setOf(
        "google.com", "www.google.com", "googleapis.com", "gstatic.com",
        "connectivitycheck.gstatic.com", "connectivitycheck.android.com", "clients3.google.com",
        "play.google.com", "android.clients.google.com",
        "mtalk.google.com", "alt1-mtalk.google.com", "alt2-mtalk.google.com", "alt3-mtalk.google.com",
        "alt4-mtalk.google.com", "alt5-mtalk.google.com", "alt6-mtalk.google.com",
        "alt7-mtalk.google.com", "alt8-mtalk.google.com",
        "youtube.com", "www.youtube.com", "m.youtube.com", "ytimg.com", "ggpht.com",
        "googlevideo.com", "github.com", "raw.githubusercontent.com",
        "whatsapp.net", "whatsapp.com", "telegram.org"
    )

    val SEEDS: Set<String> = SEED_DOMAINS.map { it.lowercase().trim() }.toHashSet()

    /** "a.b.example.com" -> "b.example.com" ... -> "example.com"; never returns a bare TLD. */
    private fun parentOf(d: String): String? {
        val dot = d.indexOf('.')
        if (dot < 0) return null
        val parent = d.substring(dot + 1)
        return if (parent.contains('.')) parent else null
    }

    fun normalize(domain: String): String = domain.lowercase().trimEnd('.')

    /** True if [domain] or any of its parent domains is in the built-in safe allowlist. */
    fun isSafeAllowlisted(domain: String, safe: Set<String> = SAFE_SYSTEM_ALLOWLIST): Boolean {
        var c: String? = normalize(domain)
        while (c != null) {
            if (safe.contains(c)) return true
            c = parentOf(c)
        }
        return false
    }

    fun decide(
        domain: String,
        m: MatchSets,
        heuristicEnabled: Boolean,
        seeds: Set<String> = SEEDS,
        safe: Set<String> = SAFE_SYSTEM_ALLOWLIST,
        mlDomainThreshold: Int = com.kishan.adshield.security.OnDeviceRiskModel.DOMAIN_BLOCK_THRESHOLD
    ): Result {
        val clean = normalize(domain)
        if (clean.isEmpty()) return ALLOWED

        // Pass 1 - YOUR rules override every built-in list, most specific rule first.
        var c: String? = clean
        while (c != null) {
            if (m.userAllowed.contains(c)) return ALLOWED
            if (m.userBlocked.contains(c)) return BLOCKLIST
            c = parentOf(c)
        }
        // Pass 2 - built-in lists, most specific first; the safe allowlist beats auto-detected, seeds and feeds.
        c = clean
        while (c != null) {
            if (safe.contains(c)) return ALLOWED
            if (m.auto.contains(c)) return AI
            if (seeds.contains(c) || m.feed.contains(c)) return BLOCKLIST
            c = parentOf(c)
        }
        if (!heuristicEnabled) return ALLOWED
        if (AdHeuristic.looksLikeAd(clean)) return AI
        // Stage 2: offline on-device ML risk scorer for unknown domains (conservative threshold).
        return if (com.kishan.adshield.security.OnDeviceRiskModel.scoreDomain(clean, mlDomainThreshold).isHighRisk) AI else ALLOWED
    }
}
