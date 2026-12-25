package io.github.nikonytal.chegoume

import android.content.Context
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class Transfer(
    val pattern: RoutePattern,
    val board: Stop,
    val dest: Stop,
    val boardDist: Int,
    val destDist: Int,
    val walkM: Int,
    val walkMin: Int,
    val waitMin: Int,
    val rideMin: Int,
    val endWalkM: Int = 0,
    val endWalkMin: Int = 0,
    val target: Stop? = null,
)

class Plan(val options: List<TripOption>, val direct: List<TripOption>)

class TripOption(
    val pattern: RoutePattern,
    val board: Stop,
    val dest: Stop,
    val boardDist: Int,
    val destDist: Int,
    val walkMeters: Int,
    val walkMin: Int,
    val busMin: Int,
    val rideMin: Int,
    val theoretical: Boolean,
    val from: Pair<Double, Double>,
    val transfer: Transfer? = null,
    val savedMin: Int = 0,
    val endWalkM: Int = 0,
    val endWalkMin: Int = 0,
    val target: Stop? = null,
) {
    fun withSaving(min: Int) = TripOption(pattern, board, dest, boardDist, destDist, walkMeters, walkMin, busMin, rideMin, theoretical, from, transfer, min, endWalkM, endWalkMin, target)
    val totalMin get() = busMin + rideMin + endWalkMin + (transfer?.let { it.walkMin + it.waitMin + it.rideMin + it.endWalkMin } ?: 0)
    val finalDest get() = target ?: transfer?.let { it.target ?: it.dest } ?: dest
}

private const val WALK_MAX_M = 400.0
private const val WALK_FAR_M = 900.0
private const val LONG_WAIT_MIN = 30
private const val ALIGHT_MAX_M = 350.0
internal const val BUS_M_PER_MIN = 270.0
private const val TRANSFER_WALK_M = 300.0
private const val TRANSFER_WAIT_MIN = 6
private const val MAX_TRANSFER_WAIT_MIN = 60
private const val MAX_TRANSFERS = 8
private const val AT_STOP_M = 30.0
private const val MIN_SAVING_MIN = 5
private const val MAX_BOARD_STOPS = 4
private const val MAX_BOARD_LINES = 6

fun isStaffLine(line: String): Boolean {
    val l = line.trim().uppercase()
    return l.startsWith("PSA") || l.startsWith("LZD")
}

private class Alight(val stop: Stop, val dist: Int, val walkM: Int, val walkMin: Int)

private fun stopsNear(p: RoutePattern, dest: Stop, byId: Map<Int, Stop>, reach: Double): List<Pair<Int, Double>> {
    val out = ArrayList<Pair<Int, Double>>()
    p.stops.forEachIndexed { k, st ->
        if (st.first == dest.id) { out.add(k to 0.0); return@forEachIndexed }
        val s = byId[st.first] ?: return@forEachIndexed
        if (kotlin.math.abs(s.lat - dest.lat) * 110_000 > reach) return@forEachIndexed
        val w = distanceMeters(s.lat, s.lon, dest.lat, dest.lon)
        if (w <= reach) out.add(k to w)
    }
    return out
}

private fun bestAlight(p: RoutePattern, fromIdx: Int, near: List<Pair<Int, Double>>, dest: Stop, byId: Map<Int, Stop>): Alight? {
    val boardDist = p.stops[fromIdx].second
    val later = near.filter { it.first > fromIdx }
    if (later.isEmpty()) return null
    fun cost(a: Pair<Int, Double>, foot: Double) = (p.stops[a.first].second - boardDist) / BUS_M_PER_MIN + foot * a.second * WALK_DETOUR / WALK_M_PER_MIN
    val exact = later.firstOrNull { it.second == 0.0 }
    val pick = if (exact == null) later.minByOrNull { cost(it, 1.6) }!!
    else later.minByOrNull { cost(it, 1.0) }!!.takeIf { cost(it, 1.0) < cost(exact, 1.0) - 6.0 } ?: exact
    val stop = byId[p.stops[pick.first].first] ?: dest
    val wm = if (stop.id == dest.id) 0 else pick.second.toInt().coerceAtLeast(1)
    return Alight(stop, p.stops[pick.first].second, wm, if (wm == 0) 0 else ceil(wm * WALK_DETOUR / WALK_M_PER_MIN).toInt().coerceAtLeast(1))
}

