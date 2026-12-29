package io.github.nikonytal.chegoume

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

private const val BUSES_SOURCE = "vigobus-live-buses"
private const val BUSES_LAYER = "vigobus-live-buses-layer"
private const val ICON_LIVE_BUS = "icon-live-bus"
private const val BUSES_DOT_LAYER = "vigobus-live-buses-dot"
var mapTouched = false
private var busSkin: Triple<String?, Boolean, Lettering>? = null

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
fun roundedPts(p: RoutePattern): List<Triple<Double, Double, Int>> = synchronized(roundedCache) {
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


private fun grown(size: Float) = Expression.product(Expression.literal(size), Expression.coalesce(Expression.get("s"), Expression.literal(1f)))

@Composable
fun RouteBuses(map: MapLibreMap?, route: ActiveRoute?, dark: Boolean, head: Float, drawingRoute: Boolean) {
    val context = LocalContext.current
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val liteV = liteVersion.intValue
    val calm = Motion.calm(context)
    val headPx by rememberUpdatedState(head)
    val drawing by rememberUpdatedState(drawingRoute)
    LaunchedEffect(map, route, liteV, design) {
        val mp = map ?: return@LaunchedEffect
        fun clear() { mp.style?.getSourceAs<GeoJsonSource>(BUSES_SOURCE)?.setGeoJson(FeatureCollection.fromFeatures(emptyList<Feature>())) }
        val r = route
        RouteLive.at = null; RouteLive.text = ""
        if (r == null || r.pattern.pts.isEmpty()) { clear(); return@LaunchedEffect }
        val skin = r.pattern.line.takeIf { design == Design.Ria }; val busSize = context.resources.displayMetrics.density * (if (skin != null) 0.85f else 1f)
        val pts = roundedPts(r.pattern)
        val density = context.resources.displayMetrics.density
        val lite = isLowEndDevice(context)
        val fleet = BusFleet(r.distAtStop.toDouble(), pts.last().third.toDouble(), BUS_M_PER_MIN / 60)
        fun clock() = android.os.SystemClock.elapsedRealtime() / 1000.0
        fun mine(stopId: Int, b: Bus) = isOnPattern(context, stopId, b, r.pattern)
        var framed = false
        var scheduledIn: Double? = null
        mapTouched = false
        val opened = clock()
        launch {
            val variants = withContext(Dispatchers.IO) { loadRoutes(context) }.filter { p ->
                p.line == r.pattern.line && routeKey(p.headsign) == routeKey(r.pattern.headsign) && p.stops.any { it.first == r.stop.id }
            }.map { p -> p.stops.map { it.first }.toSet() }
            val common = r.pattern.stops.filter { s -> variants.all { s.first in it } }
            val locator = BusLocator(common, r.distAtStop.toDouble()) { id, upTo -> fetchSoonest(context, id, upTo)?.filter { mine(id, it) }?.map { it.minutes } }
            var lastLive = clock()
            while (true) {
                lifecycle.awaitMap()
                if (clock() - lastLive > 45) fleet.buses.clear()
                val res = withContext(Dispatchers.IO) { runCatching { fetchBuses(context, r.stop.id) }.getOrNull() }
                val mins = res?.buses?.filter { mine(r.stop.id, it) }?.map { it.minutes }?.sorted()?.take(4)
                if (res != null && mins != null && !res.theoretical) {
                    lastLive = clock(); scheduledIn = null
                    fleet.update(mins, clock(), lag = 7.0, hidden = true)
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
                    if (!framed) while (drawing) delay(50)
                    val lead = fleet.buses.firstOrNull { it.visible && it.phase != MovingBus.Phase.Leaving }
                    if (!framed && lead != null && clock() - opened < 20 && !mapTouched) pointAt(pts, if (lead.departAt != null) 0.0 else lead.d)?.let { (la, lo) ->
                        framed = true
                        val b = org.maplibre.android.geometry.LatLngBounds.Builder().include(LatLng(la, lo)).include(LatLng(r.stop.lat, r.stop.lon))
                        r.walkFrom?.let { b.include(LatLng(it.first, it.second)) }
                        val fit = mp.getCameraForLatLngBounds(b.build(), intArrayOf((60 * density).toInt(), (150 * density + headPx).toInt(), (84 * density).toInt(), ((130 + routeRoom()) * density).toInt()))
                        if (fit != null) mp.easeCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder(fit).zoom(fit.zoom.coerceAtMost(16.5)).build()), 900)
                    }
                } else {
                    scheduledIn = mins?.map { it * 60 - fleet.stopAt / fleet.cruise }?.filter { it > 30 }?.minOrNull()?.let { clock() + it }
                }
                val near = fleet.buses.any { it.phase == MovingBus.Phase.Arriving || it.phase == MovingBus.Phase.Stopped || it.announced <= 1 }
                delay(if (res == null) 6_000 else if (near) 10_100 else 15_000)
            }
        }
        val added = HashSet<Int>()
        var lastStep = 0.0
        val born = HashMap<MovingBus, Double>()
        delay(if (calm) 0 else 1900)
        while (true) {
            lifecycle.awaitMap()
            val st = mp.style
            if (st != null) {
                val wear = Triple(skin, lite, lettering)
                if (busSkin != wear) {
                    listOf(BUSES_LAYER, BUSES_DOT_LAYER).forEach { st.removeLayer(it) }; st.removeSource(BUSES_SOURCE); busSkin = wear
                }
                if (st.getSource(BUSES_SOURCE) == null) {
                    if (lite) st.addImage(ICON_LIVE_BUS, busIcon(40f * density, skin?.let { routeHex(it, dark) } ?: "#F57C00"))
                    else for (b in 0 until BUS_HEADINGS) st.addImage("bus3d-$b", busSprite(context, b, busSize, line = skin))
                    added.clear()
                    st.addSource(GeoJsonSource(BUSES_SOURCE, FeatureCollection.fromFeatures(emptyList<Feature>())))
                    if (!lite) st.addLayer(CircleLayer(BUSES_DOT_LAYER, BUSES_SOURCE).withProperties(
                        PropertyFactory.circleColor(skin?.let { routeHex(it, dark) } ?: "#F57C00"), PropertyFactory.circleStrokeColor("#FFFFFF"), PropertyFactory.circleStrokeWidth(2f),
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
                val lean3d = Math.cos(Math.toRadians(mp.cameraPosition.tilt))
                fun smoothPt(d: Double) = pointAt(pts, d)
                fun angleAt(d: Double): Double {
                    val la0 = pointAt(pts, (d - 4).coerceAtLeast(0.0)); val lb = pointAt(pts, d + 4)
                    if (la0 == null || lb == null) return 0.0
                    val dx = (lb.second - la0.second) * Math.cos(Math.toRadians(la0.first)); val dy = -(lb.first - la0.first) * lean3d
                    return if (dx == 0.0 && dy == 0.0) 0.0 else Math.atan2(dy, dx)
                }
                fun toBucket(ang: Double) = Math.floorMod(Math.round(ang / (2 * Math.PI) * BUS_HEADINGS).toInt(), BUS_HEADINGS)
                fun bucketAt(d: Double) = toBucket(angleAt(d))
                val feats = ArrayList<Feature>()
                val t = clock()
                if (lastStep > 0 && t - lastStep > 4) fleet.driving.forEach { it.place(t, fleet.stopAt, fleet.cruise) }
                fleet.step(t, if (lastStep == 0.0) 0.02 else (t - lastStep).coerceIn(0.001, 0.3)); lastStep = t
                val waiting = fleet.driving.filter { it.waiting(t) }
                for (b in fleet.buses.asReversed()) if (b.visible && b !in waiting) smoothPt(b.d)?.let { (la, lo) ->
                    var bucket = toBucket(angleAt(b.d))
                    if (b.braking && !lite) {
                        if (added.add(bucket)) st.addImage("bus3d-${bucket + BUS_HEADINGS}", busSprite(context, bucket, busSize, braking = true, line = skin))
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
                val parked = (waiting.filter { it.visible }.mapNotNull { it.departAt } + listOfNotNull(scheduledIn?.takeIf { it > t })).minOrNull()?.let { (it - t) / 60 }
                if (parked != null) {
                    pointAt(pts, 0.0)?.let { (la, lo) ->
                        val whenMs = System.currentTimeMillis() + (parked * 60_000).toLong()
                        val hhmm = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(whenMs))
                        feats.add(Feature.fromGeometry(Point.fromLngLat(lo, la)).also { it.addNumberProperty("b", bucketAt(0.0)); it.addStringProperty("t", "Sale de aquí a las $hhmm") })
                    }
                }
                val lead = fleet.buses.firstOrNull { it.visible && it.phase != MovingBus.Phase.Leaving && it !in waiting }
                RouteLive.at = lead?.d ?: parked?.let { 0.0 }
                RouteLive.text = when (lead?.phase) { MovingBus.Phase.Driving -> "${lead.announced} min"; MovingBus.Phase.Arriving -> "Llegando"; MovingBus.Phase.Stopped -> "En la parada"; else -> if (parked != null) "Sale a las " + clockIn(Math.round(parked).toInt()) else "" }
                st.getSourceAs<GeoJsonSource>(BUSES_SOURCE)?.setGeoJson(FeatureCollection.fromFeatures(feats))
            }
            delay(if (fleet.buses.isEmpty()) 250 else if (lite) 100 else 33)
        }
    }

    LaunchedEffect(map, route, liteV) {
        val mp = map ?: return@LaunchedEffect
        if (route == null || isLowEndDevice(context)) return@LaunchedEffect
        val t0 = System.currentTimeMillis()
        while (true) {
            lifecycle.awaitMap()
            val t = (System.currentTimeMillis() - t0) / 1000.0
            val v = (Math.sin(t * 21) * 0.5 + Math.sin(t * 34) * 0.25).toFloat()
            mp.style?.getLayerAs<SymbolLayer>(BUSES_LAYER)?.setProperties(PropertyFactory.iconTranslate(arrayOf(0f, v)))
            delay(60)
        }
    }
}
