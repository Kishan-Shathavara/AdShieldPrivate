package com.kishan.adshield.vpn

import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.ByteBuffer

/**
 * Minimal, bounds-checked IPv4 + IPv6 / UDP / DNS parser and response builder.
 * Only UDP packets addressed to port 53 are handled; everything else returns null.
 */
object DnsPacketParser {

    data class ParsedDnsPacket(
        val domain: String,
        val sourceIp: ByteArray,
        val destIp: ByteArray,
        val sourcePort: Int,
        val destPort: Int,
        val ipHeaderLength: Int,
        val dnsPayloadOffset: Int,
        val dnsPayloadLength: Int,
        val queryType: Int = 1, // 1 = A, 28 = AAAA, 65 = HTTPS ...
        val isIpv6: Boolean = false
    )

    private const val RCODE_SERVFAIL = 2
    private const val RCODE_NXDOMAIN = 3

    fun parse(packet: ByteArray, length: Int): ParsedDnsPacket? {
        if (length < 28 || length > packet.size) return null
        return when ((packet[0].toInt() ushr 4) and 0x0F) {
            4 -> parseV4(packet, length)
            6 -> parseV6(packet, length)
            else -> null
        }
    }

    private fun u16(b: ByteArray, i: Int) = ((b[i].toInt() and 0xFF) shl 8) or (b[i + 1].toInt() and 0xFF)

    private fun parseV4(packet: ByteArray, rawLength: Int): ParsedDnsPacket? {
        val ihl = (packet[0].toInt() and 0x0F) * 4
        if (ihl < 20 || rawLength < ihl + 8) return null
        if ((packet[9].toInt() and 0xFF) != 17) return null // UDP only

        // Ignore fragments - DNS queries are tiny, a fragment is never a valid query for us.
        if ((u16(packet, 6) and 0x3FFF) != 0) return null

        val totalLen = u16(packet, 2)
        val length = if (totalLen in (ihl + 8)..rawLength) totalLen else rawLength

        val srcPort = u16(packet, ihl)
        val dstPort = u16(packet, ihl + 2)
        if (dstPort != 53) return null

        val dnsOffset = ihl + 8
        val dnsLength = length - dnsOffset
        if (dnsLength < 12) return null

        val (domain, qType) = extractDomainAndType(packet, dnsOffset, length) ?: return null
        return ParsedDnsPacket(
            domain = domain,
            sourceIp = packet.copyOfRange(12, 16),
            destIp = packet.copyOfRange(16, 20),
            sourcePort = srcPort,
            destPort = dstPort,
            ipHeaderLength = ihl,
            dnsPayloadOffset = dnsOffset,
            dnsPayloadLength = dnsLength,
            queryType = qType,
            isIpv6 = false
        )
    }

    private fun parseV6(packet: ByteArray, rawLength: Int): ParsedDnsPacket? {
        if (rawLength < 48) return null
        if ((packet[6].toInt() and 0xFF) != 17) return null // next header must be UDP (no ext. headers)

        val payloadLen = u16(packet, 4)
        val length = if (payloadLen >= 8 && 40 + payloadLen <= rawLength) 40 + payloadLen else rawLength

        val srcPort = u16(packet, 40)
        val dstPort = u16(packet, 42)
        if (dstPort != 53) return null

        val dnsOffset = 48
        val dnsLength = length - dnsOffset
        if (dnsLength < 12) return null

        val (domain, qType) = extractDomainAndType(packet, dnsOffset, length) ?: return null
        return ParsedDnsPacket(
            domain = domain,
            sourceIp = packet.copyOfRange(8, 24),
            destIp = packet.copyOfRange(24, 40),
            sourcePort = srcPort,
            destPort = dstPort,
            ipHeaderLength = 40,
            dnsPayloadOffset = dnsOffset,
            dnsPayloadLength = dnsLength,
            queryType = qType,
            isIpv6 = true
        )
    }

    private fun extractDomainAndType(packet: ByteArray, dnsOffset: Int, totalLength: Int): Pair<String, Int>? {
        // QDCOUNT must be >= 1
        if (u16(packet, dnsOffset + 4) < 1) return null

        var pos = dnsOffset + 12
        val sb = StringBuilder()
        while (true) {
            if (pos >= totalLength) return null
            val labelLen = packet[pos].toInt() and 0xFF
            if (labelLen == 0) {
                pos++
                break
            }
            if ((labelLen and 0xC0) != 0) return null // compression pointers are invalid in a question
            pos++
            if (pos + labelLen > totalLength) return null
            if (sb.isNotEmpty()) sb.append('.')
            for (i in 0 until labelLen) {
                sb.append((packet[pos + i].toInt() and 0xFF).toChar())
            }
            if (sb.length > 253) return null
            pos += labelLen
        }
        if (sb.isEmpty()) return null
        if (pos + 4 > totalLength) return null
        return Pair(sb.toString(), u16(packet, pos))
    }

