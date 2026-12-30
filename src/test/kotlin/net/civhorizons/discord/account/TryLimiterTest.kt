package net.civhorizons.discord.account

import org.junit.jupiter.api.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TestTimeSource

class TryLimiterTest {

    private val time = TestTimeSource()
    private val limiter = TryLimiter(3, 10.minutes, time)

    @Test
    fun `allows a number of tries, then none until the period is over`() {
        repeat(3) { assertTrue(limiter.tryOnce(1)) }
        time += 9.minutes
        repeat(5) { assertFalse(limiter.tryOnce(1)) }
        assertTrue(limiter.tryOnce(2))

        time += 1.minutes
        repeat(3) { assertTrue(limiter.tryOnce(1)) }
        assertFalse(limiter.tryOnce(1))
    }

    @Test
    fun `a try given back can be used again`() {
        repeat(3) { limiter.tryOnce(1) }
        limiter.giveBack(1)
        assertTrue(limiter.tryOnce(1))
        assertFalse(limiter.tryOnce(1))
    }
}
