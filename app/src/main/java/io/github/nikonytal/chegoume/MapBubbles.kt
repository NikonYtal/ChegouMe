package io.github.nikonytal.chegoume

import android.graphics.Color as AndroidColor
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.pow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap

private const val BUBBLE_ZOOM = 16.7
private const val NEAR_STOPS = 2
private const val FRESH_MS = 120_000L

class BubbleState {
    val cache = androidx.compose.runtime.mutableStateMapOf<Int, Pair<Long, BusResult>>()
    var stops by mutableStateOf<List<Stop>>(emptyList())
    var next by mutableStateOf<Stop?>(null)
    var shown: Set<Int> = emptySet()
    val rects = HashMap<Int, androidx.compose.ui.geometry.Rect>()
    val inFlight = HashSet<Int>()
    private val near = HashMap<Int, List<Stop>>()

    fun fresh(id: Int) = cache[id]?.let { System.currentTimeMillis() - it.first < FRESH_MS } == true

    fun neighbors(all: List<Stop>, st: Stop): List<Stop> = near.getOrPut(st.id) {
        all.filter { it.id != st.id && abs(it.lat - st.lat) < 0.002 && distanceMeters(it.lat, it.lon, st.lat, st.lon) < 200.0 }
    }
}

@Composable
fun BubbleLoader(state: BubbleState, map: MapLibreMap?, route: ActiveRoute?, zoom: Double, camTick: Int, allStops: List<Stop>, headPx: Float) {
    val context = LocalContext.current
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    val zoomNow by rememberUpdatedState(zoom)
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    fun loadStop(id: Int, maxAgeMs: Long) {
        val old = state.cache[id]
        if (old != null && System.currentTimeMillis() - old.first < maxAgeMs) return
        if (!state.inFlight.add(id)) return
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { fetchBuses(context, id) }.getOrNull() }
            if (r != null) state.cache[id] = System.currentTimeMillis() to r
            state.inFlight.remove(id)
        }
    }
    val nextReady = state.next?.let { state.fresh(it.id) } == true
    LaunchedEffect(camTick, zoom, route, map, nextReady) {
        val mp = map
        if (mp == null || route != null || zoom < BUBBLE_ZOOM - 0.6) { state.stops = emptyList(); state.next = null; return@LaunchedEffect }
        val c = mp.cameraPosition.target ?: return@LaunchedEffect
        val cs = mp.projection.toScreenLocation(c)
        fun dp(st: Stop): Double {
            val q = mp.projection.toScreenLocation(LatLng(st.lat, st.lon))
            return Math.hypot((q.x - cs.x).toDouble(), (q.y - cs.y).toDouble()) / density
        }
        fun setStops(l: List<Stop>) { if (l.map { it.id } != state.stops.map { it.id }) state.stops = l }
        val dm0 = context.resources.displayMetrics
        fun onScreen(st: Stop): Boolean {
            val q = mp.projection.toScreenLocation(LatLng(st.lat, st.lon))
            return q.x >= 0 && q.x <= dm0.widthPixels && q.y >= 90 * density + headPx && q.y <= dm0.heightPixels - 130 * density
        }
        val kept = state.stops.filter { zoom >= BUBBLE_ZOOM && onScreen(it) }
        setStops(kept)
        val dLat = 0.004; val dLon = 0.0055
        val around = allStops.filter { kotlin.math.abs(it.lat - c.latitude) < dLat && kotlin.math.abs(it.lon - c.longitude) < dLon }
        val near = if (zoom >= BUBBLE_ZOOM) around.filter { dp(it) <= 120.0 } else emptyList()
        val dm = context.resources.displayMetrics
        val seen = if (zoom >= BUBBLE_ZOOM) around.filter {
            val q = mp.projection.toScreenLocation(LatLng(it.lat, it.lon))
            q.x >= 16 * density && q.x <= dm.widthPixels - 16 * density && q.y >= 130 * density + headPx && q.y <= dm.heightPixels - 230 * density
        } else emptyList()
        val wanted = if (seen.size in 1..2) seen else near
        val cand = (wanted + kept).distinctBy { it.id }
        val cur = kept.firstOrNull()
        val best = cand.minByOrNull { dp(it) }
        val pick = if (cur != null && best != null && dp(best) > dp(cur) - 14.0) cur else best
        if (pick != null && pick !in state.stops && !state.fresh(pick.id)) { state.next = pick; delay(120); loadStop(pick.id, FRESH_MS) }
        else { state.next = null; setStops(listOfNotNull(pick)) }
    }
    LaunchedEffect(map, route) {
        while (true) {
            lifecycle.awaitMap()
            val mp = map
            val c = mp?.cameraPosition?.target
            if (mp != null && c != null && route == null && zoomNow >= BUBBLE_ZOOM - 3.0) {
                (state.stops + listOfNotNull(state.next)).forEach { loadStop(it.id, 12_000) }
                allStops.asSequence()
                    .map { it to distanceMeters(c.latitude, c.longitude, it.lat, it.lon) }
                    .filter { it.second <= 800.0 }.sortedBy { it.second }.take(NEAR_STOPS)
                    .forEach { if (state.inFlight.size < NEAR_STOPS) loadStop(it.first.id, 40_000) }
            }
            delay(400)
        }
    }
}

