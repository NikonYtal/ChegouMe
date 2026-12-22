package com.example.myapplication

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

fun heartPath(w: Float, h: Float) = Path().apply {
    moveTo(0.50f * w, 0.86f * h)
    cubicTo(0.30f * w, 0.73f * h, 0.11f * w, 0.57f * h, 0.11f * w, 0.36f * h)
    cubicTo(0.11f * w, 0.12f * h, 0.40f * w, 0.06f * h, 0.50f * w, 0.27f * h)
    cubicTo(0.60f * w, 0.06f * h, 0.89f * w, 0.12f * h, 0.89f * w, 0.36f * h)
    cubicTo(0.89f * w, 0.57f * h, 0.70f * w, 0.73f * h, 0.50f * w, 0.86f * h)
    close()
}

private val HEART = Color(0xFFFF5C6E)

/**
 * Corazón de favoritos. Al guardar se llena desde la punta, da un latido y suelta seis chispas; al quitar se vacía y se encoge un instante.
 * Todo se dibuja en un solo lienzo: no cuesta nada cuando está quieto.
 */
@Composable
fun HeartIcon(filled: Boolean, outline: Color = Color.White) {
    val fill = remember { Animatable(if (filled) 1f else 0f) }
    val beat = remember { Animatable(1f) }
    val burst = remember { Animatable(1f) }
    val haptics = LocalHapticFeedback.current
    val before = remember { booleanArrayOf(filled) }
    LaunchedEffect(filled) {
        if (before[0] == filled) return@LaunchedEffect
        before[0] = filled
        haptics.performHapticFeedback(if (filled) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
        launch { fill.animateTo(if (filled) 1f else 0f, tween(if (filled) 240 else 200, easing = LinearOutSlowInEasing)) }
        if (filled) launch { burst.snapTo(0f); burst.animateTo(1f, tween(520, delayMillis = 110, easing = LinearEasing)) } else burst.snapTo(1f)
        beat.animateTo(if (filled) 0.72f else 0.82f, tween(90))
        beat.animateTo(1f, spring(dampingRatio = if (filled) 0.36f else 0.6f, stiffness = Spring.StiffnessMediumLow))
    }
    Canvas(Modifier.size(20.dp).fastFrames()) {
        val p = heartPath(size.width, size.height)
        scale(beat.value) {
            if (fill.value < 1f) drawPath(p, outline, style = Stroke(1.8.dp.toPx(), join = StrokeJoin.Round))
            if (fill.value > 0f) clipPath(p) { drawRect(HEART, Offset(0f, size.height * (0.88f - 0.78f * fill.value)), size) }
        }
        val b = burst.value
        if (b > 0f && b < 1f) for (i in 0 until 6) {
            val a = (i * 60 - 90) * PI.toFloat() / 180f
            val out = 1f - (1f - b) * (1f - b)
            val r = size.width * (0.52f + 0.40f * out)
            drawCircle(if (i % 2 == 0) HEART else Color(0xFFFFC44D), 1.7.dp.toPx() * (1f - b), Offset(center.x + cos(a) * r, center.y * 0.96f + sin(a) * r))
        }
    }
}
