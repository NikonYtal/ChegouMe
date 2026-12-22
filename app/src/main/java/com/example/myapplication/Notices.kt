package com.example.myapplication

import android.content.Context
import android.text.Html
import android.util.Xml
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

enum class NoticeKind { Accident, Obstacle, Closed, Works, Info, Bus }

/** Un aviso de tráfico o de Vitrasa. [start] y [end] en milisegundos (0 = no se sabe); [hours]: minutos del día en que se aplica. */
class Notice(
    val id: String, val kind: NoticeKind, val title: String, val place: String, val detail: String, val source: String,
    val lat: Double? = null, val lon: Double? = null, val start: Long = 0, val end: Long = 0, val hours: IntRange? = null,
) {
    /** 0: ahora o más tarde hoy mismo; 1: en los próximos días; 2: ya pasó. */
    fun stage(now: Long): Int {
        if (end in 1 until now) return 2
        if (start > now && !sameDay(start, now)) return 1
        if (hours != null && minuteOfDay(now) > hours.last && sameDay(end, now)) return 2
        return 0
    }
    fun activeNow(now: Long) = stage(now) == 0 && start <= now && (hours == null || minuteOfDay(now) in hours)
}

private val MADRID: TimeZone = TimeZone.getTimeZone("Europe/Madrid")
private fun cal(t: Long) = Calendar.getInstance(MADRID).apply { timeInMillis = t }
private fun minuteOfDay(t: Long) = cal(t).let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) }
fun sameDay(a: Long, b: Long): Boolean {
    val x = cal(a); val y = cal(b)
    return x.get(Calendar.YEAR) == y.get(Calendar.YEAR) && x.get(Calendar.DAY_OF_YEAR) == y.get(Calendar.DAY_OF_YEAR)
}

/** Avisos de tres fuentes públicas: Concello (cortes, una vez al día), DGT (accidentes y carreteras, al momento) y Vitrasa (cambios en las líneas). */
object Notices {
    /** Dónde está el botón y cuánto se ha convertido ya en la lista (0 botón, 1 lista). */
    var buttonAt = androidx.compose.ui.geometry.Rect.Zero
    val morph = androidx.compose.animation.core.Animatable(0f)
    private const val CITY_URL = "https://datos.vigo.org/data/trafico/avisos-trafico-es.geojson"
    private const val ROADS_URL = "https://nap.dgt.es/datex2/v3/dgt/SituationPublication/datex2_v36.xml"
    private const val BUS_URL = "https://www.vitrasa.es/avisos"

    class Feed(val file: String, val keep: Long) {
        var list by mutableStateOf<List<Notice>?>(null)
        var at by mutableLongStateOf(0L)
        var failed by mutableStateOf(false)
        val lock = Mutex()
    }
    val city = Feed("city", 3 * 86_400_000L); val roads = Feed("roads", 30 * 60_000L); val bus = Feed("bus", 7 * 86_400_000L)
    var open by mutableStateOf(false)
    var picked by mutableStateOf<String?>(null)        // aviso desplegado en la lista
    var card by mutableStateOf<String?>(null)          // aviso tocado en el mapa, con su propia tarjeta

    val traffic get() = roads.list.orEmpty() + city.list.orEmpty()

    suspend fun refreshTraffic(roadsAge: Long = 5 * 60_000L) {
        val a = scope.async { load(roads, roadsAge) { fetch(ROADS_URL) { parseRoads(it) } } }
        val b = scope.async { load(city, 30 * 60_000L) { fetch(CITY_URL) { parseCity(it.readBytes().toString(Charsets.UTF_8)) } } }
        a.await(); b.await()
    }
    /** La página de Vitrasa pesa: como mucho, una vez por hora. */
    suspend fun refreshBus() = scope.async { load(bus, 60 * 60_000L) { fetch(BUS_URL) { parseBus(it.readBytes().toString(Charsets.UTF_8)) } } }.await()