    /** NXDOMAIN reply for a blocked name (QR=1, RD copied, RA=1, RCODE=3). */
    fun buildBlockedDnsResponse(requestPacket: ByteArray, parsed: ParsedDnsPacket): ByteArray =
        buildErrorResponse(requestPacket, parsed, RCODE_NXDOMAIN)

    /** SERVFAIL reply so apps fail fast instead of waiting for a timeout when upstream is unreachable. */
    fun buildServFailResponse(requestPacket: ByteArray, parsed: ParsedDnsPacket): ByteArray =
        buildErrorResponse(requestPacket, parsed, RCODE_SERVFAIL)

    private fun buildErrorResponse(requestPacket: ByteArray, parsed: ParsedDnsPacket, rcode: Int): ByteArray {
        val dnsReq = requestPacket.copyOfRange(
            parsed.dnsPayloadOffset,
            parsed.dnsPayloadOffset + parsed.dnsPayloadLength
        )
        val rd = dnsReq[2].toInt() and 0x01
        dnsReq[2] = (0x80 or rd).toByte()          // QR=1, opcode 0, AA=0, TC=0, RD copied
        dnsReq[3] = (0x80 or rcode).toByte()       // RA=1, RCODE
        // No answer / authority records in an error reply (keep QD + any EDNS OPT in AR).
        dnsReq[6] = 0; dnsReq[7] = 0; dnsReq[8] = 0; dnsReq[9] = 0
        return wrapUdpIpResponse(parsed, dnsReq)
    }

    fun wrapUdpIpResponse(parsed: ParsedDnsPacket, dnsResponsePayload: ByteArray): ByteArray =
        if (parsed.isIpv6) wrapV6(parsed, dnsResponsePayload) else wrapV4(parsed, dnsResponsePayload)

    private fun wrapV4(parsed: ParsedDnsPacket, payload: ByteArray): ByteArray {
        val ipHeaderLen = 20
        val udpHeaderLen = 8
        val totalLen = ipHeaderLen + udpHeaderLen + payload.size
        val buffer = ByteBuffer.allocate(totalLen)

        buffer.put(0x45.toByte())
        buffer.put(0x00.toByte())
        buffer.putShort(totalLen.toShort())
        buffer.putShort(0.toShort())
        buffer.putShort(0x4000.toShort())          // Don't Fragment
        buffer.put(64.toByte())
        buffer.put(17.toByte())
        buffer.putShort(0.toShort())               // checksum placeholder
        buffer.put(parsed.destIp)                  // source = the DNS server the app addressed
        buffer.put(parsed.sourceIp)                // destination = the app

        buffer.putShort(10, ipv4Checksum(buffer.array(), 0, ipHeaderLen))

        buffer.position(ipHeaderLen)
        buffer.putShort(parsed.destPort.toShort())
        buffer.putShort(parsed.sourcePort.toShort())
        buffer.putShort((udpHeaderLen + payload.size).toShort())
        buffer.putShort(0.toShort())               // UDP checksum is optional over IPv4
        buffer.put(payload)
        return buffer.array()
    }

    private fun wrapV6(parsed: ParsedDnsPacket, payload: ByteArray): ByteArray {
        val udpLen = 8 + payload.size
        val buffer = ByteBuffer.allocate(40 + udpLen)

        buffer.putInt(0x60000000)                  // version 6, traffic class 0, flow label 0
        buffer.putShort(udpLen.toShort())
        buffer.put(17.toByte())                    // next header: UDP
        buffer.put(64.toByte())                    // hop limit
        buffer.put(parsed.destIp)                  // 16 bytes
        buffer.put(parsed.sourceIp)                // 16 bytes

        buffer.putShort(parsed.destPort.toShort())
        buffer.putShort(parsed.sourcePort.toShort())
        buffer.putShort(udpLen.toShort())
        buffer.putShort(0.toShort())               // checksum placeholder
        buffer.put(payload)

        val arr = buffer.array()
        buffer.putShort(40 + 6, udpChecksumV6(arr, udpLen))   // mandatory for IPv6
        return arr
    }

    private fun ipv4Checksum(buf: ByteArray, offset: Int, length: Int): Short {
        var sum = 0
        var i = offset
        while (i < offset + length) {
            sum += u16(buf, i)
            i += 2
        }
        while ((sum ushr 16) != 0) sum = (sum and 0xFFFF) + (sum ushr 16)
        return (sum.inv() and 0xFFFF).toShort()
    }

