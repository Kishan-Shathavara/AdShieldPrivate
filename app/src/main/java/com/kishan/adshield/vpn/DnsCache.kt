package com.kishan.adshield.vpn

import java.util.concurrent.ConcurrentHashMap

/**
 * In-memory DNS answer cache.
 *  - Honors the real record TTL (clamped to [MIN_TTL_S]..[MAX_TTL_S]).
 *  - Never caches errors (SERVFAIL / NXDOMAIN / REFUSED), truncated or empty answers.
 *  - Serves answers with TTLs reduced to the remaining lifetime.
 */
object DnsCache {
    private const val MIN_TTL_S = 10
    private const val MAX_TTL_S = 3600
    private const val MAX_ENTRIES = 3000

    private class Entry(val payload: ByteArray, val expireAt: Long)

    private val cache = ConcurrentHashMap<String, Entry>()

    private fun key(domain: String, queryType: Int) = "${domain.lowercase()}:$queryType"

    /** Returns a private copy of the cached answer, or null on miss/expiry. */
    fun get(domain: String, queryType: Int): ByteArray? {
        val k = key(domain, queryType)
        val e = cache[k] ?: return null
        val now = System.currentTimeMillis()
        if (now >= e.expireAt) {
            cache.remove(k, e)
            return null
        }
        val remaining = ((e.expireAt - now + 999) / 1000).toInt()
        return DnsPacketParser.withCappedTtl(e.payload, remaining)
    }

    fun put(domain: String, queryType: Int, responsePayload: ByteArray) {
        val ttl = DnsPacketParser.cacheableTtlSeconds(responsePayload) ?: return
        val ttlS = ttl.coerceIn(MIN_TTL_S, MAX_TTL_S)
        if (cache.size >= MAX_ENTRIES) evict()
        cache[key(domain, queryType)] = Entry(responsePayload, System.currentTimeMillis() + ttlS * 1000L)
    }

    private fun evict() {
        val now = System.currentTimeMillis()
        cache.entries.removeIf { it.value.expireAt <= now }
        if (cache.size >= MAX_ENTRIES) {
            // Still full: drop roughly a quarter instead of wiping everything.
            var toDrop = MAX_ENTRIES / 4
            val it = cache.entries.iterator()
            while (it.hasNext() && toDrop > 0) { it.next(); it.remove(); toDrop-- }
        }
    }

    fun clear() = cache.clear()

    fun size(): Int = cache.size
}
