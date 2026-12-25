package io.github.nikonytal.chegoume

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.GregorianCalendar
import java.util.TimeZone

class NoticeTest {
    private fun at(day: Int, h: Int, m: Int = 0) = GregorianCalendar(TimeZone.getTimeZone("Europe/Madrid")).apply { clear(); set(2027, 0, day, h, m) }.timeInMillis
    private fun cut(hours: IntRange?, from: Int, to: Int) = Notice("a", NoticeKind.Closed, "", "", "", "", start = at(from, 0), end = at(to + 1, 0) - 1, hours = hours)

    @Test fun nightCut() {
        val n = cut(22 * 60..6 * 60, 10, 12)
        assertEquals(
            listOf(false, false, true, true, false, true, true, false),
            listOf(at(10, 3), at(10, 12), at(10, 23), at(11, 5), at(11, 12), at(11, 22), at(12, 5), at(12, 23)).map(n::activeNow),
        )
        assertEquals(listOf(0, 0, 2, 2), listOf(at(10, 12), at(12, 5), at(12, 7), at(13, 1)).map(n::stage))
    }

    @Test fun oneNightCut() = assertEquals(listOf(false, true), listOf(at(10, 12), at(10, 23)).map(cut(22 * 60..6 * 60, 10, 10)::activeNow))

    @Test fun dayCut() {
        val n = cut(9 * 60..14 * 60, 10, 11)
        assertEquals(listOf(false, true, false, true, false), listOf(at(10, 8), at(10, 9), at(10, 15), at(11, 14), at(11, 15)).map(n::activeNow))
        assertEquals(listOf(0, 2), listOf(at(10, 15), at(11, 15)).map(n::stage))
    }
}
