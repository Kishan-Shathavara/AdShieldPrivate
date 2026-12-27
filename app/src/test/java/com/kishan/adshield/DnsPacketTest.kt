package com.kishan.adshield

import com.kishan.adshield.vpn.DnsCache
import com.kishan.adshield.vpn.DnsPacketParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.Random

class DnsPacketTest {

    private fun u16(b: ByteArray, i: Int) = ((b[i].toInt() and 0xFF) shl 8) or (b[i + 1].toInt() and 0xFF)

    private fun dnsQuery(name: String, qtype: Int): ByteArray {
        val o = ByteArrayOutputStream()
        o.write(0x12); o.write(0x34); o.write(0x01); o.write(0x00)
        o.write(0); o.write(1); o.write(0); o.write(0); o.write(0); o.write(0); o.write(0); o.write(0)
        for (l in name.split(".")) { o.write(l.length); o.write(l.toByteArray()) }
        o.write(0); o.write(qtype shr 8); o.write(qtype and 0xFF); o.write(0); o.write(1)
        return o.toByteArray()
    }

    private fun v4(dns: ByteArray): ByteArray {
        val total = 28 + dns.size
        val b = ByteArray(total)
        b[0] = 0x45; b[2] = (total shr 8).toByte(); b[3] = total.toByte(); b[8] = 64; b[9] = 17
        byteArrayOf(10, 111, 222.toByte(), 1).copyInto(b, 12); byteArrayOf(10, 111, 222.toByte(), 2).copyInto(b, 16)
        b[20] = 0xC3.toByte(); b[21] = 0x50; b[23] = 53
        val ul = 8 + dns.size; b[24] = (ul shr 8).toByte(); b[25] = ul.toByte()
        dns.copyInto(b, 28); return b
    }

    private fun v6(dns: ByteArray): ByteArray {
        val ul = 8 + dns.size
        val b = ByteArray(40 + ul)
        b[0] = 0x60; b[4] = (ul shr 8).toByte(); b[5] = ul.toByte(); b[6] = 17; b[7] = 64
        b[8] = 0xfd.toByte(); b[11] = 1; b[23] = 1
        b[24] = 0xfd.toByte(); b[27] = 1; b[39] = 2
        b[40] = 0xC3.toByte(); b[41] = 0x51; b[43] = 53; b[44] = (ul shr 8).toByte(); b[45] = ul.toByte()
        dns.copyInto(b, 48); return b
    }

    private fun v6ChecksumOk(p: ByteArray): Boolean {
        var sum = 0L
        var i = 8; while (i < 40) { sum += u16(p, i); i += 2 }
        sum += (p.size - 40); sum += 17
        i = 40; while (i + 1 < p.size) { sum += u16(p, i); i += 2 }
        if (i < p.size) sum += (p[i].toInt() and 0xFF) shl 8
        while ((sum ushr 16) != 0L) sum = (sum and 0xFFFF) + (sum ushr 16)
        return sum == 0xFFFFL
    }

    private fun aResponse(name: String, ttl: Int, rcode: Int = 0): ByteArray {
        val q = dnsQuery(name, 1)
        val o = ByteArrayOutputStream(); o.write(q)
        val r = o.toByteArray()
        r[2] = 0x81.toByte(); r[3] = (0x80 or rcode).toByte(); r[7] = 1
        val o2 = ByteArrayOutputStream(); o2.write(r)
        o2.write(0xC0); o2.write(0x0C); o2.write(0); o2.write(1); o2.write(0); o2.write(1)
        o2.write(ttl ushr 24); o2.write(ttl ushr 16 and 0xFF); o2.write(ttl ushr 8 and 0xFF); o2.write(ttl and 0xFF)
        o2.write(0); o2.write(4); o2.write(1); o2.write(2); o2.write(3); o2.write(4)
        return o2.toByteArray()
    }

