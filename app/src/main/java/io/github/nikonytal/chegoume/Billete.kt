package io.github.nikonytal.chegoume

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val INK = TEAL_DEEP
private val BONOS = listOf(Color(0xFFF9D7DD), Color(0xFFFBE7A1), Color(0xFFCFE8D5), Color(0xFFD5DDF3))
private val STUB = 112.dp
private val ALERT = Color(0xFFB3261C)

@Composable private fun paperOf(c: Color) = if (LocalNight.current) lerp(c, Color.Black, 0.14f) else c
@Composable private fun ticketOf(line: String) = paperOf(lerp(Color.White, colorFor(line), 0.42f))
@Composable private fun bonoOf(id: Int, i: Int = id) = paperOf(BONOS[i.mod(BONOS.size)])

object Tear {
    enum class Kind { Bono, Stub, Stop, Map }
    class Job(val img: ImageBitmap, val at: Rect, val cut: Float, val kind: Kind, val key: String, val back: Boolean = false)
    var job by mutableStateOf<Job?>(null)
    private var kept: Job? = null
    fun start(j: Job) { job = j; kept = j.takeIf { it.kind == Kind.Bono || it.kind == Kind.Stop } }
    fun undo(stop: Int) { val k = kept ?: return; kept = null; if (design == Design.Billete && k.key.endsWith(":$stop")) job = Job(k.img, k.at, k.cut, k.kind, k.key, back = true) }
    fun forget() { kept = null }
}

class Torn(val layer: GraphicsLayer) { var at = Rect.Zero }

@Composable fun rememberTorn(): Torn { val l = rememberGraphicsLayer(); return remember(l) { Torn(l) } }

fun Modifier.torn(t: Torn, key: String) = onGloballyPositioned { val p = it.positionInRoot(); t.at = Rect(p, Size(it.size.width.toFloat(), it.size.height.toFloat())) }
    .graphicsLayer { alpha = if (Tear.job?.key == key) 0f else 1f }
    .drawWithContent { t.layer.record { this@drawWithContent.drawContent() }; drawLayer(t.layer) }

suspend fun Torn.rip(calm: Boolean, kind: Tear.Kind, cut: Float, key: String, then: () -> Unit) {
    if (!calm && Tear.job == null) runCatching { Tear.start(Tear.Job(layer.toImageBitmap(), at, cut, kind, key)) }
    then()
}

private fun out(p: Float) = 1f - (1f - p) * (1f - p) * (1f - p)

@Composable
fun TearLayer() {
    val j = Tear.job ?: return
    val p = remember(j) { Animatable(if (j.back) 1f else 0f) }
    LaunchedEffect(j) { p.animateTo(if (j.back) 0f else 1f, tween(if (j.back) 380 else 600, easing = LinearEasing)); if (Tear.job === j) Tear.job = null }
    val zig = remember(j) { arrayOf(Path(), Path()) }
    Canvas(Modifier.fillMaxSize().fastFrames()) {
        val v = p.value; val w = j.at.width; val h = j.at.height; val d = density; val flat = j.kind == Tear.Kind.Bono
        val a = out(part(v, 0f, 0.3f)); val f = part(v, 0.22f, 1f); val q = f * f * f
        val long = if (flat) w else h; val n = (long / (6 * d)).toInt().coerceAtLeast(2)
        for (s in 0..1) zig[s].run {
            rewind()
            val far = if (s == 0) -20 * d else (if (flat) h else w) + 20 * d
            fun go(x: Float, y: Float, first: Boolean = false) { val o = if (flat) Offset(y, x) else Offset(x, y); if (first) moveTo(o.x, o.y) else lineTo(o.x, o.y) }
            go(far, -20 * d, true); go(j.cut, -20 * d)
            for (i in 0..n) go(j.cut + (if (i % 2 == 0) -2.6f else 2.6f) * d, long * i / n)
            go(j.cut, long + 20 * d); go(far, long + 20 * d); close()
        }
        fun half(s: Int, dx: Float, dy: Float, turn: Float, pivot: Offset, alpha: Float, k: Float = 1f, mid: Offset = Offset.Zero) = withTransform({
            translate(j.at.left + dx, j.at.top + dy); rotate(turn, pivot); scale(k, k, mid)
        }) { clipPath(zig[s]) { drawImage(j.img, alpha = alpha.coerceIn(0f, 1f)) } }
        when (j.kind) {
            Tear.Kind.Bono -> {
                half(1, 0f, 8 * d * a + 620 * d * q, 3f * q, Offset(0f, j.cut), 1f - part(f, 0.35f, 0.9f))
                half(0, 0f, -9 * d * a - 460 * d * q, -2.2f * a - 16f * q, Offset(w, j.cut), 1f - part(f, 0.7f, 1f))
            }
            Tear.Kind.Stub, Tear.Kind.Stop -> {
                half(0, -60 * d * q, -90 * d * out(f), 0f, Offset.Zero, 1f - part(f, 0.05f, 0.5f), 1f)
                half(1, 14 * d * a + 40 * d * f * f, 760 * d * q - 26 * d * kotlin.math.sin(Math.PI.toFloat() * (f * 1.6f).coerceAtMost(1f)), 6f * a + 50f * q, Offset(j.cut, h), 1f - part(f, 0.85f, 1f))
            }
            Tear.Kind.Map -> {
                val g = FastOutSlowInEasing.transform(part(v, 0f, 0.42f)); val c = out(part(v, 0.38f, 0.56f)); val z = part(v, 0.5f, 1f).let { it * it * it }
                val k = mix(1f, minOf(3.2f, size.width * 0.86f / w), g); val mid = Offset(w / 2, h / 2)
                val x = mix(0f, size.width / 2 - j.at.center.x, g); val y = mix(0f, size.height * 0.36f - j.at.center.y, g)
                for (s in 0..1) { val e = if (s == 0) -1 else 1; half(s, x + e * (12 * c + 340 * z) * d, y + 90 * d * z, e * (4f * c + 20f * z), mid, 1f, k, mid) }
            }
        }
    }
}

