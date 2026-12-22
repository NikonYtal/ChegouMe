package com.example.myapplication

import android.content.Context
import android.provider.Settings as SystemSettings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sign
import kotlin.math.sin

/** Estado compartido de las animaciones de la app. Con ahorro de batería (o las animaciones del móvil quitadas) todo va directo a su sitio. */
object Motion {
    /** Apertura: 0 = logo en el centro, 1 = cada cosa en su sitio. */
    val pill = Animatable(0f)
    val bar = Animatable(0f)
    var opened by mutableStateOf(false)      // el logo ya ha aterrizado
        private set
    var revealed by mutableStateOf(false)    // el mapa ya se ve
        private set

    var mapReady by mutableStateOf(false)

    /** Pestaña Mapa a la vista: las vallas no caen mientras no se miran. */
    var mapShown by mutableStateOf(true)

    /** Tocar una pestaña: el contenido de esa página entra en cascada. */
    var page = -1
    val tick = mutableIntStateOf(0)
    fun enter(p: Int) { page = p; tick.intValue++ }

    /** Número de línea que vuela de la ficha al rótulo de la ruta. */
    class Flight(val line: String, val from: Rect)
    var flight by mutableStateOf<Flight?>(null)
    var badgeFrom: Rect? = null
    var badgeTo by mutableStateOf<Rect?>(null)

    /** Sube cada vez que caen vallas nuevas: el triángulo se agita. */
    val shake = mutableIntStateOf(0)

    private var calmSeen = false; private var calmAt = 0L; private var calmVersion = -1
    /** Se pregunta al sistema como mucho cada 3 segundos: lo miran muchas piezas a la vez. */
    fun calm(c: Context): Boolean {
        val now = android.os.SystemClock.elapsedRealtime(); val v = liteVersion.intValue
        if (v != calmVersion || now - calmAt > 3000 || calmAt == 0L) {
            calmSeen = isLowEndDevice(c) || SystemSettings.Global.getFloat(c.contentResolver, SystemSettings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
            calmAt = now; calmVersion = v
        }
        return calmSeen
    }

    suspend fun skipIntro() { pill.snapTo(1f); bar.snapTo(1f); revealed = true; opened = true }
    internal fun reveal() { revealed = true }
    internal fun land() { opened = true }
}

/** Muelle amortiguado: de 0 a 1 pasándose un poco. [f] rebotes por segundo, [d] lo rápido que se calma. */
fun springAt(t: Double, f: Double = 2.0, d: Double = 7.0): Float = if (t <= 0) 0f else (1 - exp(-d * t) * cos(2 * PI * f * t)).toFloat()
fun part(v: Float, a: Float, b: Float) = ((v - a) / (b - a)).coerceIn(0f, 1f)
fun mix(a: Float, b: Float, p: Float) = a + (b - a) * p

// ---------------------------------------------------------------- Apertura

private const val START = 5.15f

/** El aro del logo se enciende, el logo vuela a su sitio y la app aparece detrás desde el centro. Solo al abrir desde cero. */
@Composable
fun Splash() {
    if (Motion.opened) return
    val context = LocalContext.current
    val dark = isDark()
    val ring = remember { Animatable(0f) }
    val fly = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (Motion.calm(context)) { Motion.skipIntro(); return@LaunchedEffect }
        // Se deja pasar el trabajo del arranque para que no se coma la animación: se espera a tres fotogramas seguidos a buen ritmo
        val t0 = withFrameNanos { it }; var last = t0; var good = 0
        while (good < 3 && last - t0 < 700_000_000L) { val n = withFrameNanos { it }; good = if (n - last < 24_000_000L) good + 1 else 0; last = n }
        ring.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
        kotlinx.coroutines.withTimeoutOrNull(600) { androidx.compose.runtime.snapshotFlow { Motion.mapReady }.first { it } }   // que detrás ya haya mapa
        launch { delay(300); Motion.reveal(); launch { delay(60); Motion.bar.animateTo(1f, tween(520, easing = androidx.compose.animation.core.CubicBezierEasing(0.16f, 1f, 0.3f, 1f))) } }
        fly.animateTo(1f, tween(580, easing = FastOutSlowInEasing))
        launch { Motion.pill.animateTo(1f, spring(0.68f, 320f)); Motion.land() }
    }
    val logo = painterResource(if (dark) R.drawable.logo_dark else R.drawable.logo_light)
    val top = WindowInsets.statusBars.getTop(androidx.compose.ui.platform.LocalDensity.current)
    val ground = androidx.compose.material3.MaterialTheme.colorScheme.background
    val green = if (dark) Color(0xFF59D98E) else Color(0xFF12804A)
    val hole = remember { Path() }; val round = remember { Path() }
    Canvas(Modifier.fillMaxSize().fastFrames()) {
        val f = fly.value
        val open = part(f, 0.12f, 1f)
        hole.rewind(); hole.fillType = PathFillType.EvenOdd
        hole.addRect(Rect(Offset.Zero, size))
        if (open > 0f) hole.addOval(Rect(center, open * hypot(size.width, size.height) * 0.62f))
        if (open < 1f) drawPath(hole, ground)
        if (Motion.pill.value > 0f) return@Canvas   // ya lo pinta la píldora
        val s = mix(START, 1f, f)   // empieza como el logo con el que el móvil abre la app
        val c = Offset(mix(size.width / 2, 41.dp.toPx(), f), mix(size.height / 2, top + 35.dp.toPx(), f) - 34.dp.toPx() * sin(PI.toFloat() * f))
        val r = 15.5.dp.toPx() * s
        round.rewind(); round.addOval(Rect(c, r))
        withTransform({ clipPath(round); translate(c.x - r, c.y - r) }) { with(logo) { draw(Size(2 * r, 2 * r)) } }
        val rr = 18.75.dp.toPx() * s
        drawArc(green, -90f, 360f * ring.value, false, Offset(c.x - rr, c.y - rr), Size(2 * rr, 2 * rr), style = Stroke(2.5.dp.toPx() * s, cap = StrokeCap.Round))
    }
}

