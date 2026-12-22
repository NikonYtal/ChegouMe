package com.example.myapplication

import android.graphics.Color as AndroidColor
import android.graphics.RectF
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.animation.core.VectorConverter
import android.view.Gravity
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Canvas
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import org.maplibre.geojson.LineString
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.LineLayer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.layout.layout
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.zIndex
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import androidx.lifecycle.LifecycleEventObserver
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import kotlin.math.abs
import kotlin.math.ln

// MapLibre usa teselas de 512 px: su nivel de zoom es 1 menos que el de los mapas de 256 px de antes.
private const val MIN_ZOOM_FOR_STOPS = 12.6   // las paradas empiezan a aparecer aquí (con fundido)
private const val FULL_ZOOM_FOR_STOPS = 13.8  // y se ven del todo a partir de aquí
private const val BUBBLE_ZOOM = 16.7          // con este zoom o más, sale el bocadillo de la parada que tienes en el centro
private const val LOCATE_ZOOM = 16.5          // zoom final de "Mi ubicación"
/** Zoom más amplio para la ubicación automática al abrir la app (se puede acercar con los dedos). */
const val AUTO_LOCATE_ZOOM = 15.4
/** Si no es null, el próximo vuelo a la ubicación usa este zoom (y se borra). */
var locateZoomOverride: Double? = null
var lastLocateZoom: Double? = null
private const val DEFAULT_ZOOM = 13.0
private const val FOCUS_ZOOM = 16.0
private val VIGO = LatLng(42.2406, -8.7207)

private const val STOPS_SOURCE = "vigobus-stops"
private const val STOPS_LAYER = "vigobus-stops-dots"
private const val FOCUS_LAYER = "vigobus-focus"
private const val BUSES_SOURCE = "vigobus-live-buses"
private const val BUSES_LAYER = "vigobus-live-buses-layer"
private const val ICON_LIVE_BUS = "icon-live-bus"
private const val BUSES_DOT_LAYER = "vigobus-live-buses-dot"
/** El usuario ha movido el mapa con el dedo desde que abrió la ruta. */
private var mapTouched = false
private const val BUS_METERS_PER_MIN = 250.0

/** Punto (lat, lon) a [d] metros del inicio del trazado. */
private fun pointAt(pts: List<Triple<Double, Double, Int>>, d: Double): Pair<Double, Double>? {
    if (pts.isEmpty()) return null
    var lo = 0; var hi = pts.size - 1
    while (lo < hi) { val mid = (lo + hi) / 2; if (pts[mid].third < d) lo = mid + 1 else hi = mid }
    if (lo == 0) return pts[0].first to pts[0].second
    val a = pts[lo - 1]; val b = pts[lo]
    val span = (b.third - a.third).coerceAtLeast(1)
    val t = ((d - a.third) / span).coerceIn(0.0, 1.0)
    return (a.first + (b.first - a.first) * t) to (a.second + (b.second - a.second) * t)
}
private val roundedCache = java.util.IdentityHashMap<RoutePattern, List<Triple<Double, Double, Int>>>()

/** Trazado con las esquinas muy ligeramente redondeadas (media en ±8 m cada 4 m); los extremos se quedan como están. */
private fun roundedPts(p: RoutePattern): List<Triple<Double, Double, Int>> = synchronized(roundedCache) {
    roundedCache.getOrPut(p) {
        val src = p.pts
        if (src.size < 3) return@getOrPut src
        val total = src.last().third
        if (total < 30) return@getOrPut src
        val out = ArrayList<Triple<Double, Double, Int>>(total / 4 + 2)
        var d = 0
        while (d < total) {
            val w = minOf(8.0, d.toDouble(), (total - d).toDouble())
            var sa = 0.0; var so = 0.0; var n = 0
            var k = -w
            while (k <= w + 1e-9) { pointAt(src, d + k)?.let { sa += it.first; so += it.second; n++ }; k += 2.0 }
            if (n == 0) out.add(src[0]) else out.add(Triple(sa / n, so / n, d))
            d += 4
        }
        out.add(src.last())
        out
    }
}

private const val ICON_STOP = "icon-bus-stop"
private const val ICON_FOCUS = "icon-bus-focus"
private const val ROUTE_SOURCE = "vigobus-route"
private const val ROUTE_STOPS_SOURCE = "vigobus-route-stops"
private const val ROUTE_CASING = "vigobus-route-casing"
private const val ROUTE_PAST = "vigobus-route-past"
private const val ROUTE_AHEAD = "vigobus-route-ahead"
private const val ROUTE_WALK = "vigobus-route-walk"
private const val ROUTE_STOPS_LAYER = "vigobus-route-stops-dots"
private const val NOTICES_SOURCE = "vigobus-notices"
private const val NOTICES_LAYER = "vigobus-notices-layer"
private const val CUTS_SOURCE = "vigobus-cuts"
private const val CUTS_GLOW = "vigobus-cuts-glow"
private const val CUTS_LINE = "vigobus-cuts-line"
private const val CUTS_LABEL = "vigobus-cuts-label"
private const val USER_SOURCE = "vigobus-user"
// Paradas que caen y ondas de "Mi ubicación": las pinta el propio mapa, así van siempre pegadas a su sitio
private const val RAIN_SOURCE = "vigobus-rain"
// Paradas ya caídas: la capa azul normal solo enseña estas (las demás caen al verse por primera vez)
private const val LANDED_SOURCE = "vigobus-stops-landed"
private const val RAIN_LAYER = "vigobus-rain-stops"
private const val RAIN_SHADOW_LAYER = "vigobus-rain-shadow"
private const val PULSE_SOURCE = "vigobus-pulse"
private const val PULSE_LAYER = "vigobus-pulse-rings"
private const val USER_LAYER = "vigobus-user-dot"
private const val ICON_USER_DOT = "icon-user-dot"
private const val ICON_USER_ARROW = "icon-user-arrow"

/** Hacia dónde mira el móvil, en grados desde el norte (NaN mientras no hay brújula). */
private val userHeading = androidx.compose.runtime.mutableFloatStateOf(Float.NaN)

