package com.example.myapplication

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

/** [theoretical] = horario programado (no se pudo obtener el tiempo real de Vitrasa). */
data class BusResult(val buses: List<Bus>, val theoretical: Boolean)

/** Paradas de Vitrasa: datos abiertos del Concello de Vigo (ODC-BY), guardados en assets. */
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

/**
 * Palabras equivalentes para buscar: la forma completa, la abreviada y la gallega cuentan como la misma
 * ("avenida" = "avda" = "av", "calle" = "rúa", "plaza" = "praza" = "pza"...). Las paradas usan nombres en gallego.
 */
private val SEARCH_SYNONYMS: Map<String, String> = buildMap {
    fun syn(canon: String, vararg forms: String) { forms.forEach { this[it] = canon }; this[canon] = canon }
    syn("avenida", "avda", "avd", "av", "avenidas")
    syn("rua", "calle", "c/", "cl", "cll", "r/", "ruas", "calles")
    syn("camino", "cmno", "cno")   // "camiño" ya queda como "camino" al quitar la tilde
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
    // Una palabra a medio escribir ("aveni", "call") también vale por la palabra completa a la que lleva
    val alternatives = searchWords(query).map { w ->
        if (w.length < 3) listOf(w)
        else listOf(w) + SEARCH_SYNONYMS.filterKeys { it.startsWith(w) }.values.distinct()
    }
    return stops.filter { stop ->
        if (stop.id.toString() == code) return@filter true
        val name = synchronized(searchNameCache) {
            searchNameCache.getOrPut(stop.id) { " " + searchWords(stop.name).joinToString(" ") }
        }
        // Cada palabra escrita tiene que aparecer en el nombre (en cualquier orden, vale a medio escribir)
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

enum class ThemeMode(val label: String) {
    System("Igual que el sistema"),
    Light("Claro"),
    Dark("Oscuro"),
}

/** Ajustes de la app guardados en el móvil. */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("ajustes", Context.MODE_PRIVATE)

    var themeMode: ThemeMode
        get() = ThemeMode.entries.firstOrNull { it.name == prefs.getString("tema", null) } ?: ThemeMode.System
        set(value) = prefs.edit().putString("tema", value.name).apply()
}


/** Un recorrido de una línea: trazado (lat, lon, distancia) y paradas (id, distancia a lo largo del trazado). */
class RoutePattern(val line: String, val headsign: String, val pts: List<Triple<Double, Double, Int>>, val stops: List<Pair<Int, Int>>)

/** Ruta que se está mostrando en el mapa: el recorrido y la parada desde la que se pidió. */
class ActiveRoute(
    val pattern: RoutePattern,
    val stop: Stop,
    val distAtStop: Int,
    /** Si es un trayecto: parada donde te bajas, distancia a lo largo del trazado, y desde dónde caminas. */
    val destStop: Stop? = null,
    val endDist: Int? = null,
    val walkFrom: Pair<Double, Double>? = null,
    /** Segundo tramo de un trayecto con transbordo. */
    val second: ActiveRoute? = null,
    /** Si te bajas antes del destino: punto (lat, lon) al que andas desde [destStop]. */
    val walkTo: Pair<Double, Double>? = null,
)

private var routesCache: List<RoutePattern>? = null

fun loadRoutes(context: android.content.Context): List<RoutePattern> {
    routesCache?.let { return it }
    val text = context.assets.open("rutas.json").bufferedReader().use { it.readText() }
    // rutas.json, compacto: "p" = ternas seguidas (latitud y longitud en cienmilésimas de grado, metros recorridos),
    // cada una como diferencia con la anterior; "s" = pares seguidos (parada, metros recorridos)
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
    routesCache = list
    return list
}

fun routeKey(s: String) = normalize(s).filter { it.isLetterOrDigit() || it == ' ' }.trim()

private val headsignCache = java.util.concurrent.ConcurrentHashMap<String, Set<String>>()

/**
 * ¿Es [bus], anunciado en la parada [stopId], de este recorrido? Vitrasa y los recorridos no siempre llaman igual al destino
 * ("Samil por Coia" / "COIA - SAMIL por G. BARBON"), así que vale el más parecido de los que pasan por esa parada.
 */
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

/** Busca el recorrido de [bus] que pasa por [stop]: misma línea y la cabecera más parecida al destino que da Vitrasa. */
fun findRoute(context: android.content.Context, stop: Stop, bus: Bus): ActiveRoute? {
    val want = routeKey(bus.route)
    val wantTokens = want.split(' ').filter { it.isNotEmpty() }.toSet()
    var best: ActiveRoute? = null
    var bestScore = -1.0
    for (r in loadRoutes(context)) {
        if (!r.line.equals(bus.line.trim(), ignoreCase = true)) continue
        val idx = r.stops.indexOfFirst { it.first == stop.id }
        if (idx < 0) continue
        val have = routeKey(r.headsign)
        val haveTokens = have.split(' ').filter { it.isNotEmpty() }.toSet()
        val inter = wantTokens.intersect(haveTokens).size.toDouble()
        val union = wantTokens.union(haveTokens).size.toDouble().coerceAtLeast(1.0)
        // coincidencia exacta de destino > parecido de palabras > más paradas por delante
        val score = (if (want == have) 100.0 else 0.0) + 50.0 * inter / union + (r.stops.size - idx) / 1000.0
        if (score > bestScore) { bestScore = score; best = ActiveRoute(r, stop, r.stops[idx].second) }
    }
    return best
}
