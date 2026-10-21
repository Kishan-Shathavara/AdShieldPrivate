package com.private.adshield.vpn

import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.ByteBuffer

object DnsPacketParser {

    data class ParsedDnsPacket(
        val domain: String,
        val sourceIp: ByteArray,
        val destIp: ByteArray,
        val sourcePort: Int,
        val destPort: Int,
        val ipHeaderLength: Int,
        val dnsPayloadOffset: Int,
        val dnsPayloadLength: Int
    )

    fun parse(packet: ByteArray, length: Int): ParsedDnsPacket? {
        if (length < 28) return null // Minimum IPv4 (20) + UDP (8)
        val version = (packet[0].toInt() ushr 4) and 0x0F
        if (version != 4) return null // IPv4

        val ihl = (packet[0].toInt() and 0x0F) * 4
        if (length < ihl + 8) return null

        val protocol = packet[9].toInt() and 0xFF
        if (protocol != 17) return null // 17 = UDP

        val srcIp = packet.copyOfRange(12, 16)
        val dstIp = packet.copyOfRange(16, 20)

        val srcPort = ((packet[ihl].toInt() and 0xFF) shl 8) or (packet[ihl + 1].toInt() and 0xFF)
        val dstPort = ((packet[ihl + 2].toInt() and 0xFF) shl 8) or (packet[ihl + 3].toInt() and 0xFF)

        if (dstPort != 53) return null // Only intercept DNS queries

        val dnsOffset = ihl + 8
        val dnsLength = length - dnsOffset
        if (dnsLength < 12) return null

        val domain = extractDomainName(packet, dnsOffset, length) ?: return null

        return ParsedDnsPacket(
            domain = domain,
            sourceIp = srcIp,
            destIp = dstIp,
            sourcePort = srcPort,
            destPort = dstPort,
            ipHeaderLength = ihl,
            dnsPayloadOffset = dnsOffset,
            dnsPayloadLength = dnsLength
        )
    }

    private fun extractDomainName(packet: ByteArray, dnsOffset: Int, totalLength: Int): String? {
        var pos = dnsOffset + 12 // Skip 12-byte DNS header
        if (pos >= totalLength) return null

        val sb = StringBuilder()
        while (pos < totalLength) {
            val labelLen = packet[pos].toInt() and 0xFF
            if (labelLen == 0) break
            if ((labelLen and 0xC0) == 0xC0) break // Pointer
            pos++
            if (pos + labelLen > totalLength) return null
            if (sb.isNotEmpty()) sb.append('.')
            for (i in 0 until labelLen) {
                sb.append(packet[pos + i].toInt().toChar())
            }
            pos += labelLen
        }
        return if (sb.isNotEmpty()) sb.toString() else null
    }

    fun buildBlockedDnsResponse(requestPacket: ByteArray, parsed: ParsedDnsPacket): ByteArray {
        val dnsReq = requestPacket.copyOfRange(parsed.dnsPayloadOffset, parsed.dnsPayloadOffset + parsed.dnsPayloadLength)
        // Modify DNS header flags to Response + NXDOMAIN (0x8183)
        dnsReq[2] = 0x81.toByte()
        dnsReq[3] = 0x83.toByte()
        return wrapUdpIpResponse(parsed, dnsReq)
    }

    fun wrapUdpIpResponse(parsed: ParsedDnsPacket, dnsResponsePayload: ByteArray): ByteArray {
        val ipHeaderLen = 20
        val udpHeaderLen = 8
        val totalLen = ipHeaderLen + udpHeaderLen + dnsResponsePayload.size
        val buffer = ByteBuffer.allocate(totalLen)

        // IPv4 Header
        buffer.put(0x45.toByte()) // Version 4, IHL 5 (20 bytes)
        buffer.put(0x00.toByte()) // DSCP / ECN
        buffer.putShort(totalLen.toShort())
        buffer.putShort(0.toShort()) // Identification
        buffer.putShort(0x4000.toShort()) // Flags: Don't Fragment
        buffer.put(64.toByte()) // TTL
        buffer.put(17.toByte()) // Protocol: UDP
        buffer.putShort(0.toShort()) // Checksum placeholder (index 10..11)
        buffer.put(parsed.destIp) // Swap Source & Dest IP
        buffer.put(parsed.sourceIp)

        // Compute IPv4 header checksum
        val ipChecksum = calculateIpChecksum(buffer.array(), 0, ipHeaderLen)
        buffer.putShort(10, ipChecksum)

        // UDP Header
        buffer.putShort(parsed.destPort.toShort()) // Source Port (53)
        buffer.putShort(parsed.sourcePort.toShort()) // Dest Port
        buffer.putShort((udpHeaderLen + dnsResponsePayload.size).toShort())
        buffer.putShort(0.toShort()) // UDP Checksum optional in IPv4 (0 = disabled)

        // DNS Payload
        buffer.put(dnsResponsePayload)

        return buffer.array()
    }

    private fun calculateIpChecksum(buf: ByteArray, offset: Int, length: Int): Short {
        var sum = 0
        var i = offset
        while (i < offset + length) {
            val word = ((buf[i].toInt() and 0xFF) shl 8) or (buf[i + 1].toInt() and 0xFF)
            sum += word
            i += 2
        }
        while ((sum ushr 16) != 0) {
            sum = (sum and 0xFFFF) + (sum ushr 16)
        }
        return (sum.inv() and 0xFFFF).toShort()
    }

    fun toInetSocketAddress(ip: ByteArray, port: Int): InetSocketAddress {
        return InetSocketAddress(InetAddress.getByAddress(ip), port)
    }
}
