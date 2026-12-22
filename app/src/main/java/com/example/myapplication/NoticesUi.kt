package com.example.myapplication

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay
import kotlin.math.exp
import kotlin.math.sin
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Phosphor (MIT)
const val I_WARNING = "M236.8,188.09,149.35,36.22h0a24.76,24.76,0,0,0-42.7,0L19.2,188.09a23.51,23.51,0,0,0,0,23.72A24.35,24.35,0,0,0,40.55,224h174.9a24.35,24.35,0,0,0,21.33-12.19A23.51,23.51,0,0,0,236.8,188.09ZM120,104a8,8,0,0,1,16,0v40a8,8,0,0,1-16,0Zm8,88a12,12,0,1,1,12-12A12,12,0,0,1,128,192Z"
private const val I_CONE = "M232,208H213.69L153.42,34.75A16,16,0,0,0,138.31,24H117.69a16,16,0,0,0-15.11,10.74L42.31,208H24a8,8,0,0,0,0,16H232a8,8,0,0,0,0-16ZM95.43,104h65.14l16.7,48H78.73Z"
private const val I_CAR = "M240,112H211.31L168,68.69A15.86,15.86,0,0,0,156.69,64H44.28A16,16,0,0,0,31,71.12L1.34,115.56A8.07,8.07,0,0,0,0,120v48a16,16,0,0,0,16,16H33a32,32,0,0,0,62,0h66a32,32,0,0,0,62,0h17a16,16,0,0,0,16-16V128A16,16,0,0,0,240,112ZM44.28,80H156.69l32,32H23ZM64,192a16,16,0,1,1,16-16A16,16,0,0,1,64,192Zm128,0a16,16,0,1,1,16-16A16,16,0,0,1,192,192Z"
private const val I_BARRIER = "M224,64H32A16,16,0,0,0,16,80v72a16,16,0,0,0,16,16H56v32a8,8,0,0,0,16,0V168H184v32a8,8,0,0,0,16,0V168h24a16,16,0,0,0,16-16V80A16,16,0,0,0,224,64ZM32,152V92l60,60Zm192,0H167.31l-72-72H164l60,60v12Z"
private const val I_INFO = "M200,72H160.2c-2.91-.17-53.62-3.74-101.91-44.24A16,16,0,0,0,32,40V200a16,16,0,0,0,26.29,12.25c37.77-31.68,77-40.76,93.71-43.3v31.72A16,16,0,0,0,159.12,214l11,7.33A16,16,0,0,0,194.5,212l11.77-44.36A48,48,0,0,0,200,72ZM179,207.89l0,.11-11-7.33V168h21.6ZM200,152H168V88h32a32,32,0,1,1,0,64Z"
private const val ICON_NOTICES = "M240.26,186.1,152.81,34.23h0a28.74,28.74,0,0,0-49.62,0L15.74,186.1a27.45,27.45,0,0,0,0,27.71A28.31,28.31,0,0,0,40.55,228h174.9a28.31,28.31,0,0,0,24.79-14.19A27.45,27.45,0,0,0,240.26,186.1Zm-20.8,15.7a4.46,4.46,0,0,1-4,2.2H40.55a4.46,4.46,0,0,1-4-2.2,3.56,3.56,0,0,1,0-3.73L124,46.2a4.77,4.77,0,0,1,8,0l87.44,151.87A3.56,3.56,0,0,1,219.46,201.8ZM116,136V104a12,12,0,0,1,24,0v32a12,12,0,0,1-24,0Zm28,40a16,16,0,1,1-16-16A16,16,0,0,1,144,176Z"

private fun iconOf(k: NoticeKind) = when (k) {
    NoticeKind.Accident -> I_CAR
    NoticeKind.Obstacle -> I_WARNING
    NoticeKind.Closed -> I_BARRIER
    NoticeKind.Works -> I_CONE
    NoticeKind.Info -> I_INFO
    NoticeKind.Bus -> TAB_ICONS_FILLED.last()
}
private fun colorOf(k: NoticeKind) = when (k) {
    NoticeKind.Accident, NoticeKind.Closed -> Color(0xFFD92D3A)
    NoticeKind.Obstacle -> Color(0xFFB86E00)
    NoticeKind.Works -> Color(0xFFC2570C)
    NoticeKind.Info -> Color(0xFF5B6784)
    NoticeKind.Bus -> Color(0xFF2360E0)
}