    private fun udpChecksumV6(packet: ByteArray, udpLen: Int): Short {
        var sum = 0L
        // Pseudo header: source + destination addresses (bytes 8..39)
        var i = 8
        while (i < 40) { sum += u16(packet, i); i += 2 }
        sum += (udpLen ushr 16) + (udpLen and 0xFFFF)
        sum += 17
        // UDP header + payload (checksum field is currently zero)
        i = 40
        val end = 40 + udpLen
        while (i + 1 < end) { sum += u16(packet, i); i += 2 }
        if (i < end) sum += (packet[i].toInt() and 0xFF) shl 8
        while ((sum ushr 16) != 0L) sum = (sum and 0xFFFF) + (sum ushr 16)
        val result = (sum.inv() and 0xFFFF).toInt()
        return (if (result == 0) 0xFFFF else result).toShort()
    }

    fun toInetSocketAddress(ip: ByteArray, port: Int): InetSocketAddress =
        InetSocketAddress(InetAddress.getByAddress(ip), port)

    // ---------------------------------------------------------------------
    // Response inspection helpers (used by the cache)
    // ---------------------------------------------------------------------

    /** Returns the position just after the (possibly compressed) name at [pos], or -1 if malformed. */
    private fun skipName(b: ByteArray, start: Int): Int {
        var pos = start
        while (pos < b.size) {
            val len = b[pos].toInt() and 0xFF
            when {
                len == 0 -> return pos + 1
                (len and 0xC0) == 0xC0 -> return if (pos + 2 <= b.size) pos + 2 else -1
                (len and 0xC0) != 0 -> return -1
                else -> pos += 1 + len
            }
        }
        return -1
    }

    /** Offsets of each answer record's TTL field, or null if the message is malformed. */
    private fun answerTtlOffsets(resp: ByteArray): List<Int>? {
        if (resp.size < 12) return null
        val qd = u16(resp, 4)
        val an = u16(resp, 6)
        var pos = 12
        repeat(qd) {
            pos = skipName(resp, pos)
            if (pos < 0 || pos + 4 > resp.size) return null
            pos += 4
        }
        val offsets = ArrayList<Int>(an)
        repeat(an) {
            pos = skipName(resp, pos)
            if (pos < 0 || pos + 10 > resp.size) return null
            offsets.add(pos + 4)
            val rdLen = u16(resp, pos + 8)
            pos += 10 + rdLen
            if (pos > resp.size) return null
        }
        return offsets
    }

    /**
     * TTL (seconds) with which this response may be cached, or null when it must NOT be cached
     * (errors, truncated messages, empty answers, malformed data).
     */
    fun cacheableTtlSeconds(resp: ByteArray): Int? {
        if (resp.size < 12) return null
        val flags1 = resp[2].toInt() and 0xFF
        val rcode = resp[3].toInt() and 0x0F
        if ((flags1 and 0x80) == 0) return null     // not a response
        if ((flags1 and 0x02) != 0) return null     // truncated
        if (rcode != 0) return null                 // SERVFAIL / NXDOMAIN / REFUSED ... are never cached
        if (u16(resp, 6) == 0) return null          // no answers (NODATA)
        val offsets = answerTtlOffsets(resp) ?: return null
        if (offsets.isEmpty()) return null
        var min = Long.MAX_VALUE
        for (o in offsets) {
            val ttl = ((resp[o].toLong() and 0xFF) shl 24) or ((resp[o + 1].toLong() and 0xFF) shl 16) or
                    ((resp[o + 2].toLong() and 0xFF) shl 8) or (resp[o + 3].toLong() and 0xFF)
            if (ttl < min) min = ttl
        }
        return if (min <= 0L) null else min.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }

    /** Copy of [resp] with every answer TTL capped to [maxTtl] seconds (so clients don't over-cache). */
    fun withCappedTtl(resp: ByteArray, maxTtl: Int): ByteArray {
        val copy = resp.copyOf()
        val offsets = answerTtlOffsets(copy) ?: return copy
        for (o in offsets) {
            val cur = ((copy[o].toLong() and 0xFF) shl 24) or ((copy[o + 1].toLong() and 0xFF) shl 16) or
                    ((copy[o + 2].toLong() and 0xFF) shl 8) or (copy[o + 3].toLong() and 0xFF)
            val v = minOf(cur, maxTtl.toLong().coerceAtLeast(1L))
            copy[o] = (v ushr 24).toByte(); copy[o + 1] = (v ushr 16).toByte()
            copy[o + 2] = (v ushr 8).toByte(); copy[o + 3] = v.toByte()
        }
        return copy
    }
}
