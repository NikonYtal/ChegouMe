package io.github.nikonytal.chegoume

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.RectF
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.util.Size
import android.view.Surface
import android.view.TextureView
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay

fun stopIdFromQr(text: String): Int? {
    val t = text.trim()
    if (t.length <= 6 && t.isNotEmpty() && t.all { it in '0'..'9' }) return t.toIntOrNull()
    val host = try { java.net.URI(if ("://" in t) t else "http://$t").host?.lowercase() } catch (e: Exception) { null } ?: return null
    if (listOf("vitrasa.es", "vigo.org").none { host == it || host.endsWith(".$it") }) return null
    return Regex("[?&](?:parada|stop|id)=0*(\\d{1,6})(?:&|#|$)", RegexOption.IGNORE_CASE).find(t)?.groupValues?.get(1)?.toIntOrNull()
}

@Composable
fun QrButton(visible: Boolean, backdrop: Backdrop?, onScan: () -> Unit) {
    val ctx = LocalContext.current
    val hasCamera = remember { ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }
    if (!hasCamera) return
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) onScan() else Toast.makeText(ctx, "Para escanear, permite la cámara en los ajustes del móvil.", Toast.LENGTH_LONG).show()
    }
    AnimatedVisibility(visible, enter = fadeIn(tween(220)) + scaleIn(tween(260), 0.8f), exit = fadeOut(tween(140)) + scaleOut(tween(160), 0.85f)) {
        Box(
            Modifier.padding(start = 10.dp, top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + PILL_GAP)
                .graphicsLayer { alpha = Motion.pill.value.coerceIn(0f, 1f) }
                .glass(backdrop, QR_SHAPE).clip(QR_SHAPE).size(PILL_HEIGHT)
                .clickable(onClickLabel = "Escanear") {
                    if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) onScan()
                    else ask.launch(Manifest.permission.CAMERA)
                }.semantics { contentDescription = "Escanear el QR de una parada" },
            contentAlignment = Alignment.Center,
        ) { PathIcon(ICON_QR, floatInk(), 27.dp) }
    }
}

private val QR_SHAPE = RoundedCornerShape(18.dp)

@Composable
fun QrScreen(stops: List<Stop>, onClose: () -> Unit, onStop: (Stop) -> Unit) {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var message by remember { mutableStateOf<String?>(null) }
    var torch by remember { mutableStateOf(false) }
    var hasTorch by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    val found by rememberUpdatedState { text: String ->
        if (!done) {
            val id = stopIdFromQr(text)
            val stop = stops.firstOrNull { it.id == id }
            if (stop != null) { done = true; haptic.performHapticFeedback(HapticFeedbackType.LongPress); onStop(stop) }
            else message = if (id == null) "Ese QR no es de una parada de Vitrasa" else "La parada $id no está en la app"
        }
    }
    val camera = remember {
        QrCamera(ctx.applicationContext, onText = { found(it) }, onReady = { hasTorch = it }, onError = { message = "No se pudo abrir la cámara" })
    }
    BackHandler { onClose() }
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) camera.start() else if (e == Lifecycle.Event.ON_PAUSE) { camera.stop(); torch = false }
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs); camera.stop() }
    }
    LaunchedEffect(message) { if (message != null) { delay(2500); message = null } }
    LaunchedEffect(torch) { camera.torch(torch) }
    val window = (ctx as? android.app.Activity)?.window
    DisposableEffect(window) {
        val bars = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        val before = bars?.isAppearanceLightStatusBars
        bars?.isAppearanceLightStatusBars = false
        onDispose { if (before != null) bars.isAppearanceLightStatusBars = before }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) { detectTapGestures { } }) {
        AndroidView({ c -> TextureView(c).also { camera.attach(it) } }, Modifier.fillMaxSize())
        val side = minOf(maxWidth * 0.68f, maxHeight * 0.5f, 320.dp)
        val top = (maxHeight - side) * 0.44f
        Canvas(Modifier.fillMaxSize()) {
            val s = side.toPx(); val r = 30.dp.toPx()
            val box = Rect(Offset((size.width - s) / 2, top.toPx()), androidx.compose.ui.geometry.Size(s, s))
            drawPath(Path().apply {
                fillType = PathFillType.EvenOdd
                addRect(Rect(Offset.Zero, size)); addRoundRect(RoundRect(box, CornerRadius(r)))
            }, Color(0x99060B18))
            val arm = 26.dp.toPx()
            val corners = Path().apply {
                for ((x, y) in listOf(-1 to -1, 1 to -1, 1 to 1, -1 to 1)) {
                    val cx = if (x < 0) box.left else box.right; val cy = if (y < 0) box.top else box.bottom
                    moveTo(cx, cy - y * (r + arm)); lineTo(cx, cy - y * r)
                    quadraticTo(cx, cy, cx - x * r, cy); lineTo(cx - x * (r + arm), cy)
                }
            }
            drawPath(corners, Color.White, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round))
        }
        Column(Modifier.align(Alignment.TopCenter).offset(y = top + side + 26.dp).padding(horizontal = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                message ?: "Apunta al QR de la parada", Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = Color.White, fontSize = 18.sp, fontFamily = JakartaBold, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
            )
        }
        Box(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp)) {
            ScanButton(ICON_X, "Cerrar", false, Modifier.align(Alignment.TopStart), onClose)
            if (hasTorch) ScanButton(ICON_TORCH, if (torch) "Apagar la linterna" else "Encender la linterna", torch, Modifier.align(Alignment.TopEnd)) { torch = !torch }
        }
    }
}

