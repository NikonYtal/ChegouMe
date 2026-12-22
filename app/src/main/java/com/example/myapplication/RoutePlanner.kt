package com.example.myapplication

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.ceil

/** Origen o destino del planificador: una parada, un punto del mapa o tu ubicación. */
data class Place(val label: String, val lat: Double, val lon: Double, val stop: Stop? = null, val me: Boolean = false)

private val ME = Place("Mi ubicación", 0.0, 0.0, me = true)

/** Elegir un punto tocando el mapa (lo usa "Cómo llegar" de la pestaña Paradas). */
object MapPick {
    /** Aviso que se ve arriba del mapa; null = no se está eligiendo. */
    var label by mutableStateOf<String?>(null)
    /** Dónde cae el pin (píxeles del mapa) tras tocar. */
    var drop by mutableStateOf<Offset?>(null)
    var onPick: ((Double, Double, Stop?) -> Unit)? = null
    var onCancel: (() -> Unit)? = null
    fun start(text: String, cancel: () -> Unit, pick: (Double, Double, Stop?) -> Unit) { drop = null; onPick = pick; onCancel = cancel; label = text }
    fun clear() { label = null; drop = null; onPick = null; onCancel = null }
    fun cancel() { val c = onCancel; clear(); c?.invoke() }
}

class PlanResult(
    val opts: List<TripOption>, val walk: Pair<Int, Int>, val from: Pair<Double, Double>,
    val destStop: Stop, val destPoint: Pair<Double, Double>?, val endWalkM: Int, val endWalkMin: Int,
)

/** Estado de "Cómo llegar" (vive fuera de la pestaña: así sobrevive al ir al mapa a elegir un punto). */
class PlannerState {
    var mode by mutableIntStateOf(0)          // 0 buscar parada, 1 cómo llegar
    var origin by mutableStateOf<Place?>(ME)
    var dest by mutableStateOf<Place?>(null)
    var originText by mutableStateOf(ME.label)
    var destText by mutableStateOf("")
    var editing by mutableIntStateOf(-1)
    var result by mutableStateOf<PlanResult?>(null)
    var loading by mutableStateOf(false)
    var travelWalk by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)

    fun set(i: Int, p: Place) {
        if (i == 0) { origin = p; originText = p.label } else { dest = p; destText = p.label }
        editing = -1
    }
}

/** Nombre para un punto elegido en el mapa: la parada más cercana si está a menos de 250 m. */
fun placeForPoint(stops: List<Stop>, lat: Double, lon: Double, stop: Stop?): Place {
    if (stop != null) return Place(stop.name, stop.lat, stop.lon, stop)
    val near = stops.minByOrNull { distanceMeters(lat, lon, it.lat, it.lon) }
    val label = if (near != null && distanceMeters(lat, lon, near.lat, near.lon) < 250.0) "Cerca de ${near.name}" else "Punto en el mapa"
    return Place(label, lat, lon)
}

