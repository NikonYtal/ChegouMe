package io.github.nikonytal.chegoume

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.Window
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Phosphor (MIT)
private const val I_HALF = "M128,24A104,104,0,1,0,232,128,104.11,104.11,0,0,0,128,24ZM40,128a88.1,88.1,0,0,1,88-88V216A88.1,88.1,0,0,1,40,128Z"
private const val I_SUN = "M120,40V16a8,8,0,0,1,16,0V40a8,8,0,0,1-16,0Zm8,24a64,64,0,1,0,64,64A64.07,64.07,0,0,0,128,64ZM58.34,69.66A8,8,0,0,0,69.66,58.34l-16-16A8,8,0,0,0,42.34,53.66Zm0,116.68-16,16a8,8,0,0,0,11.32,11.32l16-16a8,8,0,0,0-11.32-11.32ZM192,72a8,8,0,0,0,5.66-2.34l16-16a8,8,0,0,0-11.32-11.32l-16,16A8,8,0,0,0,192,72Zm5.66,114.34a8,8,0,0,0-11.32,11.32l16,16a8,8,0,0,0,11.32-11.32ZM48,128a8,8,0,0,0-8-8H16a8,8,0,0,0,0,16H40A8,8,0,0,0,48,128Zm80,80a8,8,0,0,0-8,8v24a8,8,0,0,0,16,0V216A8,8,0,0,0,128,208Zm112-88H216a8,8,0,0,0,0,16h24a8,8,0,0,0,0-16Z"
private const val I_MOON = "M240,96a8,8,0,0,1-8,8H216v16a8,8,0,0,1-16,0V104H184a8,8,0,0,1,0-16h16V72a8,8,0,0,1,16,0V88h16A8,8,0,0,1,240,96ZM144,56h8v8a8,8,0,0,0,16,0V56h8a8,8,0,0,0,0-16h-8V32a8,8,0,0,0-16,0v8h-8a8,8,0,0,0,0,16Zm65.14,94.33A88.07,88.07,0,0,1,105.67,46.86a8,8,0,0,0-10.6-9.06A96,96,0,1,0,218.2,160.93a8,8,0,0,0-9.06-10.6Z"
private const val I_LEAF = "M223.45,40.07a8,8,0,0,0-7.52-7.52C139.8,28.08,78.82,51,52.82,94a87.09,87.09,0,0,0-12.76,49A101.72,101.72,0,0,0,46.7,175.2a4,4,0,0,0,6.61,1.43l85-86.3a8,8,0,0,1,11.32,11.32L56.74,195.94,42.55,210.13a8.2,8.2,0,0,0-.6,11.1,8,8,0,0,0,11.71.43l16.79-16.79c14.14,6.84,28.41,10.57,42.56,11.07q1.67.06,3.33.06A86.93,86.93,0,0,0,162,203.18C205,177.18,227.93,116.21,223.45,40.07Z"
private const val I_CLOCK = "M128,24A104,104,0,1,0,232,128,104.11,104.11,0,0,0,128,24Zm56,112H128a8,8,0,0,1-8-8V72a8,8,0,0,1,16,0v48h48a8,8,0,0,1,0,16Z"
private const val I_DATA = "M128,24C74.17,24,32,48.6,32,80v96c0,31.4,42.17,56,96,56s96-24.6,96-56V80C224,48.6,181.83,24,128,24Zm80,104c0,9.62-7.88,19.43-21.61,26.92C170.93,163.35,150.19,168,128,168s-42.93-4.65-58.39-13.08C55.88,147.43,48,137.62,48,128V111.36c17.06,15,46.23,24.64,80,24.64s62.94-9.68,80-24.64Zm-21.61,74.92C170.93,211.35,150.19,216,128,216s-42.93-4.65-58.39-13.08C55.88,195.43,48,185.62,48,176V159.36c17.06,15,46.23,24.64,80,24.64s62.94-9.68,80-24.64V176C208,185.62,200.12,195.43,186.39,202.92Z"
private const val I_GITHUB = "M128,0C57.3,0,0,57.3,0,128c0,56.6,36.6,104.5,87.5,121.4,6.4,1.1,8.8,-2.7,8.8,-6.1,0,-3,-.2,-13.1,-.2,-23.8,-32.2,5.9,-40.5,-7.8,-43,-15,-1.4,-3.7,-7.7,-15,-13.1,-18.1,-4.5,-2.4,-10.9,-8.3,-.2,-8.5,10.1,-.2,17.3,9.3,19.7,13.1,11.5,19.4,29.9,13.9,37.3,10.6,1.1,-8.3,4.5,-13.9,8.2,-17.1,-28.5,-3.2,-58.2,-14.2,-58.2,-63.2,0,-13.9,5,-25.4,13.1,-34.4,-1.3,-3.2,-5.8,-16.3,1.3,-33.9,0,0,10.7,-3.4,35.2,13.1,10.2,-2.9,21.1,-4.3,32,-4.3s21.8,1.4,32,4.3c24.5,-16.6,35.2,-13.1,35.2,-13.1,7,17.6,2.6,30.7,1.3,33.9,8.2,9,13.1,20.3,13.1,34.4,0,49.1,-29.9,60,-58.4,63.2,4.6,4,8.6,11.7,8.6,23.7,0,17.1,-.2,30.9,-.2,35.2,0,3.4,2.4,7.4,8.8,6.1A128.2,128.2,0,0,0,256,128c0,-70.7,-57.3,-128,-128,-128z"
private const val I_NEXT = "M184.49,136.49l-80,80a12,12,0,0,1-17-17L159,128,87.51,56.49a12,12,0,1,1,17-17l80,80A12,12,0,0,1,184.49,136.49Z"