    @Test fun ipv4QueryAndNxdomain() {
        val q = v4(dnsQuery("ads.example.com", 1))
        val p = DnsPacketParser.parse(q, q.size)!!
        assertEquals("ads.example.com", p.domain)
        val r = DnsPacketParser.buildBlockedDnsResponse(q, p)
        assertEquals(3, r[28 + 3].toInt() and 0x0F)
    }

    @Test fun ipv6QueryGetsValidChecksum() {
        for (name in listOf("tracker.example.org", "a.io", "x.example.com")) {
            val q = v6(dnsQuery(name, 28))
            val p = DnsPacketParser.parse(q, q.size)!!
            assertTrue(p.isIpv6)
            val r = DnsPacketParser.buildBlockedDnsResponse(q, p)
            assertTrue("bad v6 checksum for $name", v6ChecksumOk(r))
        }
    }

    @Test fun malformedPacketsNeverThrow() {
        val rnd = Random(42)
        repeat(5000) {
            val n = 60 + rnd.nextInt(120); val b = ByteArray(n); rnd.nextBytes(b)
            b[0] = if (rnd.nextBoolean()) 0x45 else 0x60
            if (b[0].toInt() == 0x45) { b[9] = 17; b[22] = 0; b[23] = 53; b[6] = 0; b[7] = 0 } else { b[6] = 17; b[42] = 0; b[43] = 53 }
            DnsPacketParser.parse(b, n) // must not throw
        }
        val comp = dnsQuery("a.b.com", 1); comp[12] = 0xC0.toByte()
        assertNull(DnsPacketParser.parse(v4(comp), 28 + comp.size))
    }

    @Test fun cacheHonorsTtlAndNeverStoresErrors() {
        assertEquals(120, DnsPacketParser.cacheableTtlSeconds(aResponse("x.com", 120)))
        assertNull(DnsPacketParser.cacheableTtlSeconds(aResponse("x.com", 120, rcode = 2)))
        assertNull(DnsPacketParser.cacheableTtlSeconds(aResponse("x.com", 120, rcode = 3)))
        assertNull(DnsPacketParser.cacheableTtlSeconds(aResponse("x.com", 0)))
        DnsCache.clear()
        DnsCache.put("Good.com", 1, aResponse("good.com", 300))
        DnsCache.put("bad.com", 1, aResponse("bad.com", 300, rcode = 2))
        assertNotNull(DnsCache.get("good.com", 1))
        assertNull(DnsCache.get("bad.com", 1))
        assertNull(DnsCache.get("good.com", 28))
    }

    @Test fun cacheTracksHitRateAndEvictsLeastRecentlyUsed() {
        DnsCache.clear()
        assertEquals(0L, DnsCache.hits())
        assertEquals(0L, DnsCache.misses())
        assertEquals(0, DnsCache.hitRatePercent())

        DnsCache.put("hot.example.com", 1, aResponse("hot.example.com", 300))
        // 1 hit + 1 miss -> 50% hit rate
        assertNotNull(DnsCache.get("hot.example.com", 1))
        assertNull(DnsCache.get("missing.example.com", 1))
        assertEquals(1L, DnsCache.hits())
        assertEquals(1L, DnsCache.misses())
        assertEquals(50, DnsCache.hitRatePercent())

        // Fill cache past MAX_ENTRIES (3000) while refreshing "hot.example.com"
        for (i in 0 until 2999) {
            DnsCache.put("cold-$i.example.com", 1, aResponse("cold-$i.example.com", 300))
        }
        Thread.sleep(5)
        assertNotNull(DnsCache.get("hot.example.com", 1))
        // Trigger eviction
        DnsCache.put("overflow.example.com", 1, aResponse("overflow.example.com", 300))
        assertNotNull("hot entry should survive LRU eviction", DnsCache.get("hot.example.com", 1))
        assertTrue("cache size should shrink after eviction", DnsCache.size() < 3000)
    }
}
