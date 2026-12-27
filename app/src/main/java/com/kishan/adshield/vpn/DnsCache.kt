package com.kishan.adshield.vpn

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * In-memory DNS answer cache.
 *  - Honors the real record TTL (clamped to [MIN_TTL_S]..[MAX_TTL_S]).
 *  - Never caches errors (SERVFAIL / NXDOMAIN / REFUSED), truncated or empty answers.
 *  - Serves answers with TTLs reduced to the remaining lifetime.
 *  - Uses least-recently-used eviction when full and tracks hit/miss counts for diagnostics.
 */
object DnsCache {
    private const val MIN_TTL_S = 10
    private const val MAX_TTL_S = 3600
    private const val MAX_ENTRIES = 3000

    private class Entry(
        val payload: ByteArray,
        val expireAt: Long,
        @Volatile var lastAccess: Long
    )

    private val cache = ConcurrentHashMap<String, Entry>()
    private val hitCount = AtomicLong(0L)
    private val missCount = AtomicLong(0L)

    private fun key(domain: String, queryType: Int) = "${domain.lowercase()}:$queryType"

    /** Returns a private copy of the cached answer, or null on miss/expiry. */
    fun get(domain: String, queryType: Int): ByteArray? {
        val k = key(domain, queryType)
        val e = cache[k]
        if (e == null) {
            missCount.incrementAndGet()
            return null
        }
        val now = System.currentTimeMillis()
        if (now >= e.expireAt) {
            cache.remove(k, e)
            missCount.incrementAndGet()
            return null
        }
        e.lastAccess = now
        hitCount.incrementAndGet()
        val remaining = ((e.expireAt - now + 999) / 1000).toInt()
        return DnsPacketParser.withCappedTtl(e.payload, remaining)
    }

    fun put(domain: String, queryType: Int, responsePayload: ByteArray) {
        val ttl = DnsPacketParser.cacheableTtlSeconds(responsePayload) ?: return
        val ttlS = ttl.coerceIn(MIN_TTL_S, MAX_TTL_S)
        val now = System.currentTimeMillis()
        if (cache.size >= MAX_ENTRIES) evict(now)
        cache[key(domain, queryType)] = Entry(responsePayload, now + ttlS * 1000L, now)
    }

    private fun evict(now: Long) {
        cache.entries.removeIf { it.value.expireAt <= now }
        if (cache.size >= MAX_ENTRIES) {
            // Still full: evict the least-recently-used quarter instead of arbitrary entries.
            val toDrop = MAX_ENTRIES / 4
            val victims = cache.entries
                .sortedBy { it.value.lastAccess }
                .take(toDrop)
            for (entry in victims) {
                cache.remove(entry.key, entry.value)
            }
        }
    }

    fun clear() {
        cache.clear()
        hitCount.set(0L)
        missCount.set(0L)
    }

    fun size(): Int = cache.size

    fun hits(): Long = hitCount.get()

    fun misses(): Long = missCount.get()

    fun hitRatePercent(): Int {
        val h = hitCount.get()
        val total = h + missCount.get()
        return if (total == 0L) 0 else ((h * 100L) / total).toInt()
    }
}