/** Pestaña Paradas: buscador de paradas o "Cómo llegar", con un selector deslizante arriba. */
@Composable
fun StopsTab(
    ps: PlannerState, stops: List<Stop>, userLoc: Pair<Double, Double>?, onLocate: () -> Unit,
    favs: List<Stop>, onSelect: (Stop) -> Unit, onPickOnMap: (Int) -> Unit, onTrip: (TripOption, PlanResult) -> Unit, onWalk: (PlanResult) -> Unit,
) {
    val focus = LocalFocusManager.current
    Column(Modifier.fillMaxSize()) {
        Text("Paradas", Modifier.padding(start = 20.dp, top = 10.dp).semantics { heading() }, color = floatInk(), fontSize = 28.sp, fontFamily = JakartaBold, fontWeight = FontWeight.Bold)
        BoxWithConstraints(
            Modifier.cascade(3, 0).padding(start = 16.dp, end = 16.dp, top = 12.dp).fillMaxWidth().height(52.dp).appCard().padding(4.dp),
        ) {
            val half = maxWidth / 2
            val x by animateDpAsState(if (ps.mode == 0) 0.dp else half, tween(320, easing = FastOutSlowInEasing), label = "pill")
            Box(Modifier.offset(x = x).width(half).fillMaxHeight().clip(CircleShape).background(Brush.linearGradient(listOf(Color(0xFF5B93FF), Color(0xFF2458D8)))))
            Row(Modifier.fillMaxSize()) {
                listOf("Buscar parada", "Cómo llegar").forEachIndexed { i, t ->
                    val c by animateColorAsState(if (ps.mode == i) Color.White else mutedInk(), tween(250), label = "segTxt")
                    Box(
                        Modifier.weight(1f).fillMaxHeight().clip(CircleShape).clickable { focus.clearFocus(); ps.mode = i },
                        contentAlignment = Alignment.Center,
                    ) { Text(t, color = c, fontFamily = Jakarta, fontWeight = FontWeight.SemiBold, fontSize = 15.sp) }
                }
            }
        }
        AnimatedContent(
            targetState = ps.mode, modifier = Modifier.cascade(3, 1),
            transitionSpec = {
                val dir = if (targetState > initialState) 1 else -1
                (slideInHorizontally(tween(340, easing = FastOutSlowInEasing)) { dir * it / 5 } + fadeIn(tween(280, delayMillis = 60)))
                    .togetherWith(slideOutHorizontally(tween(340, easing = FastOutSlowInEasing)) { -dir * it / 5 } + fadeOut(tween(180)))
            },
            label = "stopsMode",
        ) { m ->
            if (m == 0) StopSearch(stops, userLoc, onLocate, onSelect)
            else RoutePlanner(ps, stops, favs, userLoc, onLocate, onPickOnMap, onTrip, onWalk)
        }
    }
}

