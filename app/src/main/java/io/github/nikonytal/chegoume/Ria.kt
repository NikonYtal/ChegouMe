package io.github.nikonytal.chegoume

import android.graphics.Paint
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.first
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

private val NAVY = Color(0xFF16323B)
private val POLE = Color(0xFFD8352A)

class RiaInk(val sky: Color, val sea: Color, val isles: Color, val cloud: Color, val sun: Color, val hills: List<Color>, val inks: List<Color>, val pole: Color) {
    companion object {
        private val day = RiaInk(
            Color(0xFFCBE6EF), Color(0xFF2F7F9E), Color(0xFF5E93A8), Color(0xC8FFFFFF), Color(0xFFF7C948),
            listOf(Color(0xFF5E9C78), Color(0xFF2E6B52), Color(0xFF1D4A3F)), listOf(Color(0xFF0C2127), Color.White, Color.White), NAVY,
        )
        private val night = RiaInk(
            Color(0xFF0F2736), Color(0xFF16445A), Color(0xFF235066), Color(0x24FFFFFF), Color(0xFFF2E6BE),
            listOf(Color(0xFF2C5A48), Color(0xFF1F4638), Color(0xFF14322A)), listOf(Color.White, Color.White, Color.White), Color(0xFFDCE8EA),
        )
        fun of(dark: Boolean) = if (dark) night else day
    }
}

@Composable fun riaInk() = RiaInk.of(LocalNight.current)

class Ridge(val y: Float, private val am: Float, private val ph: Float, private val v: Float) {
    fun at(x: Float, t: Float) = y + am * sin((x - t * v) / 62f + ph) + am * 0.45f * sin((x - t * v) / 27f + ph * 2)
}

class Road {
    class Car(val line: String, val key: String, var goal: Float, var at: Float) { var gone = false }
    val cars = ArrayList<Car>()
    private var lastT = Float.NaN
    private var since = 0f
    private var news by mutableIntStateOf(0)

    fun update(buses: List<Bus>, t: Float) {
        news++
        val want = buses.groupBy { "${it.line}|${it.route}" }.mapValues { (_, l) -> l.map { it.minutes.toFloat() }.sorted() }
        if (want.any { (k, l) -> l != cars.filter { it.key == k && !it.gone }.map { it.goal }.sorted() }) since = t
        for (k in (want.keys + cars.map { it.key }).toSet()) {
            val new = want[k].orEmpty()
            val old = cars.filter { it.key == k && !it.gone }.sortedBy { it.goal }.toMutableList()
            while (old.isNotEmpty() && old[0].goal <= 2f && (new.isEmpty() || new[0] - old[0].goal >= 3f)) old.removeAt(0).gone = true
            new.forEachIndexed { i, m -> if (i < old.size) old[i].goal = m else cars.add(Car(k.substringBefore('|'), k, m, m)) }
            cars.removeAll(old.drop(new.size).toSet())
        }
    }

    fun step(t: Float, calm: Boolean) {
        news
        val dt = if (lastT.isNaN()) 0f else (t - lastT).coerceIn(0f, 0.2f); lastT = t
        if (calm) { cars.removeAll { it.gone }; cars.forEach { it.at = it.goal }; return }
        val drift = ((t - since) / 60f).coerceIn(0f, 0.9f)
        cars.forEach { if (it.gone) it.at -= dt * (2.2f + (0.6f - it.at).coerceAtLeast(0f) * 2.4f) else it.at += ((if (it.goal >= 1f) it.goal - drift else 0f) - it.at) * (1 - exp(-2.2f * dt)) }
        cars.removeAll { it.gone && it.at < -10f }
    }
}

private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

private fun DrawScope.lineSign(line: String, y: Float, c: Color) = drawIntoCanvas {
    val dots = lettering == Lettering.Dots
    linePaint.textSize = if (dots) (if (line.length > 3) 11f else 14f) else if (line.length > 3) 12f else 14.5f; linePaint.color = c.toArgb()
    it.nativeCanvas.drawText(line, 0f, y + if (dots) linePaint.textSize * 0.49f else 5f, linePaint)
}