private fun DrawScope.dash(a: Offset, b: Offset, c: Color = INK.copy(alpha = 0.53f)) =
    drawLine(c, a, b, 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())))

private fun DrawScope.sheet(c: Color, holes: List<Offset>, r: Float = 9.dp.toPx()) {
    val p = Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, size), CornerRadius(5.dp.toPx()))) }
    val cut = Path().apply { holes.forEach { addOval(Rect(it, r)) } }
    drawPath(Path.combine(PathOperation.Difference, p, cut), c)
}

private fun Modifier.stubPaper(c: Color, stub: Dp) = drawBehind {
    val x = size.width - stub.toPx()
    sheet(c, listOf(Offset(x, 0f), Offset(x, size.height))); dash(Offset(x, 13.dp.toPx()), Offset(x, size.height - 11.dp.toPx()))
}

@Composable
private fun InkText(text: String, size: Float, modifier: Modifier = Modifier, bold: Boolean = false, lines: Int = 1, color: Color = INK, align: androidx.compose.ui.text.style.TextAlign? = null) =
    Text(text, modifier, color = color, fontSize = size.sp, lineHeight = (size * 1.2f).sp, fontFamily = if (bold) JakartaBold else Jakarta, fontWeight = if (bold) FontWeight.Bold else FontWeight.SemiBold, maxLines = lines, overflow = TextOverflow.Ellipsis, textAlign = align)

@Composable
private fun Minutes(b: Bus, theoretical: Boolean, big: Float, go: Boolean = true) {
    val style = LocalTextStyle.current.copy(color = INK, fontSize = big.sp, lineHeight = (big * 1.1f).sp, fontFamily = JakartaBold, fontWeight = FontWeight.Bold)
    when {
        b.minutes < 1 && !theoretical -> NowText(INK, style)
        b.minutes >= 60 -> InkText((if (theoretical) "~" else "") + "${b.minutes / 60} h ${b.minutes % 60}", minOf(big, 24f), bold = true)
        else -> Row(verticalAlignment = Alignment.Bottom) {
            RollingNumber(b.minutes, if (theoretical) "~" else "", go, style)
            InkText("min", 14f, Modifier.padding(start = 3.dp, bottom = (big * 0.17f).dp))
        }
    }
}

