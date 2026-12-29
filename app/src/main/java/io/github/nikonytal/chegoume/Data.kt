package io.github.nikonytal.chegoume

import android.content.Context
import org.json.JSONArray
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sqrt

data class Stop(
    val id: Int,
    val name: String,
    val lat: Double,
    val lon: Double,
    val lines: List<String>,
)

data class Bus(val line: String, val route: String, val minutes: Int)

data class BusResult(val buses: List<Bus>, val theoretical: Boolean, val at: Long = System.currentTimeMillis(), val stale: Boolean = false) {
    val rough get() = theoretical || stale
}

fun loadStops(context: Context): List<Stop> {
    val raw = context.assets.open("paradas.json").bufferedReader().use { it.readText() }
    val arr = JSONArray(raw)
    return (0 until arr.length()).map { i ->
        val o = arr.getJSONObject(i)
        Stop(
            id = o.getInt("id"),
            name = o.getString("nombre").replace(Regex("\\s+"), " ").trim(),
            lat = o.getDouble("lat"),
            lon = o.getDouble("lon"),
            lines = o.getString("lineas").split(",").map { it.trim() }.filter { it.isNotEmpty() },
        )
    }
}

fun normalize(text: String): String =
    java.text.Normalizer.normalize(text.lowercase(), java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")

private val SEARCH_SYNONYMS: Map<String, String> = buildMap {
    fun syn(canon: String, vararg forms: String) { forms.forEach { this[it] = canon }; this[canon] = canon }
    syn("avenida", "avda", "avd", "av", "avenidas")
    syn("rua", "calle", "c/", "cl", "cll", "r/", "ruas", "calles")
    syn("camino", "cmno", "cno")
    syn("praza", "plaza", "pza", "pz", "pl", "plz", "prza")
    syn("travesia", "trav", "trv", "tr", "travesa")
    syn("estrada", "carretera", "ctra", "crta", "cra", "ctr")
    syn("rolda", "ronda", "rda")
    syn("paseo", "pso")
    syn("glorieta", "rotonda", "gta")
    syn("subida", "sub")
    syn("urbanizacion", "urb")
    syn("doutor", "doctor", "dr", "dtor")
    syn("hospital", "hosp")
    syn("praia", "playa")
    syn("porto", "puerto", "pto")
    syn("ponte", "puente")
    syn("igrexa", "iglesia")
    syn("colexio", "colegio", "cole")
    syn("fronte", "frente", "enfrente")
    syn("santa", "sta")
    syn("santo", "sto")
}

private fun searchWords(text: String): List<String> =
    normalize(text.replace(".", " ")).split(Regex("[\\s,()]+"))
        .filter { it.isNotEmpty() }
        .map { SEARCH_SYNONYMS[it] ?: SEARCH_SYNONYMS[it.removeSuffix("/")] ?: it }

private val searchNameCache = HashMap<Int, String>()

fun searchStops(stops: List<Stop>, query: String): List<Stop> {
    val code = normalize(query.replace(".", "")).trim()
    if (code.isEmpty()) return stops
    val alternatives = searchWords(query).map { w ->
        if (w.length < 3) listOf(w)
        else listOf(w) + SEARCH_SYNONYMS.filterKeys { it.startsWith(w) }.values.distinct()
    }
    return stops.filter { stop ->
        if (stop.id.toString() == code) return@filter true
        val name = synchronized(searchNameCache) {
            searchNameCache.getOrPut(stop.id) { " " + searchWords(stop.name).joinToString(" ") }
        }
        alternatives.all { alts -> alts.any { name.contains(it) } }
    }
}

fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val p = Math.PI / 180
    val a = 0.5 - cos((lat2 - lat1) * p) / 2 +
        cos(lat1 * p) * cos(lat2 * p) * (1 - cos((lon2 - lon1) * p)) / 2
    return 12742000 * asin(sqrt(a))
}

class Favorites(context: Context) {
    private val prefs = context.getSharedPreferences("favoritos", Context.MODE_PRIVATE)

    fun all(): Set<Int> = prefs.getStringSet("ids", emptySet())!!.mapNotNull { it.toIntOrNull() }.toSet()

    fun toggle(id: Int): Set<Int> {
        val current = all().toMutableSet()
        if (!current.add(id)) current.remove(id)
        prefs.edit().putStringSet("ids", current.map { it.toString() }.toSet()).apply()
        return current
    }
}

