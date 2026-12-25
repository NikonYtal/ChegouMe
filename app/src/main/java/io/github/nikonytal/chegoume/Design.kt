package io.github.nikonytal.chegoume

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.sin

enum class Design(val label: String) { Classic("Clásico"), Billete("Billete"), Ria("Ría") }

var design by mutableStateOf(Design.Classic)

val LocalNight = staticCompositionLocalOf { false }

val TEAL = Color(0xFF0F6672)
val TEAL_DEEP = Color(0xFF0B3B42)
val TEAL_NIGHT = Color(0xFF07272D)
val STAMP = Color(0xFFFBE7A1)

private val OFFICIAL = mapOf(
    "C1" to 0xED4713, "6" to 0xCC3399, "7" to 0x96DC99, "A" to 0x77298F, "10" to 0x993300, "11" to 0xD9556D, "13" to 0x00B0F0, "14" to 0x818E7E,
    "16" to 0x818E7E, "17" to 0xD6F51F, "18A" to 0xD450A8, "18B" to 0xD450A8, "18H" to 0xD450A8, "23" to 0xB9C8E4, "24" to 0xBFBFBF, "25" to 0xAC6404,
    "27" to 0x704A2A, "28" to 0xB0BDFE, "29" to 0xF8B85A, "31" to 0xF57F00, "H" to 0x0060A8, "H1" to 0x0060A8, "H2" to 0x0060A8, "H3" to 0x0060A8,
    "U1" to 0xAC6404, "U1B" to 0xAC6404, "U2" to 0xAC6404, "PSA1" to 0x009900, "PSA4" to 0x009900, "PTL" to 0x96DC99, "LZD" to 0x3D4EA7, "TUR" to 0xFF0000,
    "12A" to 0x6A96BE, "12B" to 0x6A96BE, "15" to 0xDF83ED, "15A" to 0xD8A8CE, "15B" to 0xD8A8CE, "15C" to 0xD8A8CE, "C3d" to 0xFFCC00, "C3i" to 0xFFCC00,
    "N1" to 0xD2CDCD, "N4" to 0x610F76, "4A" to 0x009900, "4C" to 0x009900, "5A" to 0xCCAFAF, "5B" to 0xDFD5D5, "9B" to 0xF4CA8C,
).mapKeys { it.key.uppercase() }

fun officialColor(line: String): Color? = OFFICIAL[line.trim().trimEnd('.', '-').uppercase()]?.let { Color(0xFF000000 or it.toLong()) }

fun inkOn(c: Color) = if (c.luminance() > 0.18f) Color(0xFF17181C) else Color.White

fun brandOr(classic: Color) = when (design) { Design.Classic -> classic; Design.Billete -> Color(0xFF12707D); Design.Ria -> Color(0xFF1D4A3F) }

fun corner(dp: Int) = RoundedCornerShape((if (design == Design.Billete) minOf(dp, 6) else dp).dp)

fun stopHex() = when (design) { Design.Classic -> "#1565C0"; Design.Billete -> "#0B3B42"; Design.Ria -> "#16323B" }
fun focusHex() = when (design) { Design.Classic -> "#D32F2F"; Design.Billete -> "#C43B2E"; Design.Ria -> "#D8352A" }
fun dotHex() = when (design) { Design.Classic -> "#2360E0"; Design.Billete -> "#0B3B42"; Design.Ria -> "#16323B" }

fun groundInt(night: Boolean): Int = when (design) {
    Design.Classic -> if (night) 0xFF0A1122 else 0xFFF5F7FB
    Design.Billete -> if (night) 0xFF07272D else 0xFF0F6672
    Design.Ria -> if (night) 0xFF0F2736 else 0xFFCBE6EF
}.toInt()

fun mapColors(json: String, night: Boolean): String {
    if (night || design == Design.Classic) return json
    val swap = if (design == Design.Billete) listOf("#f8f4f0" to "#F3F1E6", "rgb(158,189,255)" to "#A5CDD2", "#d8e8c8" to "#D3E3C6", "hsl(35,8%,85%)" to "#DDDCCF")
    else listOf("#f8f4f0" to "#EDF2E8", "rgb(158,189,255)" to "#9CCFE0", "#d8e8c8" to "#B5D6AF", "rgba(176, 213, 154, 1)" to "#A9CFA0", "hsl(35,8%,85%)" to "#D3DDD0", "#e9ac77" to "#E3C46B", "#fea" to "#F7DFA0", "#fc8" to "#F5D27A", "#a0c8f0" to "#9CCFE0")
    return swap.fold(json) { j, (a, b) -> j.replace("\"$a\"", "\"$b\"") }
}

