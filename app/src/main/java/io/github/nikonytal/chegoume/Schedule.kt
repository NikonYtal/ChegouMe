package io.github.nikonytal.chegoume

import android.content.Context
import android.os.SystemClock
import android.util.AtomicFile
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Calendar
import java.util.TimeZone

private const val SCHEDULE_URL = "https://raw.githubusercontent.com/NikonYtal/ChegouMe/horarios/horarios.json"
private const val SCHEDULE_FILE = "horarios.json"
private const val CHECK_MS = 12 * 3_600_000L
private const val RETRY_MS = 10 * 60_000L
private const val MAX_BYTES = 12_000_000
private const val MIN_STOPS = 900
private const val DAY_S = 86_400
private val MONTHS = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")

internal data class Span(val from: String, val to: String) {
    val label: String
        get() {
            fun day(d: String) = d.substring(6).toInt()
            fun month(d: String) = MONTHS[d.substring(4, 6).toInt() - 1]
            val year = to.take(4)
            return if (from.take(6) == to.take(6)) "${day(from)}–${day(to)} ${month(to)} $year" else "${day(from)} ${month(from)} – ${day(to)} ${month(to)} $year"
        }
}

private val SPAN = Regex("^\\{\"from\":\"(\\d{8})\",\"to\":\"(\\d{8})\"")

internal fun spanOf(head: String): Span? = SPAN.find(head)?.let { Span(it.groupValues[1], it.groupValues[2]) }

internal fun dateKey(c: Calendar) = "%04d%02d%02d".format(java.util.Locale.ROOT, c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))

internal fun minutesUntil(dayOffset: Int, sec: Int, nowSec: Int) = Math.floorDiv(dayOffset * DAY_S + sec - nowSec, 60)

internal fun departures(times: IntArray, now: Calendar, limit: Int, byDate: (String) -> Set<Int>?, byWeekday: (String) -> Set<Int>?): List<Pair<Int, Int>> {
    val nowSec = now.get(Calendar.HOUR_OF_DAY) * 3600 + now.get(Calendar.MINUTE) * 60 + now.get(Calendar.SECOND)
    val out = ArrayList<Pair<Int, Int>>()
    for (offset in -1..1) {
        val day = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, offset) }
        val active = byDate(dateKey(day)) ?: byWeekday(((day.get(Calendar.DAY_OF_WEEK) + 5) % 7).toString()) ?: continue
        var sec = 0
        for (k in times.indices step 3) {
            sec += times[k]
            if (times[k + 2] !in active) continue
            val minutes = minutesUntil(offset, sec, nowSec)
            if (minutes >= 0) out += times[k + 1] to minutes
        }
        if (offset >= 0 && out.size >= limit) break
    }
    return out.sortedBy { it.second }.take(limit)
}

object Schedule {
    var label by mutableStateOf("")
        private set
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loaded: JSONObject? = null
    private var tried = -RETRY_MS
    @Volatile private var busy = false

    private fun file(context: Context) = AtomicFile(File(context.filesDir, SCHEDULE_FILE))
    private fun head(input: InputStream): Span? = input.use { s ->
        val b = ByteArray(64); var n = 0
        while (n < b.size) { val r = s.read(b, n, b.size - n); if (r < 0) break; n += r }
        spanOf(String(b, 0, n, Charsets.UTF_8))
    }
    private fun bundled(context: Context) = head(context.assets.open(SCHEDULE_FILE))
    private fun downloaded(context: Context) = try { head(file(context).openRead()) } catch (e: Exception) { null }

    private fun current(context: Context): Pair<Span?, Boolean> {
        val own = bundled(context); val got = downloaded(context)
        return if (got != null && (own == null || got.to >= own.to)) got to true else own to false
    }

    @Synchronized private fun json(context: Context): JSONObject? {
        loaded?.let { return it }
        val read = { s: InputStream -> JSONObject(s.bufferedReader().use { it.readText() }) }
        val fresh = if (current(context).second) try { read(file(context).openRead()) } catch (e: Exception) { null } else null
        return (fresh ?: try { read(context.assets.open(SCHEDULE_FILE)) } catch (e: Exception) { null }).also { loaded = it }
    }