/** Tu ubicación: círculo verde con borde blanco y, si hay brújula, una flecha blanca que apunta hacia donde miras. */
private fun userIcon(sizePx: Float, arrow: Boolean): android.graphics.Bitmap {
    val s = sizePx.toInt().coerceAtLeast(8)
    val bmp = android.graphics.Bitmap.createBitmap(s, s, android.graphics.Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    val r = s / 2f
    p.color = AndroidColor.WHITE
    c.drawCircle(r, r, r, p)
    p.color = AndroidColor.parseColor("#2E9E5B")
    c.drawCircle(r, r, r * 0.80f, p)
    if (arrow) {
        p.color = AndroidColor.WHITE
        val path = android.graphics.Path().apply {
            moveTo(r, r * 0.30f)              // punta
            lineTo(r + r * 0.42f, r * 1.50f)
            lineTo(r, r * 1.18f)
            lineTo(r - r * 0.42f, r * 1.50f)
            close()
        }
        c.drawPath(path, p)
    } else {
        p.color = AndroidColor.WHITE
        c.drawCircle(r, r, r * 0.28f, p)
    }
    return bmp
}

/** Mapa de calles (OpenStreetMap, vectorial vía OpenFreeMap) con las paradas visibles al acercar. */
@Composable
fun StopMap(
    stops: List<Stop>,
    focus: Stop? = null,
    userLoc: Pair<Double, Double>? = null,
    locateTick: Int = 0,
    onLocate: (() -> Unit)? = null,
    route: ActiveRoute? = null,
    onClearRoute: () -> Unit = {},
    onSelect: (Stop) -> Unit,
) {
    val context = LocalContext.current
    val head = headerZone()   // zona de arriba que tapa la píldora
    val headPx by rememberUpdatedState(with(androidx.compose.ui.platform.LocalDensity.current) { head.toPx() })
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    // Paradas a menos de 200 m de cada una (para que un bocadillo no tape una parada vecina)
    val neighborCache = remember(stops) { HashMap<Int, List<Stop>>() }
    fun neighborsOf(st: Stop): List<Stop> = neighborCache.getOrPut(st.id) {
        stops.filter { it.id != st.id && kotlin.math.abs(it.lat - st.lat) < 0.002 && distanceMeters(it.lat, it.lon, st.lat, st.lon) < 200.0 }
    }

    val currentStops by rememberUpdatedState(stops)
    val currentSelect by rememberUpdatedState(onSelect)
    val currentUser by rememberUpdatedState(userLoc)
    val currentFocus by rememberUpdatedState(focus)
    val currentRoute by rememberUpdatedState(route)
    val stopsById = remember(stops) { stops.associateBy { it.id } }

    val activity = context as ComponentActivity
    // El mapa vive mientras viva la actividad: al cambiar de pestaña no se destruye
    // (no hay parpadeo negro, no se recarga el estilo y la cámara se queda donde estaba).
    val holder = remember {
        MapHolder.forActivity(activity, MapLibre.getInstance(context).let { installMapTiles(context); context }, currentFocus, dark)
    }
    val mapView = holder.view
    // Mientras el mapa carga se ve el color de fondo del propio mapa (nunca blanco)
    androidx.compose.runtime.SideEffect {
        mapView.setBackgroundColor(AndroidColor.parseColor(if (dark) "#1F1B16" else "#F8F4F0"))
    }
    val stage = remember { MapStage() }
    var picked by remember { mutableStateOf<Int?>(null) }        // parada con la ficha abierta
    var popping by remember { mutableStateOf<Int?>(null) }       // su marca está saltando en el lienzo: aún no la pinta el mapa
    val calm = Motion.calm(context)
    var drawingRoute by remember { mutableStateOf(false) }   // mientras la ruta se dibuja no se mueve nada más
    var noticeNow by remember { mutableStateOf(System.currentTimeMillis()) }
    var zoom by remember { mutableStateOf(holder.map?.cameraPosition?.zoom ?: if (focus != null) FOCUS_ZOOM else DEFAULT_ZOOM) }
    var map by remember { mutableStateOf(holder.map) }
    var dragHiddenId by remember { mutableIntStateOf(-1) }
    var shownBubbleIds by remember { mutableStateOf<Set<Int>>(emptySet()) }
    val bubbleRects = remember { HashMap<Int, androidx.compose.ui.geometry.Rect>() }   // dónde está cada bocadillo (pantalla)
    var mapOrigin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }   // bocadillo escondido mientras arrastras desde él
    var camTick by remember { mutableIntStateOf(0) }
    // Tramos de las calles cortadas y el que se está enseñando (al tocar su valla)
    var cuts by remember { mutableStateOf<Map<String, List<Pair<Double, Double>>>>(emptyMap()) }
    var cutOn by remember { mutableStateOf<String?>(null) }                  // cambia con cada movimiento de cámara
    var bubbleStops by remember { mutableStateOf<List<Stop>>(emptyList()) }   // paradas con bocadillo (máx. 3)
    val pickScope = androidx.compose.runtime.rememberCoroutineScope()
    // "Poner en el mapa": el pin cae donde tocas y, un momento después, vuelve a Paradas con ese punto
    fun pickAt(m: MapLibreMap, lat: Double, lon: Double, st: Stop?) {
        if (MapPick.drop != null) return
        val px = m.projection.toScreenLocation(LatLng(lat, lon))
        MapPick.drop = Offset(px.x, px.y)
        pickScope.launch {
            delay(700)
            val cb = MapPick.onPick
            MapPick.clear()
            cb?.invoke(lat, lon, st)
        }
    }
    fun pick(st: Stop) {
        picked = st.id
        if (!Motion.calm(context)) { popping = st.id; stage.tap = MapStage.Tap(st.id, st.lat, st.lon) }
    }
    val selectOrPick: (Stop) -> Unit = { st -> val m = map; if (MapPick.label != null && m != null) pickAt(m, st.lat, st.lon, st) else { pick(st); currentSelect(st) } }
    DisposableEffect(holder) {
        holder.onMapReady = { m -> map = m }
        holder.onZoom = { z -> zoom = z; camTick++ }
        holder.onTap = { m, point ->
            // Un margen alrededor del toque para acertar con el dedo
            val px = m.projection.toScreenLocation(point)
            val area = RectF(px.x - 28f, px.y - 28f, px.x + 28f, px.y + 28f)
            val hit = (if (currentRoute == null) m.queryRenderedFeatures(area, STOPS_LAYER, FOCUS_LAYER) else emptyList()).firstOrNull()
            val id = hit?.getNumberProperty("id")?.toInt()
            val stop = currentStops.firstOrNull { it.id == id }
            if (MapPick.label != null) { pickAt(m, stop?.lat ?: point.latitude, stop?.lon ?: point.longitude, stop); true }
            else if (stop != null) { pick(stop); currentSelect(stop); true }
            else {
                val notice = m.queryRenderedFeatures(area, NOTICES_LAYER, CUTS_LINE, CUTS_GLOW).firstOrNull()?.getStringProperty("id")
                // Calle cortada: el primer toque dibuja el tramo; el segundo abre el aviso
                // Calle cortada: el primer toque dibuja el tramo; el segundo abre su tarjeta. Lo demás, la tarjeta directamente
                if (notice != null && notice in cuts && cutOn != notice) { cutOn = notice; Notices.open = false; Notices.card = null; true }
                else if (notice != null) { mapEmptyTap(); if (notice !in cuts) cutOn = null; Notices.open = false; Notices.card = notice; true }
                else { cutOn = null; Notices.open = false; Notices.card = null; mapEmptyTap(); false }
            }
        }
        holder.map?.let { zoom = it.cameraPosition.zoom }
        onDispose { holder.onMapReady = null; holder.onZoom = null; holder.onTap = null; holder.saveCamera() }
    }

    val styles = remember {
        mapOf(
            false to context.assets.open("map_light.json").bufferedReader().use { it.readText() },
            true to context.assets.open("map_dark.json").bufferedReader().use { it.readText() },
        )
    }

    // Paradas como una sola fuente de datos: más ligero que 1.156 marcadores sueltos
    val stopFeatures = remember(stops) {
        FeatureCollection.fromFeatures(stops.map { s ->
            Feature.fromGeometry(Point.fromLngLat(s.lon, s.lat)).also { it.addNumberProperty("id", s.id) }
        })
    }

    // Lo que se ve de tu flecha: se desliza hasta cada posición nueva en vez de saltar
    var shownUser by remember { mutableStateOf(userLoc) }
    fun userCollection(): FeatureCollection {
        val u = shownUser
        return if (u == null) FeatureCollection.fromFeatures(emptyList<Feature>())
        else FeatureCollection.fromFeatures(listOf(Feature.fromGeometry(Point.fromLngLat(u.second, u.first))))
    }

    // ---- Animaciones sobre el mapa ----
    val markImage = remember { busIcon(34f * context.resources.displayMetrics.density, "#D32F2F").asImageBitmap() }
    val stopImage = remember { busIcon(30f * context.resources.displayMetrics.density, "#1565C0").asImageBitmap() }
    var styleTick by remember { mutableIntStateOf(0) }
    fun hex(line: String) = "#%06X".format(0xFFFFFF and routeColor(line, dark).toArgb())

    // Calles cortadas: al tocar su valla, el tramo cortado se dibuja en rojo
    /** Corte que todavía no ha empezado pero es hoy: valla tenue con la hora. */
    fun soon(n: Notice, now: Long) = n.kind == NoticeKind.Closed && n.stage(now) == 0 && !n.activeNow(now)
    var cutShown by remember { mutableStateOf<Pair<String, List<Pair<Double, Double>>>?>(null) }
    fun cutCollection(): FeatureCollection = FeatureCollection.fromFeatures(listOfNotNull(cutShown).flatMap { (id, pts) ->
        val n = Notices.traffic.firstOrNull { it.id == id }; val now = System.currentTimeMillis()
        fun hm(m: Int) = "%02d:%02d".format(m / 60, m % 60)
        val text = when {
            n == null -> "Cortada"
            soon(n, now) -> n.hours?.let { "Cortada de ${hm(it.first)} a ${hm(it.last)}" } ?: "Cortada más tarde"
            n.hours != null -> "Cortada hasta las ${hm(n.hours.last)}"
            else -> "Cortada"
        }
        // La etiqueta, en el centro del tramo y solo cuando ya está entero
        val full = cuts[id]?.size == pts.size
        listOfNotNull(
            Feature.fromGeometry(LineString.fromLngLats(pts.map { Point.fromLngLat(it.second, it.first) })).also { it.addStringProperty("id", id) },
            if (!full) null else growFromMiddle(pts, 0.001f).first().let { c -> Feature.fromGeometry(Point.fromLngLat(c.second, c.first)).also { it.addStringProperty("id", id); it.addStringProperty("t", text) } },
        )
    })
    fun noticeCollection(): FeatureCollection {
        val now = System.currentTimeMillis()
        // En el mapa solo lo que afecta en este momento
        return FeatureCollection.fromFeatures(Notices.traffic.filter { it.lat != null && it.kind != NoticeKind.Info && (it.activeNow(now) && (calm || it.id in landed) || soon(it, now)) }.map { n ->
            val later = soon(n, now)
            val at = if (!later) "" else n.hours?.let { "%02d:%02d".format(it.first / 60, it.first % 60) }
                ?: java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(n.start))
            Feature.fromGeometry(Point.fromLngLat(n.lon!!, n.lat!!)).also {
                it.addStringProperty("id", n.id); it.addStringProperty("k", "notice-${n.kind}"); it.addBooleanProperty("soon", later); it.addStringProperty("at", at)
            }
        })
    }

    /** Dibuja (o borra) la ruta: tramo ya recorrido tenue, tramo por venir en rojo y paradas que quedan. */
    fun applyRoute(style: Style, r: ActiveRoute?, hidden: Boolean = false) {
        RouteDraw.remove(style)
        listOf(ROUTE_CASING, ROUTE_PAST, ROUTE_AHEAD, ROUTE_WALK, ROUTE_STOPS_LAYER).forEach { style.removeLayer(it) }
        listOf(ROUTE_SOURCE, ROUTE_STOPS_SOURCE).forEach { style.removeSource(it) }
        // Con una ruta en pantalla se ocultan las demás paradas: no tapan el recorrido
        style.getLayer(STOPS_LAYER)?.setProperties(PropertyFactory.visibility(if (r == null) Property.VISIBLE else Property.NONE))
        if (r == null) return
        val lines = ArrayList<Feature>()
        val nextStops = ArrayList<Stop>()
        var first = true
        var leg: ActiveRoute? = r
        while (leg != null) {
            val here = LatLng(leg.stop.lat, leg.stop.lon)
            val ahead = ArrayList<Point>().apply {
                add(Point.fromLngLat(here.longitude, here.latitude))
                roundedPts(leg.pattern).filter { it.third > leg.distAtStop && (leg.endDist == null || it.third < leg.endDist) }.forEach { add(Point.fromLngLat(it.second, it.first)) }
                leg.destStop?.let { add(Point.fromLngLat(it.lon, it.lat)) }
            }
            if (first) {
                val past = ArrayList<Point>().apply {
                    roundedPts(leg.pattern).filter { it.third <= leg.distAtStop }.forEach { add(Point.fromLngLat(it.second, it.first)) }
                    add(Point.fromLngLat(here.longitude, here.latitude))
                }
                if (past.size >= 2) lines.add(Feature.fromGeometry(LineString.fromLngLats(past)).also { it.addStringProperty("k", "past"); it.addStringProperty("c", hex(leg.pattern.line)) })
            }
            if (ahead.size >= 2) lines.add(Feature.fromGeometry(LineString.fromLngLats(ahead)).also { it.addStringProperty("k", "ahead"); it.addStringProperty("c", hex(leg.pattern.line)) })
            leg.walkFrom?.let { w ->
                val path = walkPath(context, w, here.latitude to here.longitude)
                lines.add(Feature.fromGeometry(LineString.fromLngLats(path.map { Point.fromLngLat(it.second, it.first) }))
                    .also { it.addStringProperty("k", "walk") })
            }
            val wt = leg.walkTo; val ds = leg.destStop
            if (wt != null && ds != null) {
                val path = walkPath(context, ds.lat to ds.lon, wt)
                lines.add(Feature.fromGeometry(LineString.fromLngLats(path.map { Point.fromLngLat(it.second, it.first) }))
                    .also { it.addStringProperty("k", "walk") })
            }
            leg.pattern.stops.filter { it.second >= leg.distAtStop && (leg.endDist == null || it.second <= leg.endDist) }
                .mapNotNull { stopsById[it.first] }.let { nextStops.addAll(it) }
            first = false
            leg = leg.second
        }
        style.addSource(GeoJsonSource(ROUTE_SOURCE, FeatureCollection.fromFeatures(lines)))
        style.addSource(GeoJsonSource(ROUTE_STOPS_SOURCE, FeatureCollection.fromFeatures(
            nextStops.map { Feature.fromGeometry(Point.fromLngLat(it.lon, it.lat)) },
        )))
        val tint = Expression.toColor(Expression.get("c"))
        val show = if (hidden) 0f else 1f
        val round = arrayOf(PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND))
        val below = STOPS_LAYER
        style.addLayerBelow(LineLayer(ROUTE_CASING, ROUTE_SOURCE).withProperties(*round,
            PropertyFactory.lineColor(if (dark) AndroidColor.parseColor("#0B1226") else AndroidColor.WHITE), PropertyFactory.lineWidth(ROUTE_CASING_DP), PropertyFactory.lineOpacity(show))
            .withFilter(Expression.neq(Expression.get("k"), Expression.literal("walk"))), below)
        style.addLayerBelow(LineLayer(ROUTE_PAST, ROUTE_SOURCE).withProperties(*round,
            PropertyFactory.lineColor(tint), PropertyFactory.lineWidth(4f), PropertyFactory.lineOpacity(PAST_ALPHA * show))
            .withFilter(Expression.eq(Expression.get("k"), Expression.literal("past"))), below)
        style.addLayerBelow(LineLayer(ROUTE_AHEAD, ROUTE_SOURCE).withProperties(*round,
            PropertyFactory.lineColor(tint), PropertyFactory.lineWidth(ROUTE_DP), PropertyFactory.lineOpacity(show))
            .withFilter(Expression.eq(Expression.get("k"), Expression.literal("ahead"))), below)
        style.addLayerBelow(LineLayer(ROUTE_WALK, ROUTE_SOURCE).withProperties(*round,
            PropertyFactory.lineColor(AndroidColor.parseColor("#2F6FE0")), PropertyFactory.lineWidth(4f),
            PropertyFactory.lineDasharray(arrayOf(1f, 2f)))
            .withFilter(Expression.eq(Expression.get("k"), Expression.literal("walk"))), below)
        style.addLayerBelow(CircleLayer(ROUTE_STOPS_LAYER, ROUTE_STOPS_SOURCE).withProperties(
            PropertyFactory.circleRadius(3.4f), PropertyFactory.circleColor(AndroidColor.WHITE),
            PropertyFactory.circleStrokeColor("#2360E0"), PropertyFactory.circleStrokeWidth(2.2f),
            PropertyFactory.circleOpacity(show), PropertyFactory.circleStrokeOpacity(show)), below)
    }

    fun addOverlays(style: Style) {
        style.addSource(GeoJsonSource(STOPS_SOURCE, stopFeatures))
        val density = context.resources.displayMetrics.density
        style.addImage(ICON_STOP, busIcon(30f * density, "#1565C0"))
        style.addImage(ICON_FOCUS, busIcon(34f * density, "#D32F2F"))
        style.addSource(GeoJsonSource(LANDED_SOURCE, FeatureCollection.fromFeatures(emptyList<Feature>())))
        val dots = SymbolLayer(STOPS_LAYER, LANDED_SOURCE).withProperties(
            PropertyFactory.iconImage(ICON_STOP),
            // Aparecen con un fundido (transparencia y tamaño) entre dos niveles de zoom
            // Con ahorro de batería, como antes: un fundido según el zoom, sin animación
            if (bloomed && Motion.calm(context)) markOpacity() else PropertyFactory.iconOpacity(if (stopsUp) 1f else 0f),
            PropertyFactory.iconSize(
                Expression.interpolate(
                    Expression.linear(), Expression.zoom(),
                    Expression.stop(MIN_ZOOM_FOR_STOPS.toFloat(), 0.28f),
                    Expression.stop(FULL_ZOOM_FOR_STOPS.toFloat(), 0.42f),
                    Expression.stop(15f, 0.6f),
                    Expression.stop(16.5f, 0.78f),
                    Expression.stop(18f, 0.9f),
                ),
            ),
            PropertyFactory.iconAllowOverlap(true),
            PropertyFactory.iconIgnorePlacement(true),
        )
        dots.minZoom = MIN_ZOOM_FOR_STOPS.toFloat()
        dots.iconOpacityTransition = org.maplibre.android.style.layers.TransitionOptions(220, 0)
        style.addLayer(dots)
        // Lluvia de paradas: la parada estirada al caer y aplastada al tocar el suelo (9 pasos), y su sombra
        val base = busIcon(30f * density, "#1565C0")
        fun squash(sx: Float, sy: Float): android.graphics.Bitmap {
            val b = android.graphics.Bitmap.createBitmap((base.width * 1.3f).toInt(), base.height, android.graphics.Bitmap.Config.ARGB_8888)
            val c = android.graphics.Canvas(b); c.translate((b.width - base.width) / 2f, 0f)
            c.scale(sx, sy, base.width / 2f, base.height * 0.94f)
            c.drawBitmap(base, 0f, 0f, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG))
            return b
        }
        for (i in 0..8) { val k = (i - 4) / 4f; style.addImage("rain-$i", squash(1f + 0.2f * k, 1f - 0.2f * k)) }
        style.addImage("rain-f", squash(0.92f, 1.1f))
        style.addImage("rain-shadow", android.graphics.Bitmap.createBitmap((base.width * 1.4f).toInt(), (base.height * 0.5f).toInt(), android.graphics.Bitmap.Config.ARGB_8888).also { b ->
            android.graphics.Canvas(b).drawOval(android.graphics.RectF(0f, 0f, b.width.toFloat(), b.height.toFloat()), android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.BLACK })
        })
        style.addSource(GeoJsonSource(RAIN_SOURCE, FeatureCollection.fromFeatures(emptyList<Feature>())))
        fun stopSizeTimes(k: Expression?) = Expression.interpolate(Expression.linear(), Expression.zoom(),
            *listOf(MIN_ZOOM_FOR_STOPS.toFloat() to 0.28f, FULL_ZOOM_FOR_STOPS.toFloat() to 0.42f, 15f to 0.6f, 16.5f to 0.78f, 18f to 0.9f)
                .map { (z, v) -> Expression.stop(z, if (k == null) Expression.literal(v) else Expression.product(Expression.literal(v), k)) }.toTypedArray())
        style.addLayer(SymbolLayer(RAIN_SHADOW_LAYER, RAIN_SOURCE).withProperties(
            PropertyFactory.iconImage("rain-shadow"), PropertyFactory.iconSize(stopSizeTimes(Expression.get("ss"))),
            PropertyFactory.iconOpacity(Expression.get("sa")), PropertyFactory.iconOffset(Expression.get("off")),
            PropertyFactory.iconAllowOverlap(true), PropertyFactory.iconIgnorePlacement(true),
        ).withFilter(Expression.has("sa")))
        style.addLayer(SymbolLayer(RAIN_LAYER, RAIN_SOURCE).withProperties(
            PropertyFactory.iconImage(Expression.get("img")), PropertyFactory.iconSize(stopSizeTimes(null)),
            PropertyFactory.iconOpacity(Expression.get("a")), PropertyFactory.iconOffset(Expression.get("off")),
            PropertyFactory.iconAllowOverlap(true), PropertyFactory.iconIgnorePlacement(true),
        ).withFilter(Expression.has("img")))
        style.addLayer(
            SymbolLayer(FOCUS_LAYER, STOPS_SOURCE).withProperties(
                PropertyFactory.iconImage(ICON_FOCUS),
                // Crece con el zoom igual que las demás paradas: solo un poco más grande, para que se note la marcada
                PropertyFactory.iconSize(
                    Expression.interpolate(
                        Expression.linear(), Expression.zoom(),
                        Expression.stop(FULL_ZOOM_FOR_STOPS.toFloat(), 0.45f),
                        Expression.stop(15f, 0.6f),
                        Expression.stop(16.5f, 0.78f),
                        Expression.stop(18f, 0.9f),
                    ),
                ),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true),
            ).withFilter(Expression.eq(Expression.get("id"), Expression.literal(currentFocus?.id ?: -1))),
        )
        for (k in NoticeKind.entries) style.addImage("notice-$k", noticeSprite(k, density))
        style.addSource(GeoJsonSource(NOTICES_SOURCE, noticeCollection()))
        // Como las paradas: aparecen con fundido al acercarse y crecen poco a poco
        style.addLayer(SymbolLayer(NOTICES_LAYER, NOTICES_SOURCE).withProperties(
            PropertyFactory.iconOpacity(Expression.interpolate(Expression.linear(), Expression.zoom(),
                Expression.stop(MIN_ZOOM_FOR_STOPS.toFloat(), 0f),
                Expression.stop(FULL_ZOOM_FOR_STOPS.toFloat(), Expression.switchCase(Expression.get("soon"), Expression.literal(0.5f), Expression.literal(1f))))),
            PropertyFactory.iconImage(Expression.get("k")), PropertyFactory.iconAllowOverlap(true), PropertyFactory.iconIgnorePlacement(true),
            // A qué hora empieza, debajo de la valla de un corte de más tarde
            PropertyFactory.textField(Expression.get("at")), PropertyFactory.textFont(arrayOf("Noto Sans Bold")), PropertyFactory.textSize(11f),
            PropertyFactory.textColor(AndroidColor.parseColor(if (dark) "#FF8A8C" else "#C62828")),
            PropertyFactory.textHaloColor(AndroidColor.parseColor(if (dark) "#1F1B16" else "#F8F4F0")), PropertyFactory.textHaloWidth(1.6f),
            PropertyFactory.textAnchor(Property.TEXT_ANCHOR_TOP), PropertyFactory.textOffset(arrayOf(0f, 1.2f)), PropertyFactory.textAllowOverlap(true),
            // De lejos solo la valla; la hora aparece al acercarse
            PropertyFactory.textOpacity(Expression.interpolate(Expression.linear(), Expression.zoom(), Expression.stop(15f, 0f), Expression.stop(15.8f, 1f))),
            PropertyFactory.iconSize(Expression.interpolate(Expression.linear(), Expression.zoom(),
                Expression.stop(MIN_ZOOM_FOR_STOPS.toFloat(), 0.24f), Expression.stop(FULL_ZOOM_FOR_STOPS.toFloat(), 0.34f),
                Expression.stop(15f, 0.44f), Expression.stop(16.5f, 0.56f), Expression.stop(18f, 0.66f))),
        ).also { it.minZoom = MIN_ZOOM_FOR_STOPS.toFloat() })
        style.addSource(GeoJsonSource(CUTS_SOURCE, cutCollection()))
        run {
            val red = AndroidColor.parseColor(if (dark) "#FF6B6E" else "#E0393E")
            fun fade(a: Float) = Expression.interpolate(Expression.linear(), Expression.zoom(), Expression.stop(MIN_ZOOM_FOR_STOPS.toFloat(), 0f), Expression.stop(FULL_ZOOM_FOR_STOPS.toFloat(), a))
            fun width(a: Float, b: Float, c: Float) = Expression.interpolate(Expression.exponential(1.4f), Expression.zoom(), Expression.stop(13f, a), Expression.stop(16f, b), Expression.stop(18.5f, c))
            fun add(l: org.maplibre.android.style.layers.Layer) { if (style.getLayer(STOPS_LAYER) != null) style.addLayerBelow(l, STOPS_LAYER) else style.addLayer(l) }
            // Un halo muy suave y una línea fina: se ve sin tapar la calle
            add(LineLayer(CUTS_GLOW, CUTS_SOURCE).withProperties(
                PropertyFactory.lineColor(red), PropertyFactory.lineWidth(width(3f, 7f, 13f)), PropertyFactory.lineBlur(2.5f),
                PropertyFactory.lineOpacity(fade(0.2f)), PropertyFactory.lineCap(Property.LINE_CAP_ROUND)))
            add(LineLayer(CUTS_LINE, CUTS_SOURCE).withProperties(
                PropertyFactory.lineColor(red), PropertyFactory.lineWidth(width(1.2f, 2.4f, 3.6f)),
                PropertyFactory.lineOpacity(fade(0.85f)), PropertyFactory.lineCap(Property.LINE_CAP_ROUND)))
            add(SymbolLayer(CUTS_LABEL, CUTS_SOURCE).withProperties(
                PropertyFactory.textField(Expression.get("t")), PropertyFactory.textAllowOverlap(true),
                PropertyFactory.textFont(arrayOf("Noto Sans Bold")), PropertyFactory.textSize(11f), PropertyFactory.textColor(red),
                PropertyFactory.textHaloColor(AndroidColor.parseColor(if (dark) "#1F1B16" else "#F8F4F0")), PropertyFactory.textHaloWidth(1.6f),
                PropertyFactory.textOffset(arrayOf(0f, -1.3f)),
            ).withFilter(Expression.eq(Expression.geometryType(), Expression.literal("Point"))).also { it.minZoom = 14.5f })
        }
        style.addSource(GeoJsonSource(PULSE_SOURCE, FeatureCollection.fromFeatures(emptyList<Feature>())))
        val pulseBlue = if (dark) "#7FA8FF" else "#2F6FE0"
        style.addLayer(CircleLayer(PULSE_LAYER, PULSE_SOURCE).withProperties(
            PropertyFactory.circleRadius(Expression.get("r")), PropertyFactory.circleColor(pulseBlue), PropertyFactory.circleOpacity(Expression.get("fa")),
            PropertyFactory.circleStrokeColor(pulseBlue), PropertyFactory.circleStrokeWidth(Expression.get("sw")), PropertyFactory.circleStrokeOpacity(Expression.get("sa")),
        ))
        style.addSource(GeoJsonSource(USER_SOURCE, userCollection()))
        style.addImage(ICON_USER_DOT, userIcon(30f * density, arrow = false))
        // Flecha diseñada por Marcos (un poco más oscura en modo claro para que destaque sobre el mapa claro)
        val arrowPx = (22f * density).toInt()
        val arrowBmp = android.graphics.BitmapFactory.decodeResource(context.resources, if (dark) R.drawable.arrow_user_dark else R.drawable.arrow_user_light)
        style.addImage(ICON_USER_ARROW, android.graphics.Bitmap.createScaledBitmap(arrowBmp, arrowPx, arrowPx, true))
        val h = userHeading.floatValue
        style.addLayer(
            SymbolLayer(USER_LAYER, USER_SOURCE).withProperties(
                PropertyFactory.iconImage(if (h.isNaN()) ICON_USER_DOT else ICON_USER_ARROW),
                PropertyFactory.iconRotate(if (h.isNaN()) 0f else h),
                PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true),
            ),
        )
        applyRoute(style, currentRoute)
    }

    // Estilo claro/oscuro (se recarga al cambiar de tema)
    LaunchedEffect(map, dark, mapReload.intValue) {
        val m = map ?: return@LaunchedEffect
        if (holder.styleDark == dark && holder.styleLoad == mapReload.intValue && m.style != null) return@LaunchedEffect
        holder.styleDark = dark; holder.styleLoad = mapReload.intValue
        // Al recargar se cambia la dirección de las teselas: si es la misma, MapLibre conserva los huecos que fallaron
        val n = mapReload.intValue
        val json = styles.getValue(dark).let { if (n == 0) it else it.replace("/planet/app/", "/planet/app$n/") }
        m.setStyle(Style.Builder().fromJson(json)) { style -> addOverlays(style); styleTick++; Motion.mapReady = true }
    }

    // Con ahorro de batería, edificios planos en vez de en 3D
    LaunchedEffect(map, styleTick, liteVersion.intValue) {
        val st = map?.style ?: return@LaunchedEffect
        val lite = Motion.calm(context)
        fun z(vararg s: Pair<Float, Float>) = Expression.interpolate(Expression.linear(), Expression.zoom(), *s.map { Expression.stop(it.first, it.second) }.toTypedArray())
        // Al pasar al zoom 14 el mapa cambia a sus datos completos: en vez de saltar de golpe, los edificios
        // en 3D se van marcando y los planos se van apagando a lo largo de medio nivel de zoom (sin animación: sigue a tu zoom)
        st.getLayer("building-3d")?.setProperties(PropertyFactory.visibility(if (lite) Property.NONE else Property.VISIBLE),
            PropertyFactory.fillExtrusionOpacity(z(14f to 0f, 14.6f to 0.8f)))
        st.getLayer("building")?.let { b ->
            b.maxZoom = if (lite) 24f else 14.6f
            b.setProperties(if (lite) PropertyFactory.fillOpacity(1f) else PropertyFactory.fillOpacity(z(14.1f to 1f, 14.6f to 0f)))
        }
        st.getLayer("road_path_pedestrian")?.setProperties(PropertyFactory.lineOpacity(z(14f to 0f, 14.5f to 1f)))
    }
    // Las paradas caen en su sitio al acercarse lo bastante (también al abrir la app); al alejarse se apagan
    LaunchedEffect(map, styleTick, Motion.revealed) {
        val m = map ?: return@LaunchedEffect
        if (bloomed || !Motion.revealed || m.style == null) return@LaunchedEffect
        bloomed = true
    }
    LaunchedEffect(map, styleTick, bloomed, liteVersion.intValue, stops) {
        val m = map ?: return@LaunchedEffect
        if (!bloomed) return@LaunchedEffect
        val layer = m.style?.getLayer(STOPS_LAYER) ?: return@LaunchedEffect
        val landedSrc = { m.style?.getSourceAs<GeoJsonSource>(LANDED_SOURCE) }
        val rainSrc = { m.style?.getSourceAs<GeoJsonSource>(RAIN_SOURCE) }
        val empty = FeatureCollection.fromFeatures(emptyList<Feature>())
        rainSrc()?.setGeoJson(empty)
        // Con ahorro de batería, como antes: todas, con un fundido según el zoom
        if (Motion.calm(context)) { stopsUp = true; landedSrc()?.setGeoJson(stopFeatures); layer.setProperties(markOpacity()); return@LaunchedEffect }

        val feat = HashMap<Int, Feature>(stops.size * 2)
        stopFeatures.features()?.forEach { f -> f.getNumberProperty("id")?.toInt()?.let { feat[it] = f } }
        val landed = LinkedHashSet<Int>()
        val falling = HashMap<Int, Double>()          // parada -> segundo en que empieza a caer
        fun now() = System.nanoTime() / 1e9
        var dirty = false; var flushedAt = 0.0
        fun flush() {
            landedSrc()?.setGeoJson(FeatureCollection.fromFeatures(landed.mapNotNull { feat[it] })); dirty = false; flushedAt = now()
        }
        /** Paradas dentro de la pantalla (más un pequeño margen). */
        fun inView(margin: Double): List<Stop> {
            val bb = m.projection.visibleRegion.latLngBounds
            val dLat = (bb.latitudeNorth - bb.latitudeSouth) * margin; val dLon = (bb.longitudeEast - bb.longitudeWest) * margin
            val s0 = bb.latitudeSouth - dLat; val n0 = bb.latitudeNorth + dLat; val w0 = bb.longitudeWest - dLon; val e0 = bb.longitudeEast + dLon
            return stops.filter { it.lat in s0..n0 && it.lon in w0..e0 }
        }
        // Si ya estaban fuera (cambio de tema, vuelta del ahorro), se quedan como están, sin animar
        if (stopsUp && zoom >= STOPS_OFF_ZOOM) inView(0.05).forEach { landed += it.id } else stopsUp = false
        flush(); layer.setProperties(PropertyFactory.iconOpacity(if (stopsUp) 1f else 0f))

        var firstWave = false; var lastCam: org.maplibre.android.camera.CameraPosition? = null; var checkedAt = 0.0
        var hideAt = -1.0; var raining = false
        val drop = 0.2
        val flushedAt2 = HashMap<Int, Double>()     // cuándo entró cada parada en la capa normal
        while (true) {
            val t = now(); val z = zoom
            val want = if (stopsUp) z >= STOPS_OFF_ZOOM else z >= STOPS_ON_ZOOM
            if (want != stopsUp) {
                stopsUp = want
                if (want) { hideAt = -1.0; if (landed.isNotEmpty()) { landed.clear(); flush() }; layer.setProperties(PropertyFactory.iconOpacity(1f)); lastCam = null; firstWave = true }
                else { falling.clear(); flushedAt2.clear(); rainSrc()?.setGeoJson(empty); raining = false; layer.setProperties(PropertyFactory.iconOpacity(0f)); hideAt = t + 0.26 }
            }
            if (hideAt > 0 && t >= hideAt) { landed.clear(); flush(); hideAt = -1.0 }
            // Al moverte, las paradas que entran en pantalla por primera vez también caen
            if (stopsUp) {
                val cam = m.cameraPosition
                if (cam != lastCam && t - checkedAt > 0.1) {
                    lastCam = cam; checkedAt = t
                    val fresh = inView(0.0).filter { it.id !in landed && it.id !in falling }
                    if (firstWave && fresh.isNotEmpty()) {
                        // Onda que sale del centro: cada parada cae cuando le llega, nunca más de RAIN_MAX en el aire
                        val pr = m.projection; val cx = mapViewW(m) / 2f; val cy = mapViewH(m) / 2f
                        val order = fresh.map { s -> val p = pr.toScreenLocation(LatLng(s.lat, s.lon)); s to kotlin.math.hypot((p.x - cx).toDouble(), (p.y - cy).toDouble()) }.sortedBy { it.second }
                        val air = java.util.PriorityQueue<Double>()
                        for ((s, d) in order) {
                            var st = t + d / RAIN_SPEED_PX + 0.04 * java.util.Random(s.id * 7919L).nextDouble()
                            while (air.isNotEmpty() && air.peek() <= st) air.poll()
                            if (air.size >= RAIN_MAX) st = air.poll()
                            falling[s.id] = st; air.add(st + RAIN_AIR)
                        }
                    } else for (s in fresh) falling[s.id] = t + java.util.Random(s.id * 7919L).nextDouble() * 0.12
                    firstWave = false
                }
            }
            if (falling.isNotEmpty()) {
                val feats = ArrayList<Feature>(falling.size + 8)
                val it = falling.entries.iterator()
                while (it.hasNext()) {
                    val (id, start) = it.next()
                    val pt = feat[id]?.geometry() as? Point ?: run { it.remove(); null } ?: continue
                    val u = t - start; if (u <= 0) continue
                    if (u < drop) {
                        val q = (u / drop) * (u / drop)
                        feats += Feature.fromGeometry(pt).apply {
                            addStringProperty("img", "rain-f"); addNumberProperty("a", (u / 0.1).coerceAtMost(1.0))
                            addProperty("off", com.google.gson.JsonArray().apply { add(0.0); add(-40.0 * (1 - q)) })
                        }
                        val ss = 0.5 + 0.5 * q
                        feats += Feature.fromGeometry(pt).apply {
                            addNumberProperty("sa", 0.43 * q); addNumberProperty("ss", ss)
                            addProperty("off", com.google.gson.JsonArray().apply { add(0.0); add(10.8 / ss) })
                        }
                    } else {
                        val v = u - drop
                        // Ya quieta: pasa a la capa normal y, tras un momento solapadas, sale de la lluvia
                        if (v >= 0.3 && id !in landed) { landed += id; dirty = true }
                        // Sale de la lluvia solo cuando la capa normal ya la enseña (se actualiza por detrás)
                        val inLayer = flushedAt2[id]
                        if (inLayer != null && t - inLayer > 0.25) { it.remove(); flushedAt2.remove(id); continue }
                        val k = kotlin.math.exp(-13 * v) * kotlin.math.cos(24 * v)
                        feats += Feature.fromGeometry(pt).apply {
                            addStringProperty("img", "rain-${(4 + Math.round(k * 2.6)).toInt().coerceIn(0, 8)}"); addNumberProperty("a", 1.0)
                            addProperty("off", com.google.gson.JsonArray().apply { add(0.0); add(0.0) })
                        }
                    }
                }
                rainSrc()?.setGeoJson(FeatureCollection.fromFeatures(feats)); raining = true
            } else if (raining) { rainSrc()?.setGeoJson(empty); raining = false }
            if (dirty && t - flushedAt > 0.3) { flush(); for (id in landed) if (id in falling && id !in flushedAt2) flushedAt2[id] = t }
            if (falling.isEmpty() && !dirty && hideAt < 0) delay(90) else androidx.compose.runtime.withFrameNanos { }
        }
    }
    // Cada valla cae en su calle la primera vez que se ve en pantalla
    LaunchedEffect(map, styleTick, camTick, Notices.city.list, Notices.roads.list, noticeNow, Motion.mapShown, bloomed, drawingRoute) {
        val m = map ?: return@LaunchedEffect
        if (calm || !bloomed || !Motion.mapShown || drawingRoute || m.cameraPosition.zoom < 13.2 || m.style == null) return@LaunchedEffect
        delay(140)   // con el mapa quieto: cada movimiento vuelve a empezar la espera
        val now = System.currentTimeMillis(); val w = mapViewW(m); val h = mapViewH(m)
        val fresh = Notices.traffic.filter { n ->
            n.lat != null && n.id !in landed && n.kind != NoticeKind.Info && stage.drops.none { it.id == n.id } && n.activeNow(now) &&
                m.projection.toScreenLocation(LatLng(n.lat, n.lon!!)).let { it.x > 0 && it.x < w && it.y > headPx && it.y < h }
        }
        if (fresh.isEmpty()) return@LaunchedEffect
        val t0 = stage.clock() + 0.15
        val batch = fresh.mapIndexed { i, n -> MapStage.Drop(n.id, n.kind, n.lat!!, n.lon!!, t0 + i.coerceAtMost(8) * 0.13) }
        stage.drops = stage.drops + batch
        Motion.shake.intValue++
        pickScope.launch {
            val moved = movedWithin(1150L + 130L * batch.size.coerceAtMost(9)) { camTick }
            landed += batch.map { it.id }
            map?.style?.getSourceAs<GeoJsonSource>(NOTICES_SOURCE)?.setGeoJson(noticeCollection())
            delay(if (moved) 60 else 350); stage.drops = stage.drops - batch.toSet()
        }
    }
    // Al cerrarse la ficha, la parada deja de estar marcada
    LaunchedEffect(Unit) {
        var up = false
        snapshotFlow { sheetProgress.value to sheetProgress.targetValue }.collect { (v, to) ->
            if (to > 0.5f) up = true
            if (up && to < 0.5f && v < 0.98f) { up = false; picked = null; popping = null; stage.tap = null }
        }
    }
    // El lienzo entrega la marca al mapa en cuanto deja de moverse (así nunca se despega de su sitio al arrastrar)
    LaunchedEffect(stage.tap) {
        val tap = stage.tap ?: return@LaunchedEffect
        val moved = movedWithin(1150) { camTick }
        popping = null
        delay(if (moved) 60 else 200); if (stage.tap === tap) stage.tap = null
    }
    // Una sola marca por parada: la marcada (roja) se quita de la capa de las azules
    LaunchedEffect(map, styleTick, focus, picked, popping) {
        val st = map?.style ?: return@LaunchedEffect
        val id = picked ?: focus?.id ?: -1
        st.getLayerAs<SymbolLayer>(STOPS_LAYER)?.setFilter(Expression.neq(Expression.get("id"), Expression.literal(id)))
        st.getLayerAs<SymbolLayer>(FOCUS_LAYER)?.setFilter(Expression.eq(Expression.get("id"), Expression.literal(if (popping == id) -1 else id)))
    }

    // "Ver en el mapa": ir a la parada y marcarla en rojo
    LaunchedEffect(map, focus) {
        val m = map ?: return@LaunchedEffect
        val f = focus
        if (f != null && f.id != holder.lastFocusId) {
            holder.lastFocusId = f.id
            m.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(f.lat, f.lon), FOCUS_ZOOM))
        }
    }

    // Ruta pedida desde una parada: dibujarla y encuadrarla
    LaunchedEffect(map, route) {
        val mp = map ?: return@LaunchedEffect
        val st = mp.style ?: return@LaunchedEffect
        drawingRoute = false
        val fresh = route != null && route !== shownRoute && route.pattern.pts.isNotEmpty() && !calm
        shownRoute = route
        applyRoute(st, route, hidden = fresh)
        val r = route ?: return@LaunchedEffect
        drawingRoute = fresh
        if (fresh) {
            stage.tap = null
            val legs = ArrayList<RouteLeg>(); var l: ActiveRoute? = r
            while (l != null) {
                val leg = l
                val line = roundedPts(leg.pattern).filter { it.third > leg.distAtStop && (leg.endDist == null || it.third < leg.endDist) }
                // Un punto cada ~12 m: a la vista es igual y cuesta la tercera parte
                val pts = listOf(leg.stop.lat to leg.stop.lon) + line.filterIndexed { i, _ -> i % 3 == 0 || i == line.size - 1 }.map { it.first to it.second } + listOfNotNull(leg.destStop?.let { it.lat to it.lon })
                val on = leg.pattern.stops.filter { it.second >= leg.distAtStop && (leg.endDist == null || it.second <= leg.endDist) }.mapNotNull { stopsById[it.first] }.map { it.lat to it.lon }
                if (pts.size >= 2) legs.add(RouteLeg(pts, on, hex(leg.pattern.line)))
                l = leg.second
            }
            launch {
                try {
                    delay(420)          // deja empezar el viaje de la cámara y bajar la ficha
                    RouteDraw.run(mp, legs, 1.7, dark, STOPS_LAYER)
                } finally {
                    // Pase lo que pase, la ruta de verdad queda dibujada en el mapa
                    if (shownRoute === r) mp.style?.let { s ->
                        s.getLayer(ROUTE_CASING)?.setProperties(PropertyFactory.lineOpacity(1f))
                        s.getLayer(ROUTE_PAST)?.setProperties(PropertyFactory.lineOpacity(PAST_ALPHA))
                        s.getLayer(ROUTE_AHEAD)?.setProperties(PropertyFactory.lineOpacity(1f))
                        s.getLayer(ROUTE_STOPS_LAYER)?.setProperties(PropertyFactory.circleOpacity(1f), PropertyFactory.circleStrokeOpacity(1f))
                    }
                }
                delay(350); mp.style?.let { RouteDraw.remove(it) }
                drawingRoute = false
            }
        }
        val pts = ArrayList<LatLng>()
        var leg: ActiveRoute? = r
        while (leg != null) {
            val l = leg
            l.pattern.pts.filter { it.third >= l.distAtStop && (l.endDist == null || it.third <= l.endDist) }.forEach { pts.add(LatLng(it.first, it.second)) }
            pts.add(LatLng(l.stop.lat, l.stop.lon))
            l.destStop?.let { pts.add(LatLng(it.lat, it.lon)) }
            l.walkFrom?.let { pts.add(LatLng(it.first, it.second)) }
            l.walkTo?.let { pts.add(LatLng(it.first, it.second)) }
            leg = l.second
        }
        if (pts.size >= 2) {
            val b = org.maplibre.android.geometry.LatLngBounds.Builder().includes(pts).build()
            val dp = context.resources.displayMetrics.density
            mp.easeCamera(CameraUpdateFactory.newLatLngBounds(b, (40 * dp).toInt(), (110 * dp + headPx).toInt(), (76 * dp).toInt(), (120 * dp).toInt()), 700)
        }
    }

    // Buses de la línea en movimiento: posición estimada con los minutos que anuncia Vitrasa (≈ 300 m/min hacia atrás desde la parada)
    val liteV = liteVersion.intValue
    androidx.compose.runtime.DisposableEffect(Unit) {
        val rc = object : android.content.BroadcastReceiver() { override fun onReceive(c: android.content.Context?, i: android.content.Intent?) { liteVersion.intValue++ } }
        context.registerReceiver(rc, android.content.IntentFilter(android.os.PowerManager.ACTION_POWER_SAVE_MODE_CHANGED))
        onDispose { context.unregisterReceiver(rc) }
    }
    LaunchedEffect(map, route, liteV) {
        val mp = map ?: return@LaunchedEffect
        fun clear() { mp.style?.getSourceAs<GeoJsonSource>(BUSES_SOURCE)?.setGeoJson(FeatureCollection.fromFeatures(emptyList<Feature>())) }
        val r = route
        if (r == null || r.pattern.pts.isEmpty()) { clear(); return@LaunchedEffect }
        val pts = roundedPts(r.pattern)
        val density = context.resources.displayMetrics.density
        val lite = isLowEndDevice(context)
        val fleet = BusFleet(r.distAtStop.toDouble(), pts.last().third.toDouble(), BUS_METERS_PER_MIN / 60)
        fun clock() = android.os.SystemClock.elapsedRealtime() / 1000.0
        fun mine(stopId: Int, b: Bus) = isOnPattern(context, stopId, b, r.pattern)
        var framed = false                   // ya se ha encuadrado el mapa para que se vea el bus
        var scheduledIn: Double? = null      // sin tiempo real: segundo (clock) en que sale de cabecera el próximo bus según el horario
        // Consultas a Vitrasa, aparte para que el dibujo no se pare mientras responde
        mapTouched = false
        val opened = clock()
        launch {
            // Si la línea tiene variantes con el mismo destino, solo sirven las paradas comunes: por las otras el bus quizá no pase
            val variants = withContext(Dispatchers.IO) { loadRoutes(context) }.filter { p ->
                p.line == r.pattern.line && routeKey(p.headsign) == routeKey(r.pattern.headsign) && p.stops.any { it.first == r.stop.id }
            }.map { p -> p.stops.map { it.first }.toSet() }
            val common = r.pattern.stops.filter { s -> variants.all { s.first in it } }
            val locator = BusLocator(common, r.distAtStop.toDouble()) { id, upTo -> fetchSoonest(context, id, upTo)?.filter { mine(id, it) }?.map { it.minutes } }
            var lastLive = clock()
            while (true) {
                val res = withContext(Dispatchers.IO) { runCatching { fetchBuses(context, r.stop.id) }.getOrNull() }
                val mins = res?.buses?.filter { mine(r.stop.id, it) }?.map { it.minutes }?.sorted()?.take(4)
                if (res != null && mins != null && !res.theoretical) {
                    lastLive = clock(); scheduledIn = null
                    fleet.update(mins, clock(), lag = 7.0, hidden = true)
                    // Se sitúan los dos que llegan antes; los demás, por tiempo y con el ritmo que llevan esos
                    val skip = mins.size - fleet.driving.count { it.listed }
                    for ((n, b) in fleet.driving.filter { it.listed }.withIndex()) {
                        val k = n + skip
                        if (n < 2 && k in mins.indices) {
                            val first = !b.visible
                            runCatching { locator.locate(b, mins, k, fleet.cruise, ::clock) }
                            b.fix?.let { f -> fleet.cruise = fleet.cruise * 0.7 + f.v * 0.3 }
                            if (first) b.place(clock(), fleet.stopAt, fleet.cruise)
                        } else {
                            val startsIn = b.remaining(clock()) - fleet.stopAt / fleet.cruise
                            b.departAt = if (startsIn > 30) clock() + startsIn else null
                            if (!b.visible) b.place(clock(), fleet.stopAt, fleet.cruise)
                        }
                        b.visible = true
                    }
                    // La primera vez, que se vean a la vez la parada y el bus que llega antes (cuando la ruta ya está dibujada)
                    if (!framed) while (drawingRoute) delay(50)
                    val lead = fleet.buses.firstOrNull { it.visible && it.phase != MovingBus.Phase.Leaving }
                    if (!framed && lead != null && clock() - opened < 20 && !mapTouched) pointAt(pts, if (lead.departAt != null) 0.0 else lead.d)?.let { (la, lo) ->
                        framed = true
                        val b = org.maplibre.android.geometry.LatLngBounds.Builder().include(LatLng(la, lo)).include(LatLng(r.stop.lat, r.stop.lon))
                        r.walkFrom?.let { b.include(LatLng(it.first, it.second)) }
                        val fit = mp.getCameraForLatLngBounds(b.build(), intArrayOf((60 * density).toInt(), (150 * density + headPx).toInt(), (84 * density).toInt(), (130 * density).toInt()))
                        if (fit != null) mp.easeCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder(fit).zoom(fit.zoom.coerceAtMost(16.5)).build()), 900)
                    }
                } else {
                    // Sin tiempo real no se inventa la posición de un bus que ya salió: solo se enseña el que espera en cabecera
                    if (clock() - lastLive > 45) fleet.buses.clear()
                    scheduledIn = mins?.map { it * 60 - fleet.stopAt / fleet.cruise }?.filter { it > 30 }?.minOrNull()?.let { clock() + it }
                }
                val near = fleet.buses.any { it.phase == MovingBus.Phase.Arriving || it.phase == MovingBus.Phase.Stopped || it.announced <= 1 }
                delay(if (res == null) 6_000 else if (near) 10_100 else 15_000)
            }
        }
        val added = HashSet<Int>()           // dibujos con las luces de freno ya cargados en este mapa
        var lastStep = 0.0
        val born = HashMap<MovingBus, Double>()   // cuándo se vio cada bus por primera vez: brota con un rebote
        delay(if (calm) 0 else 1900)              // primero se dibuja la ruta
        while (true) {
            val st = mp.style
            if (st != null) {
                if (st.getSource(BUSES_SOURCE) == null) {
                    if (lite) st.addImage(ICON_LIVE_BUS, busIcon(40f * density, "#F57C00"))
                    else for (b in 0 until BUS_HEADINGS) st.addImage("bus3d-$b", busSprite(b, density))
                    added.clear()
                    st.addSource(GeoJsonSource(BUSES_SOURCE, FeatureCollection.fromFeatures(emptyList<Feature>())))
                    // Con mucho zoom out el modelo se haría minúsculo: debajo va un punto naranja que sigue visible
                    if (!lite) st.addLayer(CircleLayer(BUSES_DOT_LAYER, BUSES_SOURCE).withProperties(
                        PropertyFactory.circleColor("#F57C00"), PropertyFactory.circleStrokeColor("#FFFFFF"), PropertyFactory.circleStrokeWidth(2f),
                        PropertyFactory.circleRadius(Expression.interpolate(Expression.linear(), Expression.zoom(),
                            Expression.stop(11f, 7f), Expression.stop(13f, 7f), Expression.stop(14.5f, 0f))),
                        PropertyFactory.circleStrokeOpacity(Expression.interpolate(Expression.linear(), Expression.zoom(),
                            Expression.stop(13f, 1f), Expression.stop(14.5f, 0f))),
                    ))
                    st.addLayer(SymbolLayer(BUSES_LAYER, BUSES_SOURCE).withProperties(
                        if (lite) PropertyFactory.iconImage(ICON_LIVE_BUS) else PropertyFactory.iconImage(Expression.concat(Expression.literal("bus3d-"), Expression.toString(Expression.get("b")))),
                        PropertyFactory.iconAllowOverlap(true), PropertyFactory.iconIgnorePlacement(true),
                        PropertyFactory.iconOpacity(Expression.coalesce(Expression.get("o"), Expression.literal(1f))),
                        PropertyFactory.textField(Expression.toString(Expression.get("t"))),
                        PropertyFactory.textFont(arrayOf("Noto Sans Bold")),
                        PropertyFactory.textSize(12f), PropertyFactory.textColor("#1B1B1B"),
                        PropertyFactory.textHaloColor("#FFFFFF"), PropertyFactory.textHaloWidth(1.4f), PropertyFactory.textMaxWidth(16f),
                        PropertyFactory.textOffset(arrayOf(0f, -3.4f)),
                        PropertyFactory.textAllowOverlap(true), PropertyFactory.textIgnorePlacement(true),
                        PropertyFactory.textOpacity(Expression.interpolate(Expression.linear(), Expression.zoom(),
                            Expression.stop(12.5f, 0f), Expression.stop(13.5f, 1f))),
                        PropertyFactory.iconSize(Expression.interpolate(Expression.linear(), Expression.zoom(),
                            Expression.stop(12f, 0.0f), Expression.stop(13.5f, grown(0.45f)), Expression.stop(15f, grown(0.75f)), Expression.stop(16.5f, grown(1f)), Expression.stop(18.5f, grown(1.4f)))),
                    ))
                }
                // La línea ya viene con las esquinas redondeadas (roundedPts): el bus sigue la misma curva y el rumbo sale de ella
                fun smoothPt(d: Double) = pointAt(pts, d)
                fun angleAt(d: Double): Double {
                    val la0 = pointAt(pts, (d - 4).coerceAtLeast(0.0)); val lb = pointAt(pts, d + 4)
                    if (la0 == null || lb == null) return 0.0
                    val dx = (lb.second - la0.second) * Math.cos(Math.toRadians(la0.first)); val dy = -(lb.first - la0.first)
                    return if (dx == 0.0 && dy == 0.0) 0.0 else Math.atan2(dy, dx)
                }
                fun toBucket(ang: Double) = Math.floorMod(Math.round(ang / (2 * Math.PI) * BUS_HEADINGS).toInt(), BUS_HEADINGS)
                fun bucketAt(d: Double) = toBucket(angleAt(d))
                val feats = ArrayList<Feature>()
                val t = clock()
                // De vuelta de tener la app cerrada un rato: cada bus ya está en su sitio, sin recorrer de golpe lo que faltaba
                if (lastStep > 0 && t - lastStep > 4) fleet.driving.forEach { it.place(t, fleet.stopAt, fleet.cruise) }
                fleet.step(t, if (lastStep == 0.0) 0.02 else (t - lastStep).coerceIn(0.001, 0.3)); lastStep = t
                val waiting = fleet.driving.filter { it.waiting(t) }
                for (b in fleet.buses.asReversed()) if (b.visible && b !in waiting) smoothPt(b.d)?.let { (la, lo) ->
                    var bucket = toBucket(angleAt(b.d))
                    if (b.braking && !lite) {
                        if (added.add(bucket)) st.addImage("bus3d-${bucket + BUS_HEADINGS}", busSprite(bucket, density, braking = true))
                        bucket += BUS_HEADINGS
                    }
                    feats.add(Feature.fromGeometry(Point.fromLngLat(lo, la)).also {
                        it.addNumberProperty("b", bucket)
                        it.addNumberProperty("o", b.alpha)
                        it.addNumberProperty("s", if (calm) 1f else springAt(t - born.getOrPut(b) { t }, 1.8, 6.0))
                        it.addStringProperty("t", when (b.phase) {
                            MovingBus.Phase.Driving -> "${b.announced} min"
                            MovingBus.Phase.Arriving -> "Llegando"
                            MovingBus.Phase.Stopped -> "En la parada"
                            MovingBus.Phase.Leaving -> ""
                        })
                    })
                }
                // El primer bus que aún no ha salido de cabecera
                val parked = (waiting.filter { it.visible }.mapNotNull { it.departAt } + listOfNotNull(scheduledIn?.takeIf { it > t })).minOrNull()?.let { (it - t) / 60 }
                if (parked != null) {
                    pointAt(pts, 0.0)?.let { (la, lo) ->
                        val whenMs = System.currentTimeMillis() + (parked * 60_000).toLong()
                        val hhmm = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(whenMs))
                        feats.add(Feature.fromGeometry(Point.fromLngLat(lo, la)).also { it.addNumberProperty("b", bucketAt(0.0)); it.addStringProperty("t", "Sale de aquí a las $hhmm") })
                    }
                }
                st.getSourceAs<GeoJsonSource>(BUSES_SOURCE)?.setGeoJson(FeatureCollection.fromFeatures(feats))
            }
            delay(if (fleet.buses.isEmpty()) 250 else if (lite) 100 else 33)
        }
    }

    // Vibración suave del autobús: solo cambia un desplazamiento de unos píxeles, no los datos
    LaunchedEffect(map, route, liteV) {
        val mp = map ?: return@LaunchedEffect
        if (route == null || isLowEndDevice(context)) return@LaunchedEffect
        val t0 = System.currentTimeMillis()
        while (true) {
            val t = (System.currentTimeMillis() - t0) / 1000.0
            val v = (Math.sin(t * 21) * 0.5 + Math.sin(t * 34) * 0.25).toFloat()
            mp.style?.getLayerAs<SymbolLayer>(BUSES_LAYER)?.setProperties(PropertyFactory.iconTranslate(arrayOf(0f, v)))
            delay(60)
        }
    }

    // Avisos de tráfico: se piden al abrir el mapa y cada 5 minutos con la app a la vista
    val noticeOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(noticeOwner) {
        noticeOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { while (true) { launch { Notices.refreshBus() }; Notices.refreshTraffic(); noticeNow = System.currentTimeMillis(); delay(60_000) } }
    }
    LaunchedEffect(Notices.city.list, noticeNow, map, styleTick, camTick) {
        val now = System.currentTimeMillis()
        val list = Notices.traffic.filter { it.kind == NoticeKind.Closed && it.lat != null && it.stage(now) == 0 }
        if (list.isEmpty()) { if (cuts.isNotEmpty()) cuts = emptyMap(); return@LaunchedEffect }
        delay(350)   // con el mapa quieto
        // Solo se busca el nombre de las calles cercanas a la cámara (las que el mapa ya ha cargado),
        // con una sola consulta; el resto del trabajo va fuera del hilo principal para no frenar la app
        val cam = map?.cameraPosition; val at = cam?.target
        val want = if (at == null || cam.zoom < 13.0) emptyList() else list.filter { n ->
            StreetCuts.needsName(n.id) && StreetCuts.key(n.place) != null &&
                abs(n.lat!! - at.latitude) * 111_000 < 2500 && abs(n.lon!! - at.longitude) * 82_000 < 2500
        }
        if (want.isEmpty() && cuts.keys == list.map { it.id }.toSet()) return@LaunchedEffect
        val src = map?.style?.getSourceAs<org.maplibre.android.style.sources.VectorSource>("openmaptiles")
        val feats = if (want.isEmpty() || src == null) emptyList()
            else runCatching { src.querySourceFeatures(arrayOf("transportation_name"), Expression.has("name")) }.getOrNull().orEmpty()
        cuts = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            val named = want.associate { n ->
                val key = StreetCuts.key(n.place)!!
                n.id to runCatching {
                    feats.filter { f -> StreetCuts.norm(f.getStringProperty("name") ?: "").contains(key) }.flatMap { f ->
                        when (val g = f.geometry()) {
                            is LineString -> listOf(g.coordinates())
                            is org.maplibre.geojson.MultiLineString -> g.coordinates()
                            else -> emptyList()
                        }
                    }.map { pts -> IntArray(pts.size * 2) { i -> val p = pts[i / 2]; ((if (i % 2 == 0) p.latitude() else p.longitude()) * 1e5).toInt() } }
                }.getOrNull()
            }
            list.mapNotNull { n -> StreetCuts.piece(context, n, named[n.id])?.let { n.id to it } }.toMap()
        }
    }
    LaunchedEffect(map, Notices.city.list, Notices.roads.list, noticeNow) {
        map?.style?.getSourceAs<GeoJsonSource>(NOTICES_SOURCE)?.setGeoJson(noticeCollection())
    }
    // El aviso abierto, si es una calle cortada: su tramo se dibuja desde el centro hacia los lados
    val cutPicked = cutOn?.let { id -> cuts[id]?.let { id to it } }
    LaunchedEffect(map, styleTick, cutPicked) {
        val src = { map?.style?.getSourceAs<GeoJsonSource>(CUTS_SOURCE) }
        if (cutPicked == null) { cutShown = null; src()?.setGeoJson(cutCollection()); return@LaunchedEffect }
        val (id, pts) = cutPicked
        if (calm) { cutShown = cutPicked; src()?.setGeoJson(cutCollection()); return@LaunchedEffect }
        val t0 = System.nanoTime(); val ms = 650f
        while (true) {
            val f = ((System.nanoTime() - t0) / 1e6f / ms).coerceAtMost(1f)
            cutShown = id to growFromMiddle(pts, androidx.compose.animation.core.FastOutSlowInEasing.transform(f))
            src()?.setGeoJson(cutCollection())
            if (f >= 1f) break
            androidx.compose.runtime.withFrameNanos { }
        }
    }

    // Marca de tu ubicación
    LaunchedEffect(map, userLoc) {
        val to = userLoc; val from = shownUser
        val src = { map?.style?.getSourceAs<GeoJsonSource>(USER_SOURCE) }
        val far = from == null || to == null || distanceMeters(from.first, from.second, to.first, to.second) > 250.0
        if (far || Motion.calm(context)) { shownUser = to; src()?.setGeoJson(userCollection()); return@LaunchedEffect }
        val t0 = System.nanoTime(); val ms = 650.0
        while (true) {
            val f = ((System.nanoTime() - t0) / 1e6 / ms).coerceAtMost(1.0)
            val e = 1 - (1 - f) * (1 - f) * (1 - f)
            shownUser = (from!!.first + (to!!.first - from.first) * e) to (from.second + (to.second - from.second) * e)
            src()?.setGeoJson(userCollection())
            if (f >= 1.0) break
            androidx.compose.runtime.withFrameNanos { }
        }
    }

    // Brújula: la flecha de tu ubicación apunta hacia donde miras (el mapa no gira).
    // Solo escucha el sensor con la app en primer plano y redibuja si el giro pasa de 4°.
    @Suppress("DEPRECATION")
    val lifecycle = androidx.compose.ui.platform.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val sm = context.getSystemService(android.content.Context.SENSOR_SERVICE) as? android.hardware.SensorManager
        val sensor = sm?.getDefaultSensor(android.hardware.Sensor.TYPE_ROTATION_VECTOR)
            ?: sm?.getDefaultSensor(android.hardware.Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR)
        val rot = FloatArray(9); val ori = FloatArray(3)
        val listener = object : android.hardware.SensorEventListener {
            override fun onSensorChanged(e: android.hardware.SensorEvent) {
                android.hardware.SensorManager.getRotationMatrixFromVector(rot, e.values)
                android.hardware.SensorManager.getOrientation(rot, ori)
                val deg = ((Math.toDegrees(ori[0].toDouble()) + 360.0) % 360.0).toFloat()
                val old = userHeading.floatValue
                val diff = if (old.isNaN()) 360f else kotlin.math.abs(((deg - old + 540f) % 360f) - 180f)
                if (diff >= 4f) userHeading.floatValue = deg
            }
            override fun onAccuracyChanged(s: android.hardware.Sensor?, a: Int) {}
        }
        val obs = androidx.lifecycle.LifecycleEventObserver { _, ev ->
            when (ev) {
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> if (sensor != null) sm?.registerListener(listener, sensor, 66_000)
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> sm?.unregisterListener(listener)
                else -> {}
            }
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs); sm?.unregisterListener(listener) }
    }
    LaunchedEffect(map) {
        val m = map ?: return@LaunchedEffect
        snapshotFlow { userHeading.floatValue }.collect { h ->
            if (h.isNaN()) return@collect
            m.style?.getLayerAs<SymbolLayer>(USER_LAYER)?.setProperties(
                PropertyFactory.iconImage(ICON_USER_ARROW),
                PropertyFactory.iconRotate(h),
            )
        }
    }

    // Cada pulsación de "Mi ubicación" lanza el vuelo, aunque la posición no haya cambiado.
    LaunchedEffect(map, locateTick) {
        val m = map ?: return@LaunchedEffect
        val u = userLoc ?: return@LaunchedEffect
        if (locateTick != lastHandledLocateTick) {
            lastHandledLocateTick = locateTick
            // Con la parada abierta, "Mi ubicación" centra en el hueco de mapa que queda libre encima de la barra
            val pad = (sheetProgress.value.coerceIn(0f, 1f) * sheetRisePx.floatValue).toDouble()
            val me = LatLng(u.first, u.second)
            val z = locateZoomOverride ?: LOCATE_ZOOM
            lastLocateZoom = z
            val still = Motion.calm(context)
            val dur = flyTo(m, me, z, pad, arc = !still)
            locateZoomOverride = null
            if (!still) {
                delay((dur * 0.95).toLong())
                // dos ondas que salen de ti y la flecha da un saltito
                val at = Point.fromLngLat(me.longitude, me.latitude)
                val pulseSrc = { m.style?.getSourceAs<GeoJsonSource>(PULSE_SOURCE) }
                val t0 = System.nanoTime()
                try {
                    while (true) {
                        val u = (System.nanoTime() - t0) / 1e9
                        if (u > 1.45) break
                        val rings = (0 until 2).mapNotNull { k ->
                            val v = (u - k * 0.28) / 1.1
                            if (v <= 0 || v >= 1) null else {
                                val q = 1 - (1 - v) * (1 - v) * (1 - v)
                                Feature.fromGeometry(at).apply {
                                    addNumberProperty("r", 9 + 65 * q); addNumberProperty("sw", 1.9 - 0.8 * q)
                                    addNumberProperty("sa", 0.75 * (1 - q)); addNumberProperty("fa", 0.10 * (1 - q))
                                }
                            }
                        }
                        pulseSrc()?.setGeoJson(FeatureCollection.fromFeatures(rings))
                        if (u <= 0.9) m.style?.getLayer(USER_LAYER)?.setProperties(PropertyFactory.iconSize((1 + 0.32 * kotlin.math.exp(-5 * u) * kotlin.math.sin(15 * u)).toFloat()))
                        androidx.compose.runtime.withFrameNanos { }
                    }
                } finally {
                    pulseSrc()?.setGeoJson(FeatureCollection.fromFeatures(emptyList<Feature>()))
                    m.style?.getLayer(USER_LAYER)?.setProperties(PropertyFactory.iconSize(1f))
                }
            }
        }
    }
    // Al bajar la barra se quita ese margen sin mover lo que ves, para que todo vuelva a centrarse en la pantalla
    LaunchedEffect(map) {
        val m = map ?: return@LaunchedEffect
        snapshotFlow { sheetProgress.value <= 0.001f }.collect { closed ->
            val p = m.cameraPosition.padding
            if (closed && p != null && p.size >= 4 && p[3] > 1.0) {
                val c = m.projection.fromScreenLocation(android.graphics.PointF(mapViewW(m) / 2f, mapViewH(m) / 2f))
                m.moveCamera(CameraUpdateFactory.newCameraPosition(
                    CameraPosition.Builder(m.cameraPosition).target(c).padding(0.0, 0.0, 0.0, 0.0).build(),
                ))
            }
        }
    }

    // Bocadillos: con mucho zoom, las paradas que tienes cerca del centro (≤ 120 dp, máx. 3) muestran sus próximos buses.
    // Siguen visibles mientras no te alejes bastante (240 dp) y los tiempos de las paradas cercanas se precargan.
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    val busCache = remember { androidx.compose.runtime.mutableStateMapOf<Int, Pair<Long, BusResult>>() }
    val inFlight = remember { HashSet<Int>() }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    fun loadStop(id: Int, maxAgeMs: Long) {
        val old = busCache[id]
        if (old != null && System.currentTimeMillis() - old.first < maxAgeMs) return
        if (!inFlight.add(id)) return
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { fetchBuses(context, id) }.getOrNull() }
            if (r != null) busCache[id] = System.currentTimeMillis() to r
            inFlight.remove(id)
        }
    }
    LaunchedEffect(camTick, zoom, route, map) {
        val mp = map
        if (mp == null || route != null || zoom < BUBBLE_ZOOM - 0.6) { bubbleStops = emptyList(); return@LaunchedEffect }
        val c = mp.cameraPosition.target ?: return@LaunchedEffect
        val cs = mp.projection.toScreenLocation(c)
        fun dp(st: Stop): Double {
            val q = mp.projection.toScreenLocation(LatLng(st.lat, st.lon))
            return Math.hypot((q.x - cs.x).toDouble(), (q.y - cs.y).toDouble()) / density
        }
        fun setStops(l: List<Stop>) { if (l.map { it.id } != bubbleStops.map { it.id }) bubbleStops = l }
        val dm0 = context.resources.displayMetrics
        fun onScreen(st: Stop): Boolean {
            val q = mp.projection.toScreenLocation(LatLng(st.lat, st.lon))
            return q.x >= 0 && q.x <= dm0.widthPixels && q.y >= 90 * density + headPx && q.y <= dm0.heightPixels - 130 * density
        }
        val kept = bubbleStops.filter { zoom >= BUBBLE_ZOOM && dp(it) <= 240.0 && onScreen(it) }
        setStops(kept)                      // se quitan al instante solo si te alejas bastante
        // Sin esperar a que pares: se recalcula en cada fotograma mientras mueves el dedo.
        // Solo se miran las paradas de alrededor del centro (filtro rápido por coordenadas) para que vaya fluido.
        val dLat = 0.004; val dLon = 0.0055
        val around = currentStops.filter { kotlin.math.abs(it.lat - c.latitude) < dLat && kotlin.math.abs(it.lon - c.longitude) < dLon }
        val near = if (zoom >= BUBBLE_ZOOM) around.filter { dp(it) <= 120.0 } else emptyList()
        // Si en pantalla se ven pocas paradas (1-2), también cuentan aunque estén en un borde: seguro que quieres verlas
        val dm = context.resources.displayMetrics
        val seen = if (zoom >= BUBBLE_ZOOM) around.filter {
            val q = mp.projection.toScreenLocation(LatLng(it.lat, it.lon))
            q.x >= 16 * density && q.x <= dm.widthPixels - 16 * density && q.y >= 130 * density + headPx && q.y <= dm.heightPixels - 230 * density
        } else emptyList()
        val wanted = if (seen.size in 1..2) seen else near
        // Solo un bocadillo: el de la parada más cercana al centro. Se mantiene el actual salvo que otra quede bastante más centrada.
        val cand = (wanted + kept).distinctBy { it.id }
        val cur = kept.firstOrNull()
        val best = cand.minByOrNull { dp(it) }
        val pick = if (cur != null && best != null && dp(best) > dp(cur) - 14.0) cur else best
        setStops(listOfNotNull(pick))
    }
    // Precarga continua: paradas a ≤ 800 m del centro (máx. 40, 8 consultas a la vez), de la más cercana a la más lejana, independiente de los movimientos de cámara
    LaunchedEffect(map, route) {
        while (true) {
            val mp = map
            val c = mp?.cameraPosition?.target
            if (mp != null && c != null && route == null && zoom >= BUBBLE_ZOOM - 3.0) {
                val shownIds = bubbleStops.map { it.id }.toSet()
                currentStops.asSequence()
                    .map { it to distanceMeters(c.latitude, c.longitude, it.lat, it.lon) }
                    .filter { it.second <= 800.0 }.sortedBy { it.second }.take(40)
                    .forEach { if (inFlight.size < 8) loadStop(it.first.id, if (it.first.id in shownIds) 12_000 else 40_000) }
            }
            delay(400)
        }
    }

    Box(
        Modifier.fillMaxSize().onGloballyPositioned { mapOrigin = it.positionInRoot() }.pointerInput(map) {
            // Arrastre que empieza encima de un bocadillo: lo gestiona este contenedor (que no se mueve ni desaparece),
            // así el mapa sigue al dedo todo el rato y los bocadillos siguen apareciendo mientras deslizas.
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val rootPt = down.position + mapOrigin
                val hit = bubbleRects.entries.firstOrNull { (id, r) -> id in shownBubbleIds && r.contains(rootPt) }?.key ?: return@awaitEachGesture
                val slop = viewConfiguration.touchSlop
                var total = androidx.compose.ui.geometry.Offset.Zero
                var dragged = false
                try {
                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (!ch.pressed) break
                        val d = ch.position - ch.previousPosition
                        total += d
                        if (!dragged && total.getDistance() > slop) { dragged = true; dragHiddenId = hit }
                        if (dragged) { map?.scrollBy(d.x, d.y); camTick++; ch.consume() }
                    }
                } finally { if (dragged) dragHiddenId = -1 }
            }
        }.pointerInput(map) {
            // Rueda del ratón (emulador en el PC): zoom hacia el puntero. Se intercepta antes que el resto de la interfaz.
            awaitPointerEventScope {
                while (true) {
                    val ev = awaitPointerEvent(PointerEventPass.Initial)
                    if (ev.type == PointerEventType.Scroll) {
                        val ch = ev.changes.first()
                        val mp = map
                        if (mp != null && ch.scrollDelta.y != 0f) {
                            mp.cancelTransitions()
                            mp.animateCamera(
                                CameraUpdateFactory.zoomBy(-ch.scrollDelta.y * 0.5, android.graphics.Point(ch.position.x.toInt(), ch.position.y.toInt())), 120,
                            )
                            ev.changes.forEach { it.consume() }
                        }
                    }
                }
            }
        },
    ) {
        val backdrop = rememberBackdrop()
        AndroidView(
            modifier = Modifier.fillMaxSize().backdropSource(backdrop),
            factory = {
                (mapView.parent as? android.view.ViewGroup)?.removeView(mapView)
                mapView
            },
            onRelease = { (it.parent as? android.view.ViewGroup)?.removeView(it) },
        )
        MapStageLayer(stage, map, dark, { camTick }, stopImage, markImage)
        // Con la tarjeta de un aviso abierta, los botones del mapa se apartan
        val buttonsFade by androidx.compose.animation.core.animateFloatAsState(if (Notices.card != null) 0f else 1f, tween(180), label = "botones")
        map?.let { m ->
            ZoomButtons(
                onZoomIn = { m.cancelTransitions(); m.animateCamera(CameraUpdateFactory.zoomIn()) },
                onZoomOut = { m.cancelTransitions(); m.animateCamera(CameraUpdateFactory.zoomOut()) },
                // Vista amplia de Vigo (para quien no usa su ubicación y se pierde por el mapa)
                onReset = { m.cancelTransitions(); m.animateCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder().target(VIGO).zoom(12.4).tilt(0.0).bearing(0.0).build()), 900) },
                onLocate = onLocate, backdrop = backdrop,
                notices = Notices.traffic.count { it.activeNow(noticeNow) && it.kind != NoticeKind.Info },
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 14.dp, bottom = barZone() + 12.dp).riseWithSheet().graphicsLayer { alpha = buttonsFade },
            )
        }
        // Por encima de los bocadillos de las paradas (si no, se ven atravesando el panel)
        NoticeCard(
            Modifier.zIndex(10f).align(Alignment.BottomCenter).padding(start = 14.dp, end = 14.dp, bottom = barZone() + 12.dp),
            maxHeight = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.55f).dp, now = noticeNow,
        )
        NoticesPanel(
            Modifier.zIndex(10f).align(Alignment.BottomCenter).padding(start = 14.dp, end = 14.dp, bottom = barZone() + 12.dp),
            maxHeight = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.6f).dp, now = noticeNow,
        ) { n ->
            Notices.open = false
            cutOn = n.id.takeIf { it in cuts }
            map?.let { m -> m.cancelTransitions(); m.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(n.lat!!, n.lon!!), 17.0), 900) }
        }
        // Velo suave para que la hora y la batería se lean sobre el mapa
        Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(head + 14.dp).background(
            androidx.compose.ui.graphics.Brush.verticalGradient((if (dark) Color(0xFF080D1C) else Color.White).let { listOf(it.copy(alpha = 0.85f), it.copy(alpha = 0.45f), it.copy(alpha = 0f)) })))
        androidx.compose.animation.AnimatedVisibility(
            visible = MapPick.label != null,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = head - 8.dp),
            enter = androidx.compose.animation.slideInVertically(tween(380, easing = androidx.compose.animation.core.FastOutSlowInEasing)) { -it * 2 } + androidx.compose.animation.fadeIn(tween(250)),
            exit = androidx.compose.animation.slideOutVertically(tween(260)) { -it * 2 } + androidx.compose.animation.fadeOut(tween(200)),
        ) {
            var lastLabel by remember { mutableStateOf("") }
            MapPick.label?.let { lastLabel = it }
            Surface(Modifier.padding(12.dp), shape = RoundedCornerShape(24.dp), color = Color(0xFF0F1830), shadowElevation = 6.dp) {
                Row(Modifier.padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    PinIcon(Color(0xFF7FA8FF), 16.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(lastLabel, color = Color.White, fontSize = 14.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)
                    androidx.compose.material3.TextButton(onClick = { MapPick.cancel() }) { Text("Cancelar", color = Color(0xFF7FA8FF)) }
                }
            }
        }
        MapPick.drop?.let { d ->
            // El pin cae desde arriba con un pequeño rebote
            val fall = remember(d) { androidx.compose.animation.core.Animatable(0f) }
            LaunchedEffect(d) { fall.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.45f, stiffness = 500f)) }
            val pinW = 34.dp
            Box(
                Modifier.offset { androidx.compose.ui.unit.IntOffset((d.x - pinW.toPx() / 2).toInt(), (d.y - pinW.toPx()).toInt()) }
                    .graphicsLayer { translationY = -(1f - fall.value) * 90.dp.toPx(); alpha = (fall.value * 3f).coerceIn(0f, 1f) },
            ) { PinIcon(Color(0xFFE53935), pinW) }
        }
        var lastRoute by remember { mutableStateOf(route) }
        SideEffect { if (route != null) lastRoute = route else Motion.badgeTo = null }
        androidx.compose.animation.AnimatedVisibility(
            route != null, Modifier.align(Alignment.TopCenter).padding(top = head - 2.dp, start = 14.dp, end = 14.dp).fastFrames(),
            enter = androidx.compose.animation.fadeIn(tween(220, delayMillis = 140)) +
                androidx.compose.animation.slideInVertically(androidx.compose.animation.core.spring(0.66f, 220f, androidx.compose.ui.unit.IntOffset.VisibilityThreshold)) { -it } +
                androidx.compose.animation.scaleIn(androidx.compose.animation.core.spring(0.7f, 220f), 0.75f),
            exit = androidx.compose.animation.fadeOut(tween(160)) + androidx.compose.animation.slideOutVertically(tween(220)) { -it / 2 },
        ) { (route ?: lastRoute)?.let { RouteLabel(it, backdrop, onClearRoute) } }
        // Bocadillos: cada uno aparece y desaparece con animación; si dos están pegados se separan para no taparse
        val sizes = remember { androidx.compose.runtime.mutableStateMapOf<Int, androidx.compose.ui.unit.IntSize>() }
        val retained = remember { androidx.compose.runtime.mutableStateMapOf<Int, Stop>() }
        val activeIds = if (route == null && zoom >= BUBBLE_ZOOM)
            bubbleStops.filter { busCache[it.id]?.second?.buses?.isNotEmpty() == true }.map { it.id } else emptyList()
        val activeNow by rememberUpdatedState(activeIds)
        SideEffect { shownBubbleIds = activeIds.toSet() }
        val sideMemo = remember { HashSet<Int>() }
        LaunchedEffect(activeIds) { bubbleStops.filter { it.id in activeIds }.forEach { retained[it.id] = it } }
        val mp = map
        if (mp != null && retained.isNotEmpty()) {
            @Suppress("UNUSED_EXPRESSION") camTick   // se recoloca con cada movimiento
            val lift = with(androidx.compose.ui.platform.LocalDensity.current) { 20.dp.toPx() }
            val gap = 8 * density
            fun wOf(id: Int) = (sizes[id]?.width?.takeIf { it > 0 } ?: (90 * density).toInt()).toFloat()
            fun hOf(id: Int) = (sizes[id]?.height?.takeIf { it > 0 } ?: (60 * density).toInt()).toFloat()
            class Pos(val st: Stop, val x: Float, val y: Float)
            val pos = retained.values.map { st -> mp.projection.toScreenLocation(LatLng(st.lat, st.lon)).let { Pos(st, it.x, it.y) } }
                .sortedByDescending { it.y }      // primero las de abajo (más cerca de la cámara)
            val side = HashMap<Int, Int>()        // 0 = encima de la parada, -1 = a su izquierda (flecha a la derecha), 1 = a su derecha
            val extra = HashMap<Int, Float>()     // cuánto se sube un bocadillo (con un palito) si aun así no cabe
            val placed = ArrayList<FloatArray>()  // l, t, r, b
            val sideGap = 20 * density
            fun upRect(q: Pos, u: Float) = floatArrayOf(q.x - wOf(q.st.id) / 2, q.y - lift - u - hOf(q.st.id), q.x + wOf(q.st.id) / 2, q.y - lift - u)
            fun sideRect(q: Pos, sd: Int): FloatArray {
                val w = wOf(q.st.id); val h = hOf(q.st.id)
                return if (sd < 0) floatArrayOf(q.x - sideGap - w, q.y - h / 2, q.x - sideGap, q.y + h / 2)
                else floatArrayOf(q.x + sideGap, q.y - h / 2, q.x + sideGap + w, q.y + h / 2)
            }
            fun overlap(a: FloatArray, b: FloatArray) = a[0] < b[2] + gap && b[0] < a[2] + gap && a[1] < b[3] + gap && b[1] < a[3] + gap
            // grupos de bocadillos que se tapan: el de más a la izquierda se pone a la izquierda, el de más a la derecha a la derecha
            val grp = IntArray(pos.size) { it }
            fun find(i: Int): Int { var k = i; while (grp[k] != k) k = grp[k]; return k }
            // Con "memoria": un par que ya está a los lados no vuelve a ponerse encima hasta que haya bastante más espacio
            // (así no se descoloca de golpe por un pelín de zoom).
            val extraGap = 56 * density
            for (i in pos.indices) for (j in i + 1 until pos.size) {
                val sticky = pos[i].st.id in sideMemo || pos[j].st.id in sideMemo
                val a = upRect(pos[i], 0f); val b = upRect(pos[j], 0f)
                val g = if (sticky) extraGap else 0f
                if (a[0] < b[2] + g && b[0] < a[2] + g && a[1] < b[3] + g && b[1] < a[3] + g) grp[find(i)] = find(j)
            }
            val screenW = context.resources.displayMetrics.widthPixels.toFloat()
            val prevMemo = HashSet(sideMemo)
            sideMemo.clear()
            pos.indices.groupBy { find(it) }.values.filter { it.size >= 2 }.forEach { g ->
                val byX = g.sortedBy { pos[it].x }
                val l = pos[byX.first()]; val r = pos[byX.last()]
                val lr = sideRect(l, -1); val rr = sideRect(r, 1)
                // solo se pone de lado si cabe entera en pantalla; si no, se queda encima (y se sube si hace falta)
                if (lr[0] >= (if (l.st.id in prevMemo) 2f else 34f) * density) { side[l.st.id] = -1; sideMemo.add(l.st.id) }
                if (rr[2] <= screenW - (if (r.st.id in prevMemo) 2f else 34f) * density) { side[r.st.id] = 1; sideMemo.add(r.st.id) }
            }
            val offs = HashMap<Int, androidx.compose.ui.unit.IntOffset>()   // desplazamiento respecto a "encima de la parada"
            val below = HashSet<Int>()          // bocadillos puestos debajo de la parada para no taparte
            val belowGap = 17 * density         // por debajo del icono de la parada
            val userPt = currentUser?.let { u -> mp.projection.toScreenLocation(LatLng(u.first, u.second)) }
            for (q in pos) {
                val sd = side[q.st.id] ?: continue
                val r = sideRect(q, sd); val u0 = upRect(q, 0f)
                offs[q.st.id] = androidx.compose.ui.unit.IntOffset((r[0] - u0[0]).toInt(), (r[1] - u0[1]).toInt())
                placed.add(r)
            }
            for (q in pos) {
                val id = q.st.id
                if (id in side) continue
                // Siempre pegado a la parada (sin "palito"): si encima choca con otro bocadillo, se prueba debajo
                val up = 0f
                val ur = upRect(q, up)
                val clashUp = placed.any { overlap(ur, it) }
                val m8 = 8 * density
                val dx = if (ur[0] < m8) m8 - ur[0] else if (ur[2] > screenW - m8) (screenW - m8) - ur[2] else 0f
                // Si encima taparía tu flecha (estás justo encima de la parada), el bocadillo se pone debajo
                val near = 18 * density
                // ...y lo mismo si taparía otra parada cercana, para que se pueda tocar
                val neighPts = neighborsOf(q.st).map { mp.projection.toScreenLocation(LatLng(it.lat, it.lon)) }
                val ptsToKeep = listOfNotNull(userPt) + neighPts
                fun covers(r: FloatArray, pt: android.graphics.PointF) = pt.x > r[0] - near && pt.x < r[2] + near && pt.y > r[1] - near && pt.y < r[3] + near
                val upR = floatArrayOf(ur[0] + dx, ur[1], ur[2] + dx, ur[3] + lift - near)
                val hidesYou = ptsToKeep.any { covers(upR, it) }
                val dRect = floatArrayOf(ur[0] + dx, q.y + belowGap, ur[2] + dx, q.y + belowGap + hOf(id))
                val freeBelow = placed.none { overlap(dRect, it) } && ptsToKeep.none { covers(dRect, it) }
                if ((hidesYou || clashUp) && freeBelow) {
                    below.add(id); extra[id] = 0f
                    offs[id] = androidx.compose.ui.unit.IntOffset(dx.toInt(), (dRect[1] - upRect(q, 0f)[1]).toInt())
                    placed.add(dRect)
                    continue
                }
                extra[id] = up; offs[id] = androidx.compose.ui.unit.IntOffset(dx.toInt(), -up.toInt())
                placed.add(floatArrayOf(ur[0] + dx, ur[1], ur[2] + dx, ur[3]))
            }
            for (p in pos) {
                val st = p.st
                val up = extra[st.id] ?: 0f
                val res = busCache[st.id]?.second ?: continue
                val sd = side[st.id] ?: 0
                val targetOff = offs[st.id] ?: androidx.compose.ui.unit.IntOffset.Zero
                // El bocadillo desde el que arrastras sigue vivo (invisible) hasta que sueltas: así el arrastre no se corta
                // y los demás bocadillos siguen apareciendo mientras mueves el mapa.
                val visible = st.id in activeIds || st.id == dragHiddenId
                androidx.compose.runtime.key(st.id) {
                    val mode = sd * 10 + (if (st.id in below) 1 else 0)
                    val offAnim = remember { androidx.compose.animation.core.Animatable(targetOff, androidx.compose.ui.unit.IntOffset.VectorConverter) }
                    var lastMode by remember { mutableStateOf(mode) }
                    LaunchedEffect(targetOff, mode) {
                        if (mode != lastMode) { lastMode = mode; offAnim.animateTo(targetOff, androidx.compose.animation.core.tween(180)) }
                        else offAnim.snapTo(targetOff)
                    }
                    val animOff = if (offAnim.isRunning) offAnim.value else targetOff   // sin animación: pegado al instante
                    LaunchedEffect(visible) {
                        if (!visible) { delay(260); if (st.id !in activeNow && st.id != dragHiddenId) retained.remove(st.id) }
                    }
                    Box(
                        Modifier.layout { measurable, constraints ->
                            val pl = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                            layout(constraints.maxWidth, constraints.maxHeight) {
                                // posición base (encima) + desplazamiento animado → los cambios de colocación son suaves
                                pl.place((p.x - pl.width / 2f).toInt() + animOff.x, (p.y - pl.height - lift).toInt() + animOff.y)
                            }
                        },
                    ) {
                        // Al arrastrar desde el bocadillo se desvanece (sigue ahí, invisible, para que el arrastre no se corte)
                        val dragAlpha by androidx.compose.animation.core.animateFloatAsState(if (st.id == dragHiddenId) 0f else 1f, androidx.compose.animation.core.tween(150), label = "dragHide")
                        Box(Modifier.onSizeChanged { if (it.width > 0) sizes[st.id] = it }.onGloballyPositioned { bubbleRects[st.id] = it.boundsInRoot() }.graphicsLayer { alpha = dragAlpha }) {
                            val isBelow = st.id in below
                            val org = androidx.compose.ui.graphics.TransformOrigin(if (sd < 0) 1f else if (sd > 0) 0f else 0.5f, if (sd != 0) 0.5f else if (isBelow) 0f else 1f)
                            androidx.compose.animation.AnimatedVisibility(
                                visible = visible,
                                // Fundido cruzado: el nuevo aparece mientras el anterior se desvanece
                                enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(240, easing = androidx.compose.animation.core.LinearOutSlowInEasing)) +
                                    androidx.compose.animation.scaleIn(androidx.compose.animation.core.tween(240, easing = androidx.compose.animation.core.LinearOutSlowInEasing), initialScale = 0.92f, transformOrigin = org),
                                exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(200, easing = androidx.compose.animation.core.FastOutLinearInEasing)) +
                                    androidx.compose.animation.scaleOut(androidx.compose.animation.core.tween(200), targetScale = 0.95f, transformOrigin = org),
                            ) {
                                val maxDx = (wOf(st.id) / 2 - 16 * density).coerceAtLeast(0f)
                                StopBubble(res, side = sd, stemPx = up, below = isBelow, name = st.name, pointerDx = (-targetOff.x.toFloat()).coerceIn(-maxDx, maxDx)) { selectOrPick(st) }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Rótulo de la ruta: número de línea, destino y desde qué parada. Solo la X la cierra. */
@Composable
private fun RouteLabel(r: ActiveRoute, backdrop: Backdrop?, onClose: () -> Unit) {
    val shape = RoundedCornerShape(26.dp)
    val ink = floatInk(); val muted = if (isDark()) Color(0xFFB4BEDA) else Color(0xFF4A5674)
    val foot = r.pattern.line.isEmpty(); val second = r.second
    Row(Modifier.glass(backdrop, shape).clip(shape).fillMaxWidth().heightIn(min = 60.dp).padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        if (foot) WalkIcon(floatAccent(), 26.dp)
        else LinePill(r.pattern.line, Modifier.onGloballyPositioned { Motion.badgeTo = it.boundsInRoot() }.graphicsLayer { alpha = if (Motion.flight == null) 1f else 0f })
        if (second != null) { Spacer(Modifier.width(6.dp)); LinePill(second.pattern.line) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).padding(vertical = 9.dp)) {
            Text(
                if (foot) "A pie" else if (second != null) "Cambias en la parada ${r.destStop?.id}" else niceHeadsign(r.pattern.headsign),
                color = ink, fontSize = 15.sp, lineHeight = 19.sp, fontFamily = Jakarta, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            Text(
                if (foot) (if (r.stop.id < 0) "Hasta tu destino" else "Hasta la parada ${r.stop.id}")
                else if (second != null) "Sube en ${r.stop.id}, baja en ${second.destStop?.id}" else if (r.destStop != null) "Sube en ${r.stop.id}, baja en ${r.destStop.id}" else "Desde ${r.stop.name}",
                color = muted, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
        Box(Modifier.size(52.dp).clip(androidx.compose.foundation.shape.CircleShape).clickable(onClick = onClose).semantics { contentDescription = "Cerrar ruta" }, contentAlignment = Alignment.Center) {
            Text("✕", color = muted, fontSize = 17.sp)
        }
    }
}

/** Las paradas ya han brotado / avisos que ya han caído / ruta ya dibujada: solo se anima una vez. */
private var bloomed by mutableStateOf(false)
private var stopsUp by mutableStateOf(false)      // la capa de paradas está encendida
private const val STOPS_ON_ZOOM = 13.2
private const val STOPS_OFF_ZOOM = 12.9
/** Onda de paradas: velocidad (px/s) desde el centro, máximo en el aire a la vez y cuánto pasa cada una en el aire. */
private const val RAIN_SPEED_PX = 2000.0
private const val RAIN_MAX = 50
private const val RAIN_AIR = 0.38
private fun markOpacity() = PropertyFactory.iconOpacity(Expression.interpolate(Expression.linear(), Expression.zoom(),
    Expression.stop(MIN_ZOOM_FOR_STOPS.toFloat(), 0f), Expression.stop(FULL_ZOOM_FOR_STOPS.toFloat(), 1f)))
private val landed = HashSet<String>()
private var shownRoute: ActiveRoute? = null
private const val PAST_ALPHA = 0.4f

/** Espera [ms] o, si antes se mueve el mapa, hasta ese momento (entonces devuelve true). */
private suspend fun movedWithin(ms: Long, tick: () -> Int): Boolean {
    val start = tick()
    return kotlinx.coroutines.withTimeoutOrNull(ms) { snapshotFlow(tick).first { it != start } } != null
}

/** Aparecen con un fundido entre dos niveles de zoom. */
private fun grown(size: Float) = Expression.product(Expression.literal(size), Expression.coalesce(Expression.get("s"), Expression.literal(1f)))

/** Última pulsación de "Mi ubicación" ya animada (sobrevive a cambiar de pestaña o girar la pantalla). */
private var lastHandledLocateTick = 0

/**
 * Lleva la cámara a [target] con [targetZoom] en una sola animación suave (acercando o alejando).
 * Si la cámara ya está ahí, no hace nada. En viajes de más de 30 km se usa un vuelo con arco
 * para que se vea el trayecto.
 */
private fun mapViewW(m: MapLibreMap) = m.width
private fun mapViewH(m: MapLibreMap) = m.height

/** Devuelve cuánto dura el viaje (0 si ya estaba ahí). Con [arc], vuela: se aleja un poco a mitad de camino. */
private fun flyTo(map: MapLibreMap, target: LatLng, targetZoom: Double, bottomPad: Double = 0.0, arc: Boolean = false): Int {
    val cam = map.cameraPosition
    val start = cam.target ?: return 0
    val dist = distanceMeters(start.latitude, start.longitude, target.latitude, target.longitude)
    val oldPad = cam.padding?.getOrNull(3) ?: 0.0
    if (dist < 4.0 && abs(cam.zoom - targetZoom) < 0.1 && abs(oldPad - bottomPad) < 2.0) return 0

    map.cancelTransitions()
    val duration = (350 + 170 * ln(1 + dist / 500.0) / ln(2.0)).toInt().coerceIn(300, 1400)
    // El margen inferior hace que el punto quede en el centro de la zona visible (no detrás de la barra)
    val update = CameraUpdateFactory.newCameraPosition(
        CameraPosition.Builder(cam).target(target).zoom(targetZoom).padding(0.0, 0.0, 0.0, bottomPad).build(),
    )
    if (arc) {
        val d = (650 + 260 * ln(1 + dist / 500.0) / ln(2.0)).toInt().coerceIn(650, 1700)
        map.animateCamera(update, d); return d
    }
    if (dist > 30_000.0) map.animateCamera(update, duration) else map.easeCamera(update, duration)
    return duration
}

/** Botones de cristal del mapa: acercar y alejar en una píldora y, debajo, "Mi ubicación". */
@Composable
private fun ZoomButtons(onZoomIn: () -> Unit, onZoomOut: () -> Unit, onReset: () -> Unit, onLocate: (() -> Unit)?, backdrop: Backdrop?, notices: Int, modifier: Modifier = Modifier) {
    val ink = floatInk()
    val round = androidx.compose.foundation.shape.CircleShape
    Column(modifier.width(52.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
        // Con una parada abierta no queda sitio: se desvanece
        Box(Modifier.fadeWithSheet().bud(0)) { NoticesButton(backdrop, notices) { if (sheetProgress.value < 0.1f) { Notices.picked = null; Notices.card = null; Notices.open = true } } }
        Column(Modifier.bud(1).glass(backdrop, round).clip(round)) {
            GlassButton(ICON_PLUS, ink, 19.dp, "Acercar", onZoomIn)
            HorizontalDivider(Modifier.padding(horizontal = 13.dp), color = ink.copy(alpha = 0.12f))
            GlassButton(ICON_MINUS, ink, 19.dp, "Alejar", onZoomOut)
        }
        val turn = remember { androidx.compose.animation.core.Animatable(0f) }
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        val ctx = LocalContext.current
        Box(
            Modifier.bud(2).glass(backdrop, round).clip(round).size(52.dp)
                .clickable { onReset(); if (!Motion.calm(ctx)) scope.launch { turn.snapTo(0f); turn.animateTo(360f, tween(800, easing = androidx.compose.animation.core.FastOutSlowInEasing)) } }
                .semantics { contentDescription = "Ver toda la ciudad" },
            contentAlignment = Alignment.Center,
        ) { Box(Modifier.graphicsLayer { rotationZ = turn.value }) { ReloadIcon(ink, 21.dp) } }
        if (onLocate != null) {
            val bounce = remember { androidx.compose.animation.core.Animatable(1f) }
            Box(Modifier.bud(3).graphicsLayer {
                val p = bounce.value * 0.6f
                val s = if (bounce.value >= 1f) 1f else 1f - 0.1f * kotlin.math.exp(-9f * p) * kotlin.math.sin(18f * p)
                scaleX = s; scaleY = s
            }.glass(backdrop, round).clip(round)) {
                GlassButton(ICON_ME, floatAccent(), 22.dp, "Mi ubicación") {
                    if (!Motion.calm(ctx)) scope.launch { bounce.snapTo(0f); bounce.animateTo(1f, tween(600, easing = androidx.compose.animation.core.LinearEasing)) }
                    onLocate()
                }
            }
        }
    }
}

/** Al abrir la app los botones brotan de uno en uno, al ritmo de la barra. */
private fun Modifier.bud(i: Int) = graphicsLayer { val v = part(Motion.bar.value, 0.1f * i, 0.65f + 0.1f * i).let { if (Motion.bar.value >= 1f) Motion.bar.value else it }; scaleX = v; scaleY = v }

@Composable
private fun GlassButton(icon: String, tint: Color, iconSize: androidx.compose.ui.unit.Dp, description: String, onClick: () -> Unit) {
    Box(Modifier.size(52.dp).clickable(onClick = onClick).semantics { contentDescription = description }, contentAlignment = Alignment.Center) {
        PathIcon(icon, tint, iconSize)
    }
}

/** Mapa compartido que sobrevive a los cambios de pestaña (se destruye con la actividad). */
private class MapHolder(val activity: ComponentActivity, focus: Stop?, dark: Boolean) {
    val view: MapView = MapView(
        activity,
        MapLibreMapOptions.createFromAttributes(activity).textureMode(true)
            // Color que MapLibre pinta mientras carga (por defecto un crema claro: era el "fondo blanco")
            .foregroundLoadColor(AndroidColor.parseColor(if (dark) "#1F1B16" else "#F8F4F0")),
    ).also { it.setBackgroundColor(AndroidColor.parseColor(if (dark) "#1F1B16" else "#F8F4F0")) }
    var map: MapLibreMap? = null
    var styleDark: Boolean? = null
    var styleLoad = mapReload.intValue
    var lastFocusId: Int? = focus?.id
    var onMapReady: ((MapLibreMap) -> Unit)? = null
    var onZoom: ((Double) -> Unit)? = null
    var onTap: ((MapLibreMap, LatLng) -> Boolean)? = null
    private var camera: CameraPosition? = null

    fun saveCamera() { map?.let { camera = it.cameraPosition; lastCamera = it.cameraPosition } }

    init {
        // Rueda del ratón (emulador en el PC): acerca o aleja hacia el puntero.
        view.setOnGenericMotionListener { _, ev ->
            val mp = map
            if (mp != null && ev.action == android.view.MotionEvent.ACTION_SCROLL && ev.isFromSource(android.view.InputDevice.SOURCE_CLASS_POINTER)) {
                val v = ev.getAxisValue(android.view.MotionEvent.AXIS_VSCROLL)
                if (v != 0f) {
                    mp.cancelTransitions()
                    mp.animateCamera(
                        CameraUpdateFactory.zoomBy(v * 0.6, android.graphics.Point(ev.x.toInt(), ev.y.toInt())), 120,
                    )
                }
                true
            } else false
        }
        view.onCreate(null)
        val lc = activity.lifecycle
        lc.addObserver(LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> view.onStart()
                Lifecycle.Event.ON_RESUME -> view.onResume()
                Lifecycle.Event.ON_PAUSE -> view.onPause()
                Lifecycle.Event.ON_STOP -> view.onStop()
                Lifecycle.Event.ON_DESTROY -> { view.onDestroy(); if (current === this@MapHolder) current = null }
                else -> {}
            }
        })
        if (lc.currentState.isAtLeast(Lifecycle.State.STARTED)) view.onStart()
        if (lc.currentState.isAtLeast(Lifecycle.State.RESUMED)) view.onResume()
        view.getMapAsync { m ->
            m.setMinZoomPreference(3.0)
            m.setMaxZoomPreference(20.0)
            m.uiSettings.apply {
                isLogoEnabled = false
                isCompassEnabled = false
                isRotateGesturesEnabled = false   // siempre con el norte arriba
                isTiltGesturesEnabled = false
                isAttributionEnabled = false   // los créditos están en Ajustes > Datos
            }
            val saved = lastCamera
            m.cameraPosition = saved ?: CameraPosition.Builder()
                .target(if (focus != null) LatLng(focus.lat, focus.lon) else VIGO)
                .zoom(if (focus != null) FOCUS_ZOOM else DEFAULT_ZOOM)
                .build()
            m.addOnCameraMoveListener { onZoom?.invoke(m.cameraPosition.zoom) }
            m.addOnCameraMoveStartedListener { if (it == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) { stopFollowing(); mapTouched = true } }
            m.addOnCameraIdleListener { onZoom?.invoke(m.cameraPosition.zoom) }
            m.addOnMapClickListener { point -> onTap?.invoke(m, point) ?: false }
            map = m
            onMapReady?.invoke(m)
        }
    }

    companion object {
        private var current: MapHolder? = null
        /** Última cámara conocida: si la actividad se recrea (girar pantalla) se conserva. */
        var lastCamera: CameraPosition? = null

        fun forActivity(activity: ComponentActivity, @Suppress("UNUSED_PARAMETER") ctx: android.content.Context, focus: Stop?, dark: Boolean): MapHolder {
            current?.let { c ->
                if (c.activity === activity) return c
                c.saveCamera(); lastCamera = c.camera
            }
            return MapHolder(activity, focus, dark).also { current = it }
        }
    }
}


/** Icono de parada: insignia redonda con borde blanco y un autobús dentro (se ve igual en claro y en oscuro). */
private fun busIcon(sizePx: Float, colorHex: String): android.graphics.Bitmap {
    val s = sizePx.toInt().coerceAtLeast(24)
    val bmp = android.graphics.Bitmap.createBitmap(s, s, android.graphics.Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    val f = s / 100f
    val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    // sombra suave + borde blanco + fondo de color
    p.color = AndroidColor.argb(70, 0, 0, 0); c.drawCircle(50 * f, 53 * f, 46 * f, p)
    p.color = AndroidColor.parseColor(colorHex); c.drawCircle(50 * f, 50 * f, 44 * f, p)
    // autobús: carrocería, parabrisas, faros y ruedas
    p.color = AndroidColor.WHITE
    c.drawRoundRect(android.graphics.RectF(28 * f, 27 * f, 72 * f, 69 * f), 7 * f, 7 * f, p)
    p.color = AndroidColor.parseColor(colorHex)
    c.drawRoundRect(android.graphics.RectF(33 * f, 32 * f, 67 * f, 49 * f), 3 * f, 3 * f, p)
    c.drawRect(33 * f, 54 * f, 67 * f, 56 * f, p)
    c.drawCircle(38 * f, 62 * f, 3 * f, p); c.drawCircle(62 * f, 62 * f, 3 * f, p)
    p.color = AndroidColor.WHITE
    c.drawRect(32 * f, 68 * f, 40 * f, 75 * f, p); c.drawRect(60 * f, 68 * f, 68 * f, 75 * f, p)
    return bmp
}


fun niceHeadsign(h: String): String {
    val small = setOf("por", "de", "da", "do", "a", "e", "y", "-")
    val words = h.lowercase().split(' ').filter { it.isNotEmpty() }
    return words.mapIndexed { i, w ->
        if (i > 0 && w in small && words[i - 1] != "-") w else w.replaceFirstChar { it.uppercase() }
    }.joinToString(" ")
}



/** Bocadillo compacto con los próximos buses de una parada, con una puntita que señala la parada. */
@Composable
private fun StopBubble(res: BusResult, side: Int = 0, stemPx: Float = 0f, below: Boolean = false, pointerDx: Float = 0f, name: String = "", onDrag: (Float, Float) -> Unit = { _, _ -> }, onDragEnd: () -> Unit = {}, onClick: () -> Unit) {
    // Diseño B: píldora azul marino de una línea (sin blanco, que en modo oscuro deslumbraba)
    val bg = androidx.compose.ui.graphics.Color(0xFF24324F)
    val ink = androidx.compose.ui.graphics.Color(0xFFF2F5FB)
    val accent = androidx.compose.ui.graphics.Color(0xFF2F6FE0)
    val resNow by androidx.compose.runtime.rememberUpdatedState(res)
    val clickNow by androidx.compose.runtime.rememberUpdatedState(onClick)
    val card = remember { androidx.compose.runtime.movableContentOf {
        val shown = resNow.buses.sortedBy { it.minutes }.distinctBy { it.line }.take(3)
        Surface(
            modifier = Modifier.clickable(onClick = { clickNow() }),
            shape = androidx.compose.foundation.shape.CircleShape, color = bg, contentColor = ink, shadowElevation = 4.dp,
            border = androidx.compose.foundation.BorderStroke(1.dp, accent),
        ) {
            Row(Modifier.padding(start = 3.dp, end = 9.dp, top = 3.dp, bottom = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(20.dp).background(accent, androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
                    NavIcon(0, androidx.compose.ui.graphics.Color.White, 13.dp)
                }
                shown.forEachIndexed { i, b ->
                    androidx.compose.runtime.key(b.line) {
                        val v = remember { androidx.compose.animation.core.Animatable(0f) }
                        LaunchedEffect(Unit) { delay(30L + 60L * i); v.animateTo(1f, androidx.compose.animation.core.tween(220)) }
                        Row(Modifier.graphicsLayer { alpha = v.value }, verticalAlignment = Alignment.CenterVertically) {
                            if (i > 0) Text("·", color = androidx.compose.ui.graphics.Color(0xFF55617D), fontSize = 12.sp, modifier = Modifier.padding(horizontal = 5.dp))
                            else Spacer(Modifier.width(6.dp))
                            Text(
                                b.line, color = androidx.compose.ui.graphics.Color(0xFF1A1A1A),
                                fontSize = 11.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                                modifier = Modifier.background(colorFor(b.line), RoundedCornerShape(5.dp)).padding(horizontal = 5.dp, vertical = 1.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                (if (resNow.theoretical) "~" else "") + (if (b.minutes < 1) "ya" else "${b.minutes}'"),
                                fontSize = 12.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                            )
                        }
                    }
                }
            }
        }
    } }
    val tri: @Composable (Int) -> Unit = { dir ->   // 0 = hacia abajo, -1 = hacia la izquierda, 1 = hacia la derecha
        val vert = dir == 0 || dir == 2
        Canvas(Modifier.size(width = if (vert) 10.dp else 5.dp, height = if (vert) 5.dp else 10.dp)) {
            val path = androidx.compose.ui.graphics.Path().apply {
                when (dir) {
                    0 -> { moveTo(0f, 0f); lineTo(size.width, 0f); lineTo(size.width / 2f, size.height) }
                    2 -> { moveTo(0f, size.height); lineTo(size.width, size.height); lineTo(size.width / 2f, 0f) }
                    1 -> { moveTo(0f, 0f); lineTo(size.width, size.height / 2f); lineTo(0f, size.height) }
                    else -> { moveTo(size.width, 0f); lineTo(0f, size.height / 2f); lineTo(size.width, size.height) }
                }
                close()
            }
            drawPath(path, accent)
        }
    }
    when {
        side < 0 -> Row(verticalAlignment = Alignment.CenterVertically) { card(); tri(1) }      // bocadillo a la izquierda, flecha a la derecha
        side > 0 -> Row(verticalAlignment = Alignment.CenterVertically) { tri(-1); card() }     // bocadillo a la derecha, flecha a la izquierda
        below -> Column(horizontalAlignment = Alignment.CenterHorizontally) {                    // bocadillo debajo, puntita hacia arriba
            Box(Modifier.offset { androidx.compose.ui.unit.IntOffset(pointerDx.toInt(), 0) }) { tri(2) }
            card()
        }
        else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
            card()
            val shiftPtr = Modifier.offset { androidx.compose.ui.unit.IntOffset(pointerDx.toInt(), 0) }
            if (stemPx > 0f) Box(shiftPtr.width(3.dp).height(with(androidx.compose.ui.platform.LocalDensity.current) { stemPx.toDp() }).background(bg))
            Box(shiftPtr) { tri(0) }
        }
    }
}