@Composable
fun BilleteFavorites(stops: List<Stop>, onOpen: (Stop) -> Unit, onShowMap: (Stop) -> Unit, onRemove: (Stop) -> Unit, onAdd: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = barZone() + 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item(key = "titulo") { Text("Favoritos", Modifier.padding(start = 2.dp, top = 10.dp).semantics { heading() }, color = Color.White, fontSize = 28.sp, fontFamily = JakartaBold, fontWeight = FontWeight.Bold) }
        if (stops.isEmpty()) item(key = "vacio") { InkText("Abre una parada y pulsa el corazón para tenerla aquí, con sus próximos buses.", 17f, lines = 4, color = Color.White) }
        itemsIndexed(stops, key = { _, s -> s.id }) { i, s -> Bono(i, s, Modifier.animateItem().cascade(1, i), { onOpen(s) }, { onShowMap(s) }, { onRemove(s) }) }
        item(key = "otra") {
            Row(
                Modifier.animateItem().fillMaxWidth().height(56.dp).clip(RoundedCornerShape(5.dp)).clickable(onClick = onAdd).drawBehind {
                    val w = 2.dp.toPx(); drawRoundRect(Color(0xFFCFE5E6), Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(5.dp.toPx()), Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))))
                },
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
            ) { PathIcon(ICON_PLUS, Color.White, 18.dp); Spacer(Modifier.width(9.dp)); InkText(if (stops.isEmpty()) "Buscar una parada" else "Añadir otra parada", 16f, bold = true, color = Color.White) }
        }
    }
}

@Composable
private fun Bono(i: Int, stop: Stop, modifier: Modifier, onOpen: () -> Unit, onShowMap: () -> Unit, onRemove: () -> Unit) {
    val w = watchStop(stop.id, Motion.shown == 1, ahead = true); val keep = rememberKeep(stop.id, onRemove)
    val torn = rememberTorn(); val scope = rememberCoroutineScope(); val calm = Motion.calm(LocalContext.current); val key = "bono:${stop.id}"
    val (street, detail) = remember(stop.id) { splitName(stop.name) }
    val c = bonoOf(stop.id, i); val cut = remember { floatArrayOf(0f) }
    Column(modifier.fillMaxWidth().torn(torn, key).clickable(onClickLabel = "Abrir la parada") { scope.launch { torn.rip(calm, Tear.Kind.Bono, cut[0], key, onOpen) } }.drawBehind {
        val y = cut[0]; sheet(c, listOf(Offset(0f, y), Offset(size.width, y))); dash(Offset(13.dp.toPx(), y), Offset(size.width - 11.dp.toPx(), y))
    }) {
        Row(Modifier.onGloballyPositioned { cut[0] = it.size.height.toFloat() }.heightIn(min = 74.dp).padding(start = 16.dp, end = 6.dp, top = 11.dp, bottom = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                InkText(street, 20f, bold = true, lines = 2)
                InkText("Parada ${stop.id}" + (detail?.let { ", $it" } ?: ""), 14.5f)
            }
            IconTap(TAB_ICONS[2], "Ver en el mapa", INK, 23, onClick = onShowMap)
            Box(Modifier.size(44.dp).clip(CircleShape).clickable { keep.value = !keep.value }.semantics { contentDescription = if (keep.value) "Quitar de favoritos" else "Dejar en favoritos" }, contentAlignment = Alignment.Center) { HeartIcon(keep.value, INK) }
        }
        val list = w.buses?.sortedBy { it.minutes }
        when {
            list == null -> InkText(if (w.failed) "Sin conexión, líneas " + stop.lines.joinToString(", ") else "Cargando…", 16f, Modifier.padding(16.dp).heightIn(min = 72.dp), lines = 3)
            list.isEmpty() -> InkText("No hay buses previstos ahora mismo", 16f, Modifier.padding(16.dp).heightIn(min = 72.dp), lines = 2)
            else -> Column {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).heightIn(min = 104.dp)) {
                    list.take(3).forEachIndexed { k, b ->
                        Column(Modifier.weight(1f).fillMaxHeight().drawBehind { if (k > 0) dash(Offset(0f, 9.dp.toPx()), Offset(0f, size.height - 7.dp.toPx())) }.padding(top = 13.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            InkText(b.line, 18f, bold = true)
                            Minutes(b, w.theoretical, 38f)
                        }
                    }
                }
                if (w.theoretical) InkText("Horario programado, no en directo", 13.5f, Modifier.padding(start = 16.dp, bottom = 11.dp))
            }
        }
    }
}