/** Entrada por partes de una página al tocar su pestaña: cada pieza llega un poco después que la de encima. */
fun Modifier.cascade(page: Int, index: Int): Modifier = composed {
    val tick = Motion.tick.intValue
    val seen = remember { intArrayOf(tick) }
    val p = remember { Animatable(1f) }
    val calm = Motion.calm(LocalContext.current)
    LaunchedEffect(tick) {
        if (seen[0] == tick) return@LaunchedEffect
        seen[0] = tick
        if (Motion.page != page || index > 7 || calm) { p.snapTo(1f); return@LaunchedEffect }
        p.snapTo(0f); delay(50L + 55L * index); p.animateTo(1f, spring(0.72f, 260f))
    }
    fastFrames().graphicsLayer {
        val v = p.value
        translationX = (1f - v) * 72.dp.toPx(); rotationZ = (1f - v) * 2.2f; alpha = (v * 1.6f).coerceIn(0f, 1f)
    }
}

// ---------------------------------------------------------------- Textos que se mueven

/** El texto sube letra a letra desde su línea. */
@Composable
fun RisingText(text: String, progress: () -> Float, modifier: Modifier = Modifier, style: TextStyle, maxLines: Int) {
    var layout by remember(text) { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        text, style = style, maxLines = maxLines, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, onTextLayout = { layout = it },
        modifier = modifier.fastFrames().drawWithContent {
            val p = progress(); val l = layout
            if (p >= 1f) { drawContent(); return@drawWithContent }
            if (p <= 0f || l == null) return@drawWithContent
            val n = text.length.coerceAtLeast(1)
            for (line in 0 until l.lineCount) {
                val top = l.getLineTop(line); val bottom = l.getLineBottom(line); val end = l.getLineEnd(line, visibleEnd = true)
                for (i in l.getLineStart(line) until end) {
                    val z = part(p, 0.55f * i / n, 0.55f * i / n + 0.45f).let { 1f - (1f - it) * (1f - it) * (1f - it) }
                    if (z <= 0f) continue
                    val a = l.getHorizontalPosition(i, true); val b = if (i == end - 1) maxOf(size.width, a) else l.getHorizontalPosition(i + 1, true)
                    if (b <= a) continue
                    clipRect(a, top, b, bottom) { translate(0f, (1f - z) * (bottom - top)) { clipRect(a, top, b, bottom) { this@drawWithContent.drawContent() } } }
                }
            }
        },
    )
}

