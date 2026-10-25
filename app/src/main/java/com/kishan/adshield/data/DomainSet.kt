package com.kishan.adshield.data

import java.util.Arrays

/**
 * Memory-compact set of domains: stores a sorted array of 64-bit hashes (8 bytes/domain)
 * instead of String objects (~100+ bytes each). A 1M-entry list needs ~8 MB instead of 100+ MB,
 * so large feeds can no longer OOM the app. False-positive chance per lookup is ~n / 1.8e19.
 */
class DomainSet private constructor(private val hashes: LongArray) {

    val size: Int get() = hashes.size

    fun contains(domain: String): Boolean = Arrays.binarySearch(hashes, hash(domain)) >= 0

    class Builder(private val maxEntries: Int = DEFAULT_MAX_ENTRIES) {
        private var arr = LongArray(4096)
        private var n = 0

        /** Returns false when the capacity limit is reached (entry ignored). */
        fun add(domain: String): Boolean {
            if (n >= maxEntries) return false
            if (n == arr.size) arr = arr.copyOf(minOf(arr.size * 2, maxEntries))
            arr[n++] = hash(domain)
            return true
        }

        fun build(): DomainSet {
            Arrays.sort(arr, 0, n)
            var w = 0
            for (r in 0 until n) {
                if (w == 0 || arr[r] != arr[w - 1]) arr[w++] = arr[r]
            }
            return DomainSet(arr.copyOf(w))
        }
    }

    companion object {
        const val DEFAULT_MAX_ENTRIES = 3_000_000
        val EMPTY = DomainSet(LongArray(0))

        /** FNV-1a 64 followed by a murmur3 finalizer for good bit dispersion. */
        fun hash(s: String): Long {
            var h = -3750763034362895579L // 0xcbf29ce484222325
            for (ch in s) {
                h = h xor ch.code.toLong()
                h *= 1099511628211L
            }
            h = h xor (h ushr 33)
            h *= -49064778989728563L      // 0xff51afd7ed558ccd
            h = h xor (h ushr 33)
            h *= -4265267296055464877L    // 0xc4ceb9fe1a85ec53
            h = h xor (h ushr 33)
            return h
        }
    }
}