enum class ThemeMode { System, Light, Dark }

class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("ajustes", Context.MODE_PRIVATE)

    var themeMode: ThemeMode
        get() = ThemeMode.entries.firstOrNull { it.name == prefs.getString("tema", null) } ?: ThemeMode.System
        set(value) = prefs.edit().putString("tema", value.name).apply()

    var look: Design
        get() = Design.entries.firstOrNull { it.name == prefs.getString("diseno", null) } ?: Design.Classic
        set(value) = prefs.edit().putString("diseno", value.name).apply()

    var lettering: Lettering
        get() = Lettering.entries.firstOrNull { it.name == prefs.getString("letra", null) } ?: Lettering.Dots
        set(value) = prefs.edit().putString("letra", value.name).apply()

    var streetFirst: Boolean
        get() = prefs.getBoolean("calle_primero", true)
        set(value) = prefs.edit().putBoolean("calle_primero", value).apply()
}

class RoutePattern(val line: String, val headsign: String, val pts: List<Triple<Double, Double, Int>>, val stops: List<Pair<Int, Int>>)

class ActiveRoute(
    val pattern: RoutePattern,
    val stop: Stop,
    val distAtStop: Int,
    val destStop: Stop? = null,
    val endDist: Int? = null,
    val walkFrom: Pair<Double, Double>? = null,
    val second: ActiveRoute? = null,
    val walkTo: Pair<Double, Double>? = null,
)

@Volatile private var routesCache: List<RoutePattern>? = null

private val routesLock = Any()

fun loadRoutes(context: android.content.Context): List<RoutePattern> = routesCache ?: synchronized(routesLock) { routesCache ?: readRoutes(context).also { routesCache = it } }

private fun readRoutes(context: android.content.Context): List<RoutePattern> {
    val text = context.assets.open("rutas.json").bufferedReader().use { it.readText() }
    val arr = org.json.JSONArray(text)
    val list = ArrayList<RoutePattern>(arr.length())
    for (i in 0 until arr.length()) {
        val o = arr.getJSONObject(i)
        val p = o.getJSONArray("p")
        val pts = ArrayList<Triple<Double, Double, Int>>(p.length() / 3)
        var la = 0; var lo = 0; var dist = 0
        for (j in 0 until p.length() step 3) {
            la += p.getInt(j); lo += p.getInt(j + 1); dist += p.getInt(j + 2)
            pts.add(Triple(la / 1e5, lo / 1e5, dist))
        }
        val s = o.getJSONArray("s")
        val stops = ArrayList<Pair<Int, Int>>(s.length() / 2)
        for (j in 0 until s.length() step 2) stops.add(s.getInt(j) to s.getInt(j + 1))
        list.add(RoutePattern(o.getString("l"), o.getString("h"), pts, stops))
    }
    return list
}

fun routeKey(s: String) = normalize(s).filter { it.isLetterOrDigit() || it == ' ' }.trim()

private val headsignCache = java.util.concurrent.ConcurrentHashMap<String, Set<String>>()

fun isOnPattern(context: android.content.Context, stopId: Int, bus: Bus, pattern: RoutePattern): Boolean {
    val line = bus.line.trim()
    if (!line.equals(pattern.line, ignoreCase = true)) return false
    val mine = routeKey(pattern.headsign)
    if (routeKey(bus.route) == mine) return true
    val best = headsignCache.getOrPut("$stopId|$line|${bus.route}") {
        val scores = loadRoutes(context).filter { r -> r.line.equals(line, ignoreCase = true) && r.stops.any { it.first == stopId } }
            .associate { routeKey(it.headsign) to similarity(bus.route, it.headsign) }
        val top = scores.values.maxOrNull() ?: return@getOrPut emptySet()
        scores.filterValues { it >= top - 1e-9 }.keys
    }
    return mine in best
}

fun findRoute(context: android.content.Context, stop: Stop, bus: Bus): ActiveRoute? {
    var best: ActiveRoute? = null
    var bestScore = -1.0
    for (r in loadRoutes(context)) {
        if (!r.line.equals(bus.line.trim(), ignoreCase = true)) continue
        val idx = r.stops.indexOfFirst { it.first == stop.id }
        if (idx < 0) continue
        val score = similarity(bus.route, r.headsign) + (r.stops.size - idx) / 1000.0
        if (score > bestScore) { bestScore = score; best = ActiveRoute(r, stop, r.stops[idx].second) }
    }
    return best
}