@Composable
fun StopTicket(i: Int, stop: Stop, from: Pair<Double, Double>?, onClick: () -> Unit) {
    val torn = rememberTorn(); val scope = rememberCoroutineScope(); val calm = Motion.calm(LocalContext.current); val key = "parada:${stop.id}"
    val (street, detail) = remember(stop.id) { splitName(stop.name) }
    val stub = 96.dp; val c = bonoOf(stop.id, i); val px = with(androidx.compose.ui.platform.LocalDensity.current) { stub.toPx() }
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min).torn(torn, key).clickable(onClickLabel = "Abrir la parada") { scope.launch { torn.rip(calm, Tear.Kind.Stop, torn.at.width - px, key, onClick) } }.stubPaper(c, stub),
    ) {
        Column(Modifier.weight(1f).padding(start = 16.dp, end = 10.dp, top = 13.dp, bottom = 14.dp)) {
            InkText("${stop.id}", 23f, bold = true)
            InkText(street + (detail?.let { ", $it" } ?: ""), 16f, lines = 2)
            if (stop.lines.isNotEmpty()) Row(Modifier.padding(top = 9.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                val show = if (stop.lines.size <= 5) stop.lines else stop.lines.take(4)
                show.forEach { l -> Box(Modifier.widthIn(min = 38.dp).height(27.dp).background(Color(0xB0FFFFFF), RoundedCornerShape(4.dp)).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) { InkText(l, 14f, bold = true) } }
                if (show.size < stop.lines.size) InkText("+${stop.lines.size - show.size}", 14f, bold = true)
            }
        }
        Box(Modifier.width(stub).fillMaxHeight().padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
            if (from != null) InkText(metersText(distanceMeters(from.first, from.second, stop.lat, stop.lon).toInt()), 19f, bold = true) else PathIcon(TAB_ICONS[3], INK, 26.dp)
        }
    }
}

@Composable
fun BilleteHeader(stop: Stop, status: String, favorite: Boolean, grabber: Boolean, onFavorite: () -> Unit, onClose: () -> Unit, onStreet: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp)) {
        if (grabber) Box(Modifier.align(Alignment.CenterHorizontally).padding(bottom = 6.dp).size(38.dp, 5.dp).clip(CircleShape).background(Color(0x99FFFFFF)))
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f).padding(top = 4.dp)) {
                Text(stop.name, Modifier.semantics { heading() }, color = Color.White, fontSize = 23.sp, lineHeight = 28.sp, fontFamily = JakartaBold, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                InkText("Parada ${stop.id}, ${status.replaceFirstChar { it.lowercase() }}", 15f, Modifier.padding(top = 2.dp), color = Color(0xFFCFE5E6))
                InkText("Ver la calle en Maps", 15f, Modifier.clickable(onClick = onStreet).padding(vertical = 6.dp), bold = true, color = floatAccent())
            }
            Box(Modifier.size(46.dp).clip(CircleShape).clickable(onClick = onFavorite).semantics { contentDescription = if (favorite) "Quitar de favoritos" else "Añadir a favoritos" }, contentAlignment = Alignment.Center) { HeartIcon(favorite, Color.White) }
            IconTap(ICON_X, "Cerrar", Color.White, 18, Modifier.padding(1.dp), onClose)
        }
    }
}