    @Synchronized private fun replace(context: Context, bytes: ByteArray) {
        val f = file(context); val out = f.startWrite()
        try { out.write(bytes); f.finishWrite(out) } catch (e: Exception) { f.failWrite(out); throw e }
        loaded = null
    }

    private fun isGood(bytes: ByteArray, now: Span?): Boolean {
        val text = bytes.toString(Charsets.UTF_8)
        val span = spanOf(text) ?: return false
        if (span.to < span.from || (now != null && span.to < now.to)) return false
        val o = JSONObject(text)
        return o.getJSONObject("stops").length() >= MIN_STOPS && o.getJSONObject("weekdays").length() == 7 &&
            o.getJSONObject("dates").length() > 0 && o.getJSONArray("routes").length() > 0
    }

    fun refresh(context: Context) {
        val app = context.applicationContext
        if (busy) return
        busy = true
        scope.launch {
            try {
                val (span, isDownloaded) = current(app)
                span?.let { label = it.label }
                val prefs = app.getSharedPreferences("horarios", Context.MODE_PRIVATE)
                val now = System.currentTimeMillis()
                if (now - prefs.getLong("at", 0) in 0..CHECK_MS || SystemClock.elapsedRealtime() - tried < RETRY_MS) return@launch
                tried = SystemClock.elapsedRealtime()
                val c = URL(SCHEDULE_URL).openConnection() as HttpURLConnection
                c.connectTimeout = 8000; c.readTimeout = 30000
                c.setRequestProperty("User-Agent", "vigo-bus-app/0.1")
                if (isDownloaded) prefs.getString("etag", null)?.let { c.setRequestProperty("If-None-Match", it) }
                try {
                    when (c.responseCode) {
                        304 -> {}
                        200 -> {
                            val bytes = c.inputStream.use { it.readLimited() }
                            if (!isGood(bytes, span)) error("horarios no válidos")
                            replace(app, bytes)
                            prefs.edit().putString("etag", c.getHeaderField("ETag")).apply()
                            current(app).first?.let { label = it.label }
                        }
                        else -> error("horarios: ${c.responseCode}")
                    }
                    prefs.edit().putLong("at", now).apply()
                } finally { c.disconnect() }
            } catch (e: Exception) {
                Log.w("VigoBus", "No se pudieron renovar los horarios", e)
            } finally { busy = false }
        }
    }

    private fun InputStream.readLimited(): ByteArray {
        val out = java.io.ByteArrayOutputStream(); val b = ByteArray(16384)
        while (true) { val n = read(b); if (n < 0) break; out.write(b, 0, n); if (out.size() > MAX_BYTES) error("horarios demasiado grandes") }
        return out.toByteArray()
    }

    fun buses(context: Context, stop: Int, limit: Int): List<Bus> {
        val sched = json(context) ?: return emptyList()
        val times = sched.getJSONObject("stops").optJSONArray(stop.toString()) ?: return emptyList()
        val routes = sched.getJSONArray("routes")
        val dates = sched.optJSONObject("dates"); val weekdays = sched.getJSONObject("weekdays")
        fun set(a: JSONArray?) = a?.let { (0 until it.length()).mapTo(HashSet()) { i -> it.getInt(i) } }
        val names = HashMap<Int, Pair<String, String>>()
        return departures(IntArray(times.length()) { times.getInt(it) }, Calendar.getInstance(TimeZone.getTimeZone("Europe/Madrid")), limit, { set(dates?.optJSONArray(it)) }, { set(weekdays.optJSONArray(it)) })
            .map { (route, minutes) ->
                val (line, head) = names.getOrPut(route) { routes.getJSONArray(route).let { it.getString(0) to niceName(it.getString(1)) } }
                Bus(line, head, minutes)
            }
    }
}
