package com.kishan.adshield

import com.kishan.adshield.data.DomainDecision
import com.kishan.adshield.data.DomainSet
import com.kishan.adshield.data.HostsParser
import com.kishan.adshield.data.MatchSets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class DomainDecisionTest {

    private fun sets(
        feed: List<String> = emptyList(),
        block: Set<String> = emptySet(),
        allow: Set<String> = emptySet(),
        auto: Set<String> = emptySet()
    ): MatchSets {
        val b = DomainSet.Builder(); feed.forEach { b.add(it) }
        return MatchSets(b.build(), block, allow, auto)
    }

    private fun blocked(d: String, m: MatchSets, h: Boolean = false) = DomainDecision.decide(d, m, h).blocked

    @Test fun subdomainsOfAFeedDomainAreBlocked() {
        val m = sets(feed = listOf("ads-example.net"))
        assertTrue(blocked("ads-example.net", m))
        assertTrue(blocked("a.b.ads-example.net", m))
        assertFalse(blocked("example.net", m))
        assertFalse(blocked("notads-example.net", m))
    }

    @Test fun normalisesCaseAndTrailingDot() {
        val m = sets(feed = listOf("ads-example.net"))
        assertTrue(blocked("ADS-Example.NET.", m))
        assertTrue(blocked("Sub.ADS-example.net", m))
        assertFalse(blocked("", m))
    }

    @Test fun userWhitelistBeatsEverything() {
        val m = sets(feed = listOf("example.com"), block = setOf("good.example.com"), allow = setOf("good.example.com"), auto = setOf("good.example.com"))
        assertFalse(blocked("good.example.com", m))
        assertTrue(blocked("bad.example.com", m))             // sibling still blocked by the feed
    }

    @Test fun whitelistingAParentAllowsItsSubdomainsEvenIfAFeedListsOne() {
        val m = sets(feed = listOf("sub.example.com"), allow = setOf("example.com"))
        assertFalse(blocked("sub.example.com", m))
        assertFalse(blocked("x.example.com", m))
    }

    @Test fun mostSpecificUserRuleWins() {
        val m = sets(block = setOf("example.com"), allow = setOf("good.example.com"))
        assertFalse(blocked("good.example.com", m))
        assertFalse(blocked("x.good.example.com", m))
        assertTrue(blocked("bad.example.com", m))
        val m2 = sets(allow = setOf("example.com"), block = setOf("bad.example.com"))
        assertTrue(blocked("bad.example.com", m2))
        assertFalse(blocked("good.example.com", m2))
    }

    @Test fun userBlockBeatsBuiltInSafeAllowlist() {
        val m = sets(block = setOf("youtube.com"))
        assertTrue(blocked("m.youtube.com", m))
    }

    @Test fun safeAllowlistBeatsFeedEntriesAtTheSameOrHigherLevel() {
        // a hostile/buggy feed lists critical hosts - they must stay reachable
        val m = sets(feed = listOf("googleapis.com", "mtalk.google.com", "connectivitycheck.gstatic.com", "googlevideo.com"))
        assertFalse(blocked("play.googleapis.com", m))
        assertFalse(blocked("mtalk.google.com", m))
        assertFalse(blocked("connectivitycheck.gstatic.com", m))
        assertFalse(blocked("rr1---sn-abc.googlevideo.com", m))
    }

    @Test fun exactSeedUnderAnAllowlistedSuffixIsStillBlocked() {
        assertTrue("seed list must keep this tracker", DomainDecision.SEEDS.contains("crashlyticsreports-pa.googleapis.com"))
        assertTrue("seed list must keep ads.google.com", DomainDecision.SEEDS.contains("ads.google.com"))
        assertTrue("seed list must keep ad.youtube.com", DomainDecision.SEEDS.contains("ad.youtube.com"))
        assertTrue("seed list must keep s.youtube.com", DomainDecision.SEEDS.contains("s.youtube.com"))
        assertTrue(blocked("crashlyticsreports-pa.googleapis.com", MatchSets.EMPTY))
        assertTrue(blocked("ads.google.com", MatchSets.EMPTY))
        assertTrue(blocked("ad.youtube.com", MatchSets.EMPTY))
        assertTrue(blocked("s.youtube.com", MatchSets.EMPTY))
        assertFalse(blocked("play.googleapis.com", MatchSets.EMPTY))
    }

    @Test fun removedOverBlockingSeedsStayRemoved() {
        for (d in listOf("analytics.google.com", "config.samsungdm.com", "resolver.msg.xiaomi.net")) {
            assertFalse("$d must not be a seed", DomainDecision.SEEDS.contains(d))
            assertFalse("$d must be reachable", blocked(d, MatchSets.EMPTY, h = true))
        }
    }

    @Test fun autoDetectedRulesReportAsAiDetected() {
        val r = DomainDecision.decide("x.weird-tracker.io", sets(auto = setOf("weird-tracker.io")), false)
        assertTrue(r.blocked); assertEquals("AI-DETECTED", r.reason)
    }

    @Test fun heuristicOnlyWhenEnabledAndNothingElseMatched() {
        assertEquals("AI-DETECTED", DomainDecision.decide("ads.example.com", MatchSets.EMPTY, true).reason)
        assertFalse(blocked("ads.example.com", MatchSets.EMPTY, h = false))
        assertFalse(blocked("adobe.com", MatchSets.EMPTY, h = true))
        // allowlisted suffix wins over the heuristic for unseeded hosts
        assertFalse(blocked("ads.whatsapp.net", MatchSets.EMPTY, h = true))
    }

    @Test fun bareTldsAreNeverTested() {
        val m = sets(feed = listOf("com"))
        assertFalse(blocked("example.com", m))
    }

    @Test fun hostsParserNeverThrowsOnGarbage() {
        val rnd = Random(7)
        val alphabet = "abcXYZ019-_.*|^@!#[] \t:/\$%&é\u0000"
        repeat(20_000) {
            val len = rnd.nextInt(80)
            val sb = StringBuilder()
            repeat(len) { sb.append(alphabet[rnd.nextInt(alphabet.length)]) }
            val r = HostsParser.parseLine(sb.toString())
            if (r != null) assertTrue("accepted invalid '$r'", HostsParser.isValidDomain(r))
        }
        assertNull(HostsParser.parseLine("\u0000\u0000"))
    }
}
