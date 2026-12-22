package com.example.myapplication

import android.content.Context
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Segundo tramo de un trayecto con transbordo: andar de [TripOption.dest] a [board], esperar y bajar en [dest]. */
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
    /** Si te bajas antes del destino: metros y minutos andando hasta [target] (el destino real). */
    val endWalkM: Int = 0,
    val endWalkMin: Int = 0,
    val target: Stop? = null,
)

/** Resultado del planificador: [options] es la lista a mostrar; [direct] son todos los directos (para enlazarlos con cada bus de la parada). */
class Plan(val options: List<TripOption>, val direct: List<TripOption>)

/** Un trayecto directo (sin transbordo): caminar hasta [board], coger [pattern] y bajar en [dest]. */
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
    /** Minutos que ahorras frente a la parada más cercana (0 si esta ya es la más cercana). */
    val savedMin: Int = 0,
    /** Si te bajas antes del destino (porque el bus da una vuelta larga): andar hasta [target]. */
    val endWalkM: Int = 0,
    val endWalkMin: Int = 0,
    val target: Stop? = null,
) {
    fun withSaving(min: Int) = TripOption(pattern, board, dest, boardDist, destDist, walkMeters, walkMin, busMin, rideMin, theoretical, from, transfer, min, endWalkM, endWalkMin, target)
    val totalMin get() = busMin + rideMin + endWalkMin + (transfer?.let { it.walkMin + it.waitMin + it.rideMin + it.endWalkMin } ?: 0)
    /** Parada de destino del viaje (en un trayecto con transbordo, [dest] es donde te bajas del primer bus). */
    val finalDest get() = target ?: transfer?.let { it.target ?: it.dest } ?: dest
}

private const val WALK_MAX_M = 400.0     // radio para buscar parada de subida
private const val WALK_FAR_M = 900.0     // si cerca no hay nada, se busca hasta aquí
private const val LONG_WAIT_MIN = 30     // espera a partir de la cual compensa buscar más lejos
private const val ALIGHT_MAX_M = 350.0   // vale bajarse en cualquier parada a esta distancia del destino (p. ej. la de la acera de enfrente)
private const val WALK_M_PER_MIN = 75.0   // ~4,5 km/h
private const val WALK_DETOUR = 1.3       // las calles no van en línea recta
private const val BUS_M_PER_MIN = 300.0   // ~18 km/h de media en ciudad
private const val TRANSFER_WALK_M = 300.0   // máximo andando entre las dos paradas del transbordo
private const val TRANSFER_WAIT_MIN = 6      // espera estimada del segundo bus (no hay dato en tiempo real)
private const val AT_STOP_M = 30.0            // a menos de esto, ya estás en la parada
private const val MIN_SAVING_MIN = 5          // solo propongo una parada más lejana si ahorras al menos esto
private const val MAX_BOARD_STOPS = 4     // paradas de subida que se consultan a Vitrasa (no abusar)
private const val MAX_BOARD_LINES = 6     // alguna más si trae una línea que las cercanas no tienen

/** Líneas de empresa (Stellantis/PSA): solo las usan sus trabajadores, no se proponen al público. */
fun isStaffLine(line: String): Boolean {
    val l = line.trim().uppercase()
    return l.startsWith("PSA") || l.startsWith("LZD")
}

private class Alight(val stop: Stop, val dist: Int, val walkM: Int, val walkMin: Int)

/** Paradas del recorrido [p] desde las que se llega andando a [dest]: (posición, metros en línea recta; 0 = la propia parada). */
private fun stopsNear(p: RoutePattern, dest: Stop, byId: Map<Int, Stop>): List<Pair<Int, Double>> {
    val out = ArrayList<Pair<Int, Double>>()
    p.stops.forEachIndexed { k, st ->
        if (st.first == dest.id) { out.add(k to 0.0); return@forEachIndexed }
        val s = byId[st.first] ?: return@forEachIndexed
        if (kotlin.math.abs(s.lat - dest.lat) > 0.004) return@forEachIndexed
        val w = distanceMeters(s.lat, s.lon, dest.lat, dest.lon)
        if (w <= ALIGHT_MAX_M) out.add(k to w)
    }
    return out
}

/**
 * Dónde bajarse para llegar a [dest] subiendo en la parada [fromIdx] del recorrido [p]. [near] son sus paradas cercanas al destino.
 * Si el bus para en el propio destino, allí, salvo que antes dé una vuelta larga y compense bajarse y andar un poco.
 * Si no para en él, donde menos se tarde contando lo que queda a pie.
 */