@Composable
fun BusTicket(stopId: Int, index: Int, bus: Bus, next: Bus?, theoretical: Boolean, alerts: List<BusAlert>, onClick: () -> Unit, onFromHere: (() -> Unit)?) {
    val calm = Motion.calm(LocalContext.current); val scope = rememberCoroutineScope()
    val torn = rememberTorn(); val key = "bus:$stopId:${bus.line}:${bus.route}:"
    val v = remember(stopId) { Animatable(if (calm) 1f else 0f) }
    var go by remember(stopId) { mutableStateOf(calm) }
    LaunchedEffect(stopId) { if (!calm) { delay(120L + 50L * index.coerceAtMost(7)); go = true; v.animateTo(1f, tween(380, easing = FastOutSlowInEasing)) } }
    var why by remember(stopId, bus.line, bus.route) { mutableStateOf(false) }
    val big = index == 0; val px = with(androidx.compose.ui.platform.LocalDensity.current) { STUB.toPx() }
    val c = ticketOf(bus.line)
    CompositionLocalProvider(LocalContentColor provides INK) {
        Column(Modifier.fillMaxWidth().padding(bottom = 10.dp).graphicsLayer { alpha = v.value; translationY = (1f - v.value) * 90.dp.toPx() }) {
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min).heightIn(min = if (big) 136.dp else 94.dp).torn(torn, key)
                    .clickable(onClickLabel = "Ver la ruta") { scope.launch { torn.rip(calm, Tear.Kind.Stub, torn.at.width - px, key, onClick) } }.stubPaper(c, STUB),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 11.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        InkText(bus.line, if (big) 40f else 23f, bold = true)
                        if (alerts.isNotEmpty()) Box(
                            Modifier.padding(start = 8.dp).size(44.dp, if (big) 44.dp else 32.dp).clip(CircleShape).clickable { why = !why }.semantics { contentDescription = "Aviso en la línea ${bus.line}: ${alerts.first().title}" },
                            contentAlignment = Alignment.Center,
                        ) { PathIcon(I_WARNING, ALERT, 24.dp) }
                    }
                    InkText(niceHeadsign(bus.route), if (big) 17.5f else 16f, lines = 2)
                    InkText("Pasa ${if (theoretical) "sobre" else "a"} las ${clockIn(bus.minutes)}" + (next?.let { ", y a las ${clockIn(it.minutes)}" } ?: ""), 14f, Modifier.padding(top = 2.dp))
                }
                Box(Modifier.width(STUB).fillMaxHeight(), contentAlignment = Alignment.Center) { Minutes(bus, theoretical, if (big) 54f else 38f, go) }
            }
            AnimatedVisibility(why && alerts.isNotEmpty()) {
                Column(Modifier.padding(top = 4.dp).fillMaxWidth().background(paperOf(Color(0xFFFFE9E4)), RoundedCornerShape(5.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    alerts.forEach { a -> Column { InkText(a.title, 15f, bold = true, lines = 4, color = ALERT); InkText(a.text, 15f, Modifier.padding(top = 2.dp), lines = 40); InkText("Fuente: ${a.source}", 13f, Modifier.padding(top = 4.dp), lines = 2) } }
                }
            }
            if (onFromHere != null) InkText("Ir desde mi ubicación", 15f, Modifier.padding(top = 4.dp).clip(RoundedCornerShape(5.dp)).background(floatColor()).clickable(onClick = onFromHere).padding(horizontal = 14.dp, vertical = 10.dp), bold = true, color = Color.White)
        }
    }
}

@Composable
fun BilleteBubble(res: BusResult, id: Int, onClick: () -> Unit) {
    val list = res.buses.sortedBy { it.minutes }.distinctBy { it.line }.take(3)
    val torn = rememberTorn(); val scope = rememberCoroutineScope(); val calm = Motion.calm(LocalContext.current); val key = "mapa:$id"
    Row(Modifier.torn(torn, key).clickable(onClickLabel = "Abrir la parada") { scope.launch { torn.rip(calm, Tear.Kind.Map, torn.at.width / 2, key, onClick) } }) {
        list.forEach { b ->
            val c = ticketOf(b.line)
            Row(Modifier.height(44.dp).widthIn(min = 80.dp).drawBehind {
                val h = size.height; val holes = listOf(Offset(0f, h / 2), Offset(size.width, h / 2)); val r = 6.dp.toPx()
                val p = Path.combine(PathOperation.Difference, Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, size), CornerRadius(3.dp.toPx()))) }, Path().apply { holes.forEach { addOval(Rect(it, r)) } })
                drawPath(p, c); drawPath(p, INK, style = Stroke(1.8.dp.toPx()))
            }.padding(horizontal = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                InkText(b.line, 16f, bold = true)
                Canvas(Modifier.padding(horizontal = 7.dp).width(2.dp).fillMaxHeight()) { dash(Offset(size.width / 2, 5.dp.toPx()), Offset(size.width / 2, size.height)) }
                RollText(if (b.minutes < 1 && !res.theoretical) "Ya" else (if (res.theoretical) "~" else "") + b.minutes, Modifier.widthIn(min = 26.dp)) { InkText(it, 21f, bold = true) }
            }
        }
    }
}