/** Minutos que ruedan como un contador: al entrar bajan unos cuantos hasta el valor y después pasan de uno a otro. */
@Composable
fun RollingNumber(value: Int, prefix: String, go: Boolean, style: TextStyle, modifier: Modifier = Modifier) {
    val calm = Motion.calm(LocalContext.current)
    val x = remember { Animatable(if (calm) value.toFloat() else value + 8f) }
    val first = remember { booleanArrayOf(true) }
    LaunchedEffect(value, go) {
        if (!go) return@LaunchedEffect
        if (calm) { x.snapTo(value.toFloat()); return@LaunchedEffect }
        val gap = x.value - value
        if (abs(gap) > 10f) x.snapTo(value + 8f * sign(gap))
        x.animateTo(value.toFloat(), tween(if (first[0]) 760 else 460, easing = FastOutSlowInEasing)); first[0] = false
    }
    val hi by remember { derivedStateOf { ceil(x.value).toInt() } }
    val moving by remember { derivedStateOf { x.value != hi.toFloat() } }
    Box(modifier.clipToBounds().fastFrames().clearAndSetSemantics { contentDescription = "$prefix$value" }, contentAlignment = Alignment.CenterEnd) {
        Text("$prefix$hi", style = style, modifier = Modifier.graphicsLayer {
            val f = (hi - x.value).coerceIn(0f, 1f); translationY = -f * size.height; alpha = 1f - f; scaleX = 1f - 0.2f * f; scaleY = scaleX
        })
        if (moving) Text("$prefix${hi - 1}", style = style, modifier = Modifier.graphicsLayer {
            val f = (hi - x.value).coerceIn(0f, 1f); translationY = (1f - f) * size.height; alpha = f; scaleX = 0.8f + 0.2f * f; scaleY = scaleX
        })
    }
}

/** Un texto corto que rueda cuando cambia. */
@Composable
fun RollText(text: String, modifier: Modifier = Modifier, content: @Composable (String) -> Unit) = AnimatedContent(
    text, modifier, label = "rueda", contentAlignment = Alignment.CenterEnd,
    transitionSpec = { (slideInVertically(tween(380, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(300))) togetherWith (slideOutVertically(tween(380, easing = FastOutSlowInEasing)) { -it } + fadeOut(tween(220))) },
) { content(it) }

/** "Ya": salta al aparecer y respira tres veces. */
@Composable
fun NowText(color: Color, style: TextStyle) {
    val s = remember { Animatable(0.3f) }
    LaunchedEffect(Unit) {
        s.animateTo(1f, spring(0.36f, 260f))
        repeat(3) { s.animateTo(1.09f, tween(420, easing = FastOutSlowInEasing)); s.animateTo(1f, tween(420, easing = FastOutSlowInEasing)) }
    }
    Text("Ya", color = color, style = style, modifier = Modifier.fastFrames().graphicsLayer { scaleX = s.value; scaleY = s.value; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.8f, 0.5f) })
}

// ---------------------------------------------------------------- Número de línea

@Composable
fun LinePill(line: String, modifier: Modifier = Modifier) = Box(
    modifier.height(30.dp).widthIn(min = 48.dp).clip(CircleShape).background(colorFor(line)).padding(horizontal = 10.dp),
    contentAlignment = Alignment.Center,
) { Text(line, color = Color(0xFF17181C), fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1) }

/** El número de línea, en vuelo de la ficha al rótulo. Sigue a su destino aunque el rótulo aún se esté colocando. */
@Composable
fun FlyingBadge() {
    val f = Motion.flight ?: return
    val p = remember(f) { Animatable(0f) }
    LaunchedEffect(f) { p.animateTo(1f, tween(620, easing = FastOutSlowInEasing)); Motion.flight = null }
    LinePill(f.line, Modifier.fastFrames().graphicsLayer {
        val v = p.value; val arc = sin(PI.toFloat() * v)
        val a = f.from.center; val b = (Motion.badgeTo ?: f.from).center
        translationX = mix(a.x, b.x, v) + arc * 54.dp.toPx() - size.width / 2; translationY = mix(a.y, b.y, v) - size.height / 2
        scaleX = 1f + 0.35f * arc; scaleY = scaleX; rotationZ = -10f * arc
        shadowElevation = 14.dp.toPx() * arc; shape = CircleShape; clip = false
    })
}
