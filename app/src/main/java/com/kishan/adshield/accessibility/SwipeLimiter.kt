package com.kishan.adshield.accessibility

/**
 * Safety valve for auto-swiping Shorts ads. A swipe is allowed only if
 *  - at least [minGapMs] passed since the previous one,
 *  - fewer than [maxInShortWindow] happened in the last [shortWindowMs], and
 *  - fewer than [maxInLongWindow] happened in the last [longWindowMs].
 * If a selector ever misfires on every Short, the service backs off after a handful of swipes instead
 * of making Shorts unusable.
 */
class SwipeLimiter(
    private val minGapMs: Long = 1_500L,
    private val maxInShortWindow: Int = 4,
    private val shortWindowMs: Long = 12_000L,
    private val maxInLongWindow: Int = 8,
    private val longWindowMs: Long = 60_000L
) {
    private val times = ArrayDeque<Long>()

    fun tryAcquire(nowMs: Long): Boolean {
        while (times.isNotEmpty() && nowMs - times.first() > longWindowMs) times.removeFirst()
        val last = times.lastOrNull()
        if (last != null && nowMs - last < minGapMs) return false
        if (times.size >= maxInLongWindow) return false
        if (times.count { nowMs - it <= shortWindowMs } >= maxInShortWindow) return false
        times.addLast(nowMs)
        return true
    }

    fun reset() = times.clear()
}