private data class Spot(val off: IntOffset, val below: Boolean, val sized: Boolean)

@Composable
fun BubbleLayer(state: BubbleState, map: MapLibreMap?, routeOpen: Boolean, zoom: Double, camTick: () -> Int, allStops: List<Stop>, user: Pair<Double, Double>?, onPick: (Stop) -> Unit) {
    val context = LocalContext.current
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    val sizes = remember { androidx.compose.runtime.mutableStateMapOf<Int, androidx.compose.ui.unit.IntSize>() }
    val retained = remember { androidx.compose.runtime.mutableStateMapOf<Int, Stop>() }
    val activeIds = if (!routeOpen && zoom >= BUBBLE_ZOOM)
        state.stops.filter { state.cache[it.id]?.second?.buses?.isNotEmpty() == true }.map { it.id } else emptyList()
    val activeNow by rememberUpdatedState(activeIds)
    SideEffect { state.shown = activeIds.toSet() }
    val spots = remember { HashMap<Int, Spot>() }
    LaunchedEffect(activeIds) { state.stops.filter { it.id in activeIds }.forEach { retained[it.id] = it } }
    val mp = map
    if (mp != null && retained.isNotEmpty()) {
        @Suppress("UNUSED_EXPRESSION") camTick()
        val lift = with(androidx.compose.ui.platform.LocalDensity.current) { 20.dp.toPx() }
        val screenW = context.resources.displayMetrics.widthPixels.toFloat()
        val belowGap = 17 * density
        val near = 18 * density
        val m8 = 8 * density
        fun wOf(id: Int) = (sizes[id]?.width?.takeIf { it > 0 } ?: (90 * density).toInt()).toFloat()
        fun hOf(id: Int) = (sizes[id]?.height?.takeIf { it > 0 } ?: (60 * density).toInt()).toFloat()
        for (st in retained.values) {
            if (st.id !in activeIds) continue
            val q = mp.projection.toScreenLocation(LatLng(st.lat, st.lon))
            val left = q.x - wOf(st.id) / 2; val right = q.x + wOf(st.id) / 2
            val top = q.y - lift - hOf(st.id); val drop = q.y + belowGap
            val dx = if (left < m8) m8 - left else if (right > screenW - m8) (screenW - m8) - right else 0f
            val keep = (listOfNotNull(user) + state.neighbors(allStops, st).map { it.lat to it.lon }).map { mp.projection.toScreenLocation(LatLng(it.first, it.second)) }
            fun covers(shift: Float, y0: Float, y1: Float) = keep.any { it.x > left + shift - near && it.x < right + shift + near && it.y > y0 - near && it.y < y1 + near }
            val below = spots[st.id]?.takeIf { it.sized }?.below
                ?: ((covers(dx, top, q.y - near) || covers(0f, top, q.y - near)) && !covers(dx, drop, drop + hOf(st.id)))
            spots[st.id] = Spot(IntOffset(dx.toInt(), if (below) (drop - top).toInt() else 0), below, st.id in sizes)
        }
        for (st in retained.values) {
            val res = state.cache[st.id]?.second ?: continue
            val (targetOff, isBelow) = spots[st.id] ?: continue
            val p = mp.projection.toScreenLocation(LatLng(st.lat, st.lon))
            val visible = st.id in activeIds
            val sized = st.id in sizes
            androidx.compose.runtime.key(st.id) {
                val offAnim = remember { androidx.compose.animation.core.Animatable(targetOff, IntOffset.VectorConverter) }
                var lastBelow by remember { mutableStateOf(isBelow) }
                var wasSized by remember { mutableStateOf(sized) }
                LaunchedEffect(targetOff, isBelow, sized) {
                    val jump = isBelow != lastBelow && wasSized
                    lastBelow = isBelow; wasSized = sized
                    if (jump) { offAnim.animateTo(targetOff, androidx.compose.animation.core.tween(180)) }
                    else offAnim.snapTo(targetOff)
                }
                val animOff = if (offAnim.isRunning) offAnim.value else targetOff
                LaunchedEffect(visible) {
                    if (!visible) { delay(260); if (st.id !in activeNow) { retained.remove(st.id); spots.remove(st.id) } }
                }
                Box(
                    Modifier.layout { measurable, constraints ->
                        val pl = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                        layout(constraints.maxWidth, constraints.maxHeight) {
                            pl.place((p.x - pl.width / 2f).toInt() + animOff.x, (p.y - pl.height - lift).toInt() + animOff.y)
                        }
                    },
                ) {
                    Box(Modifier.onSizeChanged { if (it.width > 0) sizes[st.id] = it }.onGloballyPositioned { state.rects[st.id] = it.boundsInRoot() }) {
                        val org = androidx.compose.ui.graphics.TransformOrigin(0.5f, if (isBelow) 0f else 1f)
                        val seen = remember { androidx.compose.animation.core.MutableTransitionState(false) }
                        seen.targetState = visible
                        androidx.compose.animation.AnimatedVisibility(
                            visibleState = seen,
                            enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(240, easing = androidx.compose.animation.core.LinearOutSlowInEasing)) +
                                androidx.compose.animation.scaleIn(androidx.compose.animation.core.tween(240, easing = androidx.compose.animation.core.LinearOutSlowInEasing), initialScale = 0.92f, transformOrigin = org),
                            exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(200, easing = androidx.compose.animation.core.FastOutLinearInEasing)) +
                                androidx.compose.animation.scaleOut(androidx.compose.animation.core.tween(200), targetScale = 0.95f, transformOrigin = org),
                        ) {
                            val maxDx = (wOf(st.id) / 2 - (if (design == Design.Classic) 30 else 16) * density).coerceAtLeast(0f)
                            StopBubble(res, st.id, below = isBelow, pointerDx = (-targetOff.x.toFloat()).coerceIn(-maxDx, maxDx)) { onPick(st) }
                        }
                    }
                }
            }
        }
    }
}

