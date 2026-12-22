package com.example.myapplication

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.math.tanh

private const val MAX_SPEED = 13.9      // 50 km/h: nunca va más rápido, por lejos que esté de donde debería
private const val CATCH_UP = 6.0        // lo más que se añade a su ritmo para recuperar (m/s)
private const val ACCEL = 1.8
private const val BRAKE = 6.0
private const val MIN_DWELL_S = 3.0     // parado en la parada como mínimo, aunque ya no salga en la lista
private const val LEAVE_M = 200.0       // cuando deja de salir en la lista, avanza esto y se desvanece
private const val FADE_M = 110.0
private const val FIX_LIFE_S = 75.0

/** Segundos que faltan cuando solo se sabe el minuto que pone, sin haberlo visto cambiar. */
fun firstGuess(m: Int) = if (m == 0) 12.0 else m * 60.0 - 18

/** Dónde está de verdad un bus: en [d] en el momento [t], ya pasada la parada de [lo] y sin llegar aún a la de [hi] (metros). */
class BusFix(val d: Double, val t: Double, val v: Double, val lo: Double, val hi: Double, val hiMin: Int, val seen: Double)

/**
 * Un bus en el mapa: nunca salta, siempre va de donde está a donde debería estar.
 * Medido con buses reales: cuando Vitrasa pone "1" suele quedar menos de un minuto, y muchas veces pasa de "1" a desaparecer.
 */
class MovingBus(var d: Double, var v: Double, announced: Int, now: Double) {
    enum class Phase { Driving, Arriving, Stopped, Leaving }
    var phase = Phase.Driving; private set
    var announced = announced; private set
    var listed = true                          // sigue saliendo en la lista de la parada
    var braking = false; private set
    var alpha = 1.0; private set
    var fix: BusFix? = null
    var departAt: Double? = null               // aún en cabecera: cuándo sale
    var visible = true                         // false mientras se busca por primera vez dónde está
    private var since = now                    // cuándo cambió el minuto anunciado
    private var rem0 = firstGuess(announced)   // segundos que faltaban entonces
    private var phaseSince = now
    private var leaveFrom = 0.0

    fun announce(m: Int, now: Double, lag: Double) {
        if (m == announced) return
        rem0 = if (m == announced - 1) m * 60.0 + (if (m == 1) 0 else 20) - lag else firstGuess(m)
        announced = m; since = now
    }
    fun enter(p: Phase, now: Double) { if (p != phase) { phase = p; phaseSince = now; if (p == Phase.Leaving) leaveFrom = d } }

    /** Sigue en cabecera sin haber salido. */
    fun waiting(now: Double) = d < 1 && departAt?.let { now < it } == true

    /** Segundos que le quedan: baja con el reloj, pero mientras se anuncie el mismo minuto no puede faltar menos que eso. */
    fun remaining(now: Double): Double {
        if (phase != Phase.Driving) return 0.0
        val floor = if (announced <= 1) 10.0 else (announced - 1) * 60.0
        val x = (rem0 - floor).coerceAtLeast(1.0)
        val rest = x * 0.25                    // al final del margen, afloja poco a poco
        val e = now - since
        return if (e < x - rest) rem0 - e else floor + rest * exp(-(e - (x - rest)) / rest)
    }

    /** Metro del recorrido en el que debería estar. */
    fun target(now: Double, stopAt: Double, cruise: Double): Double {
        departAt?.let { if (now < it) return 0.0 }
        val f = fix
        val byTime = (stopAt - remaining(now) * cruise).coerceAtLeast(0.0)
        if (f != null && now - f.seen < FIX_LIFE_S) {
            val seen = min(f.d + f.v * (now - f.t), f.hi - 6).coerceAtLeast(min(f.lo, f.hi - 6))
            // Con 1 o 2 minutos manda lo que pone la parada: tiene que verse cerca
            return when (announced) { 1 -> maxOf(seen, byTime); 2 -> maxOf(seen, stopAt - remaining(now) * cruise * 1.3); else -> seen }
        }
        return byTime
    }

    fun place(now: Double, stopAt: Double, cruise: Double) { d = target(now, stopAt, cruise); v = if (d > 0) cruise else 0.0 }

