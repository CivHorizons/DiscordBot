package net.civhorizons.discord.account

import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * Allows each Discord account [limit] tries within [period], counted from its first one.
 */
class TryLimiter(
    private val limit: Int,
    private val period: Duration,
    private val time: TimeSource = TimeSource.Monotonic,
) {
    private class Tries(val end: TimeMark, val count: Int)

    private val tries = ConcurrentHashMap<Long, Tries>()

    /**
     * Count a try by [discordId], if they have one left.
     *
     * @return false if they have none
     */
    fun tryOnce(discordId: Long): Boolean {
        tries.values.removeIf { it.end.hasPassedNow() }
        var allowed = false
        tries.compute(discordId) { _, last ->
            allowed = last == null || last.end.hasPassedNow() || last.count < limit
            when {
                last == null || last.end.hasPassedNow() -> Tries(time.markNow() + period, 1)
                allowed -> Tries(last.end, last.count + 1)
                else -> last
            }
        }
        return allowed
    }

    /**
     * Take back a try by [discordId] that shouldn't count.
     */
    fun giveBack(discordId: Long) {
        tries.computeIfPresent(discordId) { _, last ->
            if (last.count > 1) Tries(last.end, last.count - 1) else null
        }
    }
}
