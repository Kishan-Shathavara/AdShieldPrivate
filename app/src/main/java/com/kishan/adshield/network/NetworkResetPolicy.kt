package com.kishan.adshield.network

/**
 * Pure decision logic for Auto reset network (no Android dependencies, fully unit-testable).
 */
object NetworkResetPolicy {
    val DURATION_OPTIONS = listOf(5, 10, 15, 20, 30, 45)
    const val DEFAULT_WAIT_BEFORE_ON_SEC = 10
    const val DEFAULT_AIRPLANE_OFF_DELAY_SEC = 5
    const val MIN_RETRY_COOLDOWN_MS = 30_000L
    const val MAX_CONSECUTIVE_RESETS = 4

    data class Snapshot(
        val featureEnabled: Boolean,
        val isResetting: Boolean,
        val hasCellularInternet: Boolean,
        val hasNonCellularInternet: Boolean,
        val isManualAirplaneModeOn: Boolean,
        val isSimDefinitivelyAbsent: Boolean,
        val nowElapsedMs: Long,
        val cooldownUntilElapsedMs: Long,
        val consecutiveResets: Int = 0
    )

    fun sanitizeDuration(seconds: Int, fallback: Int): Int =
        if (seconds in DURATION_OPTIONS) seconds else fallback

    /** Minimum time to wait after turning Airplane Mode OFF so the cellular radio can re-register. */
    fun nextCooldownMs(waitBeforeOnSec: Int): Long =
        maxOf(MIN_RETRY_COOLDOWN_MS, waitBeforeOnSec * 1_000L)

    /** True when the initial "no network" wait countdown should start. */
    fun shouldStartCountdown(state: Snapshot): Boolean {
        if (!state.featureEnabled) return false
        if (state.isResetting) return false
        if (state.isManualAirplaneModeOn) return false
        if (state.isSimDefinitivelyAbsent) return false
        if (state.hasCellularInternet) return false
        if (state.hasNonCellularInternet) return false
        if (state.consecutiveResets >= MAX_CONSECUTIVE_RESETS) return false
        if (state.nowElapsedMs < state.cooldownUntilElapsedMs) return false
        return true
    }

    /** True when preconditions still hold right as the countdown reaches zero. */
    fun shouldActivateAirplaneMode(state: Snapshot): Boolean = shouldStartCountdown(state)

    /** Human-readable reason explaining why a reset is skipped, or null if eligible. */
    fun skipReason(state: Snapshot): String? = when {
        !state.featureEnabled -> "Disabled"
        state.isManualAirplaneModeOn -> "Airplane Mode already ON (manual)"
        state.isSimDefinitivelyAbsent -> "No SIM card detected"
        state.hasNonCellularInternet -> "Wi-Fi / Ethernet connected"
        state.hasCellularInternet -> "Mobile network connected"
        state.consecutiveResets >= MAX_CONSECUTIVE_RESETS ->
            "Paused after $MAX_CONSECUTIVE_RESETS resets — waiting for signal"
        state.nowElapsedMs < state.cooldownUntilElapsedMs -> {
            val remaining = ((state.cooldownUntilElapsedMs - state.nowElapsedMs) + 999L) / 1_000L
            "Waiting for tower registration (${remaining}s)"
        }
        else -> null
    }

    /** Matches Quick Settings tile labels across Android OEMs and English locales. */
    fun isAirplaneTileLabel(rawLabel: String?): Boolean {
        if (rawLabel.isNullOrBlank()) return false
        val lower = rawLabel.lowercase()
        return lower.contains("airplane") ||
            lower.contains("aeroplane") ||
            lower.contains("flight mode")
    }
}