@Composable
private fun ScanButton(icon: String, label: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) = Box(
    modifier.size(48.dp).clip(CircleShape).background(if (on) Color.White else Color(0x99111930))
        .clickable(onClickLabel = label, onClick = onClick).semantics { contentDescription = label },
    contentAlignment = Alignment.Center,
) { PathIcon(icon, if (on) Color(0xFF111930) else Color.White, 21.dp) }

private class QrCamera(val ctx: Context, val onText: (String) -> Unit, val onReady: (torch: Boolean) -> Unit, val onError: () -> Unit) {
    private val main = Handler(ctx.mainLooper)
    private var view: TextureView? = null
    private var thread: HandlerThread? = null
    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var request: CaptureRequest.Builder? = null
    private var reader: ImageReader? = null
    private var size = Size(1280, 720)
    private var sensor = 90
    private var wanted = false
    private var run = 0

    fun attach(v: TextureView) {
        view = v
        v.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(t: SurfaceTexture, w: Int, h: Int) { if (wanted) open() }
            override fun onSurfaceTextureSizeChanged(t: SurfaceTexture, w: Int, h: Int) = fit()
            override fun onSurfaceTextureDestroyed(t: SurfaceTexture): Boolean { release(); return true }
            override fun onSurfaceTextureUpdated(t: SurfaceTexture) {}
        }
    }

    fun start() { wanted = true; if (view?.isAvailable == true) open() }
    fun stop() { wanted = false; release() }

    fun torch(on: Boolean) {
        val s = session ?: return; val r = request ?: return
        r.set(CaptureRequest.FLASH_MODE, if (on) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF)
        try { s.setRepeatingRequest(r.build(), null, main) } catch (e: Exception) { }
    }

    private fun release() {
        run++
        try { session?.close() } catch (e: Exception) { }
        device?.close(); reader?.close(); thread?.quitSafely()
        session = null; device = null; reader = null; thread = null; request = null
    }

    @SuppressLint("MissingPermission")
    private fun open() {
        if (device != null || thread != null) return
        val texture = view?.surfaceTexture ?: return
        val id = ++run
        try {
            val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val ids = cm.cameraIdList
            val cam = ids.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK } ?: ids.first()
            val info = cm.getCameraCharacteristics(cam)
            val map = info.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)!!
            val shown = map.getOutputSizes(SurfaceTexture::class.java).toSet()
            size = map.getOutputSizes(ImageFormat.YUV_420_888).filter { it in shown && it.width <= 1920 }
                .minBy { kotlin.math.abs(it.height - 720) * 4 + kotlin.math.abs(it.width - 1280) }
            sensor = info.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
            val flash = info.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            val focus = info.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES)?.contains(CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE) == true
            texture.setDefaultBufferSize(size.width, size.height); fit()
            val worker = HandlerThread("qr").also { it.start(); thread = it }
            val frames = ImageReader.newInstance(size.width, size.height, ImageFormat.YUV_420_888, 2).also { reader = it }
            var luma = ByteArray(0); var last: String? = null; var lastAt = 0L
            frames.setOnImageAvailableListener({ r ->
                val text = try {
                    r.acquireLatestImage()?.use { im ->
                        val side = minOf(im.width, im.height); val x0 = (im.width - side) / 2; val y0 = (im.height - side) / 2
                        val p = im.planes[0]; val buf = p.buffer
                        if (luma.size != side * side) luma = ByteArray(side * side)
                        for (y in 0 until side) { buf.position((y0 + y) * p.rowStride + x0); buf.get(luma, y * side, side) }
                        side
                    }?.let { readQr(luma, it) }
                } catch (e: IllegalStateException) { null }
                val now = android.os.SystemClock.elapsedRealtime()
                if (text != null && (text != last || now - lastAt > 2000)) {
                    last = text; lastAt = now
                    main.post { if (id == run) onText(text) }
                }
            }, Handler(worker.looper))
            cm.openCamera(cam, object : CameraDevice.StateCallback() {
                override fun onOpened(d: CameraDevice) {
                    if (id != run) { d.close(); return }
                    device = d
                    try {
                        val surface = Surface(texture)
                        val req = d.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                            addTarget(surface); addTarget(frames.surface)
                            if (focus) set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                        }
                        @Suppress("DEPRECATION")
                        d.createCaptureSession(listOf(surface, frames.surface), object : CameraCaptureSession.StateCallback() {
                            override fun onConfigured(s: CameraCaptureSession) {
                                if (id != run) return
                                session = s; request = req
                                try { s.setRepeatingRequest(req.build(), null, main); onReady(flash) } catch (e: Exception) { fail(id) }
                            }
                            override fun onConfigureFailed(s: CameraCaptureSession) = fail(id)
                        }, main)
                    } catch (e: Exception) { fail(id) }
                }
                override fun onDisconnected(d: CameraDevice) { d.close(); fail(id) }
                override fun onError(d: CameraDevice, error: Int) { d.close(); fail(id) }
            }, main)
        } catch (e: Exception) { fail(id) }
    }

    private fun fail(id: Int) { if (id == run) { release(); onError() } }

    private fun fit() {
        val v = view ?: return
        val vw = v.width.toFloat(); val vh = v.height.toFloat()
        if (vw == 0f || vh == 0f) return
        val turn = v.display?.rotation ?: Surface.ROTATION_0
        val upright = sensor % 180 == 90
        val w = (if (upright) size.height else size.width).toFloat(); val h = (if (upright) size.width else size.height).toFloat()
        val side = turn == Surface.ROTATION_90 || turn == Surface.ROTATION_270
        val from = RectF(0f, 0f, vw, vh); val to = RectF(0f, 0f, w, h).apply { offset(vw / 2 - w / 2, vh / 2 - h / 2) }
        v.setTransform(Matrix().apply {
            setRectToRect(from, to, Matrix.ScaleToFit.FILL)
            val k = if (side) maxOf(vw / h, vh / w) else maxOf(vw / w, vh / h)
            postScale(k, k, vw / 2, vh / 2)
            postRotate(when (turn) { Surface.ROTATION_90 -> -90f; Surface.ROTATION_180 -> 180f; Surface.ROTATION_270 -> 90f; else -> 0f }, vw / 2, vh / 2)
        })
    }
}