/** Dibujo del aviso en el mapa: una valla con franjas para las calles cortadas; una chapa redonda con su icono para lo demás. */
fun noticeSprite(k: NoticeKind, density: Float): Bitmap {
    val u = density
    val b = Bitmap.createBitmap((44 * u).toInt(), (44 * u).toInt(), Bitmap.Config.ARGB_8888)
    val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val steel = 0xFF39425A.toInt(); val white = 0xFFFFFFFF.toInt()
    if (k == NoticeKind.Closed) {
        p.color = 0x40000000; c.drawOval(RectF(4 * u, 36 * u, 40 * u, 42 * u), p)                // sombra en el suelo
        p.color = steel
        for (x in floatArrayOf(9f, 31f)) c.drawRoundRect(RectF(x * u, 12 * u, (x + 4) * u, 39 * u), 1.5f * u, 1.5f * u, p)   // patas
        for ((top, h) in listOf(14f to 10f, 27f to 7f)) {                                       // dos tablones con franjas
            val r = RectF(2 * u, top * u, 42 * u, (top + h) * u)
            val board = Path().apply { addRoundRect(r, 2.5f * u, 2.5f * u, Path.Direction.CW) }
            c.save(); c.clipPath(board)
            p.color = white; c.drawRect(r, p); p.color = 0xFFE0303C.toInt()
            var x = -8f
            while (x < 48) {
                c.drawPath(Path().apply { moveTo(x * u, r.bottom); lineTo((x + 6) * u, r.bottom); lineTo((x + 6 + h * .8f) * u, r.top); lineTo((x + h * .8f) * u, r.top); close() }, p)
                x += 12f
            }
            p.color = white; p.shader = LinearGradient(0f, r.top, 0f, r.bottom, 0x33FFFFFF, 0x30000000, Shader.TileMode.CLAMP); c.drawRect(r, p); p.shader = null
            c.restore()
            p.style = Paint.Style.STROKE; p.strokeWidth = 1.2f * u; p.color = steel; c.drawPath(board, p); p.style = Paint.Style.FILL
        }
        for (x in floatArrayOf(11f, 33f)) {                                                     // luces
            p.color = steel; c.drawCircle(x * u, 10 * u, 4.2f * u, p)
            p.color = 0xFFFFB020.toInt(); c.drawCircle(x * u, 10 * u, 3f * u, p)
        }
    } else {
        p.color = 0x38000000; c.drawCircle(22 * u, 23.5f * u, 17 * u, p)
        p.color = white; c.drawCircle(22 * u, 22 * u, 17 * u, p)
        p.color = colorOf(k).toArgb(); c.drawCircle(22 * u, 22 * u, 14.6f * u, p)
        val icon = PathParser().parsePathString(iconOf(k)).toPath().asAndroidPath(); val z = 18 * u / 256f
        c.translate(13 * u, (if (k == NoticeKind.Obstacle) 12f else 13f) * u); c.scale(z, z)
        p.color = white; c.drawPath(icon, p)
    }
    return b
}

private fun fmt(p: String, t: Long) = SimpleDateFormat(p, Locale("es")).format(Date(t))
private fun clockText(m: Int) = "%d:%02d".format(m / 60, m % 60)

private fun whenText(n: Notice, now: Long): String {
    val h = n.hours?.let { ", de ${clockText(it.first)} a ${clockText(it.last)}" } ?: ""
    return when {
        n.end == 0L -> if (n.start == 0L) "" else if (sameDay(n.start, now)) "Desde las ${fmt("H:mm", n.start)}" else "Desde el ${fmt("d MMM", n.start)}"
        sameDay(n.start, n.end) -> (if (sameDay(n.start, now)) "Hoy" else fmt("EEEE d MMM", n.start).replaceFirstChar { it.uppercase() }) + h
        n.start > now -> "Del ${fmt("d MMM", n.start)} al ${fmt("d MMM", n.end)}$h"
        else -> "Hasta el " + fmt(if (fmt("yyyy", n.end) == fmt("yyyy", now)) "d MMM" else "d MMM yyyy", n.end) + h
    }
}

