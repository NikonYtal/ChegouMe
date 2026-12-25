package io.github.nikonytal.chegoume

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DesignTest {
    private fun bus(line: String, min: Int) = Bus(line, "Centro", min)

    @Test
    fun leavingBusDrivesOffAndTheNextOneKeepsItsPlace() {
        val road = Road()
        road.update(listOf(bus("11", 1), bus("11", 15)), 0f)
        road.update(listOf(bus("11", 14)), 30f)
        assertEquals(listOf(true, false), road.cars.map { it.gone })
        assertEquals(14f, road.cars.last().goal)
        for (i in 0..600) road.step(30f + i * 0.016f, false)
        assertEquals(1, road.cars.size)
        assertTrue(road.cars[0].at in 13f..14.2f)
    }

    @Test
    fun calmRoadPlacesBusesAtOnce() {
        val road = Road()
        road.update(listOf(bus("7", 9)), 0f)
        road.update(listOf(bus("7", 5)), 0f)
        road.step(0f, true)
        assertEquals(5f, road.cars.single().at)
    }

    @Test
    fun everyLineHasAnOfficialColor() {
        val lines = Regex("\"l\":\"([^\"]+)\"").findAll(File("src/main/assets/rutas.json").readText()).map { it.groupValues[1] }.toSet()
        for (l in lines) assertNotNull(l, officialColor(l))
    }

    @Test
    fun inkContrasts() {
        assertEquals(Color.White, inkOn(Color(0xFF77298F)))
        assertEquals(Color(0xFF17181C), inkOn(Color(0xFFFFCC00)))
    }
}