private fun bestAlight(p: RoutePattern, fromIdx: Int, near: List<Pair<Int, Double>>, dest: Stop, byId: Map<Int, Stop>): Alight? {
    val boardDist = p.stops[fromIdx].second
    val later = near.filter { it.first > fromIdx }
    if (later.isEmpty()) return null
    fun cost(a: Pair<Int, Double>, foot: Double) = (p.stops[a.first].second - boardDist) / BUS_M_PER_MIN + foot * a.second * WALK_DETOUR / WALK_M_PER_MIN
    val exact = later.firstOrNull { it.second == 0.0 }
    val pick = if (exact == null) later.minByOrNull { cost(it, 1.6) }!!
    else later.minByOrNull { cost(it, 1.0) }!!.takeIf { cost(it, 1.0) < cost(exact, 1.0) - 6.0 } ?: exact   // solo me bajo antes si ahorro bastante (6 min)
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

/**
 * Busca cómo llegar a [dest] desde [from] con una sola línea: para cada recorrido que pasa por [dest],
 * la parada de subida más cercana a ti que quede ANTES en el recorrido; consulta los próximos buses de esa
 * parada y se queda con el primero al que da tiempo a llegar andando.
 */
suspend fun planTrips(context: Context, stops: List<Stop>, dest: Stop, from: Pair<Double, Double>): Plan {
    val cache = HashMap<Int, BusResult?>()
    suspend fun buses(stopId: Int): BusResult? = cache.getOrPut(stopId) { try { fetchBuses(context, stopId) } catch (e: Exception) { null } }
    var direct = planDirect(context, stops, dest, from, WALK_MAX_M, ::buses)
    var transfers = planTransfers(context, stops, dest, from, WALK_MAX_M, ::buses)
    // Cerca no hay nada, o lo que hay tarda muchísimo en pasar: mirar también algo más lejos
    if ((direct + transfers).none { it.busMin <= LONG_WAIT_MIN }) {
        direct = (direct + planDirect(context, stops, dest, from, WALK_FAR_M, ::buses, WALK_MAX_M)).distinctBy { it.pattern to it.board.id }
        transfers = transfers + planTransfers(context, stops, dest, from, WALK_FAR_M, ::buses, WALK_MAX_M)
    }
    val bestDirect = direct.minOfOrNull { it.totalMin }
    // Con transbordo solo si no hay directo o si gana claramente (3 min o más).
    val useful = transfers.filter { bestDirect == null || it.totalMin <= bestDirect - 3 }
    val options = (direct + useful).sortedBy { it.totalMin }
        .distinctBy { Triple(it.pattern.line, it.board.id, it.transfer?.pattern?.line) }.take(4)
    return Plan(options, direct)
}

private suspend fun planDirect(
    context: Context, stops: List<Stop>, dest: Stop, from: Pair<Double, Double>, reach: Double,
    buses: suspend (Int) -> BusResult?, beyond: Double = 0.0,
): List<TripOption> {
    val byId = stops.associateBy { it.id }
    class Cand(val pattern: RoutePattern, val board: Stop, val boardDist: Int, val alight: Alight, val walk: Double)
    val cands = ArrayList<Cand>()
    val onFoot = distanceMeters(from.first, from.second, dest.lat, dest.lon)
    for (p in Affects.openRoutes(context, stops)) {
        if (isStaffLine(p.line)) continue
        val near = stopsNear(p, dest, byId)
        if (near.isEmpty()) continue
        for (i in 0 until near.last().first) {
            val s = byId[p.stops[i].first] ?: continue
            val w = distanceMeters(from.first, from.second, s.lat, s.lon)
            // [beyond] > 0: solo las de más allá (segunda búsqueda). Si es 0, vale también la parada donde estás (0 m)
            if (w > reach || (beyond > 0 && w <= beyond)) continue
            val a = bestAlight(p, i, near, dest, byId) ?: continue
            if (w + a.walkM < onFoot) cands.add(Cand(p, s, p.stops[i].second, a, w))   // si hay que andar más que yendo a pie, no sirve
        }
    }
    if (cands.isEmpty()) return emptyList()
    // Paradas de subida a consultar: las más cercanas a ti (pocas, para no abusar de Vitrasa).
    val near = cands.groupBy { it.board.id }.values.sortedBy { it.first().walk }
    val boardIds = near.take(MAX_BOARD_STOPS).map { it.first().board.id }.toMutableSet()
    val lines = near.take(MAX_BOARD_STOPS).flatten().map { it.pattern.line }.toMutableSet()
    for (g in near.drop(MAX_BOARD_STOPS)) if (boardIds.size < MAX_BOARD_LINES && lines.addAll(g.map { it.pattern.line })) boardIds.add(g.first().board.id)
    val optionsByPattern = HashMap<RoutePattern, ArrayList<TripOption>>()
    for (id in boardIds) {
        val res = buses(id) ?: continue
        for (c in cands.filter { it.board.id == id }) {
            // Si ya estás en la parada, vale hasta el bus que está llegando
            val walkMin = if (c.walk < AT_STOP_M) 0 else ceil(c.walk * WALK_DETOUR / WALK_M_PER_MIN).toInt().coerceAtLeast(1)
            val bus = res.buses.filter { isOnPattern(context, c.board.id, it, c.pattern) }
                .sortedBy { it.minutes }.firstOrNull { it.minutes >= walkMin } ?: continue
            val a = c.alight
            val ride = ceil(max(0, a.dist - c.boardDist) / BUS_M_PER_MIN).toInt().coerceAtLeast(2)
            optionsByPattern.getOrPut(c.pattern) { ArrayList() }
                .add(TripOption(c.pattern, c.board, a.stop, c.boardDist, a.dist, c.walk.toInt(), walkMin, bus.minutes, ride, res.theoretical, from,
                    null, 0, a.walkM, a.walkMin, if (a.walkM > 0) dest else null))
        }
    }
    // Por recorrido: la parada más cercana, salvo que otra (algo más lejos) te lleve bastante antes.
    // Nunca una parada que el bus pasa DESPUÉS de la tuya: sería ir andando detrás del mismo bus.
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

/** Trayectos con un transbordo: línea 1 hasta una parada A, andar hasta B (≤300 m) y línea 2 hasta el destino. */
private suspend fun planTransfers(
    context: Context, stops: List<Stop>, dest: Stop, from: Pair<Double, Double>, reach: Double,
    buses: suspend (Int) -> BusResult?, beyond: Double = 0.0,
): List<TripOption> {
    val byId = stops.associateBy { it.id }
    val routes = Affects.openRoutes(context, stops).filter { !isStaffLine(it.line) }
    val cands = withContext(Dispatchers.Default) {
        val k = cos(Math.toRadians(from.first)) * 111320.0
        val xy = HashMap<Int, DoubleArray>(byId.size * 2)
        for (s in stops) xy[s.id] = doubleArrayOf(s.lon * k, s.lat * 110540.0)
        // Recorridos que llegan al destino (con paradas anteriores)
        // Las líneas nocturnas (N1, N4…) no circulan de día: no las propongo como segundo tramo.
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        val night = hour >= 23 || hour < 6
        // De cada uno, dónde bajarse según la parada de subida (en el destino o en una parada vecina)
        val toDest = routes.filter { night || !it.line.startsWith("N") }.mapNotNull { r ->
            val near = stopsNear(r, dest, byId)
            if (near.isEmpty() || near.last().first == 0) null
            else r to List(near.last().first) { b -> bestAlight(r, b, near, dest, byId) }
        }
        val best = HashMap<String, TCand>()
        for (p1 in routes) {
            // parada de subida: la más cercana a ti de este recorrido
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
        best.values.sortedBy { it.score }.take(8)
    }
    val out = ArrayList<TripOption>()
    val boardsUsed = LinkedHashSet<Int>()
    for (c in cands) {
        val boardId = c.p1.stops[c.i].first
        if (boardId !in boardsUsed && boardsUsed.size >= MAX_BOARD_STOPS) continue
        boardsUsed.add(boardId)
        val board = byId[boardId] ?: continue
        val alight = byId[c.p1.stops[c.a].first] ?: continue
        val board2 = byId[c.p2.stops[c.b].first] ?: continue
        val res = buses(boardId) ?: continue
        val walkMin = if (c.walk1 < AT_STOP_M) 0 else ceil(c.walk1 * WALK_DETOUR / WALK_M_PER_MIN).toInt().coerceAtLeast(1)
        val bus = res.buses.filter { isOnPattern(context, boardId, it, c.p1) }
            .sortedBy { it.minutes }.firstOrNull { it.minutes >= walkMin } ?: continue
        val ride1 = ceil(max(0, c.p1.stops[c.a].second - c.p1.stops[c.i].second) / BUS_M_PER_MIN).toInt().coerceAtLeast(2)
        val a2 = c.alight
        val ride2 = ceil(max(0, a2.dist - c.p2.stops[c.b].second) / BUS_M_PER_MIN).toInt().coerceAtLeast(2)
        val walk2 = ceil(c.walkAB * WALK_DETOUR / WALK_M_PER_MIN).toInt()
        val tr = Transfer(c.p2, board2, a2.stop, c.p2.stops[c.b].second, a2.dist, c.walkAB.toInt(), walk2, TRANSFER_WAIT_MIN, ride2,
            a2.walkM, a2.walkMin, if (a2.walkM > 0) dest else null)
        out.add(TripOption(c.p1, board, alight, c.p1.stops[c.i].second, c.p1.stops[c.a].second, c.walk1.toInt(), walkMin, bus.minutes, ride1, res.theoretical, from, tr))
    }
    return out
}
