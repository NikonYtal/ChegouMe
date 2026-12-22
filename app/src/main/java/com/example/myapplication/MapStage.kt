package com.example.myapplication

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.tan

private fun mercX(lon: Double) = (lon + 180) / 360
private fun mercY(lat: Double) = (1 - ln(tan(PI / 4 + Math.toRadians(lat) / 2)) / PI) / 2

/** Tabla zoom → valor, igual que las expresiones del estilo del mapa. */
private fun ramp(z: Double, vararg s: Pair<Double, Float>): Float {
    if (z <= s[0].first) return s[0].second
    for (i in 1 until s.size) if (z < s[i].first) return mix(s[i - 1].second, s[i].second, ((z - s[i - 1].first) / (s[i].first - s[i - 1].first)).toFloat())
    return s.last().second
}
private fun markAlpha(z: Double) = if (z < 12.6) 0f else ramp(z, 12.6 to 0f, 13.8 to 1f)
private fun stopSize(z: Double) = ramp(z, 12.6 to 0.28f, 13.8 to 0.42f, 15.0 to 0.6f, 16.5 to 0.78f, 18.0 to 0.9f)
/** Como la capa de la parada marcada. */
private fun markSize(z: Double) = ramp(z, 13.8 to 0.45f, 15.0 to 0.6f, 16.5 to 0.78f, 18.0 to 0.9f)
private fun noticeSize(z: Double) = ramp(z, 12.6 to 0.24f, 13.8 to 0.34f, 15.0 to 0.44f, 16.5 to 0.56f, 18.0 to 0.66f)

/**
 * Lienzo encima del mapa para lo que se anima: paradas que brotan, onda al tocar y vallas que caen.
 * Cuando algo termina, lo sustituye la capa normal del mapa y el lienzo deja de redibujarse.
 */
class MapStage {
    class Drop(val id: String, val kind: NoticeKind, lat: Double, lon: Double, val at: Double) { val x = mercX(lon); val y = mercY(lat) }
    class Tap(val id: Int, lat: Double, lon: Double) { val x = mercX(lon); val y = mercY(lat); var t0 = Double.NaN }

    val now = mutableDoubleStateOf(0.0)
    var bloom by mutableStateOf<List<Stop>?>(null)
    var tap by mutableStateOf<Tap?>(null)
    var drops by mutableStateOf<List<Drop>>(emptyList())
    internal var bloomT0 = Double.NaN
    internal var bloomXY: DoubleArray? = null
    internal var bloomDelay: FloatArray? = null

    fun clock() = System.nanoTime() / 1e9
    val busy get() = bloom != null || drops.isNotEmpty() || tap != null
}