fun similarity(busRoute: String, headsign: String): Double {
    val a = routeKey(busRoute); val b = routeKey(headsign)
    if (a == b) return 100.0
    val ta = a.split(' ').filter { it.isNotEmpty() }.toSet(); val tb = b.split(' ').filter { it.isNotEmpty() }.toSet()
    return 50.0 * ta.intersect(tb).size / max(1, ta.union(tb).size)
}

suspend fun planTrips(context: Context, stops: List<Stop>, dest: Stop, from: Pair<Double, Double>): Plan = withContext(Dispatchers.Default) {
    planTrips(Affects.openRoutes(context, stops), stops, dest, from, { id, bus, p -> isOnPattern(context, id, bus, p) }, { theoreticalBuses(context, it, Int.MAX_VALUE) }) { fetchBuses(context, it) }
}

internal suspend fun planTrips(
    routes: List<RoutePattern>, stops: List<Stop>, dest: Stop, from: Pair<Double, Double>,
    onPattern: (Int, Bus, RoutePattern) -> Boolean, scheduled: (Int) -> List<Bus>, fetch: suspend (Int) -> BusResult,
): Plan {
    val planned = HashMap<Int, Map<Bus, List<Int>>>()
    fun departures(stopId: Int, p: RoutePattern): List<Int> =
        planned.getOrPut(stopId) { scheduled(stopId).groupBy({ it.copy(minutes = 0) }, { it.minutes }) }
            .filterKeys { onPattern(stopId, it, p) }.values.flatten().sorted()
    val cache = HashMap<Int, BusResult?>()
    suspend fun buses(stopId: Int): BusResult? = cache.getOrPut(stopId) {
        try { fetch(stopId) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { null }
    }
    val endReach = max(ALIGHT_MAX_M, (stops.minOfOrNull { distanceMeters(it.lat, it.lon, dest.lat, dest.lon) } ?: 0.0) + 150)
    var direct = planDirect(routes, stops, dest, from, WALK_MAX_M, endReach, onPattern, ::departures, ::buses)
    var transfers = planTransfers(routes, stops, dest, from, WALK_MAX_M, endReach, onPattern, ::departures, ::buses)
    if ((direct + transfers).none { it.busMin <= LONG_WAIT_MIN }) {
        direct = (direct + planDirect(routes, stops, dest, from, WALK_FAR_M, endReach, onPattern, ::departures, ::buses, WALK_MAX_M)).distinctBy { it.pattern to it.board.id }
        transfers = transfers + planTransfers(routes, stops, dest, from, WALK_FAR_M, endReach, onPattern, ::departures, ::buses, WALK_MAX_M)
    }
    if (direct.isEmpty() && transfers.isEmpty() && cache.isNotEmpty() && cache.values.all { it == null }) error("Ninguna parada ha dado sus tiempos")
    val bestDirect = direct.minOfOrNull { it.totalMin }
    val useful = transfers.filter { bestDirect == null || it.totalMin <= bestDirect - 3 }
    val options = (direct + useful).sortedBy { it.totalMin }
        .distinctBy { Triple(it.pattern.line, it.board.id, it.transfer?.pattern?.line) }.take(4)
    return Plan(options, direct)
}

private fun nextBus(
    res: BusResult, stopId: Int, p: RoutePattern, walkMin: Int,
    onPattern: (Int, Bus, RoutePattern) -> Boolean, departures: (Int, RoutePattern) -> List<Int>,
): Pair<Int, Boolean>? {
    res.buses.filter { it.minutes >= walkMin && onPattern(stopId, it, p) }.minOfOrNull { it.minutes }?.let { return it to res.theoretical }
    val from = max(walkMin, (res.buses.maxOfOrNull { it.minutes } ?: 0) + 1)
    return departures(stopId, p).firstOrNull { it >= from }?.takeIf { it <= from + MAX_TRANSFER_WAIT_MIN }?.let { it to true }
}

private suspend fun planDirect(
    all: List<RoutePattern>, stops: List<Stop>, dest: Stop, from: Pair<Double, Double>, reach: Double, endReach: Double,
    onPattern: (Int, Bus, RoutePattern) -> Boolean, departures: (Int, RoutePattern) -> List<Int>, buses: suspend (Int) -> BusResult?, beyond: Double = 0.0,
): List<TripOption> {
    val byId = stops.associateBy { it.id }
    class Cand(val pattern: RoutePattern, val board: Stop, val boardDist: Int, val alight: Alight, val walk: Double)
    val cands = ArrayList<Cand>()
    val onFoot = distanceMeters(from.first, from.second, dest.lat, dest.lon)
    for (p in all) {
        if (isStaffLine(p.line)) continue
        val near = stopsNear(p, dest, byId, endReach)
        if (near.isEmpty()) continue
        for (i in 0 until near.last().first) {
            val s = byId[p.stops[i].first] ?: continue
            val w = distanceMeters(from.first, from.second, s.lat, s.lon)
            if (w > reach || (beyond > 0 && w <= beyond)) continue
            val a = bestAlight(p, i, near, dest, byId) ?: continue
            if (w + a.walkM < onFoot) cands.add(Cand(p, s, p.stops[i].second, a, w))
        }
    }
    if (cands.isEmpty()) return emptyList()
    val near = cands.groupBy { it.board.id }.values.sortedBy { it.first().walk }
    val boardIds = near.take(MAX_BOARD_STOPS).map { it.first().board.id }.toMutableSet()
    val lines = near.take(MAX_BOARD_STOPS).flatten().map { it.pattern.line }.toMutableSet()
    for (g in near.drop(MAX_BOARD_STOPS)) if (boardIds.size < MAX_BOARD_LINES && lines.addAll(g.map { it.pattern.line })) boardIds.add(g.first().board.id)
    val optionsByPattern = HashMap<RoutePattern, ArrayList<TripOption>>()
    for (id in boardIds) {
        val res = buses(id) ?: continue
        for (c in cands.filter { it.board.id == id }) {
            val walkMin = if (c.walk < AT_STOP_M) 0 else ceil(c.walk * WALK_DETOUR / WALK_M_PER_MIN).toInt().coerceAtLeast(1)
            val (busMin, planned) = nextBus(res, c.board.id, c.pattern, walkMin, onPattern, departures) ?: continue
            val a = c.alight
            val ride = ceil(max(0, a.dist - c.boardDist) / BUS_M_PER_MIN).toInt().coerceAtLeast(2)
            optionsByPattern.getOrPut(c.pattern) { ArrayList() }
                .add(TripOption(c.pattern, c.board, a.stop, c.boardDist, a.dist, c.walk.toInt(), walkMin, busMin, ride, planned, from,
                    null, 0, a.walkM, a.walkMin, if (a.walkM > 0) dest else null))
        }
    }
    val out = ArrayList<TripOption>()
    for (opts in optionsByPattern.values) {
        val nearest = opts.minByOrNull { it.walkMeters } ?: continue
        val best = opts.minByOrNull { it.totalMin } ?: continue
        if (best !== nearest && best.boardDist < nearest.boardDist && best.totalMin <= nearest.totalMin - MIN_SAVING_MIN) {
            out.add(best.withSaving(nearest.totalMin - best.totalMin))
        } else out.add(nearest)
    }
    return out
}

private class TCand(
    val p1: RoutePattern, val i: Int, val a: Int, val p2: RoutePattern, val b: Int, val alight: Alight,
    val walk1: Double, val walkAB: Double, val score: Double,
)

private suspend fun planTransfers(
    all: List<RoutePattern>, stops: List<Stop>, dest: Stop, from: Pair<Double, Double>, reach: Double, endReach: Double,
    onPattern: (Int, Bus, RoutePattern) -> Boolean, departures: (Int, RoutePattern) -> List<Int>, buses: suspend (Int) -> BusResult?, beyond: Double = 0.0,
): List<TripOption> {
    val byId = stops.associateBy { it.id }
    val routes = all.filter { !isStaffLine(it.line) }
    val cands = withContext(Dispatchers.Default) {
        val k = cos(Math.toRadians(from.first)) * 111320.0
        val xy = HashMap<Int, DoubleArray>(byId.size * 2)
        for (s in stops) xy[s.id] = doubleArrayOf(s.lon * k, s.lat * 110540.0)
        val toDest = routes.mapNotNull { r ->
            val near = stopsNear(r, dest, byId, endReach)
            if (near.isEmpty() || near.last().first == 0) null
            else r to List(near.last().first) { b -> bestAlight(r, b, near, dest, byId) }
        }
        val best = HashMap<String, TCand>()
        for (p1 in routes) {
            var i = -1; var w1 = Double.MAX_VALUE
            for ((idx, st) in p1.stops.withIndex()) {
                val s = byId[st.first] ?: continue
                val w = distanceMeters(from.first, from.second, s.lat, s.lon)
                if ((beyond == 0.0 || w > beyond) && w < w1) { w1 = w; i = idx }
            }
            if (i < 0 || w1 > reach || i >= p1.stops.size - 1) continue
            for ((p2, ends) in toDest) {
                if (p2.line == p1.line) continue
                var bestScore = Double.MAX_VALUE; var ba = -1; var bb = -1; var bw = 0.0
                for (a in i + 1 until p1.stops.size) {
                    val pa = xy[p1.stops[a].first] ?: continue
                    for (b in ends.indices) {
                        val end = ends[b] ?: continue
                        val pb = xy[p2.stops[b].first] ?: continue
                        val d = hypot(pa[0] - pb[0], pa[1] - pb[1])
                        if (d > TRANSFER_WALK_M) continue
                        val score = w1 * WALK_DETOUR / WALK_M_PER_MIN +
                            (p1.stops[a].second - p1.stops[i].second) / BUS_M_PER_MIN +
                            d * WALK_DETOUR / WALK_M_PER_MIN + TRANSFER_WAIT_MIN +
                            (end.dist - p2.stops[b].second) / BUS_M_PER_MIN + end.walkMin
                        if (score < bestScore) { bestScore = score; ba = a; bb = b; bw = d }
                    }
                }
                if (ba >= 0) {
                    val key = "${p1.line}|${p2.line}|${p1.stops[i].first}"
                    val c = TCand(p1, i, ba, p2, bb, ends[bb]!!, w1, bw, bestScore)
                    if (best[key] == null || best[key]!!.score > bestScore) best[key] = c
                }
            }
        }
        best.values.sortedBy { it.score }
    }
    val out = ArrayList<TripOption>()
    val boardsUsed = LinkedHashSet<Int>()
    for (c in cands) {
        if (out.size == MAX_TRANSFERS) break
        val boardId = c.p1.stops[c.i].first
        if (boardId !in boardsUsed && boardsUsed.size >= MAX_BOARD_STOPS) continue
        val board = byId[boardId] ?: continue
        val alight = byId[c.p1.stops[c.a].first] ?: continue
        val board2 = byId[c.p2.stops[c.b].first] ?: continue
        val walkMin = if (c.walk1 < AT_STOP_M) 0 else ceil(c.walk1 * WALK_DETOUR / WALK_M_PER_MIN).toInt().coerceAtLeast(1)
        val ride1 = ceil(max(0, c.p1.stops[c.a].second - c.p1.stops[c.i].second) / BUS_M_PER_MIN).toInt().coerceAtLeast(2)
        val walk2 = ceil(c.walkAB * WALK_DETOUR / WALK_M_PER_MIN).toInt()
        val leaves = departures(board2.id, c.p2)
        val soonest = walkMin + ride1 + walk2
        if (leaves.none { it in soonest..soonest + 3 * MAX_TRANSFER_WAIT_MIN }) continue
        boardsUsed.add(boardId)
        val res = buses(boardId) ?: continue
        val (busMin, planned) = nextBus(res, boardId, c.p1, walkMin, onPattern, departures) ?: continue
        val ready = busMin + ride1 + walk2
        val wait = (leaves.firstOrNull { it >= ready } ?: continue) - ready
        if (wait > MAX_TRANSFER_WAIT_MIN) continue
        val a2 = c.alight
        val ride2 = ceil(max(0, a2.dist - c.p2.stops[c.b].second) / BUS_M_PER_MIN).toInt().coerceAtLeast(2)
        val tr = Transfer(c.p2, board2, a2.stop, c.p2.stops[c.b].second, a2.dist, c.walkAB.toInt(), walk2, wait, ride2,
            a2.walkM, a2.walkMin, if (a2.walkM > 0) dest else null)
        out.add(TripOption(c.p1, board, alight, c.p1.stops[c.i].second, c.p1.stops[c.a].second, c.walk1.toInt(), walkMin, busMin, ride1, planned, from, tr))
    }
    return out
}