class StopWatch {
    var buses by mutableStateOf<List<Bus>?>(null)
    var theoretical by mutableStateOf(false)
    var stale by mutableStateOf(false)
    var failed by mutableStateOf(false)
    var at = 0L
    val note get() = if (theoretical) "Horario programado, no en directo" else if (stale) "Último dato recibido, puede no ser exacto" else null
}

@Composable
fun watchStop(id: Int, on: Boolean, every: Long = 30_000, ahead: Boolean = false): StopWatch {
    val ctx = LocalContext.current.applicationContext
    val w = remember(id) { StopWatch() }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(id, on) {
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) { while (on || (ahead && w.at == 0L)) {
            if (System.currentTimeMillis() - w.at > 120_000) w.buses = null
            try {
                val res = fetchBuses(ctx, id)
                w.at = System.currentTimeMillis()
                w.buses = res.buses; w.theoretical = res.theoretical; w.stale = res.stale; w.failed = false
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                w.failed = true
            }
            delay(if (w.failed || w.stale) 5_000 else every)
        } }
    }
    return w
}

object RouteLive {
    var at by mutableStateOf<Double?>(null)
    var text by mutableStateOf("")
    var full by mutableStateOf(false)
    val lift = mutableFloatStateOf(0f)
}

class RouteStop(val id: Int, val name: String, val at: Int, val mine: Boolean, val end: Boolean)

fun routeStops(r: ActiveRoute, stops: List<Stop>): List<RouteStop> {
    if (r.second != null) return emptyList()
    val names = stops.associate { it.id to it.name }
    val end = r.endDist ?: Int.MAX_VALUE
    val list = r.pattern.stops.filter { it.second <= end }
    val mine = list.indexOfFirst { it.first == r.stop.id && it.second == r.distAtStop }
    return list.mapIndexed { i, (id, d) -> RouteStop(id, names[id] ?: "Parada $id", d, i == mine, i == list.lastIndex) }
}

@Composable
fun sceneClock(on: Boolean): FloatState {
    val t = remember { mutableFloatStateOf(0f) }
    val calm = Motion.calm(LocalContext.current)
    LaunchedEffect(on, calm) {
        if (!on || calm) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            val n = withFrameNanos { it }
            if (n - last < 15_000_000L) continue
            t.floatValue += ((n - last) / 1e9f).coerceAtMost(0.05f); last = n
        }
    }
    return t
}

fun clockIn(min: Int): String = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(System.currentTimeMillis() + min * 60_000L))

