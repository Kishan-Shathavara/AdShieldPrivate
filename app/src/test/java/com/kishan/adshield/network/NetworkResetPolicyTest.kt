package com.kishan.adshield.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkResetPolicyTest {

    private fun baseState() = NetworkResetPolicy.Snapshot(
        featureEnabled = true,
        isResetting = false,
        hasCellularInternet = false,
        hasNonCellularInternet = false,
        isManualAirplaneModeOn = false,
        isSimDefinitivelyAbsent = false,
        nowElapsedMs = 60_000L,
        cooldownUntilElapsedMs = 0L
    )

    @Test fun durationOptionsMatchRequestedValues() {
        assertEquals(listOf(5, 10, 15, 20, 30, 45), NetworkResetPolicy.DURATION_OPTIONS)
        assertEquals(10, NetworkResetPolicy.DEFAULT_WAIT_BEFORE_ON_SEC)
        assertEquals(5, NetworkResetPolicy.DEFAULT_AIRPLANE_OFF_DELAY_SEC)
    }

    @Test fun sanitizeDurationAcceptsValidAndFallsBackOnInvalid() {
        for (opt in listOf(5, 10, 15, 20, 30, 45)) {
            assertEquals(opt, NetworkResetPolicy.sanitizeDuration(opt, 10))
        }
        assertEquals(10, NetworkResetPolicy.sanitizeDuration(0, 10))
        assertEquals(5, NetworkResetPolicy.sanitizeDuration(12, 5))
        assertEquals(10, NetworkResetPolicy.sanitizeDuration(-5, 10))
        assertEquals(5, NetworkResetPolicy.sanitizeDuration(999, 5))
    }

    @Test fun nextCooldownHasThirtySecondFloor() {
        assertEquals(30_000L, NetworkResetPolicy.nextCooldownMs(5))
        assertEquals(30_000L, NetworkResetPolicy.nextCooldownMs(10))
        assertEquals(30_000L, NetworkResetPolicy.nextCooldownMs(30))
        assertEquals(45_000L, NetworkResetPolicy.nextCooldownMs(45))
    }

    @Test fun startsCountdownOnlyWhenEligible() {
        assertTrue(NetworkResetPolicy.shouldStartCountdown(baseState()))
        assertNull(NetworkResetPolicy.skipReason(baseState()))

        assertFalse(NetworkResetPolicy.shouldStartCountdown(baseState().copy(featureEnabled = false)))
        assertFalse(NetworkResetPolicy.shouldStartCountdown(baseState().copy(isResetting = true)))
        assertFalse(NetworkResetPolicy.shouldStartCountdown(baseState().copy(hasCellularInternet = true)))
        assertFalse(NetworkResetPolicy.shouldStartCountdown(baseState().copy(hasNonCellularInternet = true)))
        assertFalse(NetworkResetPolicy.shouldStartCountdown(baseState().copy(isManualAirplaneModeOn = true)))
        assertFalse(NetworkResetPolicy.shouldStartCountdown(baseState().copy(isSimDefinitivelyAbsent = true)))
        assertFalse(
            NetworkResetPolicy.shouldStartCountdown(
                baseState().copy(nowElapsedMs = 10_000L, cooldownUntilElapsedMs = 30_000L)
            )
        )
        assertFalse(
            NetworkResetPolicy.shouldStartCountdown(
                baseState().copy(consecutiveResets = NetworkResetPolicy.MAX_CONSECUTIVE_RESETS)
            )
        )
        assertTrue(
            NetworkResetPolicy.skipReason(
                baseState().copy(consecutiveResets = NetworkResetPolicy.MAX_CONSECUTIVE_RESETS)
            )?.contains("Paused after") == true
        )
    }

    @Test fun matchesAirplaneTileLabelsAcrossLocales() {
        assertTrue(NetworkResetPolicy.isAirplaneTileLabel("Airplane mode"))
        assertTrue(NetworkResetPolicy.isAirplaneTileLabel("Aeroplane mode, Off"))
        assertTrue(NetworkResetPolicy.isAirplaneTileLabel("Flight mode"))
        assertFalse(NetworkResetPolicy.isAirplaneTileLabel("Mobile data"))
        assertFalse(NetworkResetPolicy.isAirplaneTileLabel("Wi-Fi"))
        assertFalse(NetworkResetPolicy.isAirplaneTileLabel(null))
        assertFalse(NetworkResetPolicy.isAirplaneTileLabel(""))
    }
}