fun DrawScope.dpScene(block: DrawScope.(Float, Float) -> Unit) {
    val d = density; val w = size.width / d; val h = size.height / d
    scale(d, d, Offset.Zero) { block(w, h) }
}

private fun DrawScope.hill(r: Ridge, t: Float, c: Color, w: Float, bottom: Float, path: Path) {
    path.rewind(); path.moveTo(0f, bottom)
    var x = 0f
    while (x < w + 6f) { path.lineTo(x, r.at(x, t)); x += 6f }
    path.lineTo(w + 6f, bottom); path.close(); drawPath(path, c)
}

private fun DrawScope.wheel(x: Float, y: Float, r: Float, t: Float) {
    drawCircle(NAVY, r, Offset(x, y))
    val a = -t * 9f; val k = r * 0.65f
    drawLine(Color(0xFFB9CBD0), Offset(x - k * cos(a), y - k * sin(a)), Offset(x + k * cos(a), y + k * sin(a)), 1.3f)
}

private fun DrawScope.sideBus(line: String, x: Float, y: Float, a: Float, j: Int, t: Float) = withTransform({ translate(x, y); rotate(a * 180f / PI.toFloat(), Offset.Zero) }) {
    val h = if (t == 0f) 0f else abs(sin(t * 9 + j * 1.7f)) * 1.1f; val c = colorFor(line)
    drawRoundRect(Color.White, Offset(-22f, -30f - h), Size(44f, 27f), CornerRadius(7f)); drawRoundRect(c, Offset(-20f, -28f - h), Size(40f, 23f), CornerRadius(5f))
    wheel(-11f, -4f, 4.6f, t); wheel(11f, -4f, 4.6f, t)
    lineSign(line, -16.5f - h, inkOn(c))
}

private fun DrawScope.road(r: Ridge, road: Road, t: Float, w: Float, k: Float, pole: Color) {
    val slots = ArrayList<Triple<Road.Car, Float, Int>>(); var last = -99f; var hop = 0f
    road.cars.sortedBy { it.at }.forEachIndexed { j, c ->
        var x = 44f + c.at * k
        if (!c.gone) { if (x < last + 48f) x = last + 48f; last = x }
        if (c.goal < 1f && !c.gone && c.at < 0.5f) hop = 1f
        if (x > -60f && x < w + 30f) slots.add(Triple(c, x + 20f, j))
    }
    val px = 24f; val py = r.at(px, t); val jump = if (t == 0f) 0f else hop * abs(sin(t * 5f))
    withTransform({ translate(px, py + 4f); rotate((sin(t * 2.2f) * 0.035f) * 57.3f, Offset.Zero); scale(1f, 1f + jump * 0.07f, Offset.Zero) }) {
        drawLine(pole, Offset.Zero, Offset(0f, -40f), 3.5f, StrokeCap.Round)
        drawCircle(Color.White, 13f + jump, Offset(0f, -44f)); drawCircle(POLE, 10.5f + jump, Offset(0f, -44f))
    }
    slots.asReversed().forEach { (c, x, j) -> val a = r.at(x - 11f, t); val b = r.at(x + 11f, t); sideBus(c.line, x, (a + b) / 2 + 1f, atan2(b - a, 22f), j, t) }
}

private val ISLES = listOf("M150 118q10-26 24-24t18-18q16-4 24 14t22 8 20 20z", "M276 118q8-16 20-14t18-14q14 0 20 14t18 14z").map { PathParser().parsePathString(it).toPath() }

