package io.github.nikonytal.chegoume

import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.awaitCancellation
import androidx.compose.animation.animateContentSize
import android.graphics.Color as AndroidColor
import android.graphics.RectF
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.graphics.asImageBitmap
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

private const val MIN_ZOOM_FOR_STOPS = 12.6
private const val FULL_ZOOM_FOR_STOPS = 13.8
fun routeRoom() = if (design == Design.Classic) 0f else RouteLive.lift.floatValue
private const val LOCATE_ZOOM = 16.5
const val AUTO_LOCATE_ZOOM = 15.4
var locateZoomOverride: Double? = null
var lastLocateZoom: Double? = null
private const val DEFAULT_ZOOM = 13.0
private const val FOCUS_ZOOM = 16.0
private val VIGO = LatLng(42.2406, -8.7207)

private const val STOPS_SOURCE = "vigobus-stops"
private const val STOPS_LAYER = "vigobus-stops-dots"
private const val FOCUS_LAYER = "vigobus-focus"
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
private const val RAIN_SOURCE = "vigobus-rain"
private const val LANDED_SOURCE = "vigobus-stops-landed"
private const val RAIN_LAYER = "vigobus-rain-stops"
private const val RAIN_SHADOW_LAYER = "vigobus-rain-shadow"
private const val PULSE_SOURCE = "vigobus-pulse"
private const val PULSE_LAYER = "vigobus-pulse-rings"
private const val USER_LAYER = "vigobus-user-dot"
private const val ICON_USER_DOT = "icon-user-dot"
private const val ICON_USER_ARROW = "icon-user-arrow"

