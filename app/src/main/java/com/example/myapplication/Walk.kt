package com.example.myapplication

import android.content.Context
import org.json.JSONArray
import java.util.PriorityQueue
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Red de calles y peatonales de Vigo (OpenStreetMap, ODbL; assets/calles.json, ver tools/build_streets.py).
 * Se usa para dibujar el tramo a pie siguiendo calles en vez de una línea recta que atraviesa edificios.
 */
private class WalkGraph(context: Context) {
    private var lat = IntArray(1 shl 16)
    private var lon = IntArray(1 shl 16)
    private var n = 0
    private val ids = HashMap<Long, Int>()
    private var ea = IntArray(1 shl 17)
    private var eb = IntArray(1 shl 17)
    private var ne = 0
    // CSR
    private lateinit var start: IntArray
    private lateinit var to: IntArray
    private lateinit var w: FloatArray

    private fun node(la: Int, lo: Int): Int {
        val key = (la.toLong() shl 32) xor (lo.toLong() and 0xffffffffL)
        return ids.getOrPut(key) {
            if (n == lat.size) { lat = lat.copyOf(n * 2); lon = lon.copyOf(n * 2) }
            lat[n] = la; lon[n] = lo; n++
            n - 1
        }
    }

    private fun d(a: Int, b: Int): Float {
        val dy = (lat[a] - lat[b]) * 1.11f
        val dx = (lon[a] - lon[b]) * 0.82f   // cos(42,2°) ≈ 0,74 → ≈ 0,82 m por 1e-5° de longitud
        return sqrt(dy * dy + dx * dx)
    }

    init {
        val text = context.assets.open("calles.json").bufferedReader().use { it.readText() }
        val ways = JSONArray(text)
        for (i in 0 until ways.length()) {
            val a = ways.getJSONArray(i)
            var la = a.getInt(0); var lo = a.getInt(1)
            var prev = node(la, lo)
            var k = 2
            while (k + 1 < a.length()) {
                la += a.getInt(k); lo += a.getInt(k + 1); k += 2
                val cur = node(la, lo)
                if (cur != prev) {
                    if (ne == ea.size) { ea = ea.copyOf(ne * 2); eb = eb.copyOf(ne * 2) }
                    ea[ne] = prev; eb[ne] = cur; ne++
                }
                prev = cur
            }
        }
        start = IntArray(n + 1)
        for (e in 0 until ne) { start[ea[e] + 1]++; start[eb[e] + 1]++ }
        for (i in 0 until n) start[i + 1] += start[i]
        val fill = start.copyOf()
        to = IntArray(ne * 2); w = FloatArray(ne * 2)
        for (e in 0 until ne) {
            val len = d(ea[e], eb[e])
            to[fill[ea[e]]] = eb[e]; w[fill[ea[e]]++] = len
            to[fill[eb[e]]] = ea[e]; w[fill[eb[e]]++] = len
        }
        ids.clear()
    }

    /** Punto [la],[lo] de la calle o acera [edge] (a [t] de su largo) más cercano a un sitio, que queda a [off] metros. */
    private class Snap(val edge: Int, val t: Float, val la: Double, val lo: Double, val off: Float)

    /** Calles y aceras a menos de [radius] metros, cada una por su punto más cercano (no por su esquina). */
    private fun snaps(la: Double, lo: Double, radius: Float): List<Snap> {
        val out = ArrayList<Snap>()
        val ry = radius / 1.11; val rx = radius / 0.82
        for (e in 0 until ne) {
            val a = ea[e]; val b = eb[e]
            if (minOf(lat[a], lat[b]) > la + ry || maxOf(lat[a], lat[b]) < la - ry) continue
            if (minOf(lon[a], lon[b]) > lo + rx || maxOf(lon[a], lon[b]) < lo - rx) continue
            val ay = (lat[a] - la) * 1.11; val ax = (lon[a] - lo) * 0.82
            val dy = (lat[b] - lat[a]) * 1.11; val dx = (lon[b] - lon[a]) * 0.82
            val len2 = dx * dx + dy * dy
            if (len2 <= 0.0) continue
            val t = (-(ax * dx + ay * dy) / len2).coerceIn(0.0, 1.0)
            val off = sqrt((ax + t * dx) * (ax + t * dx) + (ay + t * dy) * (ay + t * dy)).toFloat()
            if (off <= radius) out.add(Snap(e, t.toFloat(), lat[a] + t * (lat[b] - lat[a]), lon[a] + t * (lon[b] - lon[a]), off))
        }
        return out
    }

    private fun near(la: Double, lo: Double): List<Snap> =
        snaps(la, lo, 45f).ifEmpty { listOfNotNull(snaps(la, lo, 200f).minByOrNull { it.off }) }

