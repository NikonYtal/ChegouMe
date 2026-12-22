package com.example.myapplication

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.platform.LocalLifecycleOwner

/** Precisión (m) a partir de la cual damos la posición por buena. */
private const val GOOD_M = 35f
private const val SEARCH_MS = 20_000L

private fun ageSeconds(l: Location) = (SystemClock.elapsedRealtimeNanos() - l.elapsedRealtimeNanos).coerceAtLeast(0) / 1e9

/** Metros que puede estar equivocada: su margen de error más lo que has podido andar desde entonces. */
private fun errorMeters(l: Location) = (if (l.hasAccuracy()) l.accuracy.toDouble() else 500.0) + ageSeconds(l) * 1.4

private fun isGood(l: Location) = l.hasAccuracy() && l.accuracy <= GOOD_M && ageSeconds(l) < 15

/** Mejor posición conocida ahora mismo; la comparten el mapa, la lista y las rutas. */
private var best: Location? = null

private fun hasPermission(c: Context) =
    ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

/** Mejor posición ya conocida del móvil (la de menor error probable, no simplemente la última). */
@Suppress("MissingPermission")
private fun bestKnown(context: Context): Location? {
    val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    val known = lm.getProviders(true).mapNotNull { p -> try { lm.getLastKnownLocation(p) } catch (e: SecurityException) { null } }
    return (known + listOfNotNull(best)).minByOrNull { errorMeters(it) }?.also { best = it }
}

fun lastLocation(context: Context): Pair<Double, Double>? = bestKnown(context)?.let { it.latitude to it.longitude }

/**
 * Filtro de posiciones (Kalman sencillo): cada lectura pesa según su precisión, así el ruido del GPS
 * no hace saltar la flecha, y una lectura mala (antenas, rebotes entre edificios) casi no la mueve.
 * La incertidumbre crece con el tiempo según la velocidad, para seguirte bien también en el bus.
 */
private object Smoother {
    private var lat = 0.0; private var lon = 0.0; private var varM2 = -1.0; private var at = 0L
    private var lastGpsAt = 0L

    /** Devuelve la posición filtrada, o null si la lectura se descarta. */
    fun feed(l: Location): Location? {
        val now = l.elapsedRealtimeNanos
        val gps = l.provider == LocationManager.GPS_PROVIDER
        if (gps) lastGpsAt = now
        // Con GPS reciente, las posiciones de antenas o wifi no cuentan
        else if (lastGpsAt != 0L && now - lastGpsAt < 12_000_000_000L) return null
        val acc = (if (l.hasAccuracy()) l.accuracy.toDouble() else 150.0).coerceAtLeast(3.0)
        if (varM2 < 0 || now - at > 60_000_000_000L) { lat = l.latitude; lon = l.longitude; varM2 = acc * acc; at = now; return out(l) }
        val dt = (now - at) / 1e9
        if (dt < 0) return null                      // lectura más vieja que la que ya tenemos
        val speed = if (l.hasSpeed() && l.speed > 1f) l.speed.toDouble() else 2.0
        varM2 += dt * speed * speed
        // Lectura imposible (salto enorme con poca precisión): fuera
        val d = FloatArray(1); Location.distanceBetween(lat, lon, l.latitude, l.longitude, d)
        if (d[0] > 4 * kotlin.math.sqrt(varM2 + acc * acc) + 30 && acc > 20) return null
        val k = varM2 / (varM2 + acc * acc)
        lat += k * (l.latitude - lat); lon += k * (l.longitude - lon)
        varM2 *= (1 - k); at = now
        return out(l)
    }
    private fun out(src: Location) = Location(src).apply { latitude = lat; longitude = lon; accuracy = kotlin.math.sqrt(varM2).toFloat() }
}

/** Mientras se busca tu posición tras pulsar el botón, el mapa te sigue; se cancela si mueves el mapa con el dedo. */
private var followUntil = 0L
fun stopFollowing() { followUntil = 0L }

/**
 * Pide posiciones al GPS mientras la app está en pantalla. [onMove] recibe cada posición nueva y [onCenter], la que hay que centrar.
 * Devuelve la función del botón "Mi ubicación", que pide permiso a Android si hace falta.
 */
@Suppress("DEPRECATION")
@Composable
fun rememberLocate(onMove: (Pair<Double, Double>) -> Unit, onCenter: (Pair<Double, Double>, refine: Boolean) -> Unit): () -> Unit {
    val ctx = LocalContext.current
    val move by rememberUpdatedState(onMove)
    val center by rememberUpdatedState(onCenter)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var searches by remember { mutableIntStateOf(0) }

    val tracker = remember {
        object : LocationListener {
            val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            var sent: Location? = null

            @Suppress("MissingPermission")
            fun start() {
                stop()
                if (!hasPermission(ctx)) return
                for (p in lm.allProviders) if (p != LocationManager.PASSIVE_PROVIDER) {
                    try { lm.requestLocationUpdates(p, 2_000L, 0f, this, Looper.getMainLooper()) } catch (e: Exception) { }
                }
            }
            fun stop() = lm.removeUpdates(this)

            override fun onLocationChanged(raw: Location) {
                val l = Smoother.feed(raw) ?: return
                val old = best
                // Una posición de antenas o wifi no pisa a otra del GPS que sigue siendo más fiable
                if (old != null && errorMeters(l) > errorMeters(old) + 10) return
                best = l
                val following = SystemClock.elapsedRealtime() < followUntil
                val last = sent
                val moved = last == null || last.distanceTo(l) >= 1.5f
                if (moved) sent = l
                val p = l.latitude to l.longitude
                if (following) {
                    if (moved) center(p, true)
                    if (isGood(l)) stopFollowing()
                } else if (moved) move(p)
            }
            @Deprecated("Android 9 y anteriores lo exigen") override fun onStatusChanged(p: String?, s: Int, e: Bundle?) {}
            override fun onProviderEnabled(p: String) {}
            override fun onProviderDisabled(p: String) {}
        }
    }
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) tracker.start() else if (e == Lifecycle.Event.ON_PAUSE) tracker.stop()
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs); tracker.stop() }
    }
    LaunchedEffect(searches) {
        if (searches == 0) return@LaunchedEffect
        kotlinx.coroutines.delay(SEARCH_MS)
        if (best == null) Toast.makeText(ctx, "No se pudo obtener tu ubicación.", Toast.LENGTH_LONG).show()
    }

    fun fetch() {
        val lm = tracker.lm
        if (lm.getProviders(true).none { it != LocationManager.PASSIVE_PROVIDER }) {
            Toast.makeText(ctx, "Activa la ubicación del móvil.", Toast.LENGTH_LONG).show(); return
        }
        val l = bestKnown(ctx)
        if (l == null || !isGood(l)) {
            followUntil = SystemClock.elapsedRealtime() + SEARCH_MS
            tracker.start()   // pide una posición nueva ya, sin esperar al siguiente turno
            searches++
        }
        if (l != null) { tracker.sent = l; center(l.latitude to l.longitude, false) }
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.any { it }) fetch()
        else Toast.makeText(ctx, "Sin permiso de ubicación.", Toast.LENGTH_SHORT).show()
    }

    return {
        if (hasPermission(ctx)) fetch()
        else launcher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }
}