@Composable
fun RoutePlanner(
    ps: PlannerState, stops: List<Stop>, favs: List<Stop>, userLoc: Pair<Double, Double>?, onLocate: () -> Unit,
    onPickOnMap: (Int) -> Unit, onTrip: (TripOption, PlanResult) -> Unit, onWalk: (PlanResult) -> Unit,
) {
    val ctx = LocalContext.current.applicationContext
    val focus = LocalFocusManager.current
    // Con origen y destino elegidos se calcula sola la ruta
    LaunchedEffect(ps.origin, ps.dest, ps.origin?.me == true && userLoc != null) {
        val o = ps.origin; val d = ps.dest
        if (o == null || d == null) { ps.result = null; ps.loading = false; ps.message = null; return@LaunchedEffect }
        val from = if (o.me) (userLoc ?: lastLocation(ctx)) else o.lat to o.lon
        if (from == null) { onLocate(); ps.message = "Buscando tu ubicación…"; return@LaunchedEffect }
        val (dLat, dLon) = if (d.me) from else d.lat to d.lon
        val destStop = d.stop ?: stops.minByOrNull { distanceMeters(dLat, dLon, it.lat, it.lon) } ?: return@LaunchedEffect
        val destPoint = if (d.stop == null) dLat to dLon else null
        val endM = destPoint?.let { (distanceMeters(destStop.lat, destStop.lon, it.first, it.second) * 1.3).toInt() } ?: 0
        val endMin = if (endM < 40) 0 else ceil(endM / 75.0).toInt()
        val walkM = (distanceMeters(from.first, from.second, dLat, dLon) * 1.3).toInt()
        val walk = walkM to ceil(walkM / 75.0).toInt().coerceAtLeast(1)
        ps.message = null; ps.loading = true; ps.result = null
        val plan = try { planTrips(ctx, stops, destStop, from) } catch (e: Exception) { null }
        val opts = plan?.options ?: emptyList()
        val bestBus = opts.minOfOrNull { it.totalMin + endMin }
        ps.travelWalk = preferWalk(bestBus, walk.second)
        ps.result = PlanResult(opts, walk, from, destStop, destPoint, endM, endMin)
        ps.loading = false
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(Modifier.fillMaxWidth().appCard(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                PlaceRow(ps, 0, onPickOnMap)
                HorizontalDivider(Modifier.padding(start = 50.dp), color = floatInk().copy(alpha = 0.09f))
                PlaceRow(ps, 1, onPickOnMap)
            }
            // Intercambiar origen y destino
            IconTap(ICON_SWAP, "Intercambiar origen y destino", accent(), 21, Modifier.padding(end = 8.dp).clip(CircleShape).background(accent().copy(alpha = 0.14f))) {
                focus.clearFocus()
                val o = ps.origin; val ot = ps.originText
                ps.origin = ps.dest; ps.originText = ps.destText
                ps.dest = o; ps.destText = ot; ps.editing = -1
            }
        }

        // Sugerencias mientras escribes
        val i = ps.editing
        val text = if (i == 0) ps.originText else ps.destText
        val chosen = if (i == 0) ps.origin else ps.dest
        val typing = i >= 0 && chosen == null && text.isNotBlank()
        val here = userLoc ?: remember { lastLocation(ctx) }
        val sugg = remember(i, text, stops) { if (i < 0 || text.isBlank()) emptyList() else searchStops(stops, text).take(6) }
        AnimatedVisibility(
            visible = typing,
            enter = expandVertically(tween(260, easing = FastOutSlowInEasing)) + fadeIn(tween(220)),
            exit = shrinkVertically(tween(200)) + fadeOut(tween(150)),
        ) {
            Column(Modifier.padding(top = 12.dp).fillMaxWidth().appCard()) {
                sugg.forEachIndexed { n, st ->
                    if (n > 0) RowLine()
                    StopRow(st, here) { focus.clearFocus(); ps.set(i, Place(st.name, st.lat, st.lon, st)) }
                }
                if (sugg.isEmpty()) Text(
                    "No encuentro esa calle o parada. Prueba con otro nombre o elígela en el mapa.",
                    color = mutedInk(), fontSize = 14.sp, modifier = Modifier.padding(18.dp),
                )
            }
        }

        AnimatedVisibility(ps.loading || ps.message != null, enter = fadeIn(tween(200)), exit = fadeOut(tween(150))) {
            Column(Modifier.padding(top = 16.dp)) {
                LinearProgressIndicator(Modifier.fillMaxWidth().clip(CircleShape))
                Text(ps.message ?: "Buscando la mejor ruta…", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
            }
        }

        val r = ps.result
        AnimatedVisibility(
            visible = r != null && (i < 0 || chosen != null),
            enter = fadeIn(tween(320, delayMillis = 60)) + slideInVertically(tween(380, easing = FastOutSlowInEasing)) { it / 8 },
            exit = fadeOut(tween(150)),
        ) {
            if (r != null) Column(Modifier.padding(top = 8.dp)) {
                TripResults(
                    r.opts, r.walk, ps.travelWalk, { ps.travelWalk = it }, "Tu ruta",
                    "Ahora mismo no encuentro un bus que te lleve (busco paradas a menos de 900 m andando, con un transbordo como máximo).",
                    extraMin = r.endWalkMin, onWalk = { onWalk(r) }, onTrip = { onTrip(it, r) },
                )
                if (r.destPoint != null && r.endWalkMin > 0 && !ps.travelWalk) Text(
                    "El bus te deja en la parada ${r.destStop.id} (${r.destStop.name}), a ${r.endWalkM} m de tu destino.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp),
                )
            }
        }

        // Con un hueco por rellenar, las favoritas a un toque
        val gap = if (i >= 0 && chosen == null) i else if (ps.dest == null) 1 else if (ps.origin == null) 0 else -1
        val quick = favs.filter { it.id != ps.origin?.stop?.id && it.id != ps.dest?.stop?.id }.take(5)
        if (gap >= 0 && !typing && !ps.loading) {
            if (quick.isEmpty()) Text("Escribe una calle, el nombre o el código de una parada, o elígela en el mapa.", Modifier.padding(start = 4.dp, end = 4.dp, top = 18.dp), color = mutedInk(), fontSize = 15.sp, lineHeight = 22.sp)
            else {
                SectionTitle(if (gap == 1) "Ir a una favorita" else "Salir de una favorita", Modifier.padding(top = 12.dp, bottom = 10.dp))
                Column(Modifier.fillMaxWidth().appCard()) {
                    quick.forEachIndexed { n, st ->
                        if (n > 0) RowLine()
                        StopRow(st, here) { focus.clearFocus(); ps.set(gap, Place(st.name, st.lat, st.lon, st)) }
                    }
                }
            }
        }
        BarSpacer()
    }
}

/** Origen o destino. Con el hueco vacío, "Mi ubicación" y el mapa se eligen dentro del propio campo. */
@Composable
private fun PlaceRow(ps: PlannerState, i: Int, onPickOnMap: (Int) -> Unit) {
    val fm = LocalFocusManager.current
    val focus = remember { FocusRequester() }
    val text = if (i == 0) ps.originText else ps.destText
    val place = if (i == 0) ps.origin else ps.dest
    val other = if (i == 0) ps.dest else ps.origin
    fun clear() { if (i == 0) { ps.originText = ""; ps.origin = null } else { ps.destText = ""; ps.dest = null }; ps.editing = i }
    Row(Modifier.fillMaxWidth().height(60.dp).clickable(remember { MutableInteractionSource() }, null) { focus.requestFocus() }.padding(start = 18.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) {
            when {
                place?.me == true -> PathIcon(ICON_ME, accent(), 19.dp)
                i == 0 -> Box(Modifier.size(13.dp).border(3.5.dp, Color(0xFF3FB273), CircleShape))
                else -> PinIcon(Color(0xFFE5484D), 18.dp, hole = cardColor())
            }
        }
        Spacer(Modifier.width(12.dp))
        PlainField(
            text, if (i == 0) "Origen" else "¿A dónde vas?",
            Modifier.weight(1f).onFocusChanged { if (it.isFocused) ps.editing = i else if (ps.editing == i && (if (i == 0) ps.origin else ps.dest) != null) ps.editing = -1 }, focus,
        ) { v ->
            if (i == 0) { ps.originText = v; ps.origin = null } else { ps.destText = v; ps.dest = null }
            ps.editing = i
        }
        if (text.isNotEmpty()) IconTap(ICON_X, "Borrar", mutedInk(), 15) { clear(); focus.requestFocus() }
        else {
            if (i == 0 && other?.me != true) Row(
                Modifier.height(36.dp).clip(CircleShape).background(accent().copy(alpha = 0.14f)).clickable { fm.clearFocus(); ps.set(0, ME) }.padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PathIcon(ICON_ME, accent(), 14.dp)
                Spacer(Modifier.width(6.dp))
                Text("Mi ubicación", color = accent(), fontSize = 13.sp, fontFamily = Jakarta, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
            IconTap(TAB_ICONS[2], "Elegir en el mapa", accent(), 21) { fm.clearFocus(); ps.editing = -1; onPickOnMap(i) }
        }
    }
}

/** Pin de mapa dibujado (gota con un agujero). */
@Composable
fun PinIcon(color: Color, size: Dp, hole: Color = Color.White) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width; val h = this.size.height
        val r = w * 0.38f; val cx = w / 2f; val cy = r + h * 0.04f
        val p = Path().apply {
            moveTo(cx, h)
            lineTo(cx - r * 0.86f, cy + r * 0.5f)
            lineTo(cx + r * 0.86f, cy + r * 0.5f)
            close()
        }
        drawPath(p, color)
        drawCircle(color, r, Offset(cx, cy))
        drawCircle(hole, r * 0.42f, Offset(cx, cy))
    }
}