private val userHeading = androidx.compose.runtime.mutableFloatStateOf(Float.NaN)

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
            moveTo(r, r * 0.30f)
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
    val head = headerZone()
    val headPx by rememberUpdatedState(with(androidx.compose.ui.platform.LocalDensity.current) { head.toPx() })
    val dark = LocalNight.current; val look = design

    val currentStops by rememberUpdatedState(stops)
    val currentSelect by rememberUpdatedState(onSelect)
    val currentFocus by rememberUpdatedState(focus)
    val currentRoute by rememberUpdatedState(route)
    val stopsById = remember(stops) { stops.associateBy { it.id } }

    val activity = context as ComponentActivity
    val holder = remember {
        MapHolder.forActivity(activity, MapLibre.getInstance(context).let { installMapTiles(context); context }, currentFocus, dark)
    }
    val mapView = holder.view
    androidx.compose.runtime.SideEffect {
        mapView.setBackgroundColor(AndroidColor.parseColor(if (dark) "#1F1B16" else "#F8F4F0"))
    }
    val stage = remember { MapStage() }
    var picked by remember { mutableStateOf<Int?>(null) }
    var popping by remember { mutableStateOf<Int?>(null) }
    val calm = Motion.calm(context)
    var drawingRoute by remember { mutableStateOf(false) }
    var noticeNow by remember { mutableStateOf(System.currentTimeMillis()) }
    var zoom by remember { mutableStateOf(holder.map?.cameraPosition?.zoom ?: if (focus != null) FOCUS_ZOOM else DEFAULT_ZOOM) }
    var map by remember { mutableStateOf(holder.map) }
    val bubbles = remember { BubbleState() }
    var mapOrigin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    var camTick by remember { mutableIntStateOf(0) }
    var cuts by remember { mutableStateOf<Map<String, List<Pair<Double, Double>>>>(emptyMap()) }
    var cutOn by remember { mutableStateOf<String?>(null) }
    val pickScope = androidx.compose.runtime.rememberCoroutineScope()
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
            val px = m.projection.toScreenLocation(point)
            val area = RectF(px.x - 28f, px.y - 28f, px.x + 28f, px.y + 28f)
            val hit = (if (currentRoute == null) m.queryRenderedFeatures(area, STOPS_LAYER, FOCUS_LAYER) else emptyList()).firstOrNull()
            val id = hit?.getNumberProperty("id")?.toInt()
            val stop = currentStops.firstOrNull { it.id == id }
            if (MapPick.label != null) { pickAt(m, stop?.lat ?: point.latitude, stop?.lon ?: point.longitude, stop); true }
            else if (stop != null) { pick(stop); currentSelect(stop); true }
            else {
                val notice = m.queryRenderedFeatures(area, NOTICES_LAYER, CUTS_LINE, CUTS_GLOW).firstOrNull()?.getStringProperty("id")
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

    val stopFeatures = remember(stops) {
        FeatureCollection.fromFeatures(stops.map { s ->
            Feature.fromGeometry(Point.fromLngLat(s.lon, s.lat)).also { it.addNumberProperty("id", s.id) }
        })
    }

    var shownUser by remember { mutableStateOf(userLoc) }
    fun userCollection(): FeatureCollection {
        val u = shownUser
        return if (u == null) FeatureCollection.fromFeatures(emptyList<Feature>())
        else FeatureCollection.fromFeatures(listOf(Feature.fromGeometry(Point.fromLngLat(u.second, u.first))))
    }

    val markImage = remember(design) { busIcon(34f * context.resources.displayMetrics.density, focusHex()).asImageBitmap() }
    var styleTick by remember { mutableIntStateOf(0) }
    fun hex(line: String) = routeHex(line, dark)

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
        val full = cuts[id]?.size == pts.size
        listOfNotNull(
            Feature.fromGeometry(LineString.fromLngLats(pts.map { Point.fromLngLat(it.second, it.first) })).also { it.addStringProperty("id", id) },
            if (!full) null else growFromMiddle(pts, 0.001f).first().let { c -> Feature.fromGeometry(Point.fromLngLat(c.second, c.first)).also { it.addStringProperty("id", id); it.addStringProperty("t", text) } },
        )
    })
    fun noticeCollection(): FeatureCollection {
        val now = System.currentTimeMillis()
        return FeatureCollection.fromFeatures(Notices.traffic.filter { it.lat != null && it.kind != NoticeKind.Info && (it.activeNow(now) && (calm || it.id in landed) || soon(it, now)) }.map { n ->
            val later = soon(n, now)
            val at = if (!later) "" else n.hours?.let { "%02d:%02d".format(it.first / 60, it.first % 60) }
                ?: java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(n.start))
            Feature.fromGeometry(Point.fromLngLat(n.lon!!, n.lat!!)).also {
                it.addStringProperty("id", n.id); it.addStringProperty("k", "notice-${n.kind}"); it.addBooleanProperty("soon", later); it.addStringProperty("at", at)
            }
        })
    }

    fun applyRoute(style: Style, r: ActiveRoute?, hidden: Boolean = false) {
        RouteDraw.remove(style)
        listOf(ROUTE_CASING, ROUTE_PAST, ROUTE_AHEAD, ROUTE_WALK, ROUTE_STOPS_LAYER).forEach { style.removeLayer(it) }
        listOf(ROUTE_SOURCE, ROUTE_STOPS_SOURCE).forEach { style.removeSource(it) }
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
                val path = readyWalk(w, leg.stop.lat to leg.stop.lon)
                lines.add(Feature.fromGeometry(LineString.fromLngLats(path.map { Point.fromLngLat(it.second, it.first) }))
                    .also { it.addStringProperty("k", "walk") })
            }
            val wt = leg.walkTo; val ds = leg.destStop
            if (wt != null && ds != null) {
                val path = readyWalk(ds.lat to ds.lon, wt)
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
            PropertyFactory.circleStrokeColor(dotHex()), PropertyFactory.circleStrokeWidth(2.2f),
            PropertyFactory.circleOpacity(show), PropertyFactory.circleStrokeOpacity(show)), below)
    }

    fun addOverlays(style: Style) {
        style.addSource(GeoJsonSource(STOPS_SOURCE, stopFeatures))
        val density = context.resources.displayMetrics.density
        style.addImage(ICON_STOP, busIcon(30f * density, stopHex()))
        style.addImage(ICON_FOCUS, busIcon(34f * density, focusHex()))
        style.addSource(GeoJsonSource(LANDED_SOURCE, FeatureCollection.fromFeatures(emptyList<Feature>())))
        val dots = SymbolLayer(STOPS_LAYER, LANDED_SOURCE).withProperties(
            PropertyFactory.iconImage(ICON_STOP),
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
        val base = busIcon(30f * density, stopHex())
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
        style.addLayer(SymbolLayer(NOTICES_LAYER, NOTICES_SOURCE).withProperties(
            PropertyFactory.iconOpacity(Expression.interpolate(Expression.linear(), Expression.zoom(),
                Expression.stop(MIN_ZOOM_FOR_STOPS.toFloat(), 0f),
                Expression.stop(FULL_ZOOM_FOR_STOPS.toFloat(), Expression.switchCase(Expression.get("soon"), Expression.literal(0.5f), Expression.literal(1f))))),
            PropertyFactory.iconImage(Expression.get("k")), PropertyFactory.iconAllowOverlap(true), PropertyFactory.iconIgnorePlacement(true),
            PropertyFactory.textField(Expression.get("at")), PropertyFactory.textFont(arrayOf("Noto Sans Bold")), PropertyFactory.textSize(11f),
            PropertyFactory.textColor(AndroidColor.parseColor(if (dark) "#FF8A8C" else "#C62828")),
            PropertyFactory.textHaloColor(AndroidColor.parseColor(if (dark) "#1F1B16" else "#F8F4F0")), PropertyFactory.textHaloWidth(1.6f),
            PropertyFactory.textAnchor(Property.TEXT_ANCHOR_TOP), PropertyFactory.textOffset(arrayOf(0f, 1.2f)), PropertyFactory.textAllowOverlap(true),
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

    LaunchedEffect(map, dark, look, mapReload.intValue) {
        val m = map ?: return@LaunchedEffect
        if (holder.styleDark == dark && holder.styleLook == look && holder.styleLoad == mapReload.intValue && m.style != null) return@LaunchedEffect
        holder.styleDark = dark; holder.styleLook = look; holder.styleLoad = mapReload.intValue
        val n = mapReload.intValue
        val json = mapColors(styles.getValue(dark), dark).let { if (n == 0) it else it.replace("/planet/app/", "/planet/app$n/") }
        m.setStyle(Style.Builder().fromJson(json)) { style -> addOverlays(style); styleTick++; Motion.mapReady = true }
    }

    LaunchedEffect(map, styleTick, liteVersion.intValue) {
        val st = map?.style ?: return@LaunchedEffect
        val lite = Motion.calm(context)
        fun z(vararg s: Pair<Float, Float>) = Expression.interpolate(Expression.linear(), Expression.zoom(), *s.map { Expression.stop(it.first, it.second) }.toTypedArray())
        st.getLayer("building-3d")?.setProperties(PropertyFactory.visibility(if (lite) Property.NONE else Property.VISIBLE),
            PropertyFactory.fillExtrusionOpacity(z(14f to 0f, 14.6f to 0.8f)))
        st.getLayer("building")?.let { b ->
            b.maxZoom = if (lite) 24f else 14.6f
            b.setProperties(if (lite) PropertyFactory.fillOpacity(1f) else PropertyFactory.fillOpacity(z(14.1f to 1f, 14.6f to 0f)))
        }
        st.getLayer("road_path_pedestrian")?.setProperties(PropertyFactory.lineOpacity(z(14f to 0f, 14.5f to 1f)))
    }
    LaunchedEffect(map, styleTick, Motion.revealed) {
        val m = map ?: return@LaunchedEffect
        if (bloomed || !Motion.revealed || m.style == null) return@LaunchedEffect
        bloomed = true
    }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(map, styleTick, bloomed, liteVersion.intValue, stops) {
        val m = map ?: return@LaunchedEffect
        if (!bloomed) return@LaunchedEffect
        val layer = m.style?.getLayer(STOPS_LAYER) ?: return@LaunchedEffect
        val landedSrc = { m.style?.getSourceAs<GeoJsonSource>(LANDED_SOURCE) }
        val rainSrc = { m.style?.getSourceAs<GeoJsonSource>(RAIN_SOURCE) }
        val empty = FeatureCollection.fromFeatures(emptyList<Feature>())
        rainSrc()?.setGeoJson(empty)
        if (Motion.calm(context)) { stopsUp = true; landedSrc()?.setGeoJson(stopFeatures); layer.setProperties(markOpacity()); return@LaunchedEffect }

        val feat = HashMap<Int, Feature>(stops.size * 2)
        stopFeatures.features()?.forEach { f -> f.getNumberProperty("id")?.toInt()?.let { feat[it] = f } }
        val landed = LinkedHashSet<Int>()
        val falling = HashMap<Int, Double>()
        fun now() = System.nanoTime() / 1e9
        var dirty = false; var flushedAt = 0.0
        fun flush() {
            landedSrc()?.setGeoJson(FeatureCollection.fromFeatures(landed.mapNotNull { feat[it] })); dirty = false; flushedAt = now()
        }
        fun inView(margin: Double): List<Stop> {
            val bb = m.projection.visibleRegion.latLngBounds
            val dLat = (bb.latitudeNorth - bb.latitudeSouth) * margin; val dLon = (bb.longitudeEast - bb.longitudeWest) * margin
            val s0 = bb.latitudeSouth - dLat; val n0 = bb.latitudeNorth + dLat; val w0 = bb.longitudeWest - dLon; val e0 = bb.longitudeEast + dLon
            return stops.filter { it.lat in s0..n0 && it.lon in w0..e0 }
        }
        if (stopsUp && zoom >= STOPS_OFF_ZOOM) inView(0.05).forEach { landed += it.id } else stopsUp = false
        flush(); layer.setProperties(PropertyFactory.iconOpacity(if (stopsUp) 1f else 0f))

        var firstWave = false; var lastCam: org.maplibre.android.camera.CameraPosition? = null; var checkedAt = 0.0
        var hideAt = -1.0; var raining = false
        val drop = 0.2
        val flushedAt2 = HashMap<Int, Double>()
        while (true) {
            val t = now(); val z = zoom
            val want = if (stopsUp) z >= STOPS_OFF_ZOOM else z >= STOPS_ON_ZOOM
            if (want != stopsUp) {
                stopsUp = want
                if (want) { hideAt = -1.0; if (landed.isNotEmpty()) { landed.clear(); flush() }; layer.setProperties(PropertyFactory.iconOpacity(1f)); lastCam = null; firstWave = true }
                else { falling.clear(); flushedAt2.clear(); rainSrc()?.setGeoJson(empty); raining = false; layer.setProperties(PropertyFactory.iconOpacity(0f)); hideAt = t + 0.26 }
            }
            if (hideAt > 0 && t >= hideAt) { landed.clear(); flush(); hideAt = -1.0 }
            if (stopsUp) {
                val cam = m.cameraPosition
                if (cam != lastCam && t - checkedAt > 0.1) {
                    lastCam = cam; checkedAt = t
                    val fresh = inView(0.0).filter { it.id !in landed && it.id !in falling }
                    if (firstWave && fresh.isNotEmpty()) {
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
                        if (v >= 0.3 && id !in landed) { landed += id; dirty = true }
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
            if (falling.isEmpty() && !dirty && hideAt < 0) { lifecycle.awaitMap(); delay(90) } else androidx.compose.runtime.withFrameNanos { }
        }
    }
    LaunchedEffect(map, styleTick, camTick, Notices.city.list, Notices.roads.list, noticeNow, Motion.mapShown, bloomed, drawingRoute) {
        val m = map ?: return@LaunchedEffect
        if (calm || !bloomed || !Motion.mapShown || drawingRoute || m.cameraPosition.zoom < 13.2 || m.style == null) return@LaunchedEffect
        delay(140)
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
    LaunchedEffect(Unit) {
        var up = false
        snapshotFlow { sheetProgress.value to sheetProgress.targetValue }.collect { (v, to) ->
            if (to > 0.5f) up = true
            if (up && to < 0.5f && v < 0.98f) { up = false; picked = null; popping = null; stage.tap = null }
        }
    }
    LaunchedEffect(stage.tap) {
        val tap = stage.tap ?: return@LaunchedEffect
        val moved = movedWithin(1150) { camTick }
        popping = null
        delay(if (moved) 60 else 200); if (stage.tap === tap) stage.tap = null
    }
    LaunchedEffect(map, styleTick, focus, picked, popping) {
        val st = map?.style ?: return@LaunchedEffect
        val id = picked ?: focus?.id ?: -1
        st.getLayerAs<SymbolLayer>(STOPS_LAYER)?.setFilter(Expression.neq(Expression.get("id"), Expression.literal(id)))
        st.getLayerAs<SymbolLayer>(FOCUS_LAYER)?.setFilter(Expression.eq(Expression.get("id"), Expression.literal(if (popping == id) -1 else id)))
    }

    LaunchedEffect(map, focus) {
        val m = map ?: return@LaunchedEffect
        val f = focus
        if (f != null && f.id != holder.lastFocusId) {
            holder.lastFocusId = f.id
            m.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(f.lat, f.lon), FOCUS_ZOOM))
        }
    }

    LaunchedEffect(map, route) {
        val mp = map ?: return@LaunchedEffect
        drawingRoute = false
        route?.let { prepareWalks(context, it) }
        val st = mp.style ?: return@LaunchedEffect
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
                val pts = listOf(leg.stop.lat to leg.stop.lon) + line.filterIndexed { i, _ -> i % 3 == 0 || i == line.size - 1 }.map { it.first to it.second } + listOfNotNull(leg.destStop?.let { it.lat to it.lon })
                val on = leg.pattern.stops.filter { it.second >= leg.distAtStop && (leg.endDist == null || it.second <= leg.endDist) }.mapNotNull { stopsById[it.first] }.map { it.lat to it.lon }
                if (pts.size >= 2) legs.add(RouteLeg(pts, on, hex(leg.pattern.line)))
                l = leg.second
            }
            launch {
                try {
                    delay(420)
                    RouteDraw.run(mp, legs, 1.7, dark, STOPS_LAYER)
                } finally {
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
            mp.easeCamera(CameraUpdateFactory.newLatLngBounds(b, (40 * dp).toInt(), (110 * dp + headPx).toInt(), (76 * dp).toInt(), ((120 + routeRoom()) * dp).toInt()), 700)
        }
    }

    val lean = if (look == Design.Ria && route != null && RouteLive.full && !isLowEndDevice(context)) 48.0 else 0.0
    LaunchedEffect(map, lean) {
        val mp = map ?: return@LaunchedEffect
        if (mp.cameraPosition.tilt == lean) return@LaunchedEffect
        delay(if (lean > 0) 260 else 0)
        mp.easeCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder(mp.cameraPosition).tilt(lean).build()), if (Motion.calm(context)) 1 else 800)
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        val rc = object : android.content.BroadcastReceiver() { override fun onReceive(c: android.content.Context?, i: android.content.Intent?) { liteVersion.intValue++ } }
        context.registerReceiver(rc, android.content.IntentFilter(android.os.PowerManager.ACTION_POWER_SAVE_MODE_CHANGED))
        onDispose { context.unregisterReceiver(rc) }
    }
    RouteBuses(map, route, dark, headPx, drawingRoute)

    val noticeOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(noticeOwner) {
        noticeOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { while (true) { launch { Notices.refreshBus() }; Notices.refreshTraffic(); noticeNow = System.currentTimeMillis(); delay(60_000) } }
    }
    LaunchedEffect(Notices.city.list, noticeNow, map, styleTick, camTick) {
        val now = System.currentTimeMillis()
        val list = Notices.traffic.filter { it.kind == NoticeKind.Closed && it.lat != null && it.stage(now) == 0 }
        if (list.isEmpty()) { if (cuts.isNotEmpty()) cuts = emptyMap(); return@LaunchedEffect }
        delay(350)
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

    CompassEffect()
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

    LaunchedEffect(map, locateTick) {
        val m = map ?: return@LaunchedEffect
        val u = userLoc ?: return@LaunchedEffect
        if (locateTick != lastHandledLocateTick) {
            lastHandledLocateTick = locateTick
            val pad = (sheetProgress.value.coerceIn(0f, 1f) * sheetRisePx.floatValue).toDouble()
            val me = LatLng(u.first, u.second)
            val z = locateZoomOverride ?: LOCATE_ZOOM
            lastLocateZoom = z
            val still = Motion.calm(context)
            val dur = flyTo(m, me, z, pad, arc = !still)
            locateZoomOverride = null
            if (!still) {
                delay((dur * 0.95).toLong())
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

    BubbleLoader(bubbles, map, route, zoom, camTick, stops, headPx)

    Box(
        Modifier.fillMaxSize().onGloballyPositioned { mapOrigin = it.positionInRoot() }.pointerInput(map) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val rootPt = down.position + mapOrigin
                if (bubbles.rects.none { (id, r) -> id in bubbles.shown && r.contains(rootPt) }) return@awaitEachGesture
                val slop = viewConfiguration.touchSlop
                var total = androidx.compose.ui.geometry.Offset.Zero
                var dragged = false
                while (true) {
                    val ev = awaitPointerEvent(PointerEventPass.Initial)
                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                    if (!ch.pressed) break
                    val d = ch.position - ch.previousPosition
                    total += d
                    if (!dragged && total.getDistance() > slop) dragged = true
                    if (dragged) { map?.scrollBy(d.x, d.y); camTick++; ch.consume() }
                }
            }
        }.pointerInput(map) {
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
        MapStageLayer(stage, map, dark, { camTick }, markImage)
        val buttonsFade by androidx.compose.animation.core.animateFloatAsState(if (Notices.card != null) 0f else 1f, tween(180), label = "botones")
        map?.let { m ->
            ZoomButtons(
                onZoomIn = { m.cancelTransitions(); m.animateCamera(CameraUpdateFactory.zoomIn()) },
                onZoomOut = { m.cancelTransitions(); m.animateCamera(CameraUpdateFactory.zoomOut()) },
                onReset = { m.cancelTransitions(); m.animateCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder().target(VIGO).zoom(12.4).tilt(0.0).bearing(0.0).build()), 900) },
                onLocate = onLocate, backdrop = backdrop,
                notices = Notices.traffic.count { it.activeNow(noticeNow) && it.kind != NoticeKind.Info },
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 14.dp, bottom = barZone() + 12.dp + (if (route != null) RouteLive.lift.floatValue else 0f).dp).riseWithSheet().graphicsLayer { alpha = buttonsFade },
            )
        }
        MapCredit(
            backdrop,
            Modifier.align(Alignment.BottomStart).padding(start = 14.dp, bottom = barZone() + 12.dp + (if (route != null) RouteLive.lift.floatValue else 0f).dp).fadeWithSheet().graphicsLayer { alpha = buttonsFade },
        )
        NoticeCard(
            backdrop,
            Modifier.zIndex(10f).align(Alignment.BottomCenter).padding(start = 14.dp, end = 14.dp, bottom = barZone() + 12.dp),
            maxHeight = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.55f).dp, now = noticeNow,
        )
        NoticesPanel(
            backdrop,
            Modifier.zIndex(10f).align(Alignment.BottomCenter).padding(start = 14.dp, end = 14.dp, bottom = barZone() + 12.dp),
            maxHeight = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.6f).dp, now = noticeNow,
        ) { n ->
            Notices.open = false
            cutOn = n.id.takeIf { it in cuts }
            map?.let { m -> m.cancelTransitions(); m.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(n.lat!!, n.lon!!), 17.0), 900) }
        }
        Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(head + 14.dp).background(
            androidx.compose.ui.graphics.Brush.verticalGradient((if (look == Design.Billete) MaterialTheme.colorScheme.background else if (dark) Color(0xFF080D1C) else Color.White).let { listOf(it.copy(alpha = 0.85f), it.copy(alpha = 0.45f), it.copy(alpha = 0f)) })))
        androidx.compose.animation.AnimatedVisibility(
            visible = MapPick.label != null,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = head - 8.dp),
            enter = androidx.compose.animation.slideInVertically(tween(380, easing = androidx.compose.animation.core.FastOutSlowInEasing)) { -it * 2 } + androidx.compose.animation.fadeIn(tween(250)),
            exit = androidx.compose.animation.slideOutVertically(tween(260)) { -it * 2 } + androidx.compose.animation.fadeOut(tween(200)),
        ) {
            var lastLabel by remember { mutableStateOf("") }
            MapPick.label?.let { lastLabel = it }
            Surface(Modifier.padding(12.dp), shape = RoundedCornerShape(24.dp), color = if (look == Design.Classic) Color(0xFF0F1830) else Color(AndroidColor.parseColor(stopHex())), shadowElevation = 6.dp) {
                Row(Modifier.padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    PinIcon(Color(0xFF7FA8FF), 16.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(lastLabel, color = Color.White, fontSize = 14.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)
                    androidx.compose.material3.TextButton(onClick = { MapPick.cancel() }) { Text("Cancelar", color = Color(0xFF7FA8FF)) }
                }
            }
        }
        MapPick.drop?.let { d ->
            val fall = remember(d) { androidx.compose.animation.core.Animatable(0f) }
            LaunchedEffect(d) { fall.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.45f, stiffness = 500f)) }
            val pinW = 34.dp
            Box(
                Modifier.offset { androidx.compose.ui.unit.IntOffset((d.x - pinW.toPx() / 2).toInt(), (d.y - pinW.toPx()).toInt()) }
                    .graphicsLayer { translationY = -(1f - fall.value) * 90.dp.toPx(); alpha = (fall.value * 3f).coerceIn(0f, 1f) },
            ) { PinIcon(Color(0xFFE53935), pinW) }
        }
        if (look == Design.Ria && route != null) RiaTrip(route, stops, head)
        if (look == Design.Billete && route != null) BilleteRouteStops(route, stops, Modifier.align(Alignment.BottomCenter).padding(start = 14.dp, end = 14.dp, bottom = barZone() + 8.dp))
        LaunchedEffect(route) { if (route == null) RouteLive.lift.floatValue = 0f }
        var lastRoute by remember { mutableStateOf(route) }
        SideEffect { if (route != null) lastRoute = route else Motion.badgeTo = null }
        androidx.compose.animation.AnimatedVisibility(
            route != null, Modifier.align(Alignment.TopCenter).padding(top = head - 2.dp, start = 14.dp, end = 14.dp).fastFrames(),
            enter = androidx.compose.animation.fadeIn(tween(220, delayMillis = 140)) +
                androidx.compose.animation.slideInVertically(androidx.compose.animation.core.spring(0.66f, 220f, androidx.compose.ui.unit.IntOffset.VisibilityThreshold)) { -it } +
                androidx.compose.animation.scaleIn(androidx.compose.animation.core.spring(0.7f, 220f), 0.75f),
            exit = androidx.compose.animation.fadeOut(tween(160)) + androidx.compose.animation.slideOutVertically(tween(220)) { -it / 2 },
        ) { (route ?: lastRoute)?.let { if (look == Design.Billete) BilleteRouteTop(it, onClearRoute) else RouteLabel(it, backdrop, onClearRoute) } }
        BubbleLayer(bubbles, map, route != null, zoom, { camTick }, stops, userLoc, selectOrPick)
    }
}