    /** Avanza [dt] segundos. Devuelve false cuando ya se ha ido. */
    fun step(now: Double, dt: Double, stopAt: Double, end: Double, cruise: Double): Boolean {
        val left = (stopAt - d).coerceAtLeast(0.0)
        val want = when (phase) {
            Phase.Driving -> {
                // Su ritmo es lo que le falta entre el tiempo que le queda: nunca es cero, así que no se queda clavado
                // aunque no haya datos nuevos. Las correcciones se reparten: detrás acelera algo, por delante afloja.
                val pace = (left / remaining(now).coerceAtLeast(8.0)).coerceIn(0.0, 11.0)
                val gap = target(now, stopAt, cruise) - d
                val w = if (gap >= 0) pace + CATCH_UP * tanh(gap / 120) else pace * (1 + gap / 250).coerceAtLeast(0.4)
                if (waiting(now)) 0.0 else min(w, sqrt(2 * BRAKE * left))
            }
            // Si ya no sale en la lista es que ha pasado: llega a toda prisa
            Phase.Arriving -> min(if (listed) 5 + left / 16 else 8 + left / 7, sqrt(2 * BRAKE * 0.5 * left) + 0.25)
            Phase.Stopped -> 0.0
            Phase.Leaving -> 14.0
        }.coerceIn(0.0, MAX_SPEED)
        val dv = (want - v).coerceIn(-BRAKE * 1.6 * dt, (if (phase == Phase.Leaving) 2.5 else ACCEL) * dt)
        braking = phase == Phase.Stopped || (dv / dt < -1.2 && v > 0.5)
        v = (v + dv).coerceAtLeast(0.0)
        d = min(d + v * dt, if (phase == Phase.Leaving) end else stopAt)
        when (phase) {
            Phase.Arriving -> if (stopAt - d < 0.4) { d = stopAt; v = 0.0; enter(Phase.Stopped, now) }
            Phase.Stopped -> if (!listed && now - phaseSince > MIN_DWELL_S) enter(Phase.Leaving, now)
            Phase.Leaving -> {
                val room = min(LEAVE_M, end - leaveFrom)
                alpha = if (room < 40) 1 - (now - phaseSince) / 2 else ((leaveFrom + room - d) / min(FADE_M, room)).coerceIn(0.0, 1.0)
                if (alpha <= 0.02) return false
            }
            else -> {}
        }
        return true
    }
}

/** Los buses de una línea acercándose a una parada, a partir de los minutos que anuncia Vitrasa. */
class BusFleet(val stopAt: Double, private val end: Double, var cruise: Double) {
    val buses = ArrayList<MovingBus>()         // del más cercano a la parada al más lejano
    val driving get() = buses.filter { it.phase == MovingBus.Phase.Driving }

    /**
     * [minutes] viene ordenado. Vitrasa no identifica los buses: se emparejan por orden, viendo cuántos han llegado ya.
     * [lag]: segundos que pueden llevar cambiados los minutos; [hidden]: los buses nuevos no se ven hasta localizarlos.
     */
    fun update(minutes: List<Int>, now: Double, lag: Double = 0.0, hidden: Boolean = false) {
        val active = buses.filter { it.listed }   // los que ya no salían no vuelven a contar
        val pred = active.map { if (it.phase == MovingBus.Phase.Driving) it.announced.toDouble() else 0.0 }   // lo último anunciado
        val gone = (0..active.size).minByOrNull { k ->
            pred.take(k).sumOf { it + 0.3 } + (k until active.size).sumOf { i -> minutes.getOrNull(i - k)?.let { abs(pred[i] - it) } ?: (pred[i] + 0.3) }
        } ?: 0
        for ((i, b) in active.withIndex()) {
            val m = if (i < gone) null else minutes.getOrNull(i - gone)
            b.listed = m != null
            when {
                b.phase != MovingBus.Phase.Driving -> {}                       // ya está llegando o parado
                m == null -> if (pred[i] <= 2) b.enter(MovingBus.Phase.Arriving, now) else buses.remove(b)
                m == 0 -> b.enter(MovingBus.Phase.Arriving, now)
                else -> b.announce(m, now, lag)
            }
        }
        for (m in minutes.drop((active.size - gone).coerceAtLeast(0))) {
            val b = MovingBus(0.0, 0.0, m, now)
            b.place(now, stopAt, cruise)
            if (m == 0) b.enter(MovingBus.Phase.Arriving, now) else b.visible = !hidden
            buses.add(b)
        }
    }

    fun step(now: Double, dt: Double) { buses.removeAll { !it.step(now, dt, stopAt, end, cruise) } }
}
