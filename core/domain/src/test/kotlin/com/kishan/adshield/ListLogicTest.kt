package com.kishan.adshield

import com.kishan.adshield.data.AdHeuristic
import com.kishan.adshield.data.DomainSet
import com.kishan.adshield.data.HostsParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ListLogicTest {

    @Test fun hostsFormats() {
        assertEquals("ads.example.com", HostsParser.parseLine("0.0.0.0 ads.example.com"))
        assertEquals("ads.example.com", HostsParser.parseLine("0.0.0.0\tads.example.com"))
        assertEquals("tracker.example.com", HostsParser.parseLine("127.0.0.1   Tracker.Example.COM  # note"))
        assertEquals("ads.example.com", HostsParser.parseLine("ads.example.com"))
        assertEquals("ads.example.com", HostsParser.parseLine("||ads.example.com^"))
        assertEquals("popads.net", HostsParser.parseLine("||popads.net\$popup"))
        assertEquals("popads.net", HostsParser.parseLine("||popads.net^\$all"))
        assertEquals("wild.example.com", HostsParser.parseLine("*.wild.example.com"))
    }

    @Test fun junkIsRejected() {
        for (junk in listOf("# c", "! c", "[Adblock Plus 2.0]", "", "127.0.0.1 localhost", "255.255.255.255 broadcasthost",
            "::1 ip6-localhost", "1.2.3.4", "foo bar baz", "-.com", "a..b.com", "http://x.com/a", "@@||good.example.com^", "||*.example.com^")) {
            assertNull("should reject '$junk'", HostsParser.parseLine(junk))
        }
    }

    @Test fun domainSetLookupDedupeAndCap() {
        val b = DomainSet.Builder()
        for (i in 0 until 50_000) b.add("host$i.ads-example.net")
        b.add("dup.com"); b.add("dup.com")
        val set = b.build()
        assertEquals(50_001, set.size)
        assertTrue(set.contains("host123.ads-example.net"))
        assertFalse(set.contains("google.com"))
        val capped = DomainSet.Builder(10)
        var accepted = 0
        for (i in 0 until 50) if (capped.add("d$i.com")) accepted++
        assertEquals(10, accepted)
    }

    @Test fun heuristicHasNoKnownFalsePositives() {
        val legit = listOf("static.xx.fbcdn.net", "static.licdn.com", "addons.mozilla.org", "adobe.com", "login.adobe.com",
            "adidas.com", "admin.wordpress.com", "status.cloudflare.com", "stats.wordpress.com", "tracking.dhl.com",
            "track.delhivery.com", "adguard.com", "adblockplus.org", "advance.com", "sentry.io", "onesignal.com", "branch.io",
            "www.facebook.com", "www.instagram.com", "scontent.cdninstagram.com", "mail.google.com")
        for (d in legit) assertFalse("false positive: $d", AdHeuristic.looksLikeAd(d))
    }

    @Test fun heuristicStillCatchesRealAdHosts() {
        val ads = listOf("ads.example.com", "ads2.example.com", "adserver-01.foo.net", "pagead2.somecdn.com",
            "telemetry.vendor.io", "data.mistat.xiaomi.com", "x.applovin.com", "a.b.doubleclick.net",
            "syndication.exoclick.com", "ads.adsterra.com", "cdn.hilltopads.net", "serve.popcash.net", "a.monetag.com",
            "popunder.net", "admaven.com", "richpush.co", "startapp.com")
        for (d in ads) assertTrue("missed: $d", AdHeuristic.looksLikeAd(d))
    }
}