/** Botón redondo de avisos, con cuántos hay ahora mismo. */
@Composable
fun NoticesButton(backdrop: Backdrop?, count: Int, onClick: () -> Unit) {
    val calm = Motion.calm(LocalContext.current)
    // Se agita cuando caen vallas nuevas; al abrirse, el botón se convierte en la lista
    val shake = remember { Animatable(1f) }; val tick = Motion.shake.intValue; val seen = remember { intArrayOf(tick) }
    LaunchedEffect(tick) { if (seen[0] != tick) { seen[0] = tick; if (!calm) { delay(260); shake.snapTo(0f); shake.animateTo(1f, tween(1100, easing = LinearEasing)) } } }
    val pop = remember { Animatable(1f) }; val last = remember { intArrayOf(count) }
    LaunchedEffect(count) { if (count > last[0] && !calm) { pop.snapTo(0.3f); last[0] = count; pop.animateTo(1f, spring(0.38f, 320f)) } else last[0] = count }
    Box(Modifier.onGloballyPositioned { Notices.buttonAt = it.boundsInRoot() }.graphicsLayer { alpha = 1f - part(Notices.morph.value, 0f, 0.15f) }) {
        Box(
            Modifier.glass(backdrop, CircleShape).clip(CircleShape).size(52.dp).clickable(onClick = onClick)
                .semantics { contentDescription = if (count == 0) "Avisos de tráfico" else "Avisos de tráfico: $count ahora" },
            contentAlignment = Alignment.Center,
        ) { Box(Modifier.graphicsLayer { val v = shake.value * 1.1f; rotationZ = if (shake.value >= 1f) 0f else 24f * exp(-4f * v) * sin(v * 26f) }) { PathIcon(ICON_NOTICES, floatInk(), 22.dp) } }
        if (count > 0) Box(
            Modifier.align(Alignment.TopEnd).graphicsLayer { scaleX = pop.value; scaleY = pop.value }.widthIn(min = 20.dp).height(20.dp).background(Color(0xFFD92D3A), CircleShape).padding(horizontal = 5.dp),
            contentAlignment = Alignment.Center,
        ) { RollText("$count") { Text(it, color = Color.White, fontSize = 11.sp, lineHeight = 12.sp, fontWeight = FontWeight.Bold) } }
    }
}