    // Las descargas no dependen de ninguna pantalla: salir de una parada no las corta a medias
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val ready = CompletableDeferred<Unit>()
    private var dir: File? = null

    /** Al abrir la app: pone los últimos avisos guardados y pide los nuevos, para que ya estén al entrar en una parada. */
    fun start(context: Context) {
        if (dir != null) return
        val app = context.applicationContext
        dir = app.filesDir
        scope.launch {
            val now = System.currentTimeMillis()
            for (f in listOf(city, roads, bus)) withContext(Dispatchers.IO) { runCatching { read(File(dir, "avisos_${f.file}.json")) }.getOrNull() }
                ?.takeIf { now - it.first in 0..f.keep }?.let { f.list = it.second; f.at = it.first }
            ready.complete(Unit)
            launch { refreshTraffic() }
            launch { refreshBus() }
            withContext(Dispatchers.IO) { loadRoutes(app) }
        }
    }

    private fun save(f: Feed, list: List<Notice>, at: Long) {
        val d = dir ?: return
        val arr = JSONArray()
        for (n in list) arr.put(JSONObject().put("id", n.id).put("k", n.kind.name).put("t", n.title).put("p", n.place).put("d", n.detail).put("s", n.source)
            .put("la", n.lat).put("lo", n.lon).put("a", n.start).put("b", n.end).put("h1", n.hours?.first).put("h2", n.hours?.last))
        val tmp = File(d, "avisos_${f.file}.tmp")
        tmp.writeText(JSONObject().put("at", at).put("list", arr).toString())
        tmp.renameTo(File(d, "avisos_${f.file}.json"))
    }
    private fun read(file: File): Pair<Long, List<Notice>>? {
        if (!file.exists()) return null
        val o = JSONObject(file.readText()); val arr = o.getJSONArray("list")
        return o.getLong("at") to (0 until arr.length()).map { i ->
            val n = arr.getJSONObject(i)
            Notice(n.getString("id"), NoticeKind.valueOf(n.getString("k")), n.getString("t"), n.getString("p"), n.getString("d"), n.getString("s"),
                if (n.has("la")) n.getDouble("la") else null, if (n.has("lo")) n.getDouble("lo") else null, n.getLong("a"), n.getLong("b"),
                if (n.has("h1")) n.getInt("h1")..n.getInt("h2") else null)
        }
    }

    private suspend fun load(f: Feed, age: Long, get: () -> List<Notice>) = f.lock.withLock {
        ready.await()
        if (f.at > 0 && System.currentTimeMillis() - f.at < age) return@withLock
        val r = withContext(Dispatchers.IO) { runCatching(get) }
        r.onSuccess { new ->
            val at = System.currentTimeMillis()
            f.list = new; f.at = at; f.failed = false
            withContext(Dispatchers.IO) { runCatching { save(f, new, at) } }
        }
        r.onFailure {
            android.util.Log.w("VigoBus", "No se pudieron leer los avisos", it); f.failed = true
            if (System.currentTimeMillis() - f.at > 30 * 60_000L && f === roads) f.list = null   // un accidente de hace media hora ya no vale
        }
    }

    private fun <T> fetch(url: String, read: (InputStream) -> T): T {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 6000; c.readTimeout = 15000
        c.setRequestProperty("User-Agent", "vigo-bus-app/0.1")
        try {
            if (c.responseCode != 200) error("$url: ${c.responseCode}")
            return c.inputStream.use(read)
        } finally { c.disconnect() }
    }

    // ---------------------------------------------------------------- Concello de Vigo

