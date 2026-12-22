package com.example.myapplication

import android.content.Context
import android.text.Html
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Calendar
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap

/**
 * Tiempos de paso de Vitrasa, consultados directamente desde el móvil (sin servidor intermedio).
 * La página de estimaciones es HTML (ASP.NET WebForms), sin API documentada: si cambia, hay que
 * actualizar este parser. Si Vitrasa no responde, se usa el horario programado (GTFS del Concello).
 */
private const val VITRASA_URL = "http://infobus.vitrasa.es:8002/Default.aspx?parada=%d"
private const val CACHE_MS = 10_000L
private const val LIVE_TIMEOUT_MS = 3_000L
private const val MAX_BUSES = 10
private const val MAX_PAGES = 6

private val SMALL_WORDS = setOf("por", "con", "ao", "aos", "para", "ata", "da", "de", "do", "das", "dos", "e", "a", "o", "fronte", "en", "no", "na")

private class Cached(val at: Long, val result: BusResult)
private val cache = ConcurrentHashMap<Int, Cached>()

/** "RÚA DA PEDRA SEIXA" -> "Rúa da Pedra Seixa" */
fun niceName(text: String): String =
    text.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        .mapIndexed { i, w -> if (i > 0 && w in SMALL_WORDS) w else w.replaceFirstChar { it.uppercase() } }
        .joinToString(" ")

/** Vacía si Vitrasa responde pero esa parada no tiene ahora ningún bus (página sin tabla); null si la página no es la suya. */
internal fun parseVitrasa(page: String): List<Bus>? {
    val clean = page.replace(Regex("(?s)<style.*?</style>|<script.*?</script>"), "")
    val tokens = clean.replace(Regex("<[^>]+>"), "|").split("|")
        .map { Html.fromHtml(it, Html.FROM_HTML_MODE_LEGACY).toString().trim() }
        .filter { it.isNotEmpty() }
    val idx = tokens.indexOf("Min.")
    if (idx < 0) return if (tokens.any { it.startsWith("Hora:") }) emptyList() else null
    val rows = tokens.drop(idx + 1)
    val buses = mutableListOf<Bus>()
    var i = 0
    while (i + 2 < rows.size) {
        val (line, route, minutes) = Triple(rows[i], rows[i + 1], rows[i + 2])
        // Tras los buses Vitrasa añade los números de página ("1", "2"...): no son una fila.
        if (minutes.toIntOrNull() == null || route.toIntOrNull() != null) break
        buses += Bus(line, niceName(route), minutes.toInt())
        i += 3
    }
    return buses
}

private fun hidden(page: String, name: String): String =
    Regex("name=\"$name\"[^>]*value=\"([^\"]*)\"").find(page)?.groupValues?.get(1)
        ?.let { Html.fromHtml(it, Html.FROM_HTML_MODE_LEGACY).toString() } ?: ""

private fun download(stop: Int, post: Map<String, String>? = null): String {
    val conn = URL(VITRASA_URL.format(stop)).openConnection() as HttpURLConnection
    conn.connectTimeout = 3000
    conn.readTimeout = 3000
    conn.setRequestProperty("User-Agent", "vigo-bus-app/0.1")
    try {
        if (post != null) {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            val body = post.entries.joinToString("&") { "${URLEncoder.encode(it.key, "UTF-8")}=${URLEncoder.encode(it.value, "UTF-8")}" }
            conn.outputStream.use { it.write(body.toByteArray()) }
        }
        if (conn.responseCode != 200) error("Vitrasa: ${conn.responseCode}")
        return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    } finally {
        conn.disconnect()
    }
}

