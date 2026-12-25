package io.github.nikonytal.chegoume

import android.graphics.Color as AndroidColor
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.layout.layout
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import kotlin.math.abs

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

private data class Spot(val off: androidx.compose.ui.unit.IntOffset, val side: Int, val below: Boolean, val up: Float, val sized: Boolean)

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
    val sideMemo = remember { HashSet<Int>() }
    val spots = remember { HashMap<Int, Spot>() }
    LaunchedEffect(activeIds) { state.stops.filter { it.id in activeIds }.forEach { retained[it.id] = it } }
    val mp = map
    if (mp != null && retained.isNotEmpty()) {
        @Suppress("UNUSED_EXPRESSION") camTick()
        val lift = with(androidx.compose.ui.platform.LocalDensity.current) { 20.dp.toPx() }
        val gap = 8 * density
        fun wOf(id: Int) = (sizes[id]?.width?.takeIf { it > 0 } ?: (90 * density).toInt()).toFloat()
        fun hOf(id: Int) = (sizes[id]?.height?.takeIf { it > 0 } ?: (60 * density).toInt()).toFloat()
        class Pos(val st: Stop, val x: Float, val y: Float)
        val pos = retained.values.filter { it.id in activeIds }.map { st -> mp.projection.toScreenLocation(LatLng(st.lat, st.lon)).let { Pos(st, it.x, it.y) } }
            .sortedByDescending { it.y }
        val side = HashMap<Int, Int>()
        val extra = HashMap<Int, Float>()
        val placed = ArrayList<FloatArray>()
        val sideGap = 20 * density
        fun upRect(q: Pos, u: Float) = floatArrayOf(q.x - wOf(q.st.id) / 2, q.y - lift - u - hOf(q.st.id), q.x + wOf(q.st.id) / 2, q.y - lift - u)
        fun sideRect(q: Pos, sd: Int): FloatArray {
            val w = wOf(q.st.id); val h = hOf(q.st.id)
            return if (sd < 0) floatArrayOf(q.x - sideGap - w, q.y - h / 2, q.x - sideGap, q.y + h / 2)
            else floatArrayOf(q.x + sideGap, q.y - h / 2, q.x + sideGap + w, q.y + h / 2)
        }
        fun overlap(a: FloatArray, b: FloatArray) = a[0] < b[2] + gap && b[0] < a[2] + gap && a[1] < b[3] + gap && b[1] < a[3] + gap
        val grp = IntArray(pos.size) { it }
        fun find(i: Int): Int { var k = i; while (grp[k] != k) k = grp[k]; return k }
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
            if (lr[0] >= (if (l.st.id in prevMemo) 2f else 34f) * density) { side[l.st.id] = -1; sideMemo.add(l.st.id) }
            if (rr[2] <= screenW - (if (r.st.id in prevMemo) 2f else 34f) * density) { side[r.st.id] = 1; sideMemo.add(r.st.id) }
        }
        val offs = HashMap<Int, androidx.compose.ui.unit.IntOffset>()
        val below = HashSet<Int>()
        val belowGap = 17 * density
        val userPt = user?.let { u -> mp.projection.toScreenLocation(LatLng(u.first, u.second)) }
        for (q in pos) {
            val sd = side[q.st.id] ?: continue
            val r = sideRect(q, sd); val u0 = upRect(q, 0f)
            offs[q.st.id] = androidx.compose.ui.unit.IntOffset((r[0] - u0[0]).toInt(), (r[1] - u0[1]).toInt())
            placed.add(r)
        }
        for (q in pos) {
            val id = q.st.id
            if (id in side) continue
            val up = 0f
            val ur = upRect(q, up)
            val clashUp = placed.any { overlap(ur, it) }
            val m8 = 8 * density
            val dx = if (ur[0] < m8) m8 - ur[0] else if (ur[2] > screenW - m8) (screenW - m8) - ur[2] else 0f
            val near = 18 * density
            val neighPts = state.neighbors(allStops, q.st).map { mp.projection.toScreenLocation(LatLng(it.lat, it.lon)) }
            val ptsToKeep = listOfNotNull(userPt) + neighPts
            fun covers(r: FloatArray, pt: android.graphics.PointF) = pt.x > r[0] - near && pt.x < r[2] + near && pt.y > r[1] - near && pt.y < r[3] + near
            val upR = floatArrayOf(ur[0] + dx, ur[1], ur[2] + dx, ur[3] + lift - near)
            val upFree = floatArrayOf(ur[0], ur[1], ur[2], upR[3])
            val hidesYou = ptsToKeep.any { covers(upR, it) || covers(upFree, it) }
            val was = spots[id]?.takeIf { it.sized && it.side == 0 }?.below
            val dRect = floatArrayOf(ur[0] + dx, q.y + belowGap, ur[2] + dx, q.y + belowGap + hOf(id))
            val freeBelow = placed.none { overlap(dRect, it) } && ptsToKeep.none { covers(dRect, it) }
            if (was ?: ((hidesYou || clashUp) && freeBelow)) {
                below.add(id); extra[id] = 0f
                offs[id] = androidx.compose.ui.unit.IntOffset(dx.toInt(), (dRect[1] - upRect(q, 0f)[1]).toInt())
                placed.add(dRect)
                continue
            }
            extra[id] = up; offs[id] = androidx.compose.ui.unit.IntOffset(dx.toInt(), -up.toInt())
            placed.add(floatArrayOf(ur[0] + dx, ur[1], ur[2] + dx, ur[3]))
        }
        pos.forEach { spots[it.st.id] = Spot(offs[it.st.id] ?: androidx.compose.ui.unit.IntOffset.Zero, side[it.st.id] ?: 0, it.st.id in below, extra[it.st.id] ?: 0f, it.st.id in sizes) }
        for (st in retained.values) {
            val res = state.cache[st.id]?.second ?: continue
            val (targetOff, sd, isBelow, up) = spots[st.id] ?: continue
            val p = mp.projection.toScreenLocation(LatLng(st.lat, st.lon))
            val visible = st.id in activeIds
            val sized = st.id in sizes
            androidx.compose.runtime.key(st.id) {
                val mode = sd * 10 + (if (isBelow) 1 else 0)
                val offAnim = remember { androidx.compose.animation.core.Animatable(targetOff, androidx.compose.ui.unit.IntOffset.VectorConverter) }
                var lastMode by remember { mutableStateOf(mode) }
                var wasSized by remember { mutableStateOf(sized) }
                LaunchedEffect(targetOff, mode, sized) {
                    val jump = mode != lastMode && wasSized
                    lastMode = mode; wasSized = sized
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
                        val org = androidx.compose.ui.graphics.TransformOrigin(if (sd < 0) 1f else if (sd > 0) 0f else 0.5f, if (sd != 0) 0.5f else if (isBelow) 0f else 1f)
                        val seen = remember { androidx.compose.animation.core.MutableTransitionState(false) }
                        seen.targetState = visible
                        androidx.compose.animation.AnimatedVisibility(
                            visibleState = seen,
                            enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(240, easing = androidx.compose.animation.core.LinearOutSlowInEasing)) +
                                androidx.compose.animation.scaleIn(androidx.compose.animation.core.tween(240, easing = androidx.compose.animation.core.LinearOutSlowInEasing), initialScale = 0.92f, transformOrigin = org),
                            exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(200, easing = androidx.compose.animation.core.FastOutLinearInEasing)) +
                                androidx.compose.animation.scaleOut(androidx.compose.animation.core.tween(200), targetScale = 0.95f, transformOrigin = org),
                        ) {
                            val maxDx = (wOf(st.id) / 2 - 16 * density).coerceAtLeast(0f)
                            StopBubble(res, st.id, side = sd, stemPx = up, below = isBelow, name = st.name, pointerDx = (-targetOff.x.toFloat()).coerceIn(-maxDx, maxDx)) { onPick(st) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StopBubble(res: BusResult, id: Int, side: Int = 0, stemPx: Float = 0f, below: Boolean = false, pointerDx: Float = 0f, name: String = "", onDrag: (Float, Float) -> Unit = { _, _ -> }, onDragEnd: () -> Unit = {}, onClick: () -> Unit) {
    val bg = androidx.compose.ui.graphics.Color(0xFF24324F)
    val ink = androidx.compose.ui.graphics.Color(0xFFF2F5FB)
    val accent = if (design == Design.Classic) androidx.compose.ui.graphics.Color(0xFF2F6FE0) else androidx.compose.ui.graphics.Color(AndroidColor.parseColor(stopHex()))
    val resNow by androidx.compose.runtime.rememberUpdatedState(res)
    val clickNow by androidx.compose.runtime.rememberUpdatedState(onClick)
    val card = remember(id) { androidx.compose.runtime.movableContentOf {
        if (design == Design.Billete) { BilleteBubble(resNow, id) { clickNow() }; return@movableContentOf }
        if (design == Design.Ria) { RiaBubble(resNow) { clickNow() }; return@movableContentOf }
        val shown = resNow.buses.sortedBy { it.minutes }.distinctBy { it.line }.take(3)
        val widest = remember { intArrayOf(0) }
        Surface(
            modifier = Modifier.clickable(onClick = { clickNow() }),
            shape = androidx.compose.foundation.shape.CircleShape, color = bg, contentColor = ink, shadowElevation = 4.dp,
            border = androidx.compose.foundation.BorderStroke(1.dp, accent),
        ) {
            Row(Modifier.layout { m, c ->
                val p = m.measure(c); widest[0] = maxOf(widest[0], p.width)
                layout(widest[0], p.height) { p.place(0, 0) }
            }.padding(start = 3.dp, end = 9.dp, top = 3.dp, bottom = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(20.dp).background(accent, androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
                    NavIcon(0, androidx.compose.ui.graphics.Color.White, 13.dp)
                }
                shown.forEachIndexed { i, b ->
                    androidx.compose.runtime.key(i) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (i > 0) Text("·", color = androidx.compose.ui.graphics.Color(0xFF55617D), fontSize = 12.sp, modifier = Modifier.padding(horizontal = 5.dp))
                            else Spacer(Modifier.width(6.dp))
                            Text(
                                b.line, color = androidx.compose.ui.graphics.Color(0xFF1A1A1A),
                                fontSize = 11.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                                modifier = Modifier.background(colorFor(b.line), RoundedCornerShape(5.dp)).padding(horizontal = 5.dp, vertical = 1.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            RollText((if (resNow.theoretical) "~" else "") + (if (b.minutes < 1 && !resNow.theoretical) "ya" else "${b.minutes}'"), Modifier.widthIn(min = 20.dp)) {
                                Text(it, fontSize = 12.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)
                            }
                        }
                    }
                }
            }
        }
    } }
    val tri: @Composable (Int) -> Unit = { dir ->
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
        side < 0 -> Row(verticalAlignment = Alignment.CenterVertically) { card(); tri(1) }
        side > 0 -> Row(verticalAlignment = Alignment.CenterVertically) { tri(-1); card() }
        below -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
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