private fun DrawScope.skyline(ink: RiaInk, t: Float, w: Float, sea: Float, bottom: Float, sun: Offset, shift: Float = -14f, cloud: Float = 74f) {
    drawCircle(ink.sun, 25f + sin(t * 1.3f) * 0.8f, sun)
    for ((i, v, y) in listOf(Triple(0, 7f, sea - cloud), Triple(1, 11f, sea - cloud + 18f))) {
        val x = (i * 230 + 60 + t * v) % (w + 110f) - 60f
        drawPath(Path().apply { addOval(Rect(Offset(x, y), 9f)); addOval(Rect(Offset(x + 13, y - 5), 12f)); addOval(Rect(Offset(x + 28, y), 9f)); addRect(Rect(x, y, x + 28, y + 9)) }, ink.cloud)
    }
    translate(shift, sea - 118f) { ISLES.forEach { drawPath(it, ink.isles) } }
    drawRect(ink.sea, Offset(0f, sea), Size(w, bottom - sea))
    for (j in 0 until 4) for (i in 0 until 3) {
        val x = (i * 170 + j * 77 + t * (9 + j * 5)) % (w + 150f) - 70f; val y = sea + 13 + j * 13
        if (y < bottom) drawPath(Path().apply { moveTo(x, y); quadraticTo(x + 10, y - 4 - sin(t * 2 + i), x + 22, y); quadraticTo(x + 32, y + 3, x + 42, y) }, Color(0x55FFFFFF), style = Stroke(2f, cap = StrokeCap.Round))
    }
}

@Composable
fun Modifier.riaBack(t: FloatState): Modifier {
    val ink = riaInk(); val path = remember { Path() }; val r = remember { Ridge(136f, 10f, 0.4f, 18f) }
    return clipToBounds().drawBehind { dpScene { w, h -> val v = t.floatValue; skyline(ink, v, w, 88f, h, Offset(w - 50f, 34f)); hill(r, v, ink.hills[0], w, h, path) } }
}

@Composable
private fun rememberRoad(buses: List<Bus>, t: FloatState): Road {
    val road = remember { Road() }
    LaunchedEffect(buses) { road.update(buses, t.floatValue) }
    val ctx = LocalContext.current
    remember(lettering) { LineInk.set(linePaint, ctx); 0 }
    return road
}

@Composable
private fun HillRow(
    index: Int, buses: List<Bus>, t: FloatState, modifier: Modifier, onClick: () -> Unit, label: String, content: @Composable (Color) -> Unit,
) {
    val ink = riaInk(); val road = rememberRoad(buses, t); val calm = Motion.calm(LocalContext.current)
    val r = remember(index) { Ridge(66f, 10f, 0.4f + index * 1.9f, if (index % 2 == 0) 16f else 20f) }
    val path = remember { Path() }
    Box(modifier.fillMaxWidth().clipToBounds().clickable(remember { MutableInteractionSource() }, null, onClickLabel = label, onClick = onClick).drawBehind {
        dpScene { w, h ->
            val v = t.floatValue; road.step(v, calm)
            drawRect(if (index == 0) ink.sea else ink.hills[(index - 1) % 3], size = Size(w, h + 1f))
            hill(r, v, ink.hills[index % 3], w, h + 1f, path)
            road(r, road, v, w, 10.5f, ink.pole)
        }
    }.padding(start = 20.dp, end = 12.dp, top = 90.dp, bottom = 14.dp)) { content(ink.inks[index % 3]) }
}

private fun Modifier.hillFloor(state: LazyListState, color: (Int) -> Color): Modifier = clipToBounds().drawBehind {
    val info = state.layoutInfo; val last = info.visibleItemsInfo.lastOrNull() ?: return@drawBehind
    if (last.index == info.totalItemsCount - 1) { val y = (last.offset + last.size - info.viewportStartOffset).toFloat(); if (y < size.height) drawRect(color(last.index), Offset(0f, y - 1f), Size(size.width, size.height - y + 1f)) }
}