private val THEMES = listOf(ThemeMode.System, ThemeMode.Light, ThemeMode.Dark)
private val SAVERS = listOf("Auto", "On", "Off")

var creditsOpen by mutableStateOf(false)

@Composable fun cardColor() = if (design != Design.Classic) floatColor() else if (isDark()) Color(0xFF151E38) else Color.White
@Composable fun mutedInk() = when (design) {
    Design.Classic -> if (isDark()) Color(0xFFAAB5D2) else Color(0xFF54607D)
    Design.Billete -> Color(0xFFCFE5E6)
    Design.Ria -> if (isDark()) Color(0xFFB9CFD3) else Color(0xFF45616A)
}

@Composable
fun SettingsScreen(themeMode: ThemeMode, active: Boolean, onThemeChange: (ThemeMode) -> Unit, onDesign: (Design) -> Unit) {
    BackHandler(enabled = active && creditsOpen) { creditsOpen = false }
    AnimatedContent(
        creditsOpen, Modifier.fillMaxSize().fastFrames(), label = "ajustes",
        transitionSpec = {
            val dir = if (targetState) 1 else -1
            (fadeIn(tween(220)) + slideInHorizontally(tween(280, easing = FastOutSlowInEasing)) { dir * it / 8 }) togetherWith
                (fadeOut(tween(140)) + slideOutHorizontally(tween(280, easing = FastOutSlowInEasing)) { -dir * it / 8 })
        },
    ) { credits -> if (credits) Credits() else Main(themeMode, active, onThemeChange, onDesign) }
}

