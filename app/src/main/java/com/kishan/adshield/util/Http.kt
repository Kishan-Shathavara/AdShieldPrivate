package com.kishan.adshield.util

import okhttp3.ConnectionPool
import okhttp3.Dns
import okhttp3.OkHttpClient
import okio.BufferedSource
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

/**
 * Shared OkHttp clients. This app is excluded from its own VPN, so these requests use the
 * real network directly (no loopback loop).
 */
object Http {

    /**
     * Reads at most [maxBytes] from [source], returning null if the stream exceeds the cap.
     * Safe against chunked transfer encoding where `contentLength()` is -1.
     */
    fun readBoundedBytes(source: BufferedSource, maxBytes: Long): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0L
        while (true) {
            val read = source.read(buf)
            if (read == -1) break
            total += read
            if (total > maxBytes) return null
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    /**
     * System DNS first; if that fails (e.g. flaky captive/ISP resolver) fall back to the
     * well-known anycast IPs of the built-in DoH providers. TLS still verifies the hostname.
     */
    private object BootstrapDns : Dns {
        private val fallback = mapOf(
            "cloudflare-dns.com" to listOf("1.1.1.1", "1.0.0.1"),
            "dns.google" to listOf("8.8.8.8", "8.8.4.4"),
            "dns.quad9.net" to listOf("9.9.9.9", "149.112.112.112"),
            "dns.adguard-dns.com" to listOf("94.140.14.14", "94.140.15.15")
        )

        override fun lookup(hostname: String): List<InetAddress> {
            return try {
                Dns.SYSTEM.lookup(hostname)
            } catch (e: UnknownHostException) {
                val ips = fallback[hostname.lowercase()] ?: throw e
                ips.map { InetAddress.getByName(it) } // literals: no DNS lookup involved
            }
        }
    }

    /** Low-latency client for DoH (HTTP/2, pooled connections). */
    val doh: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(BootstrapDns)
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .callTimeout(7, TimeUnit.SECONDS)
            .connectionPool(ConnectionPool(4, 5, TimeUnit.MINUTES))
            .retryOnConnectionFailure(true)
            .build()
    }

    /** Client for downloading blocklists (slower, bigger bodies). */
    val feeds: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(180, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(false) // never follow https -> http
            .build()
    }
}