@Composable
private fun SeaTop(title: String, t: FloatState) {
    val ink = riaInk()
    Box(Modifier.fillMaxWidth().height(130.dp).clipToBounds().drawBehind { dpScene { w, h -> skyline(ink, t.floatValue, w, 88f, h + 1f, Offset(w - 50f, 34f)) } }) {
        Text(title, Modifier.padding(start = 20.dp, top = 10.dp).semantics { heading() }, color = floatInk(), fontSize = 28.sp, fontFamily = TitleFont, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun RiaFavorites(page: Int, stops: List<Stop>, onOpen: (Stop) -> Unit, onShowMap: (Stop) -> Unit, onRemove: (Stop) -> Unit, onAdd: () -> Unit) {
    val t = sceneClock(Motion.shown == page); val state = rememberLazyListState(); val ink = riaInk()
    val floor = { i: Int -> if (stops.isEmpty()) ink.hills[0] else ink.hills[(i - 2).coerceAtLeast(0) % 3] }
    LazyColumn(Modifier.fillMaxSize().hillFloor(state, floor), state, contentPadding = PaddingValues(bottom = barZone())) {
        item(key = "titulo") { SeaTop("Favoritos", t) }
        if (stops.isEmpty()) item(key = "vacio") {
            HillRow(0, emptyList(), t, Modifier, onAdd, "Buscar una parada") { c ->
                Text("Abre una parada y pulsa el corazón para tenerla aquí, con sus próximos buses.", Modifier.padding(end = 8.dp), color = c, fontSize = 17.sp, lineHeight = 24.sp, fontFamily = TextFont, fontWeight = FontWeight.SemiBold)
            }
        }
        itemsIndexed(stops, key = { _, s -> s.id }) { i, s -> FavHill(i, s, t, Modifier.animateItem(), { onOpen(s) }, { onShowMap(s) }, { onRemove(s) }) }
        item(key = "otra") {
            Box(Modifier.animateItem().fillMaxWidth().background(floor(stops.size + 1)).padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 22.dp)) {
                Row(
                    Modifier.fillMaxWidth().height(54.dp).clip(CircleShape).background(floatColor()).clickable(onClick = onAdd),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                ) {
                    PathIcon(ICON_PLUS, floatInk(), 18.dp); Spacer(Modifier.width(9.dp))
                    Text(if (stops.isEmpty()) "Buscar una parada" else "Añadir otra parada", color = floatInk(), fontSize = 16.sp, fontFamily = TitleFont, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun FavHill(i: Int, stop: Stop, t: FloatState, modifier: Modifier, onOpen: () -> Unit, onShowMap: () -> Unit, onRemove: () -> Unit) {
    val w = watchStop(stop.id, Motion.shown == 1, ahead = true); val keep = rememberKeep(stop.id, onRemove)
    val (title, sub) = remember(stop.id, streetFirst) { stopTitle(stop, ", ") }
    HillRow(i, w.buses.orEmpty(), t, modifier, onOpen, "Abrir la parada") { c ->
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, color = c, fontSize = 20.sp, lineHeight = 24.sp, fontFamily = TitleFont, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(sub, color = c, fontSize = 15.sp, fontFamily = TextFont, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconTap(TAB_ICONS[2], "Ver en el mapa", c, 23, onClick = onShowMap)
                Box(Modifier.size(44.dp).clip(CircleShape).clickable { keep.value = !keep.value }.semantics { contentDescription = if (keep.value) "Quitar de favoritos" else "Dejar en favoritos" }, contentAlignment = Alignment.Center) { HeartIcon(keep.value, c) }
            }
            Spacer(Modifier.height(8.dp))
            val list = w.buses
            when {
                list == null -> Text(if (w.failed) "Sin conexión, líneas " + stop.lines.joinToString(", ") else "Cargando…", color = c, fontSize = 16.sp, fontFamily = TextFont)
                list.isEmpty() -> Text("No hay buses previstos ahora mismo", color = c, fontSize = 16.sp, fontFamily = TextFont)
                else -> list.sortedBy { it.minutes }.take(2).forEach { b ->
                    Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(minutesText(b, w.theoretical), Modifier.width(82.dp), color = c, fontSize = 18.sp, fontFamily = TitleFont, fontWeight = FontWeight.Bold, maxLines = 1)
                        Text(lineTo(b), Modifier.weight(1f).padding(end = 8.dp), color = c, fontSize = 16.sp, fontFamily = TextFont, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            w.note?.takeIf { !list.isNullOrEmpty() }?.let { Text(it, color = c, fontSize = 13.5.sp, fontFamily = TextFont) }
        }
    }
}

private fun androidx.compose.ui.text.AnnotatedString.Builder.appendLine(line: String, size: Float) {
    pushStyle(androidx.compose.ui.text.SpanStyle(fontFamily = LineFont, fontWeight = FontWeight.Bold, fontSize = size.sp)); append(line); pop()
}

private fun lineTo(b: Bus) = androidx.compose.ui.text.buildAnnotatedString { appendLine(b.line, if (lettering == Lettering.Dots) 13f else 16f); append(" a ${niceHeadsign(b.route)}") }

private fun lineList(lines: List<String>) = androidx.compose.ui.text.buildAnnotatedString {
    append("Líneas ")
    lines.forEachIndexed { i, l -> if (i > 0) append(if (lettering == Lettering.Dots) "  " else ", "); appendLine(l, if (lettering == Lettering.Dots) 12.5f else 14.5f) }
}

fun minutesText(b: Bus, theoretical: Boolean) = if (b.minutes < 1 && !theoretical) "Ya" else (if (theoretical) "~" else "") + spanText(b.minutes)

@Composable
fun rememberKeep(id: Int, onRemove: () -> Unit): androidx.compose.runtime.MutableState<Boolean> {
    val keep = remember(id) { mutableStateOf(true) }
    val remove by rememberUpdatedState(onRemove)
    LaunchedEffect(keep.value) { if (!keep.value) { kotlinx.coroutines.delay(650); remove() } }
    return keep
}

@Composable
fun StopHill(i: Int, stop: Stop, from: Pair<Double, Double>?, t: FloatState, live: Boolean, onClick: () -> Unit) {
    val on = live && Motion.shown == 3
    val w = watchStop(stop.id, on, 60_000)
    val (title, sub) = remember(stop.id, streetFirst) { stopTitle(stop, ", ") }
    HillRow(i, if (live) w.buses.orEmpty() else emptyList(), t, Modifier, onClick, "Abrir la parada") { c ->
        Row(Modifier.padding(end = 8.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(title, color = c, fontSize = 20.sp, lineHeight = 24.sp, fontFamily = TitleFont, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(sub, color = c, fontSize = 16.sp, lineHeight = 21.sp, fontFamily = TextFont, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(lineList(stop.lines), Modifier.padding(top = 3.dp), color = c, fontSize = 14.5.sp, fontFamily = TextFont, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (from != null) Text(metersText(distanceMeters(from.first, from.second, stop.lat, stop.lon).toInt()), Modifier.padding(start = 12.dp, top = 2.dp), color = c, fontSize = 17.sp, fontFamily = TitleFont, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun RiaHeader(stop: Stop, status: String, buses: List<Bus>, favorite: Boolean, grabber: Boolean, onFavorite: () -> Unit, onClose: () -> Unit, onStreet: () -> Unit) {
    val ink = riaInk(); val t = sceneClock(true); val road = rememberRoad(buses, t); val calm = Motion.calm(LocalContext.current)
    val (title, sub) = stopHeader(stop, status.replaceFirstChar { it.lowercase() }, ", ")
    val fg = floatInk(); val path = remember { Path() }
    val front = remember { Ridge(-46f, 13f, 0.6f, 24f) }; val back = remember { Ridge(-86f, 10f, 2.4f, 9f) }
    Box(Modifier.fillMaxWidth().clipToBounds().drawBehind {
        dpScene { w, h ->
            val v = t.floatValue; road.step(v, calm)
            drawRect(ink.sky, size = Size(w, h))
            translate(0f, h) {
                skyline(ink, v, w, -122f, 1f, Offset(w - 60f, -166f), -50f, 46f); hill(back, v, ink.hills[0], w, 1f, path); hill(front, v, ink.hills[1], w, 1f, path)
                road(front, road, v, w, 11.6f, ink.pole)
            }
        }
    }.padding(bottom = 178.dp)) {
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp, top = 8.dp)) {
            if (grabber) Box(Modifier.align(Alignment.CenterHorizontally).padding(bottom = 6.dp).size(38.dp, 5.dp).clip(CircleShape).background(fg.copy(alpha = 0.35f)))
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f).padding(top = 4.dp)) {
                    Text(title, Modifier.semantics { heading() }, color = fg, fontSize = 23.sp, lineHeight = 28.sp, fontFamily = TitleFont, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(sub, color = fg, fontSize = 15.sp, fontFamily = TextFont, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("Ver la calle en Maps", Modifier.clip(CircleShape).clickable(onClick = onStreet).padding(vertical = 7.dp), color = floatAccent(), fontSize = 15.sp, fontFamily = TitleFont, fontWeight = FontWeight.Bold)
                }
                Row(Modifier.padding(start = 8.dp).clip(CircleShape).background(floatColor()).padding(horizontal = 4.dp)) {
                    Box(Modifier.size(46.dp).clip(CircleShape).clickable(onClick = onFavorite).semantics { contentDescription = if (favorite) "Quitar de favoritos" else "Añadir a favoritos" }, contentAlignment = Alignment.Center) { HeartIcon(favorite, fg) }
                    IconTap(ICON_X, "Cerrar", fg, 17, Modifier.padding(1.dp), onClose)
                }
            }
        }
    }
}

@Composable
fun RiaBubble(res: BusResult, onClick: () -> Unit) {
    val list = res.buses.sortedBy { it.minutes }.distinctBy { it.line }.take(3)
    val t = sceneClock(Motion.shown == 2)
    Row(Modifier.clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Abrir la parada", onClick = onClick), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        for ((j, b) in list.withIndex()) {
            val c = colorFor(b.line); val ink = inkOn(c)
            Box(Modifier.height(48.dp)) {
                Row(
                    Modifier.graphicsLayerBob(t, j).padding(bottom = 8.dp).height(38.dp).shadow(3.dp, RoundedCornerShape(11.dp)).background(Color.White, RoundedCornerShape(11.dp)).padding(2.5.dp).background(c, RoundedCornerShape(9.dp)).padding(horizontal = 9.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    LineText(b.line, ink, 15f)
                    RollText(if (b.minutes < 1 && !res.rough) "Ya" else (if (res.rough) "~" else "") + b.minutes, Modifier.widthIn(min = 25.dp)) { Text(it, color = ink, fontSize = 20.sp, fontFamily = TitleFont, fontWeight = FontWeight.Bold, maxLines = 1) }
                }
                Canvas(Modifier.matchParentSize()) { dpScene { w, h -> wheel(17f, h - 9f, 6f, t.floatValue); wheel(w - 17f, h - 9f, 6f, t.floatValue) } }
            }
        }
    }
}

private fun Modifier.graphicsLayerBob(t: FloatState, j: Int) = offset { androidx.compose.ui.unit.IntOffset(0, (-abs(sin(t.floatValue * 8 + j)) * density * (if (t.floatValue == 0f) 0f else 1f)).roundToInt()) }

private val ROW = 68.dp
private fun wayX(i: Int) = if (i % 2 == 0) 62f else 122f

@Composable
fun BoxScope.RiaTrip(r: ActiveRoute, stops: List<Stop>, head: Dp) {
    val list = remember(r, stops) { routeStops(r, stops) }
    if (list.size < 2) { LaunchedEffect(r) { RouteLive.full = false; RouteLive.lift.floatValue = 0f }; return }
    val calm = Motion.calm(LocalContext.current)
    val open by animateFloatAsState(if (RouteLive.full) 1f else 0f, tween(if (calm) 0 else 620, easing = FastOutSlowInEasing), label = "mapa 3D")
    LaunchedEffect(r) { RouteLive.lift.floatValue = 74f }
    val bar = barZone(); val zone = with(LocalDensity.current) { (bar + 43.dp).toPx() }
    if (open < 1f) Box(Modifier.fillMaxSize().drawWithContent {
        if (open <= 0f) { drawContent(); return@drawWithContent }
        val c = Offset(size.width * 0.68f, size.height - zone)
        clipPath(Path().apply { addOval(Rect(c, open * hypot(size.width, size.height))) }, ClipOp.Difference) { this@drawWithContent.drawContent() }
    }) { Way(r, list, head, bar) }
    val pos by animateFloatAsState(if (RouteLive.full) 1f else 0f, tween(if (calm) 0 else 320, easing = FastOutSlowInEasing), label = "vista")
    androidx.compose.foundation.layout.BoxWithConstraints(
        Modifier.align(Alignment.BottomCenter).padding(bottom = bar + 14.dp).width(296.dp).height(58.dp).shadow(8.dp, CircleShape).clip(CircleShape).background(floatColor()).padding(5.dp),
    ) {
        val half = maxWidth / 2
        Box(Modifier.offset { androidx.compose.ui.unit.IntOffset((pos * half.toPx()).roundToInt(), 0) }.width(half).fillMaxHeight().clip(CircleShape).background(brandOr(Color.White)))
        Row(Modifier.fillMaxSize()) {
            listOf("Recorrido", "Mapa 3D").forEachIndexed { i, s ->
                val on = RouteLive.full == (i == 1)
                Box(Modifier.weight(1f).fillMaxHeight().clip(CircleShape).selectable(on, role = Role.Tab) { RouteLive.full = i == 1 }, contentAlignment = Alignment.Center) {
                    Text(s, color = if (on) Color.White else floatInk(), fontSize = 16.sp, fontFamily = TitleFont, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun Way(r: ActiveRoute, list: List<RouteStop>, head: Dp, bar: Dp) {
    val ink = riaInk(); val t = sceneClock(Motion.shown == 2 && !RouteLive.full); val calm = Motion.calm(LocalContext.current)
    val dens = LocalDensity.current; val top = head + 92.dp
    val mine = list.indexOfFirst { it.mine }.coerceAtLeast(0)
    val state = rememberLazyListState((mine - 3).coerceAtLeast(0))
    val line = r.pattern.line; val tint = routeColor(line, LocalNight.current)
    fun place(d: Double): Float { val i = list.indexOfLast { it.at <= d }.coerceIn(0, list.size - 2); val span = (list[i + 1].at - list[i].at).coerceAtLeast(1); return i + ((d - list[i].at) / span).toFloat().coerceIn(0f, 1f) }
    LaunchedEffect(r) {
        val d = snapshotFlow { RouteLive.at }.first { it != null } ?: return@LaunchedEffect
        val to = (place(d).toInt() - 1).coerceAtLeast(0)
        if (!state.isScrollInProgress && mine - to <= 40) { if (calm) state.scrollToItem(to) else state.animateScrollToItem(to) }
    }
    val ctx = LocalContext.current
    val sprites = remember(line, dens.density, lettering) { HashMap<Int, ImageBitmap>() }
    val back = remember { listOf(Ridge(0.30f, 10f, 2.2f, 5f), Ridge(0.56f, 12f, 0.9f, 9f), Ridge(0.80f, 12f, 3f, 13f)) }
    val hill = remember { Path() }; val seg = remember { Path() }; val part = remember { Path() }; val measure = remember { PathMeasure() }
    val rowPx = with(dens) { ROW.toPx() }; val topPx = with(dens) { top.toPx() }
    val rise = remember { Animatable(if (calm) 1f else 0f) }
    LaunchedEffect(r) { rise.animateTo(1f, tween(700, delayMillis = 120, easing = FastOutSlowInEasing)) }
    Box(Modifier.fillMaxSize().background(ink.sky).clickable(remember { MutableInteractionSource() }, null) {}) {
        Canvas(Modifier.fillMaxSize()) {
            val v = t.floatValue
            dpScene { w, h ->
                drawCircle(ink.sun, 24f, Offset(w - 70f, head.value + 104f))
                back.forEachIndexed { i, b -> translate(0f, b.y * h - b.y) { hill(b, v, ink.hills[i], w, h, hill) } }
            }
            clipRectFrom(topPx - rowPx * 0.5f) {
                val scroll = state.firstVisibleItemIndex * rowPx + state.firstVisibleItemScrollOffset
                fun y(i: Int) = topPx + (i + 0.5f) * rowPx - scroll
                fun x(i: Int) = wayX(i) * density
                val here = RouteLive.at?.let { place(it) }
                val from = floor((scroll - rowPx) / rowPx).toInt().coerceAtLeast(0); val to = (from + (size.height / rowPx).toInt() + 3).coerceAtMost(list.size - 1)
                fun make(i: Int) { seg.rewind(); seg.moveTo(x(i), y(i)); seg.cubicTo(x(i), y(i) + rowPx / 2, x(i + 1), y(i + 1) - rowPx / 2, x(i + 1), y(i + 1)) }
                val round = { k: Float -> Stroke(k * density, cap = StrokeCap.Round, join = StrokeJoin.Round) }
                val shown = from + (to - from) * rise.value
                for (i in from until to) if (i < shown) { make(i); drawPath(seg, Color.White, style = round(17f)) }
                for (i in from until to) if (i < shown) {
                    make(i); drawPath(seg, Color(0xFFA9C3DA), style = round(11f))
                    val f = ((here ?: -1f) - i).coerceIn(0f, 1f)
                    if (f >= 1f) drawPath(seg, tint, style = round(11f))
                    else if (f > 0f) { measure.setPath(seg, false); part.rewind(); measure.getSegment(0f, measure.length * f, part, true); drawPath(part, tint, style = round(11f)) }
                }
                for (i in from..to) if (i <= shown) {
                    val s = list[i]; val c = Offset(x(i), y(i)); val big = s.mine || s.end
                    drawCircle(NAVY, (if (big) 12f else 10f) * density, c)
                    drawCircle(if (big) POLE else if (here != null && here > i) ink.sun else Color.White, (if (big) 8.5f else 7f) * density, c)
                }
                if (here != null) {
                    val i = here.toInt().coerceAtMost(list.size - 2); make(i); measure.setPath(seg, false)
                    val at = measure.length * (here - i); val p = measure.getPosition(at); val g = measure.getTangent(at)
                    val b = Math.floorMod((atan2(g.y, g.x) / (2 * PI) * BUS_HEADINGS).roundToInt(), BUS_HEADINGS)
                    val img = sprites.getOrPut(b) { busSprite(ctx, b, density * 1.25f, line = line).asImageBitmap() }
                    drawImage(img, Offset(p.x - img.width / 2f, p.y - img.height / 2f - 5 * density + if (v == 0f) 0f else sin(v * 14) * 0.4f * density))
                }
            }
        }
        LazyColumn(Modifier.fillMaxSize().padding(top = top), state, contentPadding = PaddingValues(bottom = bar + 90.dp)) {
            itemsIndexed(list, key = { i, _ -> i }) { i, s ->
                Box(Modifier.fillMaxWidth().height(ROW).padding(start = (wayX(i) + if (i % 2 == 0) 44 else 34).dp, end = 12.dp), contentAlignment = Alignment.CenterStart) {
                    val note = if (s.mine) (if (r.endDist == null) "Tu parada" else "Subes aquí") + (RouteLive.text.takeIf { it.isNotEmpty() && !it.startsWith("Sale") }?.let { ", ${it.replaceFirstChar { c -> c.lowercase() }}" } ?: "") else if (i == 0 && RouteLive.text.startsWith("Sale")) RouteLive.text else if (s.end) (if (r.endDist == null) "Última parada" else "Bajas aquí") else null
                    Column(Modifier.clip(RoundedCornerShape(13.dp)).background(floatColor().copy(alpha = if (s.mine) 1f else 0.93f)).padding(horizontal = 12.dp, vertical = 7.dp)) {
                        Text(s.name, color = floatInk(), fontSize = 15.5.sp, lineHeight = 19.sp, fontFamily = if (note != null) TitleFont else TextFont, fontWeight = if (note != null) FontWeight.Bold else FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (note != null) Text(note, color = if (LocalNight.current) Color(0xFFFF9A8F) else Color(0xFFB3261C), fontSize = 14.sp, lineHeight = 18.sp, fontFamily = TitleFont, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
        }
    }
}

private inline fun DrawScope.clipRectFrom(y: Float, crossinline block: DrawScope.() -> Unit) = with(drawContext.canvas) {
    save(); clipRect(0f, y, size.width, size.height); block(); restore()
}