@Composable
fun DesignBar(labels: List<String>, current: Int, enabled: Boolean, modifier: Modifier, follow: () -> Float, onSelect: (Int) -> Unit) {
    val billete = design == Design.Billete; val night = LocalNight.current
    val calm = Motion.calm(LocalContext.current)
    val ground = floatColor()
    val mark = if (billete) STAMP else RiaInk.of(night).sun
    val on = if (billete) TEAL_DEEP else Color(0xFF1D4A3F)
    val muted = if (billete) Color(0xFFCFE5E6) else mutedInk()
    val pos = animateFloatAsState(current.toFloat(), if (calm) androidx.compose.animation.core.snap() else spring(0.8f, 420f), label = "pestaña")
    val zone = barZone()
    Box(modifier.fillMaxWidth().height(zone).background(ground).clickable(remember { MutableInteractionSource() }, null) {}) {
        Canvas(Modifier.fillMaxWidth().height(80.dp).fastFrames()) {
            val w = size.width / labels.size; val at = follow().let { if (it.isNaN()) pos.value else it }
            if (billete) drawRect(mark, Offset(w * at, 0f), Size(w, size.height))
            else { val pw = 60.dp.toPx(); drawRoundRect(mark, Offset(w * at + (w - pw) / 2, 8.dp.toPx()), Size(pw, 34.dp.toPx()), CornerRadius(17.dp.toPx())) }
        }
        Row(Modifier.fillMaxWidth().height(80.dp)) {
            labels.forEachIndexed { i, label ->
                val sel = i == current
                val icon by animateColorAsState(if (sel) on else muted, tween(180), label = "icono")
                val text = if (billete) icon else if (sel) floatInk() else muted
                Column(
                    Modifier.weight(1f).fillMaxHeight().clickable(remember { MutableInteractionSource() }, null, enabled = enabled, role = Role.Tab) { onSelect(i) }.semantics { selected = sel }
                        .padding(top = if (billete) 14.dp else 13.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(if (billete) 5.dp else 8.dp),
                ) {
                    PathIcon(if (sel) TAB_ICONS_FILLED[i] else TAB_ICONS[i], icon, 24.dp)
                    Text(label, color = text, fontSize = 13.sp, lineHeight = 17.sp, fontFamily = if (sel) JakartaBold else Jakarta, fontWeight = if (sel) FontWeight.Bold else FontWeight.SemiBold, maxLines = 1)
                }
            }
        }
    }
}

@Composable
fun DesignPicker(modifier: Modifier = Modifier, onPick: (Design) -> Unit) {
    val ink = floatInk()
    Column(modifier.fillMaxWidth()) {
        Text("Diseño", Modifier.padding(start = 4.dp).semantics { heading() }, color = ink, fontSize = 18.sp, fontFamily = JakartaBold, fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for (d in Design.entries) {
                val sel = d == design; val shape = corner(20)
                Column(
                    Modifier.weight(1f).clip(shape).background(cardColor()).border(if (sel) 3.dp else 1.dp, if (sel) (if (design == Design.Classic) accent() else Color(0xFFF7C948)) else ink.copy(alpha = 0.12f), shape)
                        .selectable(sel, role = Role.RadioButton) { if (!sel) onPick(d) }.padding(9.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Canvas(Modifier.fillMaxWidth().height(138.dp).clip(corner(13))) { sample(d) }
                    Text(d.label, Modifier.padding(top = 9.dp, bottom = 3.dp), color = ink, fontSize = 15.sp, fontFamily = JakartaBold, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
    }
}

private fun DrawScope.sample(d: Design) {
    val u = size.width / 100f; val h = size.height / u
    scale(u, u, Offset.Zero) {
        fun box(x: Float, y: Float, w: Float, hh: Float, r: Float, c: Color) = drawRoundRect(c, Offset(x, y), Size(w, hh), CornerRadius(r))
        when (d) {
            Design.Classic -> {
                drawRect(Color(0xFF0A1124), size = Size(100f, h)); box(7f, 8f, 46f, 14f, 7f, Color(0xFF1C284F))
                listOf(0xFFA89DF0, 0xFFF4A39C, 0xFF9DF0BD).forEachIndexed { i, c -> box(7f, 31f + i * 27, 86f, 22f, 6f, Color(0xFF1C284F)); box(11f, 36f + i * 27, 20f, 12f, 6f, Color(c)); box(72f, 38.5f + i * 27, 16f, 7f, 3f, Color.White) }
                box(7f, h - 22, 86f, 15f, 7.5f, Color(0xFF2F6BFF))
            }
            Design.Billete -> {
                drawRect(TEAL, size = Size(100f, h)); box(7f, 8f, 46f, 14f, 7f, TEAL_DEEP)
                listOf(0xFFC0D0E3, 0xFFD2F0D3, 0xFFF7B09A).forEachIndexed { i, c ->
                    val y = 30f + i * 29
                    box(7f, y, 86f, 25f, 3f, Color(c)); drawCircle(TEAL, 3.5f, Offset(68f, y)); drawCircle(TEAL, 3.5f, Offset(68f, y + 25))
                    box(13f, y + 8, 24f, 9f, 2f, TEAL_DEEP); box(75f, y + 7, 12f, 12f, 2f, TEAL_DEEP)
                }
                drawRect(TEAL_DEEP, Offset(0f, h - 19), Size(100f, 19f)); drawRect(STAMP, Offset(25f, h - 19), Size(25f, 19f))
            }
            Design.Ria -> {
                drawRect(Color(0xFFCBE6EF), size = Size(100f, h)); drawCircle(Color(0xFFF7C948), 9f, Offset(80f, 20f)); drawRect(Color(0xFF2F7F9E), Offset(0f, 42f), Size(100f, 60f))
                val bus = listOf(listOf(0xFF6A96BE, 0xFF96DC99), listOf(0xFFED4713, 0xFFFFCC00), listOf(0xFF77298F))
                listOf(60f to 0xFF5E9C78, 90f to 0xFF2E6B52, 118f to 0xFF1D4A3F).forEachIndexed { i, (y, c) ->
                    fun r(x: Float) = y + 4 * sin(x / 17 + i * 2)
                    drawPath(Path().apply { moveTo(0f, h); var x = 0f; while (x <= 100f) { lineTo(x, r(x)); x += 4 }; lineTo(100f, h); close() }, Color(c))
                    bus[i].forEachIndexed { b, k -> val x = 26f + b * 30 + i * 8; box(x - 1, r(x + 9) - 12, 20f, 12f, 4f, Color.White); box(x, r(x + 9) - 11, 18f, 10f, 3f, Color(k)) }
                }
            }
        }
    }
}
