package antoine.core

import antoine.core.format.compareVersions
import antoine.core.format.isBeta
import antoine.core.format.timeLeft
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FormatTest {
    @Test
    fun `versions order by number, and a beta comes before its release`() {
        val order = listOf("0.0.9", "0.1.0-beta.1", "0.1.0-beta.2", "0.1.0-beta.10", "0.1.0", "0.1.1", "0.2.0", "1.0.0")
        for (i in order.indices) for (j in order.indices) {
            assertEquals(i.compareTo(j), compareVersions(order[i], order[j]).coerceIn(-1, 1), "${order[i]} vs ${order[j]}")
        }
    }

    @Test
    fun `a beta says so in its version`() {
        assertTrue(isBeta("0.1.0-beta.14"))
        assertFalse(isBeta("0.1.0"))
        assertFalse(isBeta(""))
    }

    @Test
    fun `the time left is rounded up, so it stays calm and never says zero`() {
        assertEquals(3.minutes, timeLeft(0, 1_000, 1_000 / 130.0))
        assertEquals(1.minutes, timeLeft(400, 1_000, 10.0))
        assertEquals(45.seconds, timeLeft(580, 1_000, 10.0))
        assertEquals(5.seconds, timeLeft(999, 1_000, 10.0))
        assertEquals(2.hours + 1.minutes, timeLeft(0, 7_201, 1.0))
    }

    @Test
    fun `there is no time left to tell without a size and a speed, or past a day`() {
        assertNull(timeLeft(10, null, 5.0))
        assertNull(timeLeft(10, 100, null))
        assertNull(timeLeft(10, 100, 0.0))
        assertNull(timeLeft(10, 100, Double.NaN))
        assertNull(timeLeft(100, 100, 5.0))
        assertNull(timeLeft(120, 100, 5.0), "an estimated size can be too small")
        assertNull(timeLeft(0, 1_000_000, 1.0))
    }
}