@Composable
private fun Main(themeMode: ThemeMode, active: Boolean, onThemeChange: (ThemeMode) -> Unit, onDesign: (Design) -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("ajustes", Context.MODE_PRIVATE) }
    var saver by remember { mutableStateOf(prefs.getString("ahorro", "Auto") ?: "Auto") }
    val ink = floatInk(); val muted = mutedInk()
    Column(Modifier.fillMaxSize().then(if (design == Design.Ria) Modifier.riaBack(sceneClock(active)) else Modifier).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Ajustes", Modifier.padding(start = 4.dp, top = 10.dp).semantics { heading() }, color = ink, fontSize = 28.sp, fontFamily = TitleFont, fontWeight = FontWeight.Bold)

        DesignPicker(Modifier.padding(top = if (design == Design.Ria) 116.dp else 2.dp).cascade(0, 0), onDesign)

        Box(Modifier.cascade(0, 1).fillMaxWidth().height(206.dp).shadow(if (isDark()) 0.dp else 6.dp, corner(28)).clip(corner(28)).background(cardColor())) {
            ThemePreview(themeMode, Modifier.fillMaxSize())
            Box(Modifier.fillMaxWidth().height(120.dp).background(Brush.verticalGradient(0f to cardColor().copy(alpha = 0.94f), 0.5f to cardColor().copy(alpha = 0.78f), 1f to cardColor().copy(alpha = 0f))))
            Column(Modifier.fillMaxSize().padding(16.dp)) {
                Text("Apariencia", Modifier.semantics { heading() }, color = ink, fontSize = 18.sp, fontFamily = TitleFont, fontWeight = FontWeight.Bold)
                Text(
                    when (themeMode) { ThemeMode.System -> "Como tu móvil"; ThemeMode.Light -> "Siempre claro"; ThemeMode.Dark -> "Siempre oscuro" },
                    color = muted, fontSize = 13.sp, fontFamily = TextFont, fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.weight(1f))
                Segments(
                    listOf("Auto", "Claro", "Oscuro"), THEMES.indexOf(themeMode), track = cardColor(), thumb = brandOr(Color(0xFF2A68DC)), on = Color.White, off = muted, raised = true,
                    icon = { i, tint, chosen -> ThemeIcon(i, tint, chosen) },
                ) { onThemeChange(THEMES[it]) }
            }
        }

        Row(
            Modifier.cascade(0, 2).fillMaxWidth().clip(corner(24)).background(cardColor()).padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(end = 10.dp)) {
                Text("Paradas", Modifier.semantics { heading() }, color = ink, fontSize = 15.sp, fontFamily = TitleFont, fontWeight = FontWeight.Bold)
                Text("Qué se ve en grande", color = muted, fontSize = 13.sp, lineHeight = 17.sp, fontFamily = TextFont, fontWeight = FontWeight.SemiBold)
            }
            Box(Modifier.width(174.dp)) {
                Segments(listOf("Calle", "Número"), if (streetFirst) 0 else 1, track = ink.copy(alpha = 0.08f), thumb = brandOr(Color(0xFF2A68DC)), on = Color.White, off = muted) {
                    streetFirst = it == 0; Settings(ctx).streetFirst = streetFirst
                }
            }
        }

        Column(Modifier.cascade(0, 3).fillMaxWidth().clip(corner(24)).background(cardColor()).padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 12.dp)) {
            Column(Modifier.padding(start = 4.dp, bottom = 10.dp)) {
                Text("Letra", Modifier.semantics { heading() }, color = ink, fontSize = 15.sp, fontFamily = TitleFont, fontWeight = FontWeight.Bold)
                Text(lettering.hint, color = muted, fontSize = 13.sp, lineHeight = 17.sp, fontFamily = TextFont, fontWeight = FontWeight.SemiBold)
            }
            Segments(Lettering.entries.map { it.label }, lettering.ordinal, track = ink.copy(alpha = 0.08f), thumb = brandOr(Color(0xFF2A68DC)), on = Color.White, off = muted) {
                lettering = Lettering.entries[it]; Settings(ctx).lettering = lettering
            }
        }

        val green by animateColorAsState(if (saver == "Off") Color(0xFF56617C) else Color(0xFF17774A), tween(320), label = "ahorro")
        Column(Modifier.cascade(0, 4).fillMaxWidth().clip(corner(28)).background(green).padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val tip = remember { Animatable(0f) }
                val first = remember { booleanArrayOf(true) }
                LaunchedEffect(saver) {
                    if (first[0]) { first[0] = false; return@LaunchedEffect }
                    tip.snapTo(if (saver == "Off") 24f else -24f); tip.animateTo(0f, spring(0.35f, 260f))
                }
                IconBox(I_LEAF, Color(0x2BFFFFFF), 42, Modifier.graphicsLayer { rotationZ = tip.value })
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Ahorro de batería", Modifier.semantics { heading() }, color = Color.White, fontSize = 17.sp, fontFamily = TitleFont, fontWeight = FontWeight.Bold)
                    Text(
                        when (saver) { "On" -> "Mapa más sencillo, sin adornos"; "Off" -> "Todos los efectos, siempre"; else -> "Solo cuando tu móvil lo necesita" },
                        color = Color(0xFFE6F3EC), fontSize = 13.sp, lineHeight = 17.sp, fontFamily = TextFont, fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Segments(listOf("Automático", "Siempre", "Nunca"), SAVERS.indexOf(saver).coerceAtLeast(0), track = Color(0x33000000), thumb = Color.White, on = green, off = Color.White) {
                saver = SAVERS[it]; prefs.edit().putString("ahorro", saver).apply(); liteVersion.intValue++
            }
        }

        Row(
            Modifier.cascade(0, 5).fillMaxWidth().heightIn(min = 74.dp).clip(corner(24)).background(if (design == Design.Classic) Color(0xFF2358C4) else cardColor()).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconBox(I_CLOCK, if (design == Design.Classic) Color(0x2BFFFFFF) else brandOr(Color.White), 42)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Horarios guardados", color = if (design == Design.Classic) Color(0xFFE2EBFF) else muted, fontSize = 13.sp, fontFamily = TextFont, fontWeight = FontWeight.SemiBold)
                Text(Schedule.label, color = if (design == Design.Classic) Color.White else ink, fontSize = 17.sp, fontFamily = TitleFont, fontWeight = FontWeight.Bold)
            }
            Text("Para cuando\nno hay conexión", color = if (design == Design.Classic) Color(0xFFE2EBFF) else muted, fontSize = 12.sp, lineHeight = 16.sp, fontFamily = TextFont, fontWeight = FontWeight.SemiBold, textAlign = androidx.compose.ui.text.style.TextAlign.End)
        }

        val web = androidx.compose.ui.platform.LocalUriHandler.current; val context = LocalContext.current
        LinkRow(6, I_DATA, brandOr(Color(0xFF6A5AE0)), "Datos y licencias", "De dónde sale lo que ves") { creditsOpen = true }
        LinkRow(7, I_GITHUB, brandOr(Color(0xFF24292F)), "GitHub", "Código y novedades de ChegouMe") {
            runCatching { web.openUri("https://github.com/NikonYtal/ChegouMe") }
                .onFailure { android.widget.Toast.makeText(context, "No hay ningún navegador para abrir GitHub", android.widget.Toast.LENGTH_SHORT).show() }
        }
        BarSpacer()
    }
}