@Composable
private fun CompassEffect() {
    val context = LocalContext.current
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        val sm = context.getSystemService(android.content.Context.SENSOR_SERVICE) as? android.hardware.SensorManager ?: return@LaunchedEffect
        val sensor = sm.getDefaultSensor(android.hardware.Sensor.TYPE_ROTATION_VECTOR)
            ?: sm.getDefaultSensor(android.hardware.Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR) ?: return@LaunchedEffect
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
        combine(lifecycle.currentStateFlow, snapshotFlow { Motion.mapShown }) { s, shown -> s == Lifecycle.State.RESUMED && shown }
            .distinctUntilChanged().collectLatest { on ->
                if (on) try { sm.registerListener(listener, sensor, 66_000); awaitCancellation() } finally { sm.unregisterListener(listener) }
            }
    }
}

private const val CREDIT_MS = 5_000L

@Composable
private fun MapCredit(backdrop: Backdrop?, modifier: Modifier) {
    var open by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(true) }
    val web = androidx.compose.ui.platform.LocalUriHandler.current
    val seen = Motion.revealed && Motion.mapShown
    LaunchedEffect(open, seen) { if (open && seen) { delay(CREDIT_MS); open = false } }
    val muted = mutedInk()
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier.glass(backdrop, shape).clip(shape)
            .clickable(onClickLabel = if (open) "Abrir la licencia" else "Ver de dónde sale el mapa") { if (open) runCatching { web.openUri("https://www.openstreetmap.org/copyright") } else open = true }
            .semantics { contentDescription = "Datos del mapa: OpenStreetMap, OpenMapTiles y OpenFreeMap" }
            .animateContentSize(tween(260)).height(40.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(40.dp)) {
            drawCircle(muted, 8.dp.toPx(), style = androidx.compose.ui.graphics.drawscope.Stroke(1.6.dp.toPx()))
            drawCircle(muted, 1.1.dp.toPx(), center.copy(y = center.y - 3.4.dp.toPx()))
            drawLine(muted, center.copy(y = center.y - 0.6.dp.toPx()), center.copy(y = center.y + 3.8.dp.toPx()), 1.8.dp.toPx(), androidx.compose.ui.graphics.StrokeCap.Round)
        }
        if (open) Column(Modifier.padding(end = 15.dp)) {
            Text("© OpenStreetMap", color = floatAccent(), fontSize = 12.5.sp, lineHeight = 16.sp, fontFamily = TitleFont, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, maxLines = 1)
            Text("OpenMapTiles · OpenFreeMap", color = muted, fontSize = 10.5.sp, lineHeight = 14.sp, fontFamily = TextFont, maxLines = 1)
        }
    }
}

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
                color = ink, fontSize = 15.sp, lineHeight = 19.sp, fontFamily = TextFont, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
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

