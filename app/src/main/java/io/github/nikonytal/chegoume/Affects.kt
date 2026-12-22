package io.github.nikonytal.chegoume

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot

/** Lo que le pasa a un bus por culpa de un aviso: [title] en pocas palabras y [text] explicado. */
data class BusAlert(val title: String, val text: String, val source: String)

/** Parada que Vitrasa ha anulado; [line] si solo lo está para una línea. */
data class DeadStop(val id: Int, val line: String?)

/** Cruza los avisos con los recorridos. Ante la duda, no avisa: un aviso falso es peor que ninguno. */
object Affects {
    private const val BUS_M_PER_MIN = 350

    // ---------------------------------------------------------------- Cortes y accidentes con posición

    /**
     * Avisos con posición que tocan el recorrido [p]. [stopDist]: metros de recorrido hasta la parada que se mira; [minutes]: lo que le falta al bus.
     * Estar cerca no basta (puede ser la calle de al lado o un puente): en ciudad debe coincidir el nombre de la calle y en carretera, el sentido.
     */
    fun onRoute(p: RoutePattern, stopDist: Int, minutes: Int, notices: List<Notice>, names: Map<Int, String>, now: Long): List<BusAlert> {
        val out = ArrayList<BusAlert>()
        for (n in notices) {
            if (n.lat == null || n.lon == null || n.kind == NoticeKind.Info || !n.activeNow(now)) continue
            val hit = nearest(p.pts, n.lat, n.lon) ?: continue
            val dgt = n.source == "DGT"
            if (hit.off > (if (dgt) 30.0 else 45.0)) continue
            if (dgt) {
                val way = compass(n.place)
                if (way != null) { if (abs(((hit.bearing - way + 540) % 360) - 180) > 60) continue }
                else if (p.stops.any { abs(it.second - hit.along) < 250 }) continue
            } else {
                val street = streetWords(n.place)
                if (street.isEmpty() || p.stops.none { abs(it.second - hit.along) < 400 && words(names[it.first] ?: "").containsAll(street) }) continue
            }
            val ahead = hit.along - stopDist
            if (ahead < -(minutes * BUS_M_PER_MIN + 300)) continue      // el bus ya lo ha pasado
            val where = p.stops.minByOrNull { abs(it.second - hit.along) }?.let { names[it.first] }
            val cut = n.kind == NoticeKind.Closed
            val what = (if (n.place.isEmpty()) n.title else "${n.title}: ${n.place}") + (if (where == null) "" else ", cerca de la parada $where")
            val effect = when {
                ahead <= 0 && cut -> "Está antes de esta parada: el bus puede desviarse o llegar tarde."
                ahead <= 0 -> "Está antes de esta parada: el bus puede llegar tarde."
                cut -> "Está después de esta parada: el bus puede desviarse a partir de ahí."
                else -> "Está después de esta parada: el resto del viaje puede ir con retraso."
            }
            out += BusAlert(if (cut) "Puede desviarse" else "Puede retrasarse", "$what.\n$effect", n.source)
        }
        return out.distinct()
    }

    private class Hit(val off: Double, val along: Int, val bearing: Double)

    private fun nearest(pts: List<Triple<Double, Double, Int>>, lat: Double, lon: Double): Hit? {
        val k = cos(Math.toRadians(lat)) * 111320.0
        var best: Hit? = null
        for (i in 0 until pts.size - 1) {
            val ax = (pts[i].second - lon) * k; val ay = (pts[i].first - lat) * 110540.0
            val dx = (pts[i + 1].second - lon) * k - ax; val dy = (pts[i + 1].first - lat) * 110540.0 - ay
            val l2 = dx * dx + dy * dy
            if (l2 == 0.0) continue
            val t = (-(ax * dx + ay * dy) / l2).coerceIn(0.0, 1.0)
            val d = hypot(ax + t * dx, ay + t * dy)
            if (best == null || d < best.off)
                best = Hit(d, (pts[i].third + t * (pts[i + 1].third - pts[i].third)).toInt(), (Math.toDegrees(atan2(dx, dy)) + 360) % 360)
        }
        return best
    }

