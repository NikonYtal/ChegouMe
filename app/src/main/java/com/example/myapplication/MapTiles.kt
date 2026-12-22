package com.example.myapplication

import android.content.Context
import okhttp3.Dispatcher
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.maplibre.android.module.http.HttpRequestUtil
import java.io.IOException

private const val HOST = "tiles.openfreemap.org"

/**
 * De dónde sale el mapa: si la tesela (o las letras) va dentro de la app (assets/mapa: Vigo, ver tools/build_offline_map.py)
 * se sirve de ahí, sin internet; si no, se descarga de OpenFreeMap. MapLibre guarda lo descargado en su caché.
 */
private class MapTiles(private val context: Context) : Interceptor {
    @Volatile private var planet: String? = null   // dirección del mapa mundial; cambia con cada versión que publica OpenFreeMap

    override fun intercept(chain: Interceptor.Chain): Response {
        val req = chain.request()
        if (req.url.host != HOST) return chain.proceed(req)
        val seg = req.url.pathSegments
        val tile = seg.size == 5 && seg[0] == "planet" && seg[1].startsWith("app")   // "app", "app1"... (ver StopMap)
        val asset = when {
            tile -> "mapa/t/${seg[2]}/${seg[3]}/${seg[4]}"
            seg.size == 3 && seg[0] == "fonts" -> "mapa/letras/${seg[1]}/${seg[2]}"
            else -> null
        }
        if (asset != null) {
            val bytes = try { context.assets.open(asset).use { it.readBytes() } } catch (e: IOException) { null }
            if (bytes != null) return Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .header("Cache-Control", "max-age=86400")
                .body(bytes.toResponseBody("application/x-protobuf".toMediaType())).build()
        }
        if (!tile) return chain.proceed(req)
        try {
            val url = planetUrl(chain).replace("{z}", seg[2]).replace("{x}", seg[3]).replace("{y}", seg[4].removeSuffix(".pbf"))
            return chain.proceed(req.newBuilder().url(url.toHttpUrl()).build())
        } catch (e: IOException) {
            if (!chain.call().isCanceled()) missed = true
            throw e
        }
    }

    private fun planetUrl(chain: Interceptor.Chain): String = planet ?: synchronized(this) {
        planet ?: chain.proceed(Request.Builder().url("https://$HOST/planet").build()).use { r ->
            if (!r.isSuccessful) throw IOException("OpenFreeMap ${r.code}")
            try {
                org.json.JSONObject(r.body!!.string()).getJSONArray("tiles").getString(0)
            } catch (e: org.json.JSONException) { throw IOException(e) }
        }.also { planet = it }
    }
}

private var installed = false

/** Alguna tesela no se pudo descargar (MapLibre no la vuelve a pedir por su cuenta). */
@Volatile private var missed = false

/** Sube cuando vuelve internet y faltaban trozos de mapa: StopMap lo vuelve a cargar. */
val mapReload = androidx.compose.runtime.mutableIntStateOf(0)

/** Hay que llamarlo antes de crear el mapa. */
fun installMapTiles(context: Context) {
    if (installed) return
    installed = true
    // Sin internet MapLibre ni siquiera pide las teselas, y las de Vigo las tenemos aquí: que pida siempre
    org.maplibre.android.MapLibre.setConnected(true)
    val main = android.os.Handler(android.os.Looper.getMainLooper())
    val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
    try {
        cm.registerDefaultNetworkCallback(object : android.net.ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: android.net.Network) {
                main.postDelayed({ if (missed) { missed = false; mapReload.intValue++ } }, 2000)
            }
        })
    } catch (e: RuntimeException) { /* sin avisos de red: lo que falte se pide al mover el mapa */ }
    HttpRequestUtil.setOkHttpClient(
        OkHttpClient.Builder().dispatcher(Dispatcher().apply { maxRequestsPerHost = 20 })
            .addInterceptor(MapTiles(context.applicationContext)).build(),
    )
}
