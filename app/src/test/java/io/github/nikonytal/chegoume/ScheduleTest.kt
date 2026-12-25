package io.github.nikonytal.chegoume

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class ScheduleTest {
    private val sunday = 1; private val monday = 2
    private val times = intArrayOf(36_000, 0, sunday, 600, 1, monday, 50_400, 2, sunday)
    private val byWeekday = mapOf("0" to setOf(monday), "6" to setOf(sunday))

    private fun at(day: Int, hour: Int, minute: Int, byDate: Map<String, Set<Int>> = emptyMap(), month: Int = Calendar.DECEMBER) = departures(
        times, Calendar.getInstance(TimeZone.getTimeZone("Europe/Madrid")).apply { clear(); set(2026, month, day, hour, minute) },
        1, byDate::get, byWeekday::get,
    )

    @Test fun weekdayWhenTheDateIsMissing() {
        assertEquals(listOf(0 to 60), at(27, 9, 0))
        assertEquals(listOf(1 to 70), at(28, 9, 0))
    }

    @Test fun theDateWins() = assertEquals(listOf(0 to 60), at(28, 9, 0, mapOf("20261228" to setOf(sunday))))

    @Test fun yesterdaysBusAfterMidnight() = assertEquals(listOf(2 to 5), at(28, 0, 5))

    @Test fun passedBusesAreGone() = assertEquals(emptyList<Pair<Int, Int>>(), at(27, 23, 59).filter { it.first == 0 })

    @Test fun theNightTheClockGoesBack() = assertEquals(0 to 690, at(24, 23, 30, month = Calendar.OCTOBER).first())
}
