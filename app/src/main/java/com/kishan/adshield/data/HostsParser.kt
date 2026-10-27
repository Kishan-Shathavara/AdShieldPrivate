package com.kishan.adshield.data

/**
 * Parses the common blocklist line formats into a clean, validated domain:
 *   hosts     : "0.0.0.0 ads.example.com"  (spaces OR tabs, optional trailing "# comment")
 *   domains   : "ads.example.com"
 *   adblock   : "||ads.example.com^"      ("@@" exception rules and wildcards are skipped)
 * Returns null for comments, junk, IP literals and anything that is not a valid hostname.
 */
object HostsParser {

    private val HOST_IPS = setOf("0.0.0.0", "127.0.0.1", "::1", "::", "0", "127.0.1.1")

    fun parseLine(raw: String): String? {
        var line = raw.trim()
        if (line.isEmpty()) return null
        val c = line[0]
        if (c == '#' || c == '!' || c == '[' || line.startsWith("@@")) return null

        val hash = line.indexOf('#')
        if (hash > 0) line = line.substring(0, hash).trim()

        val candidate: String = when {
            line.startsWith("||") -> {
                var end = line.length
                for (i in 2 until line.length) {
                    val ch = line[i]
                    if (ch == '^' || ch == '/' || ch == '$' || ch == '*' || ch == '|') { end = i; break }
                }
                if (end <= 2) return null
                // wildcard / path rules cannot be represented as a plain domain
                if (end < line.length && (line[end] == '*' || line[end] == '/')) return null
                line.substring(2, end)
            }
            else -> {
                val tokens = line.split(' ', '\t').filter { it.isNotEmpty() }
                when {
                    tokens.size == 1 -> tokens[0]
                    tokens.size >= 2 && tokens[0] in HOST_IPS -> tokens[1]
                    else -> return null
                }
            }
        }
        return normalize(candidate)
    }

    /** Lowercases, strips "*." and trailing dot, validates. */
    fun normalize(input: String): String? {
        var d = input.trim().lowercase().trimEnd('.')
        if (d.startsWith("*.")) d = d.substring(2)
        return if (isValidDomain(d)) d else null
    }

    fun isValidDomain(d: String): Boolean {
        if (d.length < 3 || d.length > 253) return false
        if (!d.contains('.')) return false
        if (d == "localhost" || d.endsWith(".localhost") || d.endsWith(".local")) return false
        var allNumeric = true
        for (label in d.split('.')) {
            if (label.isEmpty() || label.length > 63) return false
            if (label.first() == '-' || label.last() == '-') return false
            for (ch in label) {
                val ok = ch in 'a'..'z' || ch in '0'..'9' || ch == '-' || ch == '_'
                if (!ok) return false
                if (ch !in '0'..'9') allNumeric = false
            }
        }
        return !allNumeric // IPv4 literal
    }
}