@Composable
private fun LinkRow(step: Int, icon: String, bg: Color, title: String, text: String, onClick: () -> Unit) {
    Row(
        Modifier.cascade(0, step).fillMaxWidth().heightIn(min = 68.dp).clip(corner(24)).background(cardColor()).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBox(icon, bg, 42)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = floatInk(), fontSize = 15.sp, fontFamily = TitleFont, fontWeight = FontWeight.Bold)
            Text(text, color = mutedInk(), fontSize = 13.sp, fontFamily = TextFont, fontWeight = FontWeight.SemiBold)
        }
        PathIcon(I_NEXT, mutedInk(), 16.dp)
    }
}

@Composable
private fun IconBox(icon: String, bg: Color, size: Int, iconModifier: Modifier = Modifier) =
    Box(Modifier.size(size.dp).background(bg, corner(size / 3)), contentAlignment = Alignment.Center) { Box(iconModifier) { PathIcon(icon, Color.White, 23.dp) } }

@Composable
private fun Segments(
    labels: List<String>, current: Int, track: Color, thumb: Color, on: Color, off: Color, raised: Boolean = false,
    icon: (@Composable (Int, Color, Boolean) -> Unit)? = null, onSelect: (Int) -> Unit,
) {
    val pos = animateFloatAsState(current.toFloat(), spring(0.78f, 420f), label = "opción")
    val shape = corner(17)
    BoxWithConstraints(Modifier.fillMaxWidth().height(52.dp).then(if (raised) Modifier.shadow(6.dp, shape) else Modifier).background(track, shape).padding(4.dp)) {
        val w = maxWidth / labels.size
        Box(Modifier.width(w).fillMaxHeight().fastFrames().graphicsLayer { translationX = pos.value * w.toPx() }.background(thumb, corner(13)))
        Row(Modifier.fillMaxSize()) {
            labels.forEachIndexed { i, label ->
                val tint by animateColorAsState(if (i == current) on else off, tween(200), label = "texto")
                Row(
                    Modifier.weight(1f).fillMaxHeight().clip(corner(13)).selectable(i == current, role = Role.RadioButton) { if (i != current) onSelect(i) },
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (icon != null) { icon(i, tint, i == current); Spacer(Modifier.width(7.dp)) }
                    Text(label, color = tint, fontSize = 13.5.sp, fontFamily = TextFont, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun ThemeIcon(i: Int, tint: Color, chosen: Boolean) {
    val a = remember { Animatable(1f) }
    val was = remember { booleanArrayOf(chosen) }
    LaunchedEffect(chosen) {
        if (chosen && !was[0]) { was[0] = true; a.snapTo(0f); a.animateTo(1f, if (i == 2) spring(0.28f, 120f) else spring(0.55f, 110f)) } else { was[0] = chosen; a.snapTo(1f) }
    }
    Box(Modifier.fastFrames().graphicsLayer {
        val v = a.value
        when (i) {
            0 -> rotationZ = 180f * (v - 1f)
            1 -> { rotationZ = 135f * (v - 1f); val s = 0.55f + 0.45f * v; scaleX = s; scaleY = s }
            else -> { rotationZ = -50f * (1f - v); transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0.1f) }
        }
    }) { PathIcon(listOf(I_HALF, I_SUN, I_MOON)[i], tint, 18.dp) }
}

private class MapInk(val ground: Color, val block: Color, val street: Color, val avenue: Color, val sea: Color, val park: Color)
private val DAY = MapInk(Color(0xFFF3EFE6), Color(0xFFE2DDD0), Color.White, Color(0xFFF6CF6B), Color(0xFF9CC3F5), Color(0xFFCFE3B4))
private val NIGHT = MapInk(Color(0xFF1B2236), Color(0xFF262F49), Color(0xFF38435F), Color(0xFF8A6A1E), Color(0xFF1C3A6B), Color(0xFF24402F))

@Composable
private fun ThemePreview(mode: ThemeMode, modifier: Modifier) {
    val night = animateFloatAsState(when (mode) { ThemeMode.Light -> 0f; ThemeMode.System -> 0.5f; ThemeMode.Dark -> 1f }, tween(900, easing = FastOutSlowInEasing), label = "noche")
    Canvas(modifier.fastFrames()) {
        miniMap(DAY)
        val n = night.value
        if (n >= 1f) miniMap(NIGHT)
        else if (n > 0f) drawIntoCanvas { c ->
            c.saveLayer(Rect(Offset.Zero, size), Paint())
            miniMap(NIGHT)
            val band = 0.5f; val x = 1f - n * (1f + band)
            drawRect(Brush.linearGradient(0f to Color.Transparent, 1f to Color.Black, start = Offset(size.width * x, 0f), end = Offset(size.width * (x + band), size.height * 0.35f)), blendMode = BlendMode.DstIn)
            c.restore()
        }
    }
}

private fun DrawScope.miniMap(k: MapInk) {
    val u = size.width / 330f
    withTransform({ scale(u, u, Offset.Zero) }) {
        val h = size.height / u
        drawRect(k.ground, size = Size(330f, h))
        fun block(x: Float, y: Float, w: Float, hh: Float, c: Color = k.block) = drawRoundRect(c, Offset(x, y), Size(w, hh), CornerRadius(7f))
        block(18f, 92f, 62f, 40f); block(18f, 152f, 62f, 70f); block(112f, 78f, 54f, 34f); block(112f, 152f, 54f, 60f, k.park); block(196f, 70f, 46f, 44f); block(196f, 158f, 46f, 60f); block(270f, 60f, 66f, 46f); block(270f, 152f, 66f, 60f)
        drawPath(Path().apply { moveTo(-5f, -5f); lineTo(335f, -5f); lineTo(335f, 30f); cubicTo(270f, 62f, 220f, 22f, 150f, 48f); cubicTo(90f, 70f, 40f, 78f, -5f, 66f); close() }, k.sea)
        val street = Stroke(9f)
        drawPath(Path().apply { moveTo(96f, 60f); lineTo(96f, h); moveTo(181f, 40f); lineTo(181f, h); moveTo(256f, 46f); lineTo(256f, h); moveTo(-5f, 142f); lineTo(335f, 142f) }, k.street, style = street)
        drawPath(Path().apply { moveTo(-5f, 92f); cubicTo(70f, 84f, 100f, 128f, 181f, 128f); cubicTo(240f, 128f, 280f, 104f, 335f, 108f) }, k.avenue, style = Stroke(14f))
        for (p in listOf(Offset(96f, 110f), Offset(256f, 116f))) { drawCircle(Color.White, 10f, p); drawCircle(Color(0xFF2F6FE0), 7.5f, p) }
    }
}

class ThemeShift {
    var photo by mutableStateOf<ImageBitmap?>(null)
        private set

    fun run(window: Window, animate: Boolean, change: () -> Unit) {
        val v = window.decorView
        if (!animate || Build.VERSION.SDK_INT < 26 || v.width <= 0 || v.height <= 0 || isLowEndDevice(v.context)) { change(); return }
        val bmp = runCatching { Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888) }.getOrNull()
        if (bmp == null) { change(); return }
        runCatching {
            PixelCopy.request(window, bmp, { r -> if (r == PixelCopy.SUCCESS) photo = bmp.asImageBitmap(); change() }, Handler(Looper.getMainLooper()))
        }.onFailure { change() }
    }

    @Composable
    fun Overlay() {
        val img = photo ?: return
        val p = remember(img) { Animatable(0f) }
        LaunchedEffect(img) { p.animateTo(1f, tween(720, delayMillis = 40, easing = FastOutSlowInEasing)); photo = null }
        Canvas(Modifier.fillMaxSize().fastFrames().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            drawImage(img)
            val band = 0.6f; val y = p.value * (1f + band) - band
            drawRect(Brush.linearGradient(0f to Color.Transparent, 1f to Color.Black, start = Offset(0f, size.height * y), end = Offset(size.width * 0.35f, size.height * (y + band))), blendMode = BlendMode.DstIn)
        }
    }
}

@Composable
private fun Credits() {
    val ink = floatInk(); val muted = mutedInk()
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Datos y licencias", Modifier.padding(start = 4.dp, top = 10.dp).semantics { heading() }, color = ink, fontSize = 28.sp, lineHeight = 34.sp, fontFamily = TitleFont, fontWeight = FontWeight.Bold)
            for ((title, text) in CREDITS) Column(Modifier.fillMaxWidth().clip(corner(24)).background(cardColor()).padding(16.dp)) {
                Text(title, color = ink, fontSize = 15.sp, fontFamily = TitleFont, fontWeight = FontWeight.Bold)
                Text(text, Modifier.padding(top = 4.dp), color = muted, fontSize = 14.sp, lineHeight = 20.sp)
            }
            Spacer(Modifier.height(64.dp))
            BarSpacer()
        }
        Box(
            Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = barZone() + 12.dp).shadow(10.dp, CircleShape).clip(CircleShape).background(brandOr(Color(0xFF2A68DC)))
                .clickable { creditsOpen = false }.height(52.dp).padding(horizontal = 26.dp),
            contentAlignment = Alignment.Center,
        ) { Text("Volver", color = Color.White, fontSize = 15.sp, fontFamily = TextFont, fontWeight = FontWeight.SemiBold) }
    }
}

private val CREDITS = listOf(
    "Tiempos de los buses" to "Se consultan directamente a Vitrasa desde tu móvil. Si Vitrasa no responde o no hay conexión, se usa el horario guardado, que son datos abiertos del Concello de Vigo (ODC-BY). Se renueva solo cada semana desde el GitHub de ChegouMe.",
    "Paradas y avisos" to "Paradas y cortes de tráfico: datos abiertos del Concello de Vigo (ODC-BY, datos.vigo.org). Accidentes y carreteras: DGT (nap.dgt.es). Avisos de líneas: Vitrasa.",
    "Mapa" to "© OpenStreetMap contributors (ODbL). Teselas de OpenFreeMap con datos de OpenMapTiles: Vigo va incluido en la app, del 14 dic 2026, y el resto se descarga al moverte. Motor: MapLibre Native. Calles para las rutas a pie: OpenStreetMap.",
    "Imágenes y letra" to "Fotos de calles de Vigo: EAPI y lolailo / Mapillary (CC BY-SA 4.0), recortadas y difuminadas. Iconos: Phosphor (MIT). Lector de QR: ZXing (Apache 2.0). Letras: Kanit y Plus Jakarta Sans (OFL). La de puntos es propia.",
)