    fun parseCity(json: String): List<Notice> {
        val fs = JSONObject(json).getJSONArray("features")
        val day = SimpleDateFormat("dd-MM-yyyy", Locale.US).apply { timeZone = MADRID }
        val out = ArrayList<Notice>()
        for (i in 0 until fs.length()) runCatching {
            val p = fs.getJSONObject(i).getJSONObject("properties")
            val raw = p.getString("titulo").filter { it >= ' ' && it !in '\u007f'..'\u009f' && it != '\u00ad' && it != '\ufffd' }.trim(); val text = plain(p.optString("texto"))
            val start = day.parse(p.getString("data_inicio"))!!.time
            val end = cal(day.parse(p.getString("data_fin"))!!.time).apply { add(Calendar.DAY_OF_YEAR, 1) }.timeInMillis - 1
            val hours = if (p.isNull("ovp_horario")) null else Regex("(\\d{1,2}):(\\d\\d)\\s*a\\s*(\\d{1,2}):(\\d\\d)").find(p.getString("ovp_horario"))?.groupValues
                ?.drop(1)?.map { it.toInt() }?.let { (a, b, c, d) -> a * 60 + b..c * 60 + d }
            val low = raw.lowercase()
            val lane = Regex("carril|carr[ií]s").containsMatchIn(low)
            val closes = Regex("^(cerrad|cierre|pechad|corte)").containsMatchIn(low)
            val kind = when {
                "accidente" in "$low ${text.lowercase()}" -> NoticeKind.Accident
                closes && lane -> NoticeKind.Works
                closes -> NoticeKind.Closed
                else -> NoticeKind.Info
            }
            val street = streetOf(raw)
            val title = when {
                kind == NoticeKind.Accident -> if (lane) "Carril cortado por un accidente" else "Corte por un accidente"
                street == null -> sentence(raw)
                kind == NoticeKind.Works -> "Carril cortado"
                else -> "Calle cortada"
            }
            val place = street ?: if (title != sentence(raw)) sentence(raw) else ""
            // Algunos textos llegan con las tildes rotas ("tr?fico"): mejor no enseñarlos
            val detail = if (Regex("\\p{L}\\?\\p{L}").containsMatchIn(text)) "" else text
            out += Notice("c${p.opt("nexp")}-$i", kind, title, place, detail, "Concello de Vigo", p.getDouble("lat"), p.getDouble("lon"), start, end, hours)
        }
        return out.distinctBy { listOf(it.title, it.place, it.start, it.end, it.hours) }
    }

    /** "Cerrada al tráfico la calle SAN ROQUE(RUA) (VIGO) , ENTRE…" -> "Rúa San Roque, entre…" */
    internal fun streetOf(raw: String): String? {
        val m = Regex("(?i)\\bla calle\\s+(.+)$|\\blas calles(?: del?)?\\s+(.+)$").find(raw)?.let { it.groupValues[1].ifEmpty { it.groupValues[2] } } ?: return null
        val g = Regex("^([^(,]+?)(?=\\s*(?:\\(|,|N[^\\dA-Za-z]{0,3}\\d|\\.?$))\\s*(?:\\(\\s*(\\p{L}+)\\s*\\)?)?\\s*(?:N[^\\dA-Za-z]{0,3}(\\d[\\d_]*))?\\s*(?:\\(([^)]*)\\))?\\s*[,.]?\\s*(.*)$").find(m.trim())?.groupValues ?: return null
        val type = when (g[2].uppercase()) {
            "RUA" -> "Rúa "; "AVDA" -> "Avda. "; "PRAZA", "PLAZA" -> "Praza "; "CAMIÑO", "CAMINO" -> "Camiño "
            "ESTRADA" -> "Estrada "; "TRAVESIA" -> "Travesía "; "BARRO", "BARRIO" -> "Barrio "; else -> ""
        }
        val area = g[4].takeIf { it.isNotBlank() && !it.equals("VIGO", true) }?.let { " (${words(it)})" } ?: ""
        return type + words(g[1]) + (if (g[3].isEmpty()) "" else " " + g[3].replace('_', '-')) + area +
            (if (g[5].isBlank()) "" else ", " + words(g[5]).replaceFirstChar { it.lowercase() })
    }

    private val small = setOf("de", "da", "do", "das", "dos", "del", "la", "las", "los", "el", "y", "e", "a", "o", "entre", "por", "con", "en", "calle", "calles", "hasta", "desde")
    private fun words(s: String) = s.trim().lowercase().split(Regex("\\s+"))
        .mapIndexed { i, w -> if (i > 0 && w in small) w else w.replaceFirstChar { it.uppercase() } }.joinToString(" ")