private var bloomed by mutableStateOf(false)
private var stopsUp by mutableStateOf(false)
private const val STOPS_ON_ZOOM = 13.2
private const val STOPS_OFF_ZOOM = 12.9
private const val RAIN_SPEED_PX = 2000.0
private const val RAIN_MAX = 50
private const val RAIN_AIR = 0.38
private fun markOpacity() = PropertyFactory.iconOpacity(Expression.interpolate(Expression.linear(), Expression.zoom(),
    Expression.stop(MIN_ZOOM_FOR_STOPS.toFloat(), 0f), Expression.stop(FULL_ZOOM_FOR_STOPS.toFloat(), 1f)))
private val landed = HashSet<String>()
private var shownRoute: ActiveRoute? = null
private const val PAST_ALPHA = 0.4f

private suspend fun movedWithin(ms: Long, tick: () -> Int): Boolean {
    val start = tick()
    return kotlinx.coroutines.withTimeoutOrNull(ms) { snapshotFlow(tick).first { it != start } } != null
}


private var lastHandledLocateTick = 0

private fun mapViewW(m: MapLibreMap) = m.width
private fun mapViewH(m: MapLibreMap) = m.height

private fun flyTo(map: MapLibreMap, target: LatLng, targetZoom: Double, bottomPad: Double = 0.0, arc: Boolean = false): Int {
    val cam = map.cameraPosition
    val start = cam.target ?: return 0
    val dist = distanceMeters(start.latitude, start.longitude, target.latitude, target.longitude)
    val oldPad = cam.padding?.getOrNull(3) ?: 0.0
    if (dist < 4.0 && abs(cam.zoom - targetZoom) < 0.1 && abs(oldPad - bottomPad) < 2.0) return 0

    map.cancelTransitions()
    val duration = (350 + 170 * ln(1 + dist / 500.0) / ln(2.0)).toInt().coerceIn(300, 1400)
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

@Composable
private fun ZoomButtons(onZoomIn: () -> Unit, onZoomOut: () -> Unit, onReset: () -> Unit, onLocate: (() -> Unit)?, backdrop: Backdrop?, notices: Int, modifier: Modifier = Modifier) {
    val ink = floatInk()
    val round = androidx.compose.foundation.shape.CircleShape
    Column(modifier.width(52.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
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

private fun Modifier.bud(i: Int) = graphicsLayer { val v = part(Motion.bar.value, 0.1f * i, 0.65f + 0.1f * i).let { if (Motion.bar.value >= 1f) Motion.bar.value else it }; scaleX = v; scaleY = v }

@Composable
private fun GlassButton(icon: String, tint: Color, iconSize: androidx.compose.ui.unit.Dp, description: String, onClick: () -> Unit) {
    Box(Modifier.size(52.dp).clickable(onClick = onClick).semantics { contentDescription = description }, contentAlignment = Alignment.Center) {
        PathIcon(icon, tint, iconSize)
    }
}

private class MapHolder(val activity: ComponentActivity, focus: Stop?, dark: Boolean) {
    val view: MapView = MapView(
        activity,
        MapLibreMapOptions.createFromAttributes(activity).textureMode(true)
            .foregroundLoadColor(AndroidColor.parseColor(if (dark) "#1F1B16" else "#F8F4F0")),
    ).also { it.setBackgroundColor(AndroidColor.parseColor(if (dark) "#1F1B16" else "#F8F4F0")) }
    var map: MapLibreMap? = null
    var styleDark: Boolean? = null
    var styleLook: Design? = null
    var styleLoad = mapReload.intValue
    var lastFocusId: Int? = focus?.id
    var onMapReady: ((MapLibreMap) -> Unit)? = null
    var onZoom: ((Double) -> Unit)? = null
    var onTap: ((MapLibreMap, LatLng) -> Boolean)? = null
    private var camera: CameraPosition? = null

    fun saveCamera() { map?.let { camera = it.cameraPosition; lastCamera = it.cameraPosition } }

    init {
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
                isRotateGesturesEnabled = false
                isTiltGesturesEnabled = false
                isAttributionEnabled = false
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

fun busIcon(sizePx: Float, colorHex: String): android.graphics.Bitmap {
    val s = sizePx.toInt().coerceAtLeast(24)
    val bmp = android.graphics.Bitmap.createBitmap(s, s, android.graphics.Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    val f = s / 100f
    val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    p.color = AndroidColor.argb(70, 0, 0, 0); c.drawCircle(50 * f, 53 * f, 46 * f, p)
    p.color = AndroidColor.parseColor(colorHex); c.drawCircle(50 * f, 50 * f, 44 * f, p)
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
