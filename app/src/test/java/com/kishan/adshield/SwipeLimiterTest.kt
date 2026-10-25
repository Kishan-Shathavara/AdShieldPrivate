package com.kishan.adshield

import com.kishan.adshield.accessibility.SwipeLimiter
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipeLimiterTest {

    @Test fun enforcesMinimumGap() {
        val l = SwipeLimiter()
        assertTrue(l.tryAcquire(0))
        assertFalse(l.tryAcquire(1000))
        assertTrue(l.tryAcquire(1600))
    }

    @Test fun neverMoreThanFourSwipesInAnyTwelveSecondWindow() {
        val l = SwipeLimiter()
        val allowed = ArrayList<Long>()
        var t = 0L
        repeat(60) { if (l.tryAcquire(t)) allowed.add(t); t += 700 }
        for (a in allowed) {
            val inWindow = allowed.count { it <= a && a - it <= 12_000 }
            assertTrue("window ending at $a held $inWindow swipes", inWindow <= 4)
        }
        assertTrue(allowed.size >= 4)
    }

    @Test fun stopsRunawaySwipingThenRecovers() {
        val l = SwipeLimiter()
        var t = 0L
        var allowed = 0
        repeat(30) { if (l.tryAcquire(t)) allowed++; t += 1600 }   // a misfiring selector for ~48 s
        assertTrue("limiter let $allowed swipes through", allowed <= 8)
        assertFalse(l.tryAcquire(t))                                // 8 swipes in the last 60 s -> backed off
        assertTrue(l.tryAcquire(t + 61_000))                        // quiet minute -> works again
    }

    @Test fun resetClears() {
        val l = SwipeLimiter()
        assertTrue(l.tryAcquire(0)); l.reset(); assertTrue(l.tryAcquire(10))
    }
}
