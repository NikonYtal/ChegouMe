@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)

package com.example.myapplication

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.layout
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.preferredFrameRate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Hercios a los que va la app: los de la pantalla, o 60 con ahorro de batería. */
val screenHz = androidx.compose.runtime.mutableFloatStateOf(120f)

/**
 * Pide los hercios de la pantalla solo mientras esto se está moviendo. Sin ello, Android 15 o superior deja las animaciones
 * que no siguen al dedo en 60 Hz para ahorrar. Quieto no gasta nada.
 */
fun Modifier.fastFrames(): Modifier = this.preferredFrameRate(screenHz.floatValue)

private val BAR_HEIGHT = 70.dp
private val BAR_GAP = 10.dp

@Composable fun isDark() = MaterialTheme.colorScheme.background.luminance() < 0.5f

/** Colores de las piezas que flotan sobre el mapa (barra de pestañas y píldora del zoom). */
@Composable fun floatColor() = if (isDark()) Color(0xFF111A33) else Color.White
@Composable fun floatInk() = if (isDark()) Color(0xFFF2F5FB) else Color(0xFF131A2B)
@Composable fun floatAccent() = if (isDark()) Color(0xFF7FA8FF) else Color(0xFF2360CC)

/** Lo que ocupa la barra flotante desde el borde de abajo de la pantalla. */
@Composable
fun barZone(): Dp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + BAR_GAP + BAR_HEIGHT

/** Hueco al final de las listas para que lo último no quede detrás de la barra. */
@Composable
fun BarSpacer() = Spacer(Modifier.height(barZone() + 12.dp))