@Composable
fun MapStageLayer(stage: MapStage, map: MapLibreMap?, dark: Boolean, cameraTick: () -> Int, stopIcon: ImageBitmap, markIcon: ImageBitmap) {
    val density = LocalDensity.current.density
    val signs = remember { HashMap<NoticeKind, ImageBitmap>() }
    LaunchedEffect(stage, stage.bloom, stage.tap, stage.drops) {
        while (stage.busy) withFrameNanos { stage.now.doubleValue = stage.clock() }
        stage.now.doubleValue = stage.clock()
    }
    if (map == null || (stage.bloom == null && stage.tap == null && stage.drops.isEmpty())) return
    Canvas(Modifier.fillMaxSize().fastFrames()) {
        val t = stage.now.doubleValue; cameraTick()
        // El mapa siempre mira al norte y sin inclinar: con dos puntos se saca la conversión de todos los demás
        val a = map.projection.toScreenLocation(LatLng(42.20, -8.76)); val b = map.projection.toScreenLocation(LatLng(42.26, -8.68))
        val ax = mercX(-8.76); val ay = mercY(42.20)
        val kx = (b.x - a.x) / (mercX(-8.68) - ax); val ky = (b.y - a.y) / (mercY(42.26) - ay)
        fun at(x: Double, y: Double) = Offset((a.x + (x - ax) * kx).toFloat(), (a.y + (y - ay) * ky).toFloat())
        val z = map.cameraPosition.zoom

        stage.bloom?.let { stops ->
            val xy = stage.bloomXY ?: DoubleArray(stops.size * 2) { if (it % 2 == 0) mercX(stops[it / 2].lon) else mercY(stops[it / 2].lat) }.also { stage.bloomXY = it }
            if (stage.bloomT0.isNaN()) stage.bloomT0 = t
            val wait = stage.bloomDelay ?: FloatArray(stops.size) { i -> ((at(xy[2 * i], xy[2 * i + 1]) - center).getDistance() / size.height).coerceAtMost(0.7f) * 0.85f }.also { stage.bloomDelay = it }
            val al = markAlpha(z); val s0 = stopSize(z)
            if (al > 0f) for (i in stops.indices) {
                val p = at(xy[2 * i], xy[2 * i + 1])
                if (p.x < -40 || p.y < -40 || p.x > size.width + 40 || p.y > size.height + 40) continue
                val s = springAt(t - stage.bloomT0 - wait[i], 1.9, 6.5)
                if (s > 0.01f) stamp(stopIcon, p, s0 * s, alpha = al)
            }
        }
        stage.tap?.let { tap ->
            if (tap.t0.isNaN()) tap.t0 = t
            val u = t - tap.t0; val p = at(tap.x, tap.y); val blue = if (dark) Color(0xFF8FB4FF) else Color(0xFF2F6FE0)
            for (i in 0 until 2) {
                val v = ((u - 0.04 - i * 0.16) / 0.85).toFloat()
                if (v > 0f && v < 1f) { val e = 1f - (1f - v) * (1f - v) * (1f - v); drawCircle(blue, 8.dp.toPx() + 60.dp.toPx() * e, p, 0.85f * (1f - v), Stroke(3.dp.toPx() * (1f - v) + 1f)) }
            }
            // La marca roja salta en el sitio de la parada y acaba al tamaño de la capa del mapa, que la sustituye
            if (z > 12.6) stamp(markIcon, p, markSize(z) * (0.55f + 0.45f * springAt(u, 1.8, 4.5)), alpha = 1f)
        }
        for (d in stage.drops) {
            val u = t - d.at; if (u <= 0) continue
            val al = markAlpha(z); if (al <= 0f) continue
            val img = signs.getOrPut(d.kind) { noticeSprite(d.kind, density).asImageBitmap() }
            val p = at(d.x, d.y); val s = noticeSize(z); val half = img.height / 2f * s
            val f = (u / 0.28).toFloat().coerceAtMost(1f); val w = u - 0.28
            val up = if (w < 0) (1f - f * f) * 150.dp.toPx() else (abs(sin(w * 11)) * 22 * exp(-6.5 * w)).toFloat() * 1.dp.toPx()
            val squash = if (w > 0) 1f - 0.24f * exp(-13 * w).toFloat() else 1f
            val dust = (w / 0.5).toFloat()
            if (dust > 0f && dust < 1f) for (m in intArrayOf(-1, 1)) for (j in 0..2) drawCircle(
                if (dark) Color(0xFFE6DECD) else Color(0xFF8D8473), (3.5f + j) * (1f - 0.4f * dust) * density,
                Offset(p.x + m * (half + dust * (14 + 8 * j) * density), p.y + half * 0.8f - dust * 6 * j * density), 0.5f * (1f - dust) * al)
            withTransform({ translate(p.x, p.y + half - up); scale(1f / squash, squash, Offset.Zero) }) {
                stamp(img, Offset(0f, -half), s, alpha = al * (f * 4f).coerceAtMost(1f))
                if (d.kind == NoticeKind.Closed) {   // luces que se alternan
                    val left = sin(u * 16) > 0; val e = s * density
                    drawCircle(Color(0xFFFFE08A), 3.2f * e, Offset((if (left) -11f else 11f) * e, -half - 12f * e), al)
                    drawCircle(Color(0xFFFFC94D), 8f * e, Offset((if (left) -11f else 11f) * e, -half - 12f * e), 0.35f * al)
                }
            }
        }
    }
}

private fun DrawScope.stamp(img: ImageBitmap, p: Offset, s: Float, alpha: Float) = withTransform({
    translate(p.x - img.width * s / 2, p.y - img.height * s / 2); scale(s, s, Offset.Zero)
}) { drawImage(img, alpha = alpha, filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium) }

const val ROUTE_DP = 5f
const val ROUTE_CASING_DP = 8.5f

/** Color del recorrido: el de la línea, más intenso en el mapa claro para que se lea bien. */
fun routeColor(line: String, dark: Boolean): Color {
    val c = colorFor(line)
    if (dark) return c
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(android.graphics.Color.rgb((c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt()), hsv)
    return Color.hsv(hsv[0], 0.85f, 0.72f)
}
