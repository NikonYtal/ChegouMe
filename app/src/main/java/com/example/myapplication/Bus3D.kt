package com.example.myapplication

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.app.ActivityManager
import android.content.Context
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Autobús "en 3D" dibujado como prisma en perspectiva: un sprite por orientación (36 pasos de 10°). */
const val BUS_HEADINGS = 36

private const val TILT = 0.55f
private const val BUS_L = 50f
private const val BUS_W = 20f
private const val BUS_H = 15f
private const val BUS_LIFT = 4f

private class Pt(val x: Float, val y: Float)

fun busSprite(bucket: Int, density: Float, braking: Boolean = false): Bitmap {
    val size = (84 * density).toInt()
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val k = density * 0.95f
    val cx = size / 2f
    val cy = size / 2f + 6 * density
    // El bucket es el rumbo que se ve en pantalla; como el suelo está comprimido en vertical (TILT), se corrige para que el bus quede alineado con la línea
    val screenAng = (bucket * 2 * PI / BUS_HEADINGS).toFloat()
    val hd = atan2(sin(screenAng) / TILT, cos(screenAng))
    val p = Paint(Paint.ANTI_ALIAS_FLAG)

    fun proj(x: Float, y: Float, z: Float) = Pt(cx + x * k, cy + y * k * TILT - z * k * 0.9f)
    fun world(u: Float, v: Float) = Pt(u * cos(hd) - v * sin(hd), u * sin(hd) + v * cos(hd))
    fun quad(a: Pt, b: Pt, d: Pt, e: Pt, color: Int) {
        val path = Path(); path.moveTo(a.x, a.y); path.lineTo(b.x, b.y); path.lineTo(d.x, d.y); path.lineTo(e.x, e.y); path.close()
        p.color = color; c.drawPath(path, p)
    }
    fun shade(color: Int, f: Float) = Color.rgb(min(255, (Color.red(color) * f).toInt()), min(255, (Color.green(color) * f).toInt()), min(255, (Color.blue(color) * f).toInt()))

    fun box(ox: Float, oy: Float, w: Float, l: Float, h: Float, lift: Float, color: Int, bus: Boolean, shadow: Boolean) {
        val loc = arrayOf(floatArrayOf(l / 2, -w / 2), floatArrayOf(l / 2, w / 2), floatArrayOf(-l / 2, w / 2), floatArrayOf(-l / 2, -w / 2))
        fun pt(i: Int, t: Float, z: Float): Pt {
            val a = loc[i]; val b = loc[(i + 1) % 4]
            val w2 = world(a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t)
            return proj(ox + w2.x, oy + w2.y, z + lift)
        }
        if (shadow) {
            val s = loc.map { val q = world(it[0], it[1]); proj(ox + q.x + 6, oy + q.y + 6, 0f) }
            quad(s[0], s[1], s[2], s[3], Color.argb(70, 0, 0, 0))
        }
        val order = (0..3).sortedBy { pt(it, .5f, 0f).y }
        for (i in order) {
            val ang = hd + floatArrayOf(0f, (PI / 2).toFloat(), PI.toFloat(), (-PI / 2).toFloat())[i]
            val f = 0.8f + 0.2f * cos(ang + 2.2f)
            quad(pt(i, 0f, 0f), pt(i, 1f, 0f), pt(i, 1f, h), pt(i, 0f, h), shade(color, f))
            if (bus) {
                val dark = Color.rgb(29, 42, 58)
                when (i) {
                    1, 3 -> quad(pt(i, .08f, h * .5f), pt(i, .92f, h * .5f), pt(i, .92f, h * .84f), pt(i, .08f, h * .84f), dark)
                    0 -> {
                        quad(pt(i, .1f, h * .5f), pt(i, .9f, h * .5f), pt(i, .9f, h * .86f), pt(i, .1f, h * .86f), Color.rgb(36, 52, 71))
                        val lamp = Color.rgb(255, 233, 168)
                        quad(pt(i, .06f, h * .14f), pt(i, .24f, h * .14f), pt(i, .24f, h * .3f), pt(i, .06f, h * .3f), lamp)
                        quad(pt(i, .76f, h * .14f), pt(i, .94f, h * .14f), pt(i, .94f, h * .3f), pt(i, .76f, h * .3f), lamp)
                    }
                    2 -> {
                        quad(pt(i, .12f, h * .5f), pt(i, .88f, h * .5f), pt(i, .88f, h * .8f), pt(i, .12f, h * .8f), Color.rgb(36, 52, 71))
                        val tail = if (braking) Color.rgb(255, 30, 30) else Color.rgb(226, 75, 74)
                        if (braking) for (t in floatArrayOf(.14f, .86f)) {   // resplandor de las luces de freno
                            val q = pt(i, t, h * .22f)
                            p.shader = android.graphics.RadialGradient(q.x, q.y, 9 * k, Color.argb(210, 255, 40, 40), Color.argb(0, 255, 40, 40), android.graphics.Shader.TileMode.CLAMP)
                            c.drawCircle(q.x, q.y, 9 * k, p); p.shader = null
                        }
                        quad(pt(i, .06f, h * .14f), pt(i, .22f, h * .14f), pt(i, .22f, h * .3f), pt(i, .06f, h * .3f), tail)
                        quad(pt(i, .78f, h * .14f), pt(i, .94f, h * .14f), pt(i, .94f, h * .3f), pt(i, .78f, h * .3f), tail)
                    }
                }
            }
        }
        quad(pt(0, 0f, h), pt(1, 0f, h), pt(2, 0f, h), pt(3, 0f, h), shade(color, 1.12f))
    }

    val orange = Color.rgb(245, 124, 0)
    val tyre = Color.rgb(21, 24, 27)
    // Ruedas redondas, solo en el lado que mira a la cámara (las del lado oculto las tapa la carrocería)
    box(0f, 0f, BUS_W, BUS_L, BUS_H, BUS_LIFT, orange, true, true)
    val r = 4.6f
    for (v in floatArrayOf(-1f, 1f)) {
        if (world(0f, v).y <= 0.05f) continue
        for (u in floatArrayOf(-15f, 15f)) {
            for ((rad, col) in listOf(r to tyre, r * 0.45f to Color.rgb(120, 126, 132))) {
                val path = Path()
                for (s in 0 until 20) {
                    val phi = (2 * PI * s / 20).toFloat()
                    val w = world(u + rad * cos(phi), v * (BUS_W / 2 + 0.6f))
                    val q = proj(w.x, w.y, r + rad * sin(phi))
                    if (s == 0) path.moveTo(q.x, q.y) else path.lineTo(q.x, q.y)
                }
                path.close(); p.color = col; c.drawPath(path, p)
            }
        }
    }
    return bmp
}

/** Sube cada vez que cambia el modo de ahorro de batería: el mapa se reconfigura al momento. */
val liteVersion = androidx.compose.runtime.mutableIntStateOf(0)

/**
 * Modo ligero (bus sencillo en vez del 3D, sin buses moviéndose): según Ajustes → Ahorro de batería.
 * Automático: móvil de poca RAM (menos de ~2 GB) o ahorro de batería del sistema activado.
 */
fun isLowEndDevice(context: Context): Boolean {
    when (context.getSharedPreferences("ajustes", Context.MODE_PRIVATE).getString("ahorro", "Auto")) {
        "On" -> return true
        "Off" -> return false
    }
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    val mi = ActivityManager.MemoryInfo()
    am.getMemoryInfo(mi)
    val pm = context.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
    return am.isLowRamDevice || mi.totalMem < 1_750_000_000L || pm.isPowerSaveMode
}

/** Ahorro de batería puesto, en Ajustes o (en Automático) en el propio móvil. */
fun savingBattery(context: Context): Boolean = when (context.getSharedPreferences("ajustes", Context.MODE_PRIVATE).getString("ahorro", "Auto")) {
    "On" -> true
    "Off" -> false
    else -> (context.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager).isPowerSaveMode
}