val Jakarta = if (android.os.Build.VERSION.SDK_INT >= 26) FontFamily(
    Font(R.font.jakarta, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
) else FontFamily.Default

val JakartaBold = if (android.os.Build.VERSION.SDK_INT >= 26) FontFamily(
    Font(R.font.jakarta, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
) else FontFamily.Default

/** Barra de pestañas flotante de cristal: la activa va en una píldora azul que se desliza de una a otra. */
@Composable
fun FloatingBar(labels: List<String>, current: Int, enabled: Boolean, backdrop: Backdrop?, modifier: Modifier = Modifier, follow: () -> Float = { Float.NaN }, onSelect: (Int) -> Unit) {
    val muted = if (isDark()) Color(0xFFB4BEDA) else Color(0xFF4A5674)
    val calm = Motion.calm(androidx.compose.ui.platform.LocalContext.current)
    // Píldora líquida: el borde que va delante sale disparado y el de detrás lo sigue, así se estira por el camino
    val left = remember { Animatable(current.toFloat()) }
    val right = remember { Animatable(current + 1f) }
    // Con el dedo deslizando entre pestañas, la píldora va pegada a él
    val held by remember(follow) { derivedStateOf { !follow().isNaN() } }
    LaunchedEffect(current, held) {
        if (held) { snapshotFlow { follow() }.collect { if (!it.isNaN()) { left.snapTo(it); right.snapTo(it + 1f) } }; return@LaunchedEffect }
        val quick = spring<Float>(0.70f, 620f); val slow = spring<Float>(0.78f, 230f)
        if (calm) { left.snapTo(current.toFloat()); right.snapTo(current + 1f); return@LaunchedEffect }
        val ahead = current > left.targetValue || current + 1f > right.value
        launch { left.animateTo(current.toFloat(), if (ahead) slow else quick) }
        launch { right.animateTo(current + 1f, if (ahead) quick else slow) }
    }
    BoxWithConstraints(
        modifier.fastFrames().padding(start = 14.dp, end = 14.dp, bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + BAR_GAP)
            .widthIn(max = 460.dp).fillMaxWidth().height(BAR_HEIGHT),
    ) {
        val w = (maxWidth - 12.dp) / labels.size
        // El cristal va aparte: así mover la píldora o los iconos no obliga a desenfocar otra vez el fondo en cada fotograma
        Box(Modifier.fillMaxSize().graphicsLayer { }.glass(backdrop, CircleShape))
        Box(Modifier.fillMaxSize().fastFrames().graphicsLayer { }.padding(6.dp)) {
        // Píldora activa: degradado, halo azul y un filo de luz arriba
        Box(
            Modifier.fastFrames().layout { m, c ->
                val u = w.toPx(); val n = labels.size.toFloat()
                val at = follow()
                val l = (if (at.isNaN()) left.value else at).coerceIn(-0.04f, n - 0.4f); val r = (if (at.isNaN()) right.value else at + 1f).coerceIn(l + 0.4f, n + 0.04f)
                val thin = ((r - l - 1f).coerceIn(0f, 1f) * 7.dp.toPx()).toInt()   // al estirarse adelgaza
                val p = m.measure(androidx.compose.ui.unit.Constraints.fixed(((r - l) * u).toInt(), c.maxHeight - 2 * thin))
                layout(c.maxWidth, c.maxHeight) { p.placeWithLayer(0, thin) { translationX = l * u } }
            }
                .shadow(8.dp, CircleShape, ambientColor = Color(0xFF2F6FE0), spotColor = Color(0xFF2F6FE0))
                .background(Brush.linearGradient(listOf(Color(0xFF5B93FF), Color(0xFF2360E0))), CircleShape)
                .border(1.dp, Brush.verticalGradient(listOf(Color(0x66FFFFFF), Color(0x00FFFFFF))), CircleShape),
        )
        Row(Modifier.fillMaxSize()) {
            labels.forEachIndexed { i, label ->
                val on = i == current
                val settled by animateColorAsState(if (on) Color.White else muted, tween(220), label = "icono")
                // Con el dedo, cada icono se aclara según lo tapa la píldora
                val at = if (held) follow() else Float.NaN
                val tint = if (at.isNaN()) settled else androidx.compose.ui.graphics.lerp(muted, Color.White, (1f - kotlin.math.abs(at - i)).coerceIn(0f, 1f))
                // Cada icono tiene su gesto al elegirlo: la rueda gira, el corazón late, el mapa se despliega y el bus llega frenando
                val act = remember { Animatable(1f) }
                val was = remember { booleanArrayOf(on) }
                LaunchedEffect(on) {
                    if (on && !was[0] && !calm) { was[0] = true; act.snapTo(0f); act.animateTo(1f, tween(900, easing = androidx.compose.animation.core.LinearEasing)) } else { was[0] = on; act.snapTo(1f) }
                }
                Column(
                    Modifier.weight(1f).fillMaxHeight()
                        .clickable(remember { MutableInteractionSource() }, indication = null, enabled = enabled, role = Role.Tab) { onSelect(i) }
                        .semantics { selected = on },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                ) {
                    Box(Modifier.fastFrames().graphicsLayer { if (act.value < 1f) gesture(i, act.value * 0.9f) }) { PathIcon(if (on) TAB_ICONS_FILLED[i] else TAB_ICONS[i], tint, 25.dp) }
                    Spacer(Modifier.height(2.dp))
                    Text(label, color = tint, fontSize = 11.5.sp, lineHeight = 15.sp, fontFamily = Jakarta, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        }
    }
}

/** Gesto de cada icono, [v] segundos después de elegirlo. */
private fun androidx.compose.ui.graphics.GraphicsLayerScope.gesture(i: Int, v: Float) {
    when (i) {
        0 -> rotationZ = -150f * exp(-5.5f * v) * cos(v * 9f)
        1 -> { scaleX = 1f + 0.42f * exp(-5f * v) * sin(v * 15f); scaleY = scaleX }
        2 -> { cameraDistance = 6f * density; rotationY = -80f * exp(-5.5f * v) * cos(v * 11f) }
        else -> {
            translationX = -24f * density * exp(-6f * v) * cos(v * 7f)
            translationY = -2.4f * density * kotlin.math.abs(sin(v * 22f)) * exp(-4f * v)
            rotationZ = -9f * exp(-5f * v) * sin(v * 14f)
        }
    }
}