    /** Si viene casi todo en mayúsculas lo pasa a frase normal, respetando los nombres de carretera (AP9) y de línea (C1). */
    internal fun sentence(s: String): String {
        val letters = s.filter { it.isLetter() }
        if (letters.isEmpty() || letters.count { it.isUpperCase() } * 2 < letters.length) return s.trim()
        return s.trim().split(" ").joinToString(" ") {
            if (it.any(Char::isDigit)) it else if (it.lowercase() in NAMES) it.lowercase().replaceFirstChar { c -> c.uppercase() } else it.lowercase()
        }.replaceFirstChar { it.uppercase() }
    }
    private val NAMES = setOf("vigo", "navidad", "nadal", "nochebuena", "nochevieja", "bagunda", "pablo", "iglesias", "universidad", "stellantis", "samil", "balaídos",
        "cesáreo", "vázquez", "garcía", "barbón", "avd.", "avda.", "gran", "vía", "urzáiz", "castrelos", "florida", "coia", "teis", "navia", "bouzas")

    private fun plain(html: String): String {
        val cut = html.replace(Regex("(?is)<ul>.*"), "")
            .replace(Regex("(?i)se solicita la m\\S*xima colabora\\S+ ciudadan?a\\.?|solicítase a máxima colaboración cidadá\\.?"), "")
        val t = Html.fromHtml(cut, Html.FROM_HTML_MODE_LEGACY).toString().replace(Regex("[ \\t\\u00a0]+"), " ")
            .replace(Regex(" ?\\n ?(\\n ?)+"), "\n").replace(" ,", ",").replace(",,", ",").trim()
        return if (t.length <= 900) t else t.take(900).substringBeforeLast(". ", t.take(900)) + "…"
    }

    // ---------------------------------------------------------------- DGT (DATEX II)

