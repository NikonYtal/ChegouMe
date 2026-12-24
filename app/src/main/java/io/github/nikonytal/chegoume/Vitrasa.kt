package io.github.nikonytal.chegoume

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

private const val VITRASA_URL = "http://infobus.vitrasa.es:8002/Default.aspx?parada=%d"
private const val CACHE_MS = 10_000L
private const val LIVE_TIMEOUT_MS = 3_000L
private const val LIVE_KEEP_MS = 180_000L
private const val MAX_BUSES = 10
private const val MAX_PAGES = 6

private val SMALL_WORDS = setOf("por", "con", "ao", "aos", "para", "ata", "da", "de", "do", "das", "dos", "e", "a", "o", "fronte", "en", "no", "na")

private class Cached(val at: Long, val result: BusResult)
private val cache = ConcurrentHashMap<Int, Cached>()
private val lastLive = ConcurrentHashMap<Int, BusResult>()

internal fun agedLive(r: BusResult, now: Long): BusResult? {
    val age = now - r.at
    if (age !in 0..LIVE_KEEP_MS) return null
    val passed = (age / 60_000).toInt()
    val buses = r.buses.filter { it.minutes > 0 || passed == 0 }
        .map { if (it.minutes == 0) it else it.copy(minutes = (it.minutes - passed).coerceAtLeast(1)) }
    return if (buses.isEmpty()) null else BusResult(buses, theoretical = false, at = r.at, stale = true)
}

private fun keepLive(stopId: Int, buses: List<Bus>, at: Long): BusResult {
    val r = BusResult(buses, theoretical = false, at = at)
    lastLive[stopId] = r; cache[stopId] = Cached(at, r); gotLive(stopId)
    return r
}

fun niceName(text: String): String =
    text.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        .mapIndexed { i, w -> if (i > 0 && w in SMALL_WORDS) w else w.replaceFirstChar { it.uppercase() } }
        .joinToString(" ")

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
            break
        }
    }
    return buses.sortedBy { it.minutes }.take(MAX_BUSES)
}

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
        val weekday = (day.get(Calendar.DAY_OF_WEEK) + 5) % 7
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

@Volatile private var liveDown = false
    set(v) { field = v; if (v) liveTimes.value = false }

val liveTimes = androidx.compose.runtime.mutableStateOf<Boolean?>(null)
@Volatile private var lastGood = 8820
@Volatile private var lastOk = 0L

private fun gotLive(stopId: Int) { lastOk = System.currentTimeMillis(); lastGood = stopId; liveTimes.value = true }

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
                liveDown = false
                if (r.isNotEmpty()) keepLive(stopId, r, now)
                else if (stopId == lastGood) liveTimes.value = false
            } else liveDown = true
        } catch (e: Exception) { android.util.Log.w("VigoBus", "Vitrasa sigue sin responder", e); liveDown = true } finally { probing = false }
    }
}

suspend fun fetchBuses(context: Context, stopId: Int): BusResult {
    val r = fetchBusesAll(context, stopId)
    return r.copy(buses = r.buses.filter { !isStaffLine(it.line) }.sortedBy { it.minutes })
}

private suspend fun fetchBusesAll(context: Context, stopId: Int): BusResult = withContext(Dispatchers.IO) {
    val now = System.currentTimeMillis()
    cache[stopId]?.let { if (now - it.at < CACHE_MS) return@withContext it.result }
    var live: List<Bus>? = null
    if (liveDown) {
        probeLive(stopId)
    } else {
        live = try {
            val job = kotlinx.coroutines.CoroutineScope(Dispatchers.IO).async { fetchVitrasa(stopId)?.also { if (it.isNotEmpty()) { liveDown = false; keepLive(stopId, it, now) } } }
            kotlinx.coroutines.withTimeoutOrNull(LIVE_TIMEOUT_MS) { job.await() }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("VigoBus", "Vitrasa falló para la parada $stopId", e)
            null
        }
        if (live == null) { liveDown = true; lastProbe = System.currentTimeMillis() }
    }
    val kept = if (live.isNullOrEmpty()) lastLive[stopId]?.let { agedLive(it, System.currentTimeMillis()) } else null
    if (kept != null && (live == null || kept.buses.any { it.minutes > 1 })) {
        kept
    } else if (live != null && live.isEmpty()) {
        val planned = theoreticalBuses(context.applicationContext, stopId)
        BusResult(planned, theoretical = planned.isNotEmpty()).also { cache[stopId] = Cached(now, it) }
    } else if (live != null) {
        BusResult(live, theoretical = false, at = now)
    } else {
        val fallback = theoreticalBuses(context.applicationContext, stopId)
        if (fallback.isEmpty()) error("Sin datos de Vitrasa ni horario para la parada $stopId")
        BusResult(fallback, theoretical = true)
    }
}

suspend fun fetchSoonest(context: Context, stopId: Int, upTo: Int): List<Bus>? = withContext(Dispatchers.IO) {
    if (liveDown) return@withContext null
    cache[stopId]?.let { if (System.currentTimeMillis() - it.at < CACHE_MS) return@withContext it.result.buses }
    val page = try { download(stopId) } catch (e: Exception) { return@withContext null }
    val buses = parseVitrasa(page)?.ifEmpty { null } ?: return@withContext null
    val more = page.contains("__doPostBack('GridView1','Page\$")
    if (more && (buses.lastOrNull()?.minutes ?: 0) <= upTo) fetchBuses(context, stopId).takeIf { !it.theoretical }?.buses else buses
}
