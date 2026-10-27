package com.kishan.adshield.browser

import com.kishan.adshield.data.AdHeuristic
import com.kishan.adshield.data.DomainDecision
import com.kishan.adshield.data.MatchSets
import org.junit.Assert.*
import org.junit.Test

/**
 * Unit tests validating the redirect interception logic, domain evaluation,
 * and auto-close decision pipeline for browser pop-up and redirect shields.
 */
class RedirectShieldLogicTest {

    @Test
    fun testKnownPopupNetworksAreFlaggedForAutoClose() {
        val popupNetworks = listOf(
            "admaven.com",
            "sub.admaven.com",
            "trafficjunky.com",
            "tsyndicate.com",
            "richpush.co",
            "richads.com",
            "rollerads.com",
            "evadav.com",
            "clickadilla.com",
            "galaksion.com",
            "deloplen.com",
            "alwingulla.com",
            "gloaphoo.com",
            "realsrv.com"
        )

        for (domain in popupNetworks) {
            val decision = DomainDecision.decide(domain, MatchSets.EMPTY, heuristicEnabled = true)
            assertTrue("Domain $domain must be blocked by redirect shield", decision.blocked)
        }
    }

    @Test
    fun testDynamicHeuristicPopupUrlsAreFlagged() {
        val dynamicRedirects = listOf(
            "onclick.net",
            "zeroredirect123.com",
            "track.popunder.org",
            "adxad-01.mobi",
            "pop-up.online"
        )

        for (domain in dynamicRedirects) {
            assertTrue(
                "Domain $domain must match heuristic",
                AdHeuristic.looksLikeAd(domain)
            )
        }
    }

    @Test
    fun testLegitimateWebsitesAreAllowedAndNotClosed() {
        val cleanDomains = listOf(
            "wikipedia.org",
            "en.wikipedia.org",
            "github.com",
            "google.com",
            "developer.android.com",
            "kotlinlang.org",
            "duckduckgo.com"
        )

        for (domain in cleanDomains) {
            val decision = DomainDecision.decide(domain, MatchSets.EMPTY, heuristicEnabled = true)
            assertFalse("Clean domain $domain must NOT be blocked", decision.blocked)
        }
    }

    @Test
    fun testMultiHopRedirectChainAnalysis() {
        // Simulates multi-hop redirect chain:
        // hop 1: legitimate-site.com
        // hop 2: tinyurl.com/ad-hop
        // hop 3: admaven.com/tracker (BLOCKED -> Auto-close tab)
        val hops = listOf(
            "legitimate-site.com",
            "tinyurl.com",
            "admaven.com"
        )

        val decisions = hops.map { domain ->
            DomainDecision.decide(domain, MatchSets.EMPTY, heuristicEnabled = true)
        }

        assertFalse("Hop 1 must be clean", decisions[0].blocked)
        assertFalse("Hop 2 must be clean", decisions[1].blocked)
        assertTrue("Hop 3 must be blocked, triggering tab auto-close", decisions[2].blocked)
    }

    @Test
    fun testSubresourceVersusMainFrameActionDiscrimination() {
        // When request.isForMainFrame == true: Blocked URL -> Auto-close tab
        // When request.isForMainFrame == false: Blocked URL -> Sinkhole subresource (do not close tab)
        val adBannerDomain = "securepubads.g.doubleclick.net"
        val decision = DomainDecision.decide(adBannerDomain, MatchSets.EMPTY, heuristicEnabled = true)
        assertTrue("Subresource domain must be recognized as ad", decision.blocked)

        // For subresources, the policy is to return an empty 200 OK stream (sinkhole),
        // preventing the parent page from being aborted while eliminating the ad asset.
        val isForMainFrame = false
        val shouldCloseTab = isForMainFrame && decision.blocked
        val shouldSinkhole = !isForMainFrame && decision.blocked

        assertFalse("Subresource ad should never close the tab", shouldCloseTab)
        assertTrue("Subresource ad should be sinkholed", shouldSinkhole)
    }
}