    private val WAYS = listOf("norte", "noreste", "este", "sureste", "sur", "suroeste", "oeste", "noroeste")
    private fun compass(place: String): Double? = WAYS.indexOf(place.substringAfter("hacia el ", "")).takeIf { it >= 0 }?.let { it * 45.0 }

    private val COMMON = setOf("rua", "avda", "avd", "av", "avenida", "calle", "calles", "praza", "plaza", "camino", "estrada", "travesia", "barrio", "barro",
        "de", "da", "do", "das", "dos", "del", "la", "las", "los", "el", "y", "e", "a", "o", "por", "en", "entre")
    private fun words(s: String): Set<String> = normalize(s).split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() && it !in COMMON }
        .map { if (it == "colegio") "colexio" else it }.toSet()
    /** "Avda. Alcalde Gregorio Espino 52, por Morcego": la calle cortada es Morcego. */
    internal fun streetWords(place: String): Set<String> {
        val s = if (", por " in place) place.substringAfter(", por ") else place.substringBefore(",")
        return words(s.replace(Regex("\\([^)]*\\)"), " ")).filter { w -> w.none { it.isDigit() } }.toSet()
    }

    // ---------------------------------------------------------------- Desvíos que anuncia Vitrasa

    private val LINE = Regex("\\bL-?(\\d{1,2}[A-D]?|C\\d[di]?|[AHNU]\\d?)(?![\\wº°])")
    private val LINES = Regex("[Ll][ií]neas?\\s+((?:(?:L-?)?(?:\\d{1,2}[A-D]?|C\\d[di]?|[AHNU]\\d?)(?![\\wº°])(?:\\s*,\\s*|\\s+y\\s+)?)+)")
    internal fun linesIn(s: String): Set<String> =
        (LINE.findAll(s).map { it.groupValues[1] } + LINES.findAll(s).flatMap { m -> m.groupValues[1].split(Regex("\\s*,\\s*|\\s+y\\s+|\\s+")) }.map { it.removePrefix("L").removePrefix("-") })
            .filter { it.isNotEmpty() }.map { it.uppercase() }.toSet()

    private fun isStops(s: String) = s.startsWith("Parada", true)
    private val RESUME = Regex("(?i)^(•\\s*)?(desv[ií]o|direcci[oó]n .*:$|la l[ií]nea|las l[ií]neas|l\\d+[a-d]?:)")
    private val SKIP = Regex("(?i)sin desv[ií]o|recupera|si cortan|excepto l|no circulan")
    private val CHANGE = Regex("(?i)desv[ií]|desde |continuar|comenzar|circular|corte de tr|realizar")

    /** Frases del aviso [n] que hablan de la línea [line] hacia [heads]; [others] son los demás destinos de la línea. */
    fun detour(n: Notice, line: String, heads: String, others: List<String>): String? {
        if (n.kind != NoticeKind.Bus || !Regex("(?i)desv[ií]o|corte (de )?tr[aá]fico").containsMatchIn(n.title + " " + n.detail)) return null
        val me = line.trim().uppercase()
        val paras = ArrayList<String>(); var skipping = false
        for (l in n.detail.lines()) {
            if (isStops(l)) skipping = true else if (RESUME.containsMatchIn(l)) skipping = false
            if (!skipping) paras += l
        }
        val named = paras.flatMap { linesIn(it) }.toSet()
        if (me !in named) return null
        val only = named.size == 1
        var header: String? = null
        val out = ArrayList<String>()
        for (para in paras) {
            if (Regex("(?i)^direcci[oó]n [^:]+:$").matches(para)) { header = para; continue }
            for (s in para.split(Regex("(?<=\\.) (?=(?:Se|La|Las|El|Los) )"))) {
                if (SKIP.containsMatchIn(s) || s.length < 12 || !CHANGE.containsMatchIn(s)) continue
                if (me !in linesIn(s) && !(only && linesIn(s).isEmpty() && s.startsWith("Desde"))) continue
                val way = Regex("(?i)direcci[oó]n ([^():,;]+)|hacia el ([^():,;]+)").find(s)?.let { it.groupValues[1].ifEmpty { it.groupValues[2] } } ?: header?.substringAfter(' ')
                if (way != null && !sameWay(way, heads, others)) continue
                val clean = s.trim().removePrefix("•").trim().replace(Regex("^Desv[ií]o L\\w+\\s*(\\([^)]*\\))?:\\s*"), "")
                out += clean.replaceFirstChar { it.uppercase() }
            }
        }
        return out.distinct().joinToString("\n").ifEmpty { null }
    }

    private val VAGUE = setOf("hospital", "estacion", "tren", "normal", "ruta")
    private fun sameWay(way: String, heads: String, others: List<String>): Boolean {
        val w = words(way).filter { it.length >= 4 && it !in VAGUE }.toSet()
        if (w.isEmpty() || words(heads).any { it in w }) return true
        return others.none { h -> words(h).any { it in w } }      // ningún destino de la línea se llama así: no se puede saber
    }

    /** Todo lo que afecta a [bus], anunciado en [stop]. */
    fun of(context: android.content.Context, stop: Stop, bus: Bus, names: Map<Int, String>, now: Long): List<BusAlert> {
        val route = findRoute(context, stop, bus)
        val heads = loadRoutes(context).filter { it.line.equals(bus.line.trim(), true) }.map { it.headsign }.distinct()
        val bySign = Notices.bus.list.orEmpty().mapNotNull { n ->
            detour(n, bus.line, bus.route + " " + (route?.pattern?.headsign ?: ""), heads)?.let { BusAlert("Va desviado", "$it\nMotivo: ${n.title}.", "Vitrasa") }
        }
        val byPlace = route?.let { onRoute(it.pattern, it.distAtStop, bus.minutes, Notices.traffic, names, now) }.orEmpty()
        return byPlace + bySign
    }

    // ---------------------------------------------------------------- Paradas anuladas

    fun deadStops(n: Notice, names: Map<Int, String>): List<DeadStop> {
        if (n.kind != NoticeKind.Bus) return emptyList()
        val out = ArrayList<DeadStop>()
        Regex("(\\d{2,5}),? permanecer[aá] anulada").findAll(n.detail).forEach { out += DeadStop(it.groupValues[1].toInt(), null) }
        var table = false; var listing = false; var line: String? = null
        val all = n.detail.lines().flatMap { linesIn(it) }.toSet()
        for (l in n.detail.lines()) {
            if (Regex("(?i)^paradas anuladas").containsMatchIn(l)) { table = true; listing = true; line = null }
            else if (isStops(l)) listing = false
            else if (RESUME.containsMatchIn(l) && !Regex("\\d{2,5} \\p{Lu}").containsMatchIn(l) && !l.startsWith("Direcci")) { table = false; listing = false }
            if (!table) continue
            linesIn(l).singleOrNull()?.let { line = it }
            if ("C.P" in l) continue
            val code = Regex("(?:^|\\s)(\\d{2,5}) (?=\\p{Lu})").find(l)?.groupValues?.get(1)?.toInt()
            if (code != null) { if (code in names) out += DeadStop(code, line) }
            else if (listing && l.none { it.isDigit() } && !Regex("(?i)excepto|todas|s[oó]lo").containsMatchIn(l)) {
                for (one in l.replace(Regex("(?i)^paradas anuladas:?"), "").split(Regex(" y |,"))) {
                    val w = words(one); if (w.size < 2) continue
                    names.filterValues { words(it).containsAll(w) }.keys.singleOrNull()?.let { out += DeadStop(it, all.singleOrNull()) }
                }
            }
        }
        return out.distinct()
    }

    fun deadStops(names: Map<Int, String>) = Notices.bus.list.orEmpty().flatMap { deadStops(it, names) }

    /** Recorridos sin las paradas anuladas, para no mandar a nadie a una donde el bus no para. */
    fun openRoutes(context: android.content.Context, stops: List<Stop>): List<RoutePattern> {
        val dead = deadStops(stops.associate { it.id to it.name })
        val all = loadRoutes(context)
        if (dead.isEmpty()) return all
        return all.map { r ->
            val shut = dead.filter { it.line == null || it.line.equals(r.line, true) }.map { it.id }.toSet()
            if (r.stops.none { it.first in shut }) r else RoutePattern(r.line, r.headsign, r.pts, r.stops.filter { it.first !in shut })
        }
    }
}