/** Vitrasa reparte los buses en páginas: se leen todas y se unen. */
private fun fetchVitrasa(stop: Int): List<Bus>? {
    val first = download(stop)
    val buses = (parseVitrasa(first) ?: return null).toMutableList()
    val pages = Regex("__doPostBack\\('GridView1','Page\\$(\\d+)'\\)").findAll(first)
        .map { it.groupValues[1].toInt() }.toSortedSet()
    for (n in pages.take(MAX_PAGES - 1)) {
        val form = mapOf(
            "__EVENTTARGET" to "GridView1",
            "__EVENTARGUMENT" to "Page\$$n",
            "__VIEWSTATE" to hidden(first, "__VIEWSTATE"),
            "__VIEWSTATEGENERATOR" to hidden(first, "__VIEWSTATEGENERATOR"),
            "__EVENTVALIDATION" to hidden(first, "__EVENTVALIDATION"),
        )
        try {
            parseVitrasa(download(stop, form))?.let { buses += it }
        } catch (e: Exception) {
            break // si falla una página, se devuelven las que ya hay
        }
    }
    return buses.sortedBy { it.minutes }.take(MAX_BUSES)
}

// ---------------------------------------------------------------- horario programado (GTFS)

private var schedule: JSONObject? = null

private fun schedule(context: Context): JSONObject? {
    schedule?.let { return it }
    return synchronized(cache) {
        schedule ?: try {
            JSONObject(context.assets.open("horarios.json").bufferedReader().use { it.readText() }).also { schedule = it }
        } catch (e: Exception) {
            null
        }
    }
}

/**
 * Próximas salidas según el horario programado (no es tiempo real).
 * horarios.json, compacto: "routes" = [línea, destino] y, por parada, ternas seguidas
 * (segundos desde la salida anterior, nº de "routes", servicio), en orden de hora.
 */
internal fun theoreticalBuses(context: Context, stop: Int): List<Bus> {
    val sched = schedule(context) ?: return emptyList()
    val times = sched.getJSONObject("stops").optJSONArray(stop.toString()) ?: return emptyList()
    val routes = sched.getJSONArray("routes")
    val weekdays = sched.getJSONObject("weekdays")
    val now = Calendar.getInstance(TimeZone.getTimeZone("Europe/Madrid"))
    val nowSec = now.get(Calendar.HOUR_OF_DAY) * 3600 + now.get(Calendar.MINUTE) * 60 + now.get(Calendar.SECOND)
    val out = mutableListOf<Bus>()
    for (dayOffset in 0..1) {
        val day = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, dayOffset) }
        val weekday = (day.get(Calendar.DAY_OF_WEEK) + 5) % 7  // lunes = 0
        val activeArr = weekdays.optJSONArray(weekday.toString()) ?: continue
        val active = (0 until activeArr.length()).map { activeArr.getInt(it) }.toHashSet()
        var sec = 0
        for (k in 0 until times.length() step 3) {
            sec += times.getInt(k)
            if (times.getInt(k + 2) !in active) continue
            val minutes = if (dayOffset == 0) (sec - nowSec) / 60 else (86400 - nowSec + sec) / 60
            if (minutes < 0) continue
            val r = routes.getJSONArray(times.getInt(k + 1))
            out += Bus(r.getString(0), niceName(r.getString(1)), minutes)
        }
        if (out.size >= MAX_BUSES) break
    }
    return out.sortedBy { it.minutes }.take(MAX_BUSES)
}

// Si Vitrasa falló hace poco, las demás paradas muestran el horario al instante y una sonda en segundo plano
// comprueba cada 5 s si el servicio ha vuelto.
@Volatile private var liveDown = false
    set(v) { field = v; if (v) liveTimes.value = false }

/** De dónde salen los minutos ahora: true, tiempo real; false, horario guardado; null, aún no se sabe. */
val liveTimes = androidx.compose.runtime.mutableStateOf<Boolean?>(null)
@Volatile private var lastGood = 8820   // última parada con buses en tiempo real (de entrada, una céntrica)
@Volatile private var lastOk = 0L

private fun gotLive(stopId: Int) { lastOk = System.currentTimeMillis(); lastGood = stopId; liveTimes.value = true }

/** Comprueba si hay tiempo real cuando no se sabe, está caído o hace 45 s que nadie pregunta. */
fun recheckLive() { if (liveTimes.value != true || System.currentTimeMillis() - lastOk > 45_000) probeLive(lastGood) }

