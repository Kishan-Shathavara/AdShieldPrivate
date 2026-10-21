package com.kishan.adshield.vpn

import java.util.concurrent.ConcurrentHashMap

object DnsCache {
    private const val DEFAULT_TTL_MILLIS = 300_000L // 5 minutes cache
    private const val MAX_ENTRIES = 2000

    data class CachedResponse(
        val payload: ByteArray,
        val expireAt: Long
    )

    private val cache = ConcurrentHashMap<String, CachedResponse>()

    private fun makeKey(domain: String, queryType: Int): String {
        return "${domain.lowercase()}:$queryType"
    }

    fun get(domain: String, queryType: Int): ByteArray? {
        val key = makeKey(domain, queryType)
        val entry = cache[key] ?: return null
        if (System.currentTimeMillis() > entry.expireAt) {
            cache.remove(key)
            return null
        }
        return entry.payload
    }

    fun put(domain: String, queryType: Int, responsePayload: ByteArray, ttlSeconds: Int = 300) {
        if (cache.size > MAX_ENTRIES) {
            // Prune expired entries when reaching cap
            val now = System.currentTimeMillis()
            cache.entries.removeIf { it.value.expireAt <= now }
            if (cache.size > MAX_ENTRIES) {
                cache.clear()
            }
        }
        val ttlMillis = (ttlSeconds.coerceIn(30, 3600) * 1000L).coerceAtLeast(DEFAULT_TTL_MILLIS)
        val key = makeKey(domain, queryType)
        cache[key] = CachedResponse(
            payload = responsePayload,
            expireAt = System.currentTimeMillis() + ttlMillis
        )
    }

    fun clear() {
        cache.clear()
    }

    fun size(): Int = cache.size
}
