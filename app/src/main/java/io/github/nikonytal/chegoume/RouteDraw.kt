package io.github.nikonytal.chegoume

import android.graphics.Color as AndroidColor
import androidx.compose.runtime.withFrameNanos
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

private const val SOURCE = "vigobus-draw"
private const val CASING = "vigobus-draw-casing"
private const val LINE = "vigobus-draw-line"
private const val GLOW = "vigobus-draw-glow"
private const val CORE = "vigobus-draw-core"
private const val STOPS = "vigobus-draw-stops"

/** Un tramo de la ruta que se dibuja sola: sus puntos (lat, lon), la distancia hasta cada uno y sus paradas. [color] en "#RRGGBB". */
class RouteLeg(pts: List<Pair<Double, Double>>, stops: List<Pair<Double, Double>>, val color: String) {
    private val k = cos(Math.toRadians(pts[0].first))
    val points = pts.map { Point.fromLngLat(it.second, it.first) }
    val d = DoubleArray(pts.size).also { for (i in 1 until it.size) it[i] = it[i - 1] + hypot((pts[i].second - pts[i - 1].second) * k, pts[i].first - pts[i - 1].first) }
    val length get() = d.last()
    /** Paradas con la distancia a la que pasa la ruta por ellas (en orden: en un recorrido que repite calle cada una cae en su pasada). */
    val stops: List<Pair<Point, Double>> = run {
        var from = 0
        stops.map { (la, lo) ->
            var best = from; var bd = Double.MAX_VALUE
            for (i in from until pts.size) { val q = hypot((pts[i].second - lo) * k, pts[i].first - la); if (q < bd) { bd = q; best = i } }
            from = best; Point.fromLngLat(lo, la) to d[best]
        }
    }

    /** El tramo recorrido hasta la distancia [head]. */
    fun upTo(head: Double): List<Point> {
        if (head >= length) return points
        var i = d.binarySearch(head); if (i < 0) i = -i - 2
        i = i.coerceIn(0, points.size - 2)
        val u = (head - d[i]) / (d[i + 1] - d[i]).coerceAtLeast(1e-12); val a = points[i]; val b = points[i + 1]
        val out = ArrayList<Point>(i + 2); out.addAll(points.subList(0, i + 1))
        out.add(Point.fromLngLat(a.longitude() + (b.longitude() - a.longitude()) * u, a.latitude() + (b.latitude() - a.latitude()) * u))
        return out
    }
}

/**
 * La ruta dibujándose sola, con una luz en la punta. Son capas del propio mapa: al moverlo va pegada a las calles
 * (en un lienzo por encima iba siempre un poco por detrás).
 */
object RouteDraw {
    fun remove(style: Style) {
        listOf(STOPS, CORE, GLOW, LINE, CASING).forEach { style.removeLayer(it) }
        style.removeSource(SOURCE)
    }

    private fun add(style: Style, dark: Boolean, below: String) {
        remove(style)
        style.addSource(GeoJsonSource(SOURCE, FeatureCollection.fromFeatures(emptyList<Feature>())))
        fun only(k: String) = Expression.eq(Expression.get("k"), Expression.literal(k))
        val round = arrayOf(PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND))
        val tint = Expression.toColor(Expression.get("c"))
        style.addLayerBelow(LineLayer(CASING, SOURCE).withProperties(*round,
            PropertyFactory.lineColor(if (dark) AndroidColor.parseColor("#0B1226") else AndroidColor.WHITE), PropertyFactory.lineWidth(ROUTE_CASING_DP)).withFilter(only("line")), below)
        style.addLayerBelow(LineLayer(LINE, SOURCE).withProperties(*round,
            PropertyFactory.lineColor(tint), PropertyFactory.lineWidth(ROUTE_DP)).withFilter(only("line")), below)
        style.addLayerBelow(CircleLayer(GLOW, SOURCE).withProperties(
            PropertyFactory.circleRadius(24f), PropertyFactory.circleBlur(1f), PropertyFactory.circleColor(tint),
            PropertyFactory.circleOpacity(Expression.product(Expression.literal(0.85f), Expression.get("o")))).withFilter(only("tip")), below)
        style.addLayerBelow(CircleLayer(CORE, SOURCE).withProperties(
            PropertyFactory.circleRadius(8f), PropertyFactory.circleBlur(0.8f), PropertyFactory.circleColor(AndroidColor.WHITE),
            PropertyFactory.circleOpacity(Expression.get("o"))).withFilter(only("tip")), below)
        // Cada parada brota con rebote cuando pasa la luz; acaba igual que en la capa de la ruta
        style.addLayerBelow(CircleLayer(STOPS, SOURCE).withProperties(
            PropertyFactory.circleRadius(Expression.product(Expression.literal(3.4f), Expression.get("w"))), PropertyFactory.circleColor(AndroidColor.WHITE),
            PropertyFactory.circleStrokeColor("#2360E0"), PropertyFactory.circleStrokeWidth(Expression.product(Expression.literal(2.2f), Expression.get("w")))).withFilter(only("stop")), below)
    }

    private fun frame(legs: List<RouteLeg>, total: Double, seconds: Double, t: Double): FeatureCollection {
        val k = (t / seconds).coerceIn(0.0, 1.0)
        var head = total * if (k < 0.5) 2 * k * k else 1 - (2 - 2 * k) * (2 - 2 * k) / 2
        val lines = ArrayList<Feature>(); val dots = ArrayList<Feature>()
        var tip: Point? = null; var tint = ""
        for (leg in legs) {
            if (head <= 0) break
            val pts = leg.upTo(head)
            lines.add(Feature.fromGeometry(LineString.fromLngLats(pts)).also { it.addStringProperty("k", "line"); it.addStringProperty("c", leg.color) })
            for ((p, at) in leg.stops) if (at <= head) {
                val w = springAt((head - at) / total * seconds * 1.3 + (t - seconds).coerceAtLeast(0.0), 1.6, 6.0)
                dots.add(Feature.fromGeometry(p).also { it.addStringProperty("k", "stop"); it.addNumberProperty("w", max(0f, w)) })
            }
            tip = pts.last(); tint = leg.color; head -= leg.length
        }
        val shine = 1 - ((t - seconds) / 0.4).coerceIn(0.0, 1.0)
        if (tip != null && shine > 0) dots.add(Feature.fromGeometry(tip).also { it.addStringProperty("k", "tip"); it.addStringProperty("c", tint); it.addNumberProperty("o", shine) })
        return FeatureCollection.fromFeatures(lines + dots)
    }

    /** Dibuja [legs] en [seconds] y deja la ruta completa puesta; después hay que llamar a [remove]. */
    suspend fun run(map: MapLibreMap, legs: List<RouteLeg>, seconds: Double, dark: Boolean, below: String) {
        val total = legs.sumOf { it.length }
        if (total <= 0) return
        add(map.style ?: return, dark, below)
        var t0 = 0L; var last = -1.0
        while (true) {
            val t = withFrameNanos { if (t0 == 0L) t0 = it; (it - t0) / 1e9 }
            if (t - last < 0.015) continue   // como mucho 60 veces por segundo
            last = t
            val src = map.style?.getSourceAs<GeoJsonSource>(SOURCE) ?: return
            src.setGeoJson(frame(legs, total, seconds, t))
            if (t > seconds + 0.45) return
        }
    }
}
