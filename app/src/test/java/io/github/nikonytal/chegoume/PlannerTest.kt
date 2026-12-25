package io.github.nikonytal.chegoume

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlannerTest {
    private fun stop(id: Int, meters: Int) = Stop(id, "Parada $id", 42.23, -8.72 + meters / 82_440.0, emptyList())
    private val stops = listOf(stop(1, 0), stop(2, 1500), stop(3, 3000), stop(4, 3100), stop(5, 4500), stop(6, 6000))
    private fun line(name: String, vararg at: Pair<Int, Int>) = RoutePattern(name, "Centro", emptyList(), at.toList())
    private val here = stops[0].lat to stops[0].lon

    private fun plan(routes: List<RoutePattern>, dest: Int, buses: Map<Int, List<Bus>>, planned: Map<Int, List<Bus>> = emptyMap()) = runBlocking {
        planTrips(routes, stops, stops.first { it.id == dest }, here, { _, b, p -> b.line == p.line }, { planned[it].orEmpty() }) { BusResult(buses[it].orEmpty(), false) }
    }

    @Test fun directTrip() {
        val best = plan(listOf(line("1", 1 to 0, 2 to 1500, 3 to 3000)), 3, mapOf(1 to listOf(Bus("1", "Centro", 4)))).options.single()
        assertEquals(listOf(1, 3, 4, 12, 16), listOf(best.board.id, best.dest.id, best.busMin, best.rideMin, best.totalMin))
        assertNull(best.transfer)
    }

    private val twoLines = listOf(line("1", 1 to 0, 2 to 1500, 3 to 3000), line("2", 4 to 0, 5 to 1400, 6 to 2900))
    private fun transfer(vararg leaves: Int) = plan(twoLines, 6, mapOf(1 to listOf(Bus("1", "Centro", 4))), mapOf(4 to leaves.map { Bus("2", "Centro", it) })).options

    @Test fun oneTransfer() {
        val best = transfer(15, 25, 40).single()
        assertEquals(listOf("1", "2"), listOf(best.pattern.line, best.transfer!!.pattern.line))
        assertEquals(listOf(1, 3, 4, 6), listOf(best.board.id, best.dest.id, best.transfer.board.id, best.finalDest.id))
        assertEquals(listOf(2, 7, 36), listOf(best.transfer.walkMin, best.transfer.waitMin, best.totalMin))
    }

    @Test fun noTransferToABusThatDoesNotRun() {
        assertTrue(transfer().isEmpty())
        assertTrue(transfer(10).isEmpty())
        assertTrue(transfer(600).isEmpty())
    }

    @Test fun goingToMyLocationUsesTheRealOne() {
        val me = Place("Mi ubicación", 0.0, 0.0, me = true); val square = Place("Praza América", 42.22, -8.73); val here = 42.24 to -8.70
        assertEquals((42.22 to -8.73) to here, tripEnds(square, me, here))
        assertEquals(here to (42.22 to -8.73), tripEnds(me, square, here))
        assertNull(tripEnds(square, me, null))
    }

    @Test fun neverBackwards() = assertTrue(plan(listOf(line("1", 3 to 0, 2 to 1500, 1 to 3000)), 3, mapOf(1 to listOf(Bus("1", "Centro", 4)))).options.isEmpty())

    @Test fun cancelledSearchGivesNoAnswer() {
        val r = runCatching {
            runBlocking { planTrips(listOf(line("1", 1 to 0, 3 to 3000)), stops, stops[2], here, { _, _, _ -> true }, { emptyList() }) { throw CancellationException() } }
        }
        assertTrue(r.exceptionOrNull() is CancellationException)
    }

    @Test fun aPointOnTheMapIsReachedOnFootFromTheBusStop() {
        val far = 3260; val point = Stop(-1, "Destino", 42.23, -8.72 + far / 82_440.0, emptyList())
        val o = runBlocking { planTrips(listOf(line("1", 1 to 0, 2 to 1500, 3 to 3000)), stops, point, here, { _, _, _ -> true }, { emptyList() }) { BusResult(listOf(Bus("1", "Centro", 4)), false) } }.options.single()
        assertEquals(3, o.dest.id)
        assertEquals(point, o.target)
        assertTrue(o.endWalkM in 255..265)
    }

    @Test fun aPointFarFromEveryStopStillHasABus() {
        val point = Stop(-1, "Destino", 42.23, -8.72 + 6700 / 82_440.0, emptyList())
        val o = runBlocking { planTrips(listOf(line("1", 1 to 0, 6 to 6000)), stops, point, here, { _, _, _ -> true }, { emptyList() }) { BusResult(listOf(Bus("1", "Centro", 4)), false) } }.options.single()
        assertEquals(6, o.dest.id)
    }

    @Test fun aLineHiddenByTheTenFirstBusesComesFromTheTimetable() {
        val full = (1..10).map { Bus("9", "Praia", it * 2) }
        val best = plan(listOf(line("1", 1 to 0, 3 to 3000)), 3, mapOf(1 to full), mapOf(1 to listOf(5, 26, 50).map { Bus("1", "Centro", it) })).options.single()
        assertEquals(26, best.busMin)
        assertTrue(best.theoretical)
    }

    @Test fun noTimesAtAllIsAnError() {
        assertTrue(runCatching { runBlocking { planTrips(listOf(line("1", 1 to 0, 3 to 3000)), stops, stops[2], here, { _, _, _ -> true }, { emptyList() }) { error("sin red") } } }.isFailure)
    }
}
