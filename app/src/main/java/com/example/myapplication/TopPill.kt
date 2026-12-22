package com.example.myapplication

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

private val PILL_HEIGHT = 54.dp
private val PILL_GAP = 8.dp

/** Lo que ocupa la píldora de arriba desde el borde de la pantalla. */
@Composable
fun headerZone(): Dp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + PILL_GAP + PILL_HEIGHT + PILL_GAP

/**
 * Logo y nombre en una píldora de cristal. El aro del logo dice de dónde salen los minutos: verde y con pulsación, tiempo real;
 * rojo a trozos, el horario guardado en la app; gris, aún sin respuesta.
 */
@Composable
fun TopPill(backdrop: Backdrop?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val dark = isDark()
    val live = liveTimes.value
    val ring by animateColorAsState(
        when (live) {
            true -> if (dark) Color(0xFF59D98E) else Color(0xFF12804A)
            false -> if (dark) Color(0xFFFF6B6B) else Color(0xFFC8232C)
            null -> floatInk().copy(alpha = 0.25f)
        }, tween(400), label = "aro",
    )
    val calm = remember(liteVersion.intValue) { isLowEndDevice(context) }
    val pulse = remember { Animatable(1f) }
    LaunchedEffect(live, calm) {
        pulse.snapTo(1f)
        if (live == true && !calm) owner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                pulse.snapTo(0f)
                pulse.animateTo(1f, tween(1400, easing = LinearOutSlowInEasing))
                delay(700)
            }
        }
    }
    LaunchedEffect(Unit) { owner.repeatOnLifecycle(Lifecycle.State.RESUMED) { while (true) { delay(5_000); recheckLive() } } }
    Row(
        modifier.padding(start = 14.dp, top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + PILL_GAP)
            .graphicsLayer { alpha = if (Motion.pill.value > 0f) 1f else 0f }
            .glass(backdrop, CircleShape).clip(CircleShape).height(PILL_HEIGHT)
            .layout { m, c ->   // al abrir la app crece desde el logo
                val p = m.measure(c); val w = mix(p.height.toFloat(), p.width.toFloat(), Motion.pill.value).toInt()
                layout(w, p.height) { p.place(0, 0) }
            }.padding(start = 7.dp, end = 20.dp)
            .clearAndSetSemantics {
                contentDescription = "ChegouMe. " + when (live) { true -> "Tiempos en tiempo real"; false -> "Tiempos del horario guardado"; null -> "Consultando los tiempos" }
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
            // La onda va en su propia capa: al animarse no se vuelve a dibujar el cristal
            Canvas(Modifier.fillMaxSize().graphicsLayer {
                val p = pulse.value
                scaleX = 1f + 0.42f * p; scaleY = scaleX; alpha = 0.75f * (1f - p)
            }) { drawCircle(ring, size.minDimension / 2 - 1.5.dp.toPx(), style = Stroke(3.dp.toPx())) }
            Canvas(Modifier.fillMaxSize()) {
                val w = 2.5.dp.toPx(); val r = (size.minDimension - w) / 2
                val step = (2 * Math.PI * r / 12).toFloat()   // doce trozos exactos
                drawCircle(ring, r, style = Stroke(w, cap = StrokeCap.Butt, pathEffect = if (live == false) PathEffect.dashPathEffect(floatArrayOf(step * 0.6f, step * 0.4f)) else null))
            }
            Image(painterResource(if (dark) R.drawable.logo_dark else R.drawable.logo_light), null, Modifier.size(31.dp).clip(CircleShape))
        }
        Spacer(Modifier.width(11.dp))
        val accent = floatAccent()
        val name = remember(accent) {
            androidx.compose.ui.text.buildAnnotatedString {
                append("Chegou"); pushStyle(androidx.compose.ui.text.SpanStyle(color = accent)); append("Me"); pop()
            }
        }
        Text(name, Modifier.graphicsLayer { val v = part(Motion.pill.value, 0.35f, 0.95f); alpha = v; translationX = -(1f - v) * 16.dp.toPx() }, color = floatInk(), fontSize = 18.sp, fontWeight = FontWeight.Bold, fontFamily = JakartaBold, letterSpacing = (-0.3).sp, maxLines = 1)
    }
}