    /**
     * Camino a pie (lat, lon) de [a] a [b], o null si no hay uno razonable. Se entra y se sale por el punto más
     * conveniente de cualquier calle o acera cercana, cruzando recto si hace falta: una persona no da la vuelta a la rotonda.
     */
    fun path(a: Pair<Double, Double>, b: Pair<Double, Double>): List<Pair<Double, Double>>? {
        val straight = distanceMeters(a.first, a.second, b.first, b.second)
        if (straight < 25) return listOf(a, b)
        val from = near(a.first * 1e5, a.second * 1e5); val goal = near(b.first * 1e5, b.second * 1e5)
        if (from.isEmpty() || goal.isEmpty()) return null
        val dist = HashMap<Int, Float>(); val prev = HashMap<Int, Int>()
        val entry = HashMap<Int, Snap>()
        val exit = HashMap<Int, Pair<Float, Snap>>()
        val q = PriorityQueue<Pair<Int, Float>>(compareBy { it.second })
        var best = Float.MAX_VALUE; var bestNode = -1; var sameStreet: Pair<Snap, Snap>? = null
        for (s in from) {
            val len = d(ea[s.edge], eb[s.edge])
            fun enter(node: Int, along: Float) {
                val c = s.off * OFF_STREET + along
                if (c < (dist[node] ?: Float.MAX_VALUE)) { dist[node] = c; entry[node] = s; q.add(node to c) }
            }
            enter(ea[s.edge], s.t * len); enter(eb[s.edge], (1 - s.t) * len)
            for (g in goal) if (g.edge == s.edge) {
                val c = (s.off + g.off) * OFF_STREET + abs(s.t - g.t) * len
                if (c < best) { best = c; sameStreet = s to g }
            }
        }
        for (g in goal) {
            val len = d(ea[g.edge], eb[g.edge])
            fun leave(node: Int, along: Float) {
                val c = g.off * OFF_STREET + along
                if (c < (exit[node]?.first ?: Float.MAX_VALUE)) exit[node] = c to g
            }
            leave(ea[g.edge], g.t * len); leave(eb[g.edge], (1 - g.t) * len)
        }
        val limit = (straight * 3 + 500).toFloat()
        while (q.isNotEmpty()) {
            val (u, du) = q.poll()!!
            if (du >= best || du > limit) break
            if (du > (dist[u] ?: Float.MAX_VALUE)) continue
            exit[u]?.let { if (du + it.first < best) { best = du + it.first; bestNode = u; sameStreet = null } }
            for (e in start[u] until start[u + 1]) {
                val v = to[e]; val nd = du + w[e]
                if (nd < (dist[v] ?: Float.MAX_VALUE)) { dist[v] = nd; prev[v] = u; q.add(v to nd) }
            }
        }
        val out = ArrayList<Pair<Double, Double>>()
        out.add(a)
        val same = sameStreet
        if (same != null) {
            out.add(same.first.la / 1e5 to same.first.lo / 1e5); out.add(same.second.la / 1e5 to same.second.lo / 1e5)
        } else {
            if (bestNode < 0) return null
            val nodes = ArrayList<Int>()
            var c = bestNode
            while (true) { nodes.add(c); c = prev[c] ?: break }
            nodes.reverse()
            entry[nodes.first()]?.let { out.add(it.la / 1e5 to it.lo / 1e5) }
            nodes.forEach { out.add(lat[it] / 1e5 to lon[it] / 1e5) }
            exit[bestNode]?.second?.let { out.add(it.la / 1e5 to it.lo / 1e5) }
        }
        out.add(b)
        return out
    }
}

/** Cuánto "cuesta" andar fuera de una calle o acera: se prefieren las aceras, pero se permite cruzar recto. */
private const val OFF_STREET = 1.6f

private var graph: WalkGraph? = null

/** Prepara el grafo en segundo plano para que el primer trayecto no se note. */
fun warmWalkGraph(context: Context) {
    if (graph != null) return
    val app = context.applicationContext
    Thread { synchronized(WalkGraph::class.java) { if (graph == null) graph = try { WalkGraph(app) } catch (e: Throwable) { null } } }.start()
}

/** Tramo a pie siguiendo calles; si no se puede calcular, línea recta. */
fun walkPath(context: Context, a: Pair<Double, Double>, b: Pair<Double, Double>): List<Pair<Double, Double>> {
    val g = synchronized(WalkGraph::class.java) {
        graph ?: try { WalkGraph(context.applicationContext).also { graph = it } } catch (e: Throwable) { null }
    } ?: return listOf(a, b)
    return try { g.path(a, b) } catch (e: Exception) { null } ?: listOf(a, b)
}

/** El bus va primero; andando solo se marca de entrada si no hay bus o si ahorra más de 20 minutos. */
fun preferWalk(busMin: Int?, walkMin: Int?): Boolean = walkMin != null && (busMin == null || busMin - walkMin > 20)