/** Desplegable de avisos: sale del botón y queda al alcance del pulgar. [onShow] lleva el mapa hasta el aviso. */
@Composable
fun NoticesPanel(modifier: Modifier, maxHeight: Dp, now: Long, onShow: (Notice) -> Unit) {
    BackHandler(enabled = Notices.open) { Notices.open = false }
    LaunchedEffect(Notices.open) { if (Notices.open) { launch { Notices.refreshBus() }; Notices.refreshTraffic(60_000L) } }
    // El botón crece hasta ser la lista (y al cerrar vuelve a ser el botón)
    val calm = Motion.calm(LocalContext.current)
    LaunchedEffect(Notices.open) {
        val to = if (Notices.open) 1f else 0f
        if (calm) Notices.morph.snapTo(to) else Notices.morph.animateTo(to, if (Notices.open) spring(0.82f, 300f) else spring(1f, 480f))
    }
    val there by remember { derivedStateOf { Notices.open || Notices.morph.value > 0.002f } }
    if (there) Box(modifier) {
        val ink = floatInk(); val muted = if (isDark()) Color(0xFFB4BEDA) else Color(0xFF4A5674); var place by remember { mutableStateOf(Rect.Zero) }
        val today = Notices.traffic.filter { it.stage(now) == 0 }.sortedWith(compareBy<Notice>({ it.kind.ordinal }, { -it.start }))
        val soon = Notices.traffic.filter { it.stage(now) == 1 }.sortedBy { it.start }
        val state = rememberLazyListState()
        // Al tocar una valla del mapa, la lista se abre por ese aviso
        LaunchedEffect(Unit) { val i = today.indexOfFirst { it.id == Notices.picked }; if (i >= 0) state.scrollToItem(i + 1) }
        Column(
            Modifier.fillMaxWidth().heightIn(max = maxHeight).onGloballyPositioned { place = it.boundsInRoot() }.fastFrames()
                .graphicsLayer {
                    alpha = if (place.isEmpty) 0f else 1f
                    val p = Notices.morph.value.coerceIn(0f, 1f); shadowElevation = 18.dp.toPx(); clip = true
                    val full = Rect(Offset.Zero, size); val b = Notices.buttonAt.translate(-place.left, -place.top)
                    val s = if (b.width > 0 && full.contains(b.center)) b else Rect(full.right - 52.dp.toPx(), full.top, full.right, full.top + 52.dp.toPx())
                    shape = GenericShape { _, _ ->
                        val r = mix(26.dp.toPx(), 30.dp.toPx(), p)
                        addRoundRect(RoundRect(mix(s.left, full.left, p), mix(s.top, full.top, p), mix(s.right, full.right, p), mix(s.bottom, full.bottom, p), CornerRadius(r)))
                    }
                }
                .background(floatColor()).graphicsLayer { alpha = part(Notices.morph.value, 0.35f, 0.85f) }
                .clickable(interactionSource = null, indication = null) {},
        ) {
            Row(Modifier.padding(start = 20.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Avisos", Modifier.weight(1f).semantics { heading() }, color = ink, fontSize = 21.sp, fontWeight = FontWeight.Bold, fontFamily = JakartaBold)
                Box(Modifier.size(48.dp).clip(CircleShape).clickable { Notices.open = false }.semantics { contentDescription = "Cerrar avisos" }, contentAlignment = Alignment.Center) {
                    Text("✕", color = muted, fontSize = 17.sp)
                }
            }
            val broken = listOfNotNull("el Concello".takeIf { Notices.city.failed }, "la DGT".takeIf { Notices.roads.failed }).joinToString(" ni con ")
            LazyColumn(Modifier.weight(1f, fill = false), state, contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 14.dp)) {
                fun section(title: String, feeds: List<Notices.Feed>, list: List<Notice>, empty: String, problem: String) {
                    item { Text(title, Modifier.padding(start = 12.dp, top = 12.dp, bottom = 4.dp).semantics { heading() }, color = muted, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
                    itemsIndexed(list, key = { _, it -> it.id }) { i, n -> NoticeRow(n, i, now, ink, muted, onShow) }
                    val failed = feeds.any { it.failed }; val loading = feeds.any { it.list == null && !it.failed }
                    if (failed || loading || list.isEmpty()) item {
                        Text(if (failed) problem else if (loading) "Cargando…" else empty, Modifier.padding(horizontal = 12.dp, vertical = 8.dp), color = muted, fontSize = 14.sp)
                    }
                }
                section("Hoy en Vigo", listOf(Notices.roads, Notices.city), today, "No hay cortes ni accidentes.", "Ahora no se puede conectar con $broken.")
                if (soon.isNotEmpty()) section("Próximos días", emptyList(), soon, "", "")
                section("Cambios en los buses", listOf(Notices.bus), Notices.bus.list.orEmpty(), "Vitrasa no tiene avisos.", "Ahora no se puede conectar con Vitrasa.")
            }
        }
    }
}

@Composable
private fun NoticeRow(n: Notice, index: Int, now: Long, ink: Color, muted: Color, onShow: (Notice) -> Unit) {
    val open = Notices.picked == n.id
    val time = whenText(n, now)
    // Las primeras filas entran en cascada mientras se abre la lista
    val calm = Motion.calm(LocalContext.current)
    val enter = remember { Animatable(if (calm || index > 6 || Notices.morph.value > 0.95f) 1f else 0f) }
    LaunchedEffect(Unit) { if (enter.value < 1f) { delay(110L + 65L * index); enter.animateTo(1f, spring(0.5f, 260f)) } }
    Column(
        Modifier.graphicsLayer { translationY = (1f - enter.value) * 26.dp.toPx(); alpha = (enter.value * 1.4f).coerceIn(0f, 1f) }.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(if (open) ink.copy(alpha = 0.06f) else Color.Transparent)
            .clickable { Notices.picked = if (open) null else n.id }.padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.graphicsLayer { val e = enter.value; scaleX = mix(0.3f, 1f, e); scaleY = scaleX; rotationZ = -40f * (1f - e) }.size(40.dp).background(colorOf(n.kind), RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) { PathIcon(iconOf(n.kind), Color.White, 22.dp) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                val lines = if (open) 8 else 2
                Text(n.title, color = ink, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold, maxLines = lines, overflow = TextOverflow.Ellipsis)
                if (n.place.isNotEmpty()) Text(n.place, color = ink, fontSize = 14.sp, lineHeight = 18.sp, maxLines = lines, overflow = TextOverflow.Ellipsis)
                if (time.isNotEmpty()) Text(time, color = muted, fontSize = 13.sp, lineHeight = 17.sp)
            }
        }
        AnimatedVisibility(open, enter = expandVertically(tween(240)) + fadeIn(tween(240)), exit = shrinkVertically(tween(200)) + fadeOut(tween(120))) {
            Column(Modifier.padding(start = 52.dp, top = 8.dp)) {
                if (n.detail.isNotEmpty()) Text(n.detail, color = ink, fontSize = 14.sp, lineHeight = 20.sp)
                Text("Fuente: ${n.source}", Modifier.padding(top = 6.dp), color = muted, fontSize = 12.sp)
                if (n.lat != null) Box(
                    Modifier.padding(top = 10.dp).height(48.dp).clip(CircleShape).background(Color(0xFF2360E0)).clickable { onShow(n) }.padding(horizontal = 18.dp),
                    contentAlignment = Alignment.Center,
                ) { Text("Ver en el mapa", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}


/** Tarjeta propia del aviso que se ha tocado en el mapa (sin pasar por la lista de avisos). */
@Composable
fun NoticeCard(modifier: Modifier, maxHeight: Dp, now: Long) {
    BackHandler(enabled = Notices.card != null) { Notices.card = null }
    val shown = Notices.card?.let { id -> Notices.traffic.firstOrNull { it.id == id } }
    // Se recuerda el último para que la tarjeta pueda salir con su animación
    var last by remember { mutableStateOf<Notice?>(null) }
    if (shown != null) last = shown
    val calm = Motion.calm(LocalContext.current)
    AnimatedVisibility(
        shown != null, modifier,
        enter = if (calm) fadeIn(tween(120)) else androidx.compose.animation.slideInVertically(spring(0.8f, 380f)) { it / 3 } + fadeIn(tween(160)) + androidx.compose.animation.scaleIn(spring(0.7f, 380f), initialScale = 0.92f),
        exit = if (calm) fadeOut(tween(100)) else androidx.compose.animation.slideOutVertically(tween(180)) { it / 4 } + fadeOut(tween(150)),
    ) {
        val n = last ?: return@AnimatedVisibility
        val ink = floatInk(); val muted = if (isDark()) Color(0xFFB4BEDA) else Color(0xFF4A5674)
        Column(
            Modifier.fillMaxWidth().graphicsLayer { shadowElevation = 18.dp.toPx(); shape = RoundedCornerShape(28.dp); clip = true }
                .background(floatColor()).clickable(interactionSource = null, indication = null) {}.heightIn(max = maxHeight),
        ) {
            androidx.compose.animation.AnimatedContent(n, label = "aviso", transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) }, contentKey = { it.id }) { n ->
                var more by remember { mutableStateOf(false) }
                Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(start = 18.dp, end = 8.dp, top = 16.dp, bottom = 18.dp)) {
                    Row(verticalAlignment = Alignment.Top) {
                        Box(Modifier.size(44.dp).background(colorOf(n.kind), RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) { PathIcon(iconOf(n.kind), Color.White, 24.dp) }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f).padding(top = 1.dp)) {
                            Text(n.title, color = ink, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold, fontFamily = JakartaBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            if (n.place.isNotEmpty()) Text(n.place, Modifier.padding(top = 2.dp), color = ink, fontSize = 14.sp, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            val time = whenText(n, now)
                            if (time.isNotEmpty()) Text(time, Modifier.padding(top = 2.dp), color = muted, fontSize = 13.sp, lineHeight = 17.sp)
                        }
                        Box(Modifier.size(44.dp).clip(CircleShape).clickable { Notices.card = null }.semantics { contentDescription = "Cerrar aviso" }, contentAlignment = Alignment.Center) {
                            Text("✕", color = muted, fontSize = 16.sp)
                        }
                    }
                    Column(Modifier.padding(start = 56.dp, end = 10.dp, top = 10.dp).animateContentSize(spring(1f, 500f))) {
                        if (n.detail.isNotEmpty()) {
                            Text(n.detail, color = ink, fontSize = 14.sp, lineHeight = 20.sp, maxLines = if (more) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis)
                            if (!more && n.detail.length > 160) Text("Leer más", Modifier.padding(top = 4.dp).clip(RoundedCornerShape(10.dp)).clickable { more = true }.padding(vertical = 6.dp, horizontal = 2.dp),
                                color = Color(0xFF4F86FF), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Text("Fuente: ${n.source}", Modifier.padding(top = 6.dp), color = muted, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}