@Volatile private var probing = false
@Volatile private var lastProbe = 0L
private const val PROBE_MS = 5_000L

private fun probeLive(stopId: Int) {
    val now = System.currentTimeMillis()
    if (probing || now - lastProbe < PROBE_MS) return
    probing = true; lastProbe = now
    kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
        try {
            val r = fetchVitrasa(stopId)
            if (r != null) {
                liveDown = false   // responde; una parada sin buses no significa que esté caído
                if (r.isNotEmpty()) { gotLive(stopId); cache[stopId] = Cached(System.currentTimeMillis(), BusResult(r, theoretical = false)) }
                else if (stopId == lastGood) liveTimes.value = false
            } else liveDown = true
        } catch (e: Exception) { android.util.Log.w("VigoBus", "Vitrasa sigue sin responder", e); liveDown = true } finally { probing = false }
    }
}

/** Tiempos de una parada: Vitrasa en tiempo real; si falla (o ya sabíamos que está caído), el horario programado. */
/** Próximos buses de la parada, sin las líneas de empresa (Stellantis), que el público no puede usar. */
suspend fun fetchBuses(context: Context, stopId: Int): BusResult {
    val r = fetchBusesAll(context, stopId)
    return BusResult(r.buses.filter { !isStaffLine(it.line) }.sortedBy { it.minutes }, r.theoretical)
}

private suspend fun fetchBusesAll(context: Context, stopId: Int): BusResult = withContext(Dispatchers.IO) {
    val now = System.currentTimeMillis()
    cache[stopId]?.let { if (now - it.at < CACHE_MS) return@withContext it.result }
    var live: List<Bus>? = null
    if (liveDown) {
        probeLive(stopId)
    } else {
        // Si Vitrasa no responde en 3 s, se muestra ya el horario programado (la petición se corta sola por sus timeouts).
        live = try {
            val job = kotlinx.coroutines.CoroutineScope(Dispatchers.IO).async { fetchVitrasa(stopId) }
            kotlinx.coroutines.withTimeoutOrNull(LIVE_TIMEOUT_MS) { job.await() }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e   // se cerró la pantalla: no es un fallo de Vitrasa
        } catch (e: Exception) {
            android.util.Log.w("VigoBus", "Vitrasa falló para la parada $stopId", e)
            null
        }
        if (live == null) { liveDown = true; lastProbe = System.currentTimeMillis() }
        else if (live.isNotEmpty()) gotLive(stopId)
    }
    if (live != null && live.isEmpty()) {
        // Sin buses en tiempo real en esta parada: solo aquí se enseña el horario (y si tampoco hay, nada)
        val planned = theoreticalBuses(context.applicationContext, stopId)
        BusResult(planned, theoretical = planned.isNotEmpty()).also { cache[stopId] = Cached(now, it) }
    } else if (live != null) {
        BusResult(live, theoretical = false).also { cache[stopId] = Cached(now, it) }
    } else {
        val fallback = theoreticalBuses(context.applicationContext, stopId)
        if (fallback.isEmpty()) error("Sin datos de Vitrasa ni horario para la parada $stopId")
        BusResult(fallback, theoretical = true)
    }
}

/**
 * Para situar buses: solo la primera página de la parada (los que llegan antes), que basta si alcanza los [upTo] minutos.
 * Devuelve null si Vitrasa no responde.
 */
suspend fun fetchSoonest(context: Context, stopId: Int, upTo: Int): List<Bus>? = withContext(Dispatchers.IO) {
    if (liveDown) return@withContext null
    cache[stopId]?.let { if (System.currentTimeMillis() - it.at < CACHE_MS) return@withContext it.result.buses }
    val page = try { download(stopId) } catch (e: Exception) { return@withContext null }
    val buses = parseVitrasa(page)?.ifEmpty { null } ?: return@withContext null
    val more = page.contains("__doPostBack('GridView1','Page\$")
    if (more && (buses.lastOrNull()?.minutes ?: 0) <= upTo) fetchBuses(context, stopId).takeIf { !it.theoretical }?.buses else buses
}