private const val ICON_QR = "M104,40H56A16,16,0,0,0,40,56v48a16,16,0,0,0,16,16h48a16,16,0,0,0,16-16V56A16,16,0,0,0,104,40Zm0,64H56V56h48v48Zm0,32H56a16,16,0,0,0-16,16v48a16,16,0,0,0,16,16h48a16,16,0,0,0,16-16V152A16,16,0,0,0,104,136Zm0,64H56V152h48v48ZM200,40H152a16,16,0,0,0-16,16v48a16,16,0,0,0,16,16h48a16,16,0,0,0,16-16V56A16,16,0,0,0,200,40Zm0,64H152V56h48v48Zm-64,72V144a8,8,0,0,1,16,0v32a8,8,0,0,1-16,0Zm80-16a8,8,0,0,1-8,8H184v40a8,8,0,0,1-8,8H144a8,8,0,0,1,0-16h24V144a8,8,0,0,1,16,0v8h24A8,8,0,0,1,216,160Zm0,32v16a8,8,0,0,1-16,0V192a8,8,0,0,1,16,0Z"
private const val ICON_TORCH = "M215.79,118.17a8,8,0,0,0-5-5.66L153.18,90.9l14.66-73.33a8,8,0,0,0-13.69-7l-112,120a8,8,0,0,0,3,13l57.63,21.61L88.16,238.43a8,8,0,0,0,13.69,7l112-120A8,8,0,0,0,215.79,118.17ZM109.37,214l10.47-52.38a8,8,0,0,0-5-9.06L62,132.71l84.62-90.66L136.16,94.43a8,8,0,0,0,5,9.06l52.8,19.8Z"
