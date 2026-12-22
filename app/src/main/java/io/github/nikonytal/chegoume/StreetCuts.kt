package io.github.nikonytal.chegoume

import android.content.Context
import org.json.JSONArray
import kotlin.math.sqrt

/**
 * Tramo de calle de un corte: el Concello solo da un punto ("Rúa Esperanto nº 8"); con la red de calles
 * (assets/calles.json) se busca la calle que pasa por ahí y se toma un trozo a cada lado.
 */
object StreetCuts {
    private var ways: List<IntArray>? = null   // lat, lon (en 1e-5 grados) seguidos
    private val cache = HashMap<String, List<Pair<Double, Double>>?>()
    private const val NEAR_M = 25f
    private const val HALF_M = 45f
    private const val MIN_M = 15f

    @Synchronized
    private fun ways(context: Context): List<IntArray> = ways ?: run {
        val arr = JSONArray(context.assets.open("calles.json").bufferedReader().use { it.readText() })
        List(arr.length()) { i ->
            val a = arr.getJSONArray(i); val out = IntArray(a.length() and 1.inv())
            var la = a.getInt(0); var lo = a.getInt(1); out[0] = la; out[1] = lo
            var k = 2
            while (k + 1 < a.length()) { la += a.getInt(k); lo += a.getInt(k + 1); out[k] = la; out[k + 1] = lo; k += 2 }
            out
        }.also { ways = it }
    }

    // Metros por 1e-5 grados en Vigo
    private const val MY = 1.11f
    private const val MX = 0.82f

    /** Palabras que identifican la calle: "Rúa Esperanto 8" -> "esperanto". */
    fun key(place: String): String? {
        val skip = setOf("rua", "avda", "avenida", "praza", "plaza", "camino", "camino", "travesia", "estrada", "calle", "de", "da", "do", "das", "dos", "del", "la", "a", "o", "e", "y", "barrio")
        val w = norm(place.substringBefore(',').substringBefore('(')).split(Regex("[^a-z0-9]+")).filter { it.length > 1 && it !in skip && it.none(Char::isDigit) }
        return w.joinToString(" ").ifBlank { null }
    }
    fun norm(s: String) = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").replace('ñ', 'n')

    /** Tramos con nombre ya encontrados en el mapa: esos no se vuelven a buscar. */
    private val named = HashSet<String>()
    fun needsName(id: String) = synchronized(this) { id !in named }

    /**
     * El tramo cortado (lat, lon), o null si no hay una calle clara junto al punto.
     * [streets]: calles del mapa con el mismo nombre que la del aviso (en 1e-5 grados); si no las hay, la calle más cercana.
     */
    @Synchronized
    fun piece(context: Context, n: Notice, streets: List<IntArray>? = null): List<Pair<Double, Double>>? {
        if (n.id in named) return cache[n.id]
        if (!streets.isNullOrEmpty()) find(n, streets)?.let { named += n.id; cache[n.id] = it; return it }
        return cache.getOrPut(n.id) { find(n, ways(context)) }
    }

    private fun find(n: Notice, lines: List<IntArray>): List<Pair<Double, Double>>? {
        if (n.kind != NoticeKind.Closed || n.lat == null || n.lon == null) return null
        val py = (n.lat * 1e5).toFloat(); val px = (n.lon * 1e5).toFloat()
        var best = NEAR_M * 2.4f; var bw: IntArray? = null; var bAt = 0f
        for (w in lines) {
            var acc = 0f
            var i = 0
            while (i + 3 < w.size) {
                val ay = (w[i] - py) * MY; val ax = (w[i + 1] - px) * MX
                val dy = (w[i + 2] - w[i]) * MY; val dx = (w[i + 3] - w[i + 1]) * MX
                val len = sqrt(dx * dx + dy * dy)
                if (len > 0f) {
                    val t = (-(ax * dx + ay * dy) / (len * len)).coerceIn(0f, 1f)
                    val ex = ax + t * dx; val ey = ay + t * dy
                    val d = sqrt(ex * ex + ey * ey)
                    if (d < best) { best = d; bw = w; bAt = acc + t * len }
                }
                acc += len; i += 2
            }
        }
        val w = bw ?: return null
        if (lines === this.ways && best > NEAR_M) return null
        val from = bAt - HALF_M; val to = bAt + HALF_M
        val out = ArrayList<Pair<Double, Double>>()
        var acc = 0f; var got = 0f
        var i = 0
        while (i + 3 < w.size) {
            val dy = (w[i + 2] - w[i]) * MY; val dx = (w[i + 3] - w[i + 1]) * MX
            val len = sqrt(dx * dx + dy * dy)
            val lo = maxOf(from, acc); val hi = minOf(to, acc + len)
            if (len > 0f && lo < hi) {
                fun at(u: Float): Pair<Double, Double> { val t = (u - acc) / len; return (w[i] + (w[i + 2] - w[i]) * t) / 1e5 to (w[i + 1] + (w[i + 3] - w[i + 1]) * t) / 1e5 }
                if (out.isEmpty()) out += at(lo)
                out += at(hi); got += hi - lo
            }
            acc += len; i += 2
        }
        return if (got >= MIN_M) out else null
    }
}

/** Trozo central de una línea (lat, lon) que crece de 0 a 1 hacia los dos lados. */
fun growFromMiddle(pts: List<Pair<Double, Double>>, f: Float): List<Pair<Double, Double>> {
    if (pts.size < 2 || f >= 1f) return pts
    val kx = Math.cos(Math.toRadians(pts[0].first))
    val seg = DoubleArray(pts.size - 1) { i -> Math.hypot(pts[i + 1].first - pts[i].first, (pts[i + 1].second - pts[i].second) * kx) }
    val total = seg.sum(); val a = total / 2 * (1 - f); val b = total - a
    val out = ArrayList<Pair<Double, Double>>(); var acc = 0.0
    for (i in seg.indices) {
        val lo = maxOf(a, acc); val hi = minOf(b, acc + seg[i])
        if (seg[i] > 0 && lo <= hi) {
            fun at(u: Double): Pair<Double, Double> { val t = (u - acc) / seg[i]; return pts[i].first + (pts[i + 1].first - pts[i].first) * t to pts[i].second + (pts[i + 1].second - pts[i].second) * t }
            if (out.isEmpty()) out += at(lo)
            out += at(hi)
        }
        acc += seg[i]
    }
    return if (out.size >= 2) out else listOf(pts[0], pts[0])
}
