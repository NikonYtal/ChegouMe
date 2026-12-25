package io.github.nikonytal.chegoume

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BubbleTest {
    @Test fun busesNeverOverlapNorLeaveTheBubble() {
        for (a in 0..90) for (b in a..180) {
            val (x, y) = waySpots(listOf(a, b))
            assertTrue("$a y $b: $x, $y", x >= 60f && y - x >= 55.99f && y <= 156.01f)
        }
    }

    @Test fun closerWhenThereIsLessToWait() {
        assertTrue(waySpots(listOf(3))[0] < waySpots(listOf(12))[0])
        assertEquals(emptyList<Float>(), waySpots(emptyList()))
    }
}
