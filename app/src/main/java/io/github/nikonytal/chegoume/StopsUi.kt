package io.github.nikonytal.chegoume

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable fun accent() = if (design != Design.Classic) floatAccent() else if (isDark()) Color(0xFF8DB2FF) else Color(0xFF2F6FE0)

@Composable
fun Modifier.appCard(radius: Int = 28): Modifier {
    val s = corner(radius)
    return shadow(if (isDark()) 0.dp else 6.dp, s).clip(s).background(cardColor())
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.padding(start = 4.dp, top = 8.dp).semantics { heading() }, color = floatInk(), fontSize = 18.sp, fontFamily = TitleFont, fontWeight = FontWeight.Bold)

@Composable
fun PlainField(value: String, hint: String, modifier: Modifier = Modifier, focus: FocusRequester, onChange: (String) -> Unit) {
    val fm = LocalFocusManager.current
    BasicTextField(
        value, onChange, modifier.focusRequester(focus).semantics { contentDescription = hint }, singleLine = true,
        textStyle = TextStyle(color = floatInk(), fontSize = 16.sp, fontFamily = TextFont, fontWeight = FontWeight.SemiBold),
        cursorBrush = SolidColor(accent()),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { fm.clearFocus() }),
        decorationBox = { inner ->
            Box(contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) Text(hint, color = mutedInk(), fontSize = 16.sp, fontFamily = TextFont, maxLines = 1, overflow = TextOverflow.Ellipsis)
                inner()
            }
        },
    )
}

@Composable
fun IconTap(icon: String, label: String, tint: Color, size: Int = 18, modifier: Modifier = Modifier, onClick: () -> Unit) = Box(
    modifier.size(44.dp).clip(CircleShape).clickable(onClickLabel = label, onClick = onClick).semantics { contentDescription = label }, contentAlignment = Alignment.Center,
) { PathIcon(icon, tint, size.dp) }

fun metersText(m: Int) = if (m >= 1000) "%.1f km".format(m / 1000.0) else "$m m"

@Composable
fun StopRow(stop: Stop, from: Pair<Double, Double>?, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val (title, sub) = remember(stop.id, streetFirst) { stopTitle(stop) }
    Row(modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 18.dp, end = 18.dp, top = 13.dp, bottom = 13.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = floatInk(), fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(sub, color = mutedInk(), fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (stop.lines.isNotEmpty()) Row(Modifier.padding(top = 7.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                val show = if (stop.lines.size <= 6) stop.lines else stop.lines.take(5)
                show.forEach { l ->
                    Box(Modifier.height(if (lettering == Lettering.Dots) 24.dp else 21.dp).clip(if (design == Design.Billete) corner(4) else CircleShape).background(colorFor(l)).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                        LineText(l, inkOn(colorFor(l)), if (lettering == Lettering.Dots) 13f else 11.5f)
                    }
                }
                if (show.size < stop.lines.size) Text("+${stop.lines.size - show.size}", color = mutedInk(), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        if (from != null) {
            Spacer(Modifier.width(12.dp))
            Text(metersText(distanceMeters(from.first, from.second, stop.lat, stop.lon).toInt()), color = floatInk(), fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun RowLine() = HorizontalDivider(Modifier.padding(horizontal = 18.dp), color = floatInk().copy(alpha = 0.09f))

@Composable
fun StopSearch(stops: List<Stop>, userLoc: Pair<Double, Double>?, onLocate: () -> Unit, onSelect: (Stop) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val fm = LocalFocusManager.current
    val ctx = LocalContext.current.applicationContext
    val from = userLoc ?: remember { lastLocation(ctx) }
    val blank = query.isBlank()
    val list = remember(stops, query, from) {
        val found = if (blank) (if (from == null) emptyList() else stops) else searchStops(stops, query)
        (if (from != null) found.sortedBy { distanceMeters(from.first, from.second, it.lat, it.lon) } else found).take(if (blank) 8 else 60)
    }
    val state = rememberLazyListState()
    LaunchedEffect(state.isScrollInProgress) { if (state.isScrollInProgress) fm.clearFocus() }
    LaunchedEffect(query) { state.scrollToItem(0) }
    val t = sceneClock(design == Design.Ria && Motion.shown == 3)
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.padding(horizontal = 16.dp).padding(top = 12.dp, bottom = 10.dp).fillMaxWidth().height(56.dp).appCard()
                .clickable(remember { MutableInteractionSource() }, null) { focus.requestFocus() }.padding(start = 18.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PathIcon(ICON_SEARCH, accent(), 20.dp)
            Spacer(Modifier.width(12.dp))
            PlainField(query, "Calle, nombre o código", Modifier.weight(1f), focus) { query = it }
            if (query.isNotEmpty()) IconTap(ICON_X, "Borrar", mutedInk(), 16) { query = ""; focus.requestFocus() }
        }
        LazyColumn(Modifier.fillMaxSize(), state, contentPadding = (if (design == Design.Ria) 0.dp else if (design == Design.Billete) 18.dp else 16.dp).let { PaddingValues(start = it, end = it, bottom = barZone() + if (design == Design.Ria) 0.dp else 14.dp) }) {
            if (list.isNotEmpty()) item(key = "t") {
                SectionTitle(if (blank) "Cerca de ti" else if (list.size == 60) "Más de 60 paradas" else if (list.size == 1) "1 parada" else "${list.size} paradas", Modifier.padding(start = if (design == Design.Ria) 16.dp else 0.dp, bottom = 10.dp))
            }
            itemsIndexed(list, key = { _, s -> s.id }) { i, s ->
                if (design == Design.Billete) { Box(Modifier.padding(bottom = 12.dp)) { StopTicket(i, s, from) { onSelect(s) } }; return@itemsIndexed }
                if (design == Design.Ria) { StopHill(i, s, from, t, live = blank && i < 4) { onSelect(s) }; return@itemsIndexed }
                val top = if (i == 0) 28.dp else 0.dp; val bottom = if (i == list.lastIndex) 28.dp else 0.dp
                Column(Modifier.clip(RoundedCornerShape(top, top, bottom, bottom)).background(cardColor())) {
                    if (i > 0) RowLine()
                    StopRow(s, from) { onSelect(s) }
                }
            }
            if (list.isEmpty()) item(key = "nada") {
                if (blank) Row(
                    Modifier.padding(horizontal = if (design == Design.Ria) 16.dp else 0.dp).padding(top = 6.dp).fillMaxWidth().appCard().clickable(onClick = onLocate).padding(18.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    PathIcon(ICON_ME, accent(), 22.dp)
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text("Ver las paradas cercanas", color = floatInk(), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text("Usa tu ubicación", color = mutedInk(), fontSize = 13.sp)
                    }
                } else Text("No hay paradas con ese nombre o código.", Modifier.padding(horizontal = if (design == Design.Ria) 20.dp else 4.dp, vertical = 12.dp), color = mutedInk(), fontSize = 16.sp)
            }
        }
    }
}
