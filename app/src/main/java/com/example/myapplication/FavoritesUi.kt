package com.example.myapplication

import android.content.Context
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** Fotos borrosas de calles de Vigo. Cada parada lleva siempre la misma, y entre las favoritas no se repiten mientras haya de sobra. */
object StreetPhotos {
    private val all = intArrayOf(
        R.drawable.calle_1, R.drawable.calle_2, R.drawable.calle_3, R.drawable.calle_4, R.drawable.calle_5,
        R.drawable.calle_6, R.drawable.calle_7, R.drawable.calle_8, R.drawable.calle_9, R.drawable.calle_10,
    )
    private fun prefs(c: Context) = c.getSharedPreferences("fotos", Context.MODE_PRIVATE)
    private fun usual(id: Int) = ((id * 2654435761L) ushr 8).mod(all.size)
    private fun index(c: Context, id: Int) = prefs(c).getInt("$id", -1).let { if (it in all.indices) it else usual(id) }
    fun of(c: Context, id: Int) = all[index(c, id)]

    /** Reparte las fotos entre las favoritas: la que ya tiene una la conserva. */
    fun share(c: Context, ids: List<Int>) {
        val p = prefs(c); val used = IntArray(all.size); val edit = p.edit(); var changed = false
        val (old, new) = ids.partition { p.getInt("$it", -1) in all.indices }
        old.forEach { used[p.getInt("$it", 0)]++ }
        new.forEach { id ->
            val least = used.min(); var k = usual(id)
            while (used[k] > least) k = (k + 1) % all.size
            used[k]++; edit.putInt("$id", k); changed = true
        }
        if (changed) edit.apply()
    }
}

/** "Avda. de Galicia (Parque Cruce Balbarda)" -> calle y detalle. */
fun splitName(name: String): Pair<String, String?> {
    val i = name.indexOf(" (")
    if (i > 0) return name.substring(0, i).trim() to name.substring(i + 2).trim().trimEnd(')').ifBlank { null }
    val j = name.indexOf(" - ")
    return if (j > 0) name.substring(0, j).trim() to name.substring(j + 3).trim().ifBlank { null } else name to null
}

@Composable
fun FavoritesTab(page: Int, stops: List<Stop>, onOpen: (Stop) -> Unit, onShowMap: (Stop) -> Unit, onRemove: (Stop) -> Unit, onAdd: () -> Unit) {
    val context = LocalContext.current
    remember(stops) { StreetPhotos.share(context, stops.map { it.id }) }
    LazyColumn(
        Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = barZone() + 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "titulo") {
            Text("Favoritos", Modifier.padding(start = 4.dp, top = 10.dp).semantics { heading() }, color = floatInk(), fontSize = 28.sp, fontFamily = JakartaBold, fontWeight = FontWeight.Bold)
        }
        if (stops.isEmpty()) item(key = "vacio") {
            Text("Abre una parada y pulsa el corazón para tenerla aquí, con sus próximos buses.", Modifier.padding(horizontal = 4.dp, vertical = 8.dp), color = mutedInk(), fontSize = 16.sp, lineHeight = 23.sp)
        }
        itemsIndexed(stops, key = { _, it -> it.id }) { i, stop ->
            FavoriteCard(stop, if (stops.size == 1) 4 else 2, Modifier.animateItem().cascade(page, i), { onOpen(stop) }, { onShowMap(stop) }, { onRemove(stop) })
        }
        item(key = "otra") { AddStop(if (stops.isEmpty()) "Buscar una parada" else "Añadir otra parada", Modifier.animateItem().cascade(page, stops.size), onAdd) }
    }
}

