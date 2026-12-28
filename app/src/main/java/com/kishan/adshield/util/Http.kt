package com.kishan.adshield.util

import okhttp3.ConnectionPool
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.BufferedSource
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.URLEncoder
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

        val fallbackKeys: Set<String> = fallback.keys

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

    /**
     * System DNS first; on UnknownHostException (flaky carrier DNS, broken Private DNS, etc.)
     * resolves IPv4 records over DoH JSON API using [doh] + [BootstrapDns] hardcoded IPs.
     */
    private object SmartDns : Dns {
        private val dohEndpoints = listOf(
            "https://cloudflare-dns.com/dns-query",
            "https://dns.google/resolve"
        )

        override fun lookup(hostname: String): List<InetAddress> {
            return try {
                Dns.SYSTEM.lookup(hostname)
            } catch (systemErr: UnknownHostException) {
                val lower = hostname.lowercase()
                if (lower in BootstrapDns.fallbackKeys) throw systemErr
                val resolved = resolveViaDohJson(lower)
                if (resolved.isNotEmpty()) resolved else throw systemErr
            }
        }

        private fun resolveViaDohJson(hostname: String): List<InetAddress> {
            val encoded = try { URLEncoder.encode(hostname, "UTF-8") } catch (_: Exception) { return emptyList() }
            for (base in dohEndpoints) {
                try {
                    val req = Request.Builder()
                        .url("$base?name=$encoded&type=A")
                        .header("Accept", "application/dns-json")
                        .build()
                    doh.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) continue
                        val json = JSONObject(resp.body.string())
                        val answers = json.optJSONArray("Answer") ?: continue
                        val ips = ArrayList<InetAddress>()
                        for (i in 0 until answers.length()) {
                            val ans = answers.optJSONObject(i) ?: continue
                            if (ans.optInt("type") == 1) { // A record (IPv4)
                                val data = ans.optString("data").trim()
                                if (data.matches(Regex("""\d{1,3}(\.\d{1,3}){3}"""))) {
                                    ips.add(InetAddress.getByName(data)) // literal IP: no DNS lookup
                                }
                            }
                        }
                        if (ips.isNotEmpty()) return ips
                    }
                } catch (_: Exception) {}
            }
            return emptyList()
        }
    }

    /** Client for downloading blocklists and GitHub release updates (with DoH DNS fallback). */
    val feeds: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(SmartDns)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(180, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(false) // never follow https -> http
            .build()
    }
}