    fun parseRoads(input: InputStream): List<Notice> {
        val x = Xml.newPullParser(); x.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false); x.setInput(input, null)
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
        fun time(s: String?): Long = s?.let { v ->
            val zone = Regex("([+-]\\d\\d:\\d\\d|Z)$").find(v)?.value ?: "Z"
            iso.timeZone = TimeZone.getTimeZone(if (zone == "Z") "GMT" else "GMT$zone")
            runCatching { iso.parse(v.take(19))!!.time }.getOrNull()
        } ?: 0L
        val out = ArrayList<Notice>()
        var rec: HashMap<String, ArrayList<String>>? = null; var id = ""; var tag = ""; val text = StringBuilder()
        var ev = x.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> {
                    tag = x.name.substringAfter(':'); text.setLength(0)
                    if (tag == "situationRecord") { rec = HashMap(); id = x.getAttributeValue(null, "id") ?: "" }
                }
                XmlPullParser.TEXT -> if (rec != null) text.append(x.text)
                XmlPullParser.END_TAG -> {
                    val name = x.name.substringAfter(':'); val r = rec
                    if (r != null && name == tag) r.getOrPut(name) { ArrayList() }.add(text.toString().trim())
                    if (r != null && name == "situationRecord") {
                        if (r["municipality"].orEmpty().contains("Vigo")) road(id, r, ::time)?.let { out += it }
                        rec = null
                    }
                }
            }
            ev = x.next()
        }
        return out.distinctBy { it.title + it.place }
    }

    private fun road(id: String, r: Map<String, List<String>>, time: (String?) -> Long): Notice? {
        fun one(k: String) = r[k]?.firstOrNull()
        val lat = one("latitude")?.toDoubleOrNull() ?: return null
        val lon = one("longitude")?.toDoubleOrNull() ?: return null
        val cause = when (one("causeType")) {
            "accident" -> "Accidente"
            "vehicleObstruction" -> "Vehículo averiado"
            "obstruction" -> "Obstáculo en la calzada"
            "roadMaintenance" -> "Obras"
            "environmentalObstruction" -> when (one("environmentalObstructionType")) {
                "rockfalls" -> "Desprendimiento"; "flooding" -> "Inundación"; "fallenTrees" -> "Árbol caído"; else -> "Calzada obstruida"
            }
            "infrastructureDamageObstruction" -> "Calzada en mal estado"
            "poorEnvironment" -> when (one("poorEnvironmentType")) {
                "snowfall" -> "Nieve"; "rain" -> "Lluvia"; "fog" -> "Niebla"; "frost" -> "Hielo"; "strongWinds" -> "Viento fuerte"; else -> "Mal tiempo"
            }
            "abnormalTraffic" -> "Retenciones"
            "publicEvent" -> "Evento"
            else -> null
        }
        val types = r["roadOrCarriagewayOrLaneManagementType"].orEmpty()
        val shut = types.any { it == "roadClosed" || it == "carriagewayClosures" }
        val effect = when {
            "roadClosed" in types -> "carretera cortada"
            shut -> "calzada cortada"
            "laneClosures" in types -> "carril cortado"
            "singleAlternateLineTraffic" in types -> "paso alterno"
            "narrowLanes" in types -> "carriles estrechos"
            else -> null
        }
        val title = listOfNotNull(cause, effect).joinToString(": ").ifEmpty { "Incidencia" }.replaceFirstChar { it.uppercase() }
        val kind = when {
            shut -> NoticeKind.Closed
            cause == "Accidente" -> NoticeKind.Accident
            cause == "Obras" || effect != null -> NoticeKind.Works
            else -> NoticeKind.Obstacle
        }
        val km = one("kilometerPoint")?.toDoubleOrNull()?.let { ", km " + String.format(Locale("es"), "%.1f", it) } ?: ""
        val way = when (one("tpegDirection")) {
            "northBound" -> "norte"; "southBound" -> "sur"; "eastBound" -> "este"; "westBound" -> "oeste"; "northEastBound" -> "noreste"
            "northWestBound" -> "noroeste"; "southEastBound" -> "sureste"; "southWestBound" -> "suroeste"; else -> null
        }?.let { ", hacia el $it" } ?: ""
        return Notice("d$id", kind, title, (one("roadName") ?: "Carretera") + km + way, "", "DGT", lat, lon, time(one("overallStartTime")), time(one("overallEndTime")))
    }

    // ---------------------------------------------------------------- Vitrasa

    fun parseBus(page: String): List<Notice> {
        val starts = Regex("id=\"aviso(\\d+)\"").findAll(page).toList()
        if (starts.isEmpty() && "AdoAvisos" !in page) error("La página de avisos de Vitrasa ha cambiado")
        return starts.mapIndexedNotNull { i, m ->
            val s = page.substring(m.range.last + 1, starts.getOrNull(i + 1)?.range?.first ?: page.length)
            val title = Regex("(?s)class=\"warning-title\">(.*?)</h4>").find(s)?.groupValues?.get(1) ?: return@mapIndexedNotNull null
            // El cuerpo acaba donde empiezan los documentos adjuntos (o, sin ellos, al cerrarse el aviso)
            val rest = s.substringAfter("</h4>")
            val docs = rest.indexOf("<p style=\"font-weight: bold; font-size: 19px;\"")
            val body = (if (docs >= 0) rest.substring(0, docs) else rest.substringBefore("</div>"))
                .replace(Regex("(?i)</t[dh]>"), " ").replace(Regex("(?i)</tr>"), "<br>")
            Notice("v${m.groupValues[1]}", NoticeKind.Bus, sentence(text(title)), "", text(body), "Vitrasa")
        }
    }

    private fun text(html: String) = Html.fromHtml(html, Html.FROM_HTML_MODE_LEGACY).toString().replace('\u00a0', ' ').lines()
        .map { it.trim().replace(Regex("\\s+"), " ") }.filter { it.any(Char::isLetterOrDigit) }.joinToString("\n")
}