@Composable
fun BilleteRouteTop(r: ActiveRoute, onClose: () -> Unit) {
    val foot = r.pattern.line.isEmpty(); val second = r.second
    val c = if (foot) paperOf(BONOS[2]) else ticketOf(r.pattern.line)
    Row(Modifier.fillMaxWidth().drawBehind { sheet(c, listOf(Offset(0f, size.height), Offset(size.width, size.height))); dash(Offset(13.dp.toPx(), size.height - 1.dp.toPx()), Offset(size.width - 11.dp.toPx(), size.height - 1.dp.toPx())) }.padding(start = 16.dp, end = 4.dp, top = 9.dp, bottom = 13.dp), verticalAlignment = Alignment.CenterVertically) {
        if (foot) WalkIcon(INK, 30.dp) else InkText(r.pattern.line + (second?.let { " + ${it.pattern.line}" } ?: ""), 32f, bold = true)
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            InkText(if (foot) "A pie" else if (second != null) "Cambias en la parada ${r.destStop?.id}" else niceHeadsign(r.pattern.headsign), 17f, bold = true, lines = 2)
            InkText(
                if (foot) (if (r.stop.id < 0) "Hasta tu destino" else "Hasta la parada ${r.stop.id}")
                else if (second != null) "Sube en ${r.stop.id}, baja en ${second.destStop?.id}" else if (r.destStop != null) "Sube en ${r.stop.id}, baja en ${r.destStop.id}" else "Desde ${r.stop.name}", 14.5f,
            )
        }
        IconTap(ICON_X, "Cerrar ruta", INK, 18, onClick = onClose)
    }
}

@Composable
fun BilleteRouteStops(r: ActiveRoute, stops: List<Stop>, modifier: Modifier) {
    val all = remember(r, stops) { routeStops(r, stops) }
    val list = remember(all) { all.drop((all.indexOfFirst { it.mine } - 2).coerceAtLeast(0)) }
    if (list.size < 2) { LaunchedEffect(r) { RouteLive.lift.floatValue = 0f }; return }
    val room = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.4f).coerceIn(90f, 232f)
    val open = !RouteLive.full; val calm = Motion.calm(LocalContext.current)
    val tall by animateDpAsState(if (open) room.dp else 54.dp, tween(if (calm) 0 else 320, easing = FastOutSlowInEasing), label = "paradas")
    LaunchedEffect(r, open) { RouteLive.lift.floatValue = if (open) room + 8f else 62f }
    val c = ticketOf(r.pattern.line); val line = routeColor(r.pattern.line, false); val state = rememberLazyListState()
    Column(modifier.fillMaxWidth().height(tall).drawBehind { sheet(c, listOf(Offset.Zero, Offset(size.width, 0f))); dash(Offset(13.dp.toPx(), 1.dp.toPx()), Offset(size.width - 11.dp.toPx(), 1.dp.toPx())) }) {
        Row(Modifier.fillMaxWidth().height(54.dp).clickable { RouteLive.full = open }.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            val note = RouteLive.text
            InkText(if (note.isEmpty()) "Recorrido" else if (note.endsWith("min")) "Llega en $note" else note, 17f, Modifier.weight(1f), bold = true)
            InkText(if (open) "Ver más mapa" else "Ver paradas", 15f, bold = true)
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f).padding(bottom = 6.dp), state) {
            itemsIndexed(list, key = { i, _ -> i }) { i, s ->
                val mine = s.mine
                Row(Modifier.fillMaxWidth().height(36.dp).drawBehind {
                    val x = 30.dp.toPx(); val y = size.height / 2
                    drawLine(line, Offset(x, if (i == 0) y else 0f), Offset(x, if (i == list.lastIndex) y else size.height), 5.dp.toPx())
                    val at = RouteLive.at; val past = at != null && at > s.at; val rr = if (mine || s.end) 8.dp.toPx() else 6.dp.toPx()
                    drawCircle(INK, rr, Offset(x, y)); drawCircle(if (past) INK else Color.White, rr - 2.6.dp.toPx(), Offset(x, y))
                }.padding(start = 50.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    InkText(s.name, 16f, Modifier.weight(1f), bold = mine || s.end)
                    if (mine) InkText(if (r.endDist == null) "Tu parada" else "Subes aquí", 14f, Modifier.padding(start = 8.dp), bold = true, color = ALERT)
                    else if (s.end) InkText(if (r.endDist == null) "Final" else "Bajas aquí", 14f, Modifier.padding(start = 8.dp), bold = true)
                }
            }
        }
    }
}
