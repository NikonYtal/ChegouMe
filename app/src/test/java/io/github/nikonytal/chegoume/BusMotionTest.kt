package io.github.nikonytal.chegoume

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class BusMotionTest {
    private fun sampleMinutes(second: Int): List<Int> {
        val buses = listOf(
            listOf(0 to 2, 30 to 0, 40 to -1),
            listOf(25 to 2, 85 to 1, 135 to 0, 145 to -1),
            listOf(75 to 2, 125 to 1, 190 to 0, 198 to -1),
        )
        val t = second % 200
        return buses.mapNotNull { b -> b.lastOrNull { it.first <= t }?.second?.takeIf { it >= 0 } }.sorted()
    }

    private fun run(fleet: BusFleet, seconds: Int, tick: (Double) -> Unit): Triple<Int, Int, Double> {
        val ids = LinkedHashSet<MovingBus>(); val last = HashMap<MovingBus, Double>(); val stopped = HashSet<MovingBus>(); var far = 0.0
        for (n in 0 until seconds * 30) {
            val t = n / 30.0
            tick(t); fleet.step(t, 1 / 30.0)
            for (b in fleet.buses) if (b.visible) {
                ids.add(b)
                last[b]?.let { assertTrue("salto $t ${b.d - it}", b.d - it in 0.0..1.6) }
                last[b] = b.d; far = maxOf(far, b.d)
                if (b.phase == MovingBus.Phase.Stopped && stopped.add(b)) assertTrue(b.d == fleet.stopAt)
            }
        }
        return Triple(ids.size, stopped.size, far)
    }

    @Test fun testLine() {
        val fleet = BusFleet(700.0, 915.0, 5.0)
        val (all, stopped, far) = run(fleet, 470) { t -> fleet.update(sampleMinutes(t.toInt()), t) }
        assertTrue("$all $stopped $far", all == 8 && stopped in 6..7 && far in 890.0..901.0)
    }

    @Test fun delayedBusIsNotPassed() {
        for (before in listOf(listOf(1, 15), listOf(0, 15), listOf(1), listOf(0))) {
            val fleet = BusFleet(2000.0, 2300.0, 250.0 / 60)
            for (n in 0 until 1200) {
                val t = n / 30.0
                if (n % 450 == 0) fleet.update(if (t < 15) before else before.map { if (it <= 1) 3 else 17 }, t)
                fleet.step(t, 1 / 30.0)
            }
            assertTrue("$before", fleet.buses.size == before.size && fleet.buses.all { it.phase == MovingBus.Phase.Driving && it.listed })
            assertTrue("$before ${fleet.buses[0].announced} ${fleet.buses[0].d}", fleet.buses[0].announced == 3 && fleet.buses[0].d < 1700)
        }
    }

    @Test fun oneMissingAnswerIsNotAnArrival() {
        val fleet = BusFleet(2000.0, 2300.0, 250.0 / 60)
        fleet.update(listOf(2, 14), 0.0); fleet.update(listOf(14), 15.0)
        assertTrue(fleet.buses.size == 2 && fleet.buses[0].phase == MovingBus.Phase.Driving)
        fleet.update(listOf(2, 13), 30.0)
        assertTrue(fleet.buses.size == 2 && fleet.buses[0].phase == MovingBus.Phase.Driving)
    }

    @Test fun realArrivalStillLeaves() {
        val fleet = BusFleet(2000.0, 2300.0, 250.0 / 60)
        fleet.update(listOf(1, 12), 0.0); fleet.update(listOf(0, 12), 15.0); fleet.update(listOf(12), 30.0)
        assertTrue(fleet.buses.size == 2 && !fleet.buses[0].listed && fleet.buses[1].announced == 12)
    }

    @Test fun keptTimes() {
        val r = BusResult(listOf(Bus("A", "X", 0), Bus("B", "X", 2), Bus("C", "X", 9)), false, at = 1_000_000)
        assertTrue(agedLive(r, 1_030_000)!!.buses.map { it.minutes } == listOf(0, 2, 9))
        assertTrue(agedLive(r, 1_130_000)!!.buses.map { it.minutes } == listOf(1, 7))
        assertTrue(agedLive(r, 1_200_000) == null)
        val gone = BusResult(listOf(Bus("A", "X", 1), Bus("B", "X", 8)), false, at = 1_000_000)
        assertTrue(agedLive(gone, 1_170_000)!!.buses.map { it.minutes } == listOf(6))
    }

    @Test fun scheduleDates() {
        assertTrue(spanOf("{\"from\":\"20261225\",\"to\":\"20261231\",\"dates\"")!!.label == "25–31 dic 2026")
        assertTrue(Span("20261228", "20270103").label == "28 dic – 3 ene 2027")
        assertTrue(spanOf("<html>") == null)
        val c = java.util.GregorianCalendar(2027, 0, 5)
        assertTrue(dateKey(c) == "20270105")
    }

    @Test fun stopTitleOrder() {
        val s = Stop(1680, "Avda. de Galicia (Parque)", 0.0, 0.0, emptyList()); val plain = Stop(7, "Rúa Nova", 0.0, 0.0, emptyList())
        assertTrue(stopTitle(s, street = true) == ("Avda. de Galicia" to "Parada 1680 · Parque"))
        assertTrue(stopTitle(s, street = false) == ("Parada 1680" to "Avda. de Galicia · Parque"))
        assertTrue(stopTitle(plain, street = true) == ("Rúa Nova" to "Parada 7"))
    }

    @Test fun lineNumbersFitTheirBadges() {
        assertTrue(dotSize("PSA1", 14f) * 0.84f * 4 <= 38f && dotSize("12B", 14f) * 0.84f * 3 <= 36f)
        assertTrue(dotSize("12B", 11.5f) * 0.84f * 3 <= 36f)
    }

    @Test fun walkLimit() = assertTrue(shortWalk(1) && shortWalk(5) && !shortWalk(6) && !shortWalk(null))

    @Test fun lastMinute() {
        val fleet = BusFleet(2000.0, 2300.0, 250.0 / 60); val out = StringBuilder(); var top = 0.0
        val (_, stopped, _) = run(fleet, 260) { t ->
            val m = when { t < 60 -> listOf(3); t < 120 -> listOf(2); t < 170 -> listOf(1); t < 190 -> listOf(0); else -> emptyList() }
            fleet.update(m, t)
            fleet.buses.firstOrNull()?.let { b ->
                if ((t * 30).toInt() % 300 == 0) out.append("%.0fs %s %s a %.0f m, %.0f km/h\n".format(t, m, b.phase, 2000 - b.d, b.v * 3.6))
                top = maxOf(top, b.v)
                if (t in 130.0..169.0) assertTrue("lejos ${2000 - b.d}", 2000 - b.d < 260)
            }
        }
        java.io.File("build/last.txt").writeText(out.toString())
        assertTrue("$stopped $top", stopped == 1 && top < 16.0)
    }

    @Test fun noStallNoRush() {
        val fleet = BusFleet(3000.0, 3300.0, 250.0 / 60); val out = StringBuilder(); var top = 0.0; var low = 99.0; var acc = 0.0; var before = -1.0
        run(fleet, 235) { t ->
            fleet.update(listOf(when { t < 70 -> 4; t < 130 -> 3; t < 190 -> 2; else -> 1 }), t)
            val b = fleet.buses.first()
            b.fix = if (t < 70) BusFix(1950.0, 0.0, 4.0, 1700.0, 2000.0, 1, t) else BusFix(2700.0, 70.0, 3.0, 2650.0, 2950.0, 1, t)
            if (t > 4 && 3000 - b.d > 100) { top = maxOf(top, b.v); low = minOf(low, b.v) }
            if (before >= 0) acc = maxOf(acc, (b.v - before) * 30); before = b.v
            if ((t * 30).toInt() % 300 == 0) out.append("%.0fs %d min a %.0f m, %.0f km/h\n".format(t, b.announced, 3000 - b.d, b.v * 3.6))
        }
        java.io.File("build/rush.txt").writeText(out.toString())
        assertTrue("$low $top $acc", low > 1.0 && top < 13.95 && acc < 1.9)
    }

    @Test fun locator() = runBlocking {
        val rnd = java.util.Random(7); val out = StringBuilder()
        var sumOld = 0.0; var sumNew = 0.0; var cnt = 0; var worst = 0.0; var queries = 0; var slow = 99.0; var fast = 0.0
        repeat(30) { _ ->
            val stops = ArrayList<Pair<Int, Int>>(); var s = 0
            while (s < 5000) { stops.add(stops.size to s); s += 180 + rnd.nextInt(300) }
            val speed = DoubleArray(s / 100 + 2) { 2.2 + rnd.nextDouble() * 5 }
            val time = DoubleArray(s + 1); for (i in 1..s) time[i] = time[i - 1] + 1 / speed[(i - 1) / 100]
            val target = stops.last { it.second <= 4000 }; val at = target.second
            val starts = listOf(-250.0, 200.0, 500.0)
            fun mins(stop: Int, t: Double) = starts.map { it + time[stop] - t }.filter { it > -5 }.map { Math.round(it / 60 + 0.15).toInt().coerceAtLeast(0) }.sorted()
            var t = 0.0
            val loc = BusLocator(stops, at.toDouble()) { id, _ -> queries++; mins(stops[id].second, t) }
            val fleet = BusFleet(at.toDouble(), s.toDouble(), 250.0 / 60)
            var next = 0.0
            while (t < starts[0] + time[at] - 60) {
                if (t >= next) {
                    next += 15
                    val m = mins(at, t); fleet.update(m, t, 7.0)
                    for ((k, b) in fleet.driving.withIndex()) if (k < 2) { val f = b.fix == null; loc.locate(b, m, k, fleet.cruise) { t }; b.fix?.let { fleet.cruise = fleet.cruise * .7 + it.v * .3 }; if (f) b.place(t, at.toDouble(), fleet.cruise) }
                }
                fleet.step(t, 0.1); t += 0.1
                for (x in fleet.driving) if (!x.waiting(t) && t > 8 && at - x.d > 60) { if (x.d > 60) slow = minOf(slow, x.v); fast = maxOf(fast, x.v) }
                val b = fleet.buses.first()
                if (b.phase == MovingBus.Phase.Driving && t > 1) {
                    val real = time.indexOfFirst { it >= t - starts[0] }.toDouble()
                    val old = at - (mins(at, t)[0]) * 300.0
                    sumOld += abs(old - real); sumNew += abs(b.d - real); worst = maxOf(worst, abs(b.d - real)); cnt++
                }
            }
        }
        java.io.File("build/motion.txt").writeText("antes %.0f m, ahora %.0f m, peor %.0f m, consultas %d en %.0f min, de %.1f a %.1f m/s\n".format(sumOld / cnt, sumNew / cnt, worst, queries, cnt * .1 / 60, slow, fast))
        assertTrue(sumNew * 2 < sumOld)
    }
}
