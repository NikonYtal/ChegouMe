package io.github.nikonytal.chegoume

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

class Backdrop(val layer: GraphicsLayer) { var origin by mutableStateOf(Offset.Zero) }

@Composable
fun rememberBackdrop(): Backdrop? {
    val context = LocalContext.current
    val layer = rememberGraphicsLayer()
    val lite = liteVersion.intValue
    val ok = remember(lite) { Build.VERSION.SDK_INT >= 31 && !isLowEndDevice(context) }
    val b = remember(layer) { Backdrop(layer) }
    return if (ok) b else null
}

fun Modifier.backdropSource(b: Backdrop?): Modifier = if (b == null) this else this
    .onGloballyPositioned { b.origin = it.positionInRoot() }
    .drawWithContent {
        b.layer.record { this@drawWithContent.drawContent() }
        drawLayer(b.layer)
    }

@Composable
fun Modifier.glass(b: Backdrop?, shape: Shape): Modifier {
    val dark = isDark()
    val edge = if (dark) Color(0x21FFFFFF) else Color(0xF2FFFFFF)
    val base = this.shadow(12.dp, shape, ambientColor = Color(0xFF182856), spotColor = Color(0xFF182856)).glassFill(b, shape)
    if (!clearGlass(b)) return base.border(1.dp, if (dark && design != Design.Billete) edge else Color.Transparent, shape)
    return base.border(1.dp, edge, shape)
}

private fun clearGlass(b: Backdrop?) = b != null && Build.VERSION.SDK_INT >= 31 && design == Design.Classic

@Composable
fun Modifier.glassFill(b: Backdrop?, shape: Shape = androidx.compose.ui.graphics.RectangleShape): Modifier {
    if (b == null || Build.VERSION.SDK_INT < 31 || !clearGlass(b)) return background(floatColor(), shape)
    val dark = isDark()
    val blurred = rememberGraphicsLayer()
    val r = with(LocalDensity.current) { 14.dp.toPx() }
    remember(blurred, r) {
        val vivid = RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(1.6f) }))
        blurred.renderEffect = RenderEffect.createBlurEffect(r, r, vivid, Shader.TileMode.CLAMP).asComposeRenderEffect()
        r
    }
    val tint = if (dark) Color(0xA8111930) else Color(0xB8FFFFFF)
    var pos by remember { mutableStateOf(Offset.Zero) }
    val path = remember { Path() }
    return onGloballyPositioned { pos = it.positionInRoot() }.drawBehind {
        blurred.record {
            translate(b.origin.x - pos.x, b.origin.y - pos.y) { drawLayer(b.layer) }
        }
        path.rewind(); path.addOutline(shape.createOutline(size, layoutDirection, this))
        clipPath(path) { drawRect(floatBase(dark)); drawLayer(blurred); drawRect(tint) }
    }
}

private fun floatBase(dark: Boolean) = if (dark) Color(0xFF111A33) else Color.White