private const val WAY_WIDTH = 188f
private const val WAY_STOP = 26f
private const val WAY_FIRST = 60f
private const val WAY_END = 156f
private const val WAY_APART = 56f

internal fun waySpots(minutes: List<Int>): List<Float> {
    val at = minutes.map { WAY_STOP + (WAY_END - WAY_STOP) * (it.coerceIn(0, 30) / 30f).pow(0.62f) }
    val first = at.firstOrNull()?.coerceIn(WAY_FIRST, if (at.size > 1) WAY_END - WAY_APART else WAY_END) ?: return emptyList()
    return listOf(first) + at.drop(1).map { it.coerceAtLeast(first + WAY_APART) }
}

@Composable
private fun WayBubble(res: BusResult, onClick: () -> Unit) {
    val list = res.buses.sortedBy { it.minutes }.distinctBy { it.line }.take(2)
    if (list.isEmpty()) return
    val spots = waySpots(list.map { it.minutes })
    val here = list[0].minutes < 1 && !res.theoretical
    val bg = floatColor(); val dark = isDark()
    val green = if (dark) Color(0xFF5CCB8D) else Color(0xFF1C7F47)
    val move = if (Motion.calm(LocalContext.current)) snap<Float>() else tween(900, easing = FastOutSlowInEasing)
    val lead by animateFloatAsState(spots[0], move, label = "primero")
    val base = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(base.density * base.fontScale.coerceIn(1f, 1.3f), 1f)) {
        val sign = with(LocalDensity.current) { 22.dp.toPx() }.let { px -> remember(px) { busIcon(px, focusHex()).asImageBitmap() } }
        Box(Modifier.shadow(6.dp, RoundedCornerShape(24.dp)).background(bg, RoundedCornerShape(24.dp)).clickable(onClickLabel = "Abrir la parada", onClick = onClick).size(WAY_WIDTH.dp, 62.dp)) {
            Canvas(Modifier.matchParentSize()) {
                val y = 22.dp.toPx(); val from = Offset(WAY_STOP.dp.toPx(), y); val to = Offset(lead.dp.toPx(), y)
                drawLine(if (dark) Color(0xFF344064) else Color(0xFFD6DFF0), from, Offset((WAY_WIDTH - 16).dp.toPx(), y), 5.dp.toPx(), StrokeCap.Round)
                drawLine(if (here) green else Color(0xFF2F6FE0), from, to, 5.dp.toPx(), StrokeCap.Round)
                drawCircle(bg, 13.dp.toPx(), from)
                drawImage(sign, from - Offset(sign.width / 2f, sign.height / 2f))
            }
            list.forEachIndexed { i, b ->
                key(b.line) {
                    val x by animateFloatAsState(spots[i], move, label = "bus")
                    Column(Modifier.offset { IntOffset((x - 32).dp.roundToPx(), 0) }.width(64.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.padding(top = 8.dp).background(bg, CircleShape).padding(2.dp).size(40.dp, 24.dp).background(colorFor(b.line), CircleShape), contentAlignment = Alignment.Center) {
                            Text(b.line, color = inkOn(colorFor(b.line)), fontSize = 12.5.sp, lineHeight = 14.sp, fontFamily = JakartaBold, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                        val now = b.minutes < 1 && !res.theoretical
                        Row(Modifier.height(22.dp), verticalAlignment = Alignment.CenterVertically) {
                            RollText(if (now) "Ya" else (if (res.theoretical) "~" else "") + b.minutes) {
                                Text(it, color = if (now) green else if (i == 0) floatInk() else mutedInk(), fontSize = if (i == 0) 17.sp else 14.sp, lineHeight = 20.sp, fontFamily = JakartaBold, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                            if (i == 0 && !now) Text(" min", color = mutedInk(), fontSize = 11.sp, lineHeight = 20.sp, fontFamily = Jakarta, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StopBubble(res: BusResult, id: Int, below: Boolean, pointerDx: Float, onClick: () -> Unit) {
    val tipColor = if (design == Design.Classic) floatColor() else Color(AndroidColor.parseColor(stopHex()))
    val resNow by rememberUpdatedState(res)
    val clickNow by rememberUpdatedState(onClick)
    val card = remember(id) { movableContentOf {
        when (design) {
            Design.Classic -> WayBubble(resNow) { clickNow() }
            Design.Billete -> BilleteBubble(resNow, id) { clickNow() }
            Design.Ria -> RiaBubble(resNow) { clickNow() }
        }
    } }
    val tip: @Composable () -> Unit = {
        Canvas(Modifier.offset { IntOffset(pointerDx.toInt(), 0) }.size(width = 12.dp, height = 6.dp)) {
            val base = if (below) size.height else 0f
            drawPath(Path().apply { moveTo(0f, base); lineTo(size.width, base); lineTo(size.width / 2f, size.height - base); close() }, tipColor)
        }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (below) tip()
        card()
        if (!below) tip()
    }
}