@Composable
private fun AddStop(text: String, modifier: Modifier, onClick: () -> Unit) {
    val muted = mutedInk()
    Row(
        modifier.fillMaxWidth().height(58.dp).clip(CircleShape).clickable(onClick = onClick).drawBehind {
            val w = 1.5.dp.toPx()
            drawRoundRect(
                muted.copy(alpha = 0.45f), topLeft = androidx.compose.ui.geometry.Offset(w / 2, w / 2), size = androidx.compose.ui.geometry.Size(size.width - w, size.height - w),
                cornerRadius = CornerRadius(size.height / 2), style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx()))),
            )
        },
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        PathIcon(ICON_PLUS, muted, 18.dp)
        Spacer(Modifier.width(9.dp))
        Text(text, color = muted, fontSize = 15.sp, fontFamily = Jakarta, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun FavoriteCard(stop: Stop, rows: Int, modifier: Modifier, onOpen: () -> Unit, onShowMap: () -> Unit, onRemove: () -> Unit) {
    // El corazón se vacía y después la tarjeta se va; si se vuelve a tocar antes, se queda
    var keep by remember(stop.id) { mutableStateOf(true) }
    val remove by rememberUpdatedState(onRemove)
    LaunchedEffect(keep) { if (!keep) { delay(650); remove() } }
    var buses by remember(stop.id) { mutableStateOf<List<Bus>?>(null) }
    val appContext = LocalContext.current.applicationContext
    var failed by remember(stop.id) { mutableStateOf(false) }
    var theoretical by remember(stop.id) { mutableStateOf(false) }
    LaunchedEffect(stop.id) {
        while (true) {
            try {
                val res = fetchBuses(appContext, stop.id)
                buses = res.buses; theoretical = res.theoretical; failed = false
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                failed = true
            }
            delay(if (failed) 5_000 else 30_000)
        }
    }
    val shape = RoundedCornerShape(28.dp)
    val (street, detail) = remember(stop.id) { splitName(stop.name) }
    Column(modifier.fillMaxWidth().shadow(if (isDark()) 0.dp else 6.dp, shape).clip(shape).background(cardColor()).clickable(onClickLabel = "Abrir la parada", onClick = onOpen)) {
        Box(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            Image(painterResource(remember(stop.id) { StreetPhotos.of(appContext, stop.id) }), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color(0x300A1122), Color(0x660A1122), Color(0xD90A1122)))))
            Row(Modifier.fillMaxWidth().heightIn(min = 104.dp).padding(start = 18.dp, end = 12.dp, top = 14.dp, bottom = 12.dp), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text(street, color = Color.White, fontSize = 18.5.sp, lineHeight = 22.sp, fontFamily = JakartaBold, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("Parada ${stop.id}" + (detail?.let { " · $it" } ?: ""), Modifier.padding(top = 2.dp), color = Color(0xFFDBE3F5), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.width(8.dp))
                Glass("Ver en el mapa", onShowMap) { PathIcon(TAB_ICONS[2], Color.White, 21.dp) }
                Spacer(Modifier.width(8.dp))
                Glass(if (keep) "Quitar de favoritos" else "Dejar en favoritos", { keep = !keep }) { HeartIcon(keep) }
            }
        }
        val list = buses
        when {
            list == null -> Note(if (failed) "Sin conexión · líneas " + stop.lines.joinToString(", ") else "Cargando…")
            list.isEmpty() -> Note("No hay buses previstos ahora mismo")
            else -> {
                if (theoretical) Text("Horario programado, no en directo", Modifier.padding(start = 18.dp, end = 18.dp, top = 10.dp), color = mutedInk(), fontSize = 12.5.sp)
                list.take(rows).forEachIndexed { i, bus ->
                    if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 14.dp), color = floatInk().copy(alpha = 0.09f))
                    FavoriteBus(bus, theoretical)
                }
            }
        }
    }
}

@Composable
private fun Note(text: String) = Text(text, Modifier.padding(horizontal = 18.dp, vertical = 17.dp), color = mutedInk(), fontSize = 14.sp)

@Composable
private fun Glass(label: String, onClick: () -> Unit, content: @Composable () -> Unit) = Box(
    Modifier.size(44.dp).clip(CircleShape).background(Color(0xB80F1830)).clickable(onClickLabel = label, onClick = onClick).semantics { contentDescription = label },
    contentAlignment = Alignment.Center,
) { content() }

/** Un bus de la tarjeta: línea, destino y minutos. Cuando está llegando, la fila se enciende en verde. */
@Composable
private fun FavoriteBus(bus: Bus, theoretical: Boolean) {
    val here = bus.minutes < 1
    val glow by animateFloatAsState(if (here) 1f else 0f, tween(600, easing = FastOutSlowInEasing), label = "ya")
    val approx = if (theoretical) "~" else ""
    Row(
        Modifier.fillMaxWidth().heightIn(min = 54.dp).drawBehind { if (glow > 0f) drawRect(Color(0xFF3CB473).copy(alpha = 0.24f * glow)) }.padding(start = 14.dp, end = 18.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LinePill(bus.line)
        Spacer(Modifier.width(12.dp))
        Text(niceHeadsign(bus.route), Modifier.weight(1f), color = floatInk(), fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.width(10.dp))
        val big = LocalTextStyle.current.copy(color = floatInk(), fontSize = 21.sp, fontWeight = FontWeight.Bold)
        when {
            here -> NowText(if (isDark()) Color(0xFF5CCB8D) else Color(0xFF1C7F47), big)
            bus.minutes >= 60 -> Text(approx + spanText(bus.minutes), color = floatInk(), fontSize = 16.sp, fontWeight = FontWeight.Bold)
            else -> Row(verticalAlignment = Alignment.CenterVertically) {
                RollingNumber(bus.minutes, approx, true, big)
                Text(" min", color = mutedInk(), fontSize = 12.sp, modifier = Modifier.graphicsLayer { translationY = 3.sp.toPx() })
            }
        }
    }
}
