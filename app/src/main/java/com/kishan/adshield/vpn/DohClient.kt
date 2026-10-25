package com.kishan.adshield.vpn

import com.kishan.adshield.util.Http
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** RFC 8484 DNS-over-HTTPS (POST, application/dns-message) over HTTP/2 with pooled connections. */
object DohClient {
    private val DNS_MESSAGE = "application/dns-message".toMediaType()
    private const val MAX_RESPONSE = 65_535L

    fun query(dnsPayload: ByteArray, dohUrl: String): ByteArray? {
        if (!dohUrl.startsWith("https://")) return null
        return try {
            val request = Request.Builder()
                .url(dohUrl)
                .header("Accept", "application/dns-message")
                .header("User-Agent", "AdShield-Android/3.0")
                .post(dnsPayload.toRequestBody(DNS_MESSAGE))
                .build()
            Http.doh.newCall(request).execute().use { resp ->
                val body = resp.body
                if (!resp.isSuccessful || body == null) return null
                val len = body.contentLength()
                if (len > MAX_RESPONSE) return null
                val bytes = body.bytes()
                if (bytes.size < 12 || bytes.size > MAX_RESPONSE) null else bytes
            }
        } catch (e: Exception) {
            null
        }
    }
}
