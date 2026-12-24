package io.github.nikonytal.chegoume

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.math.tanh

private const val MAX_SPEED = 13.9
private const val CATCH_UP = 6.0
private const val ACCEL = 1.8
private const val BRAKE = 6.0
private const val MIN_DWELL_S = 3.0
private const val LEAVE_M = 200.0
private const val FADE_M = 110.0
private const val FIX_LIFE_S = 75.0
private const val NEW_BUS_MIN = 8

fun firstGuess(m: Int) = if (m == 0) 12.0 else m * 60.0 - 18

class BusFix(val d: Double, val t: Double, val v: Double, val lo: Double, val hi: Double, val hiMin: Int, val seen: Double)

class MovingBus(var d: Double, var v: Double, announced: Int, now: Double) {
    enum class Phase { Driving, Arriving, Stopped, Leaving }
    var phase = Phase.Driving; private set
    var announced = announced; private set
    var listed = true
    var braking = false; private set
    var alpha = 1.0; private set
    var fix: BusFix? = null
    var departAt: Double? = null
    var visible = true
    var missed = false
    private var since = now
    private var rem0 = firstGuess(announced)
    private var phaseSince = now
    private var leaveFrom = 0.0

    fun announce(m: Int, now: Double, lag: Double) {
        if (m == announced) return
        rem0 = if (m == announced - 1) m * 60.0 + (if (m == 1) 0 else 20) - lag else firstGuess(m)
        announced = m; since = now
    }
    fun enter(p: Phase, now: Double) { if (p != phase) { phase = p; phaseSince = now; if (p == Phase.Leaving) leaveFrom = d } }

    fun waiting(now: Double) = d < 1 && departAt?.let { now < it } == true

    fun remaining(now: Double): Double {
        if (phase != Phase.Driving) return 0.0
        val floor = if (announced <= 1) 10.0 else (announced - 1) * 60.0
        val x = (rem0 - floor).coerceAtLeast(1.0)
        val rest = x * 0.25
        val e = now - since
        return if (e < x - rest) rem0 - e else floor + rest * exp(-(e - (x - rest)) / rest)
    }

    fun target(now: Double, stopAt: Double, cruise: Double): Double {
        departAt?.let { if (now < it) return 0.0 }
        val f = fix
        val byTime = (stopAt - remaining(now) * cruise).coerceAtLeast(0.0)
        if (f != null && now - f.seen < FIX_LIFE_S) {
            val seen = min(f.d + f.v * (now - f.t), f.hi - 6).coerceAtLeast(min(f.lo, f.hi - 6))
            return when (announced) { 1 -> maxOf(seen, byTime); 2 -> maxOf(seen, stopAt - remaining(now) * cruise * 1.3); else -> seen }
        }
        return byTime
    }

    fun place(now: Double, stopAt: Double, cruise: Double) { d = target(now, stopAt, cruise); v = if (d > 0) cruise else 0.0 }

    fun step(now: Double, dt: Double, stopAt: Double, end: Double, cruise: Double): Boolean {
        val left = (stopAt - d).coerceAtLeast(0.0)
        val want = when (phase) {
            Phase.Driving -> {
                val pace = (left / remaining(now).coerceAtLeast(8.0)).coerceIn(0.0, 11.0)
                val gap = target(now, stopAt, cruise) - d
                val w = if (gap >= 0) pace + CATCH_UP * tanh(gap / 120) else pace * (1 + gap / 250).coerceAtLeast(0.4)
                if (waiting(now)) 0.0 else min(w, sqrt(2 * BRAKE * left))
            }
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

class BusFleet(val stopAt: Double, private val end: Double, var cruise: Double) {
    val buses = ArrayList<MovingBus>()
    val driving get() = buses.filter { it.phase == MovingBus.Phase.Driving }

    fun update(minutes: List<Int>, now: Double, lag: Double = 0.0, hidden: Boolean = false) {
        val active = buses.filter { it.listed }
        val pred = active.map { if (it.phase == MovingBus.Phase.Driving) it.announced.toDouble() else 0.0 }
        val gone = (0..active.size).minByOrNull { k ->
            pred.take(k).sumOf { it + 0.3 } + (k until active.size).sumOf { i -> minutes.getOrNull(i - k)?.let { abs(pred[i] - it) } ?: (pred[i] + 0.3) } +
                minutes.drop(active.size - k).sumOf { (NEW_BUS_MIN - it).coerceAtLeast(0).toDouble() }
        } ?: 0
        for ((i, b) in active.withIndex()) {
            val m = if (i < gone) null else minutes.getOrNull(i - gone)
            val late = m == null && b.phase == MovingBus.Phase.Driving && !b.missed
            b.missed = late
            b.listed = m != null || late
            when {
                late -> {}
                m != null && m >= 2 && b.phase != MovingBus.Phase.Leaving && m - pred[i] >= 2 && pred[i] <= 1 -> {
                    val again = MovingBus(0.0, 0.0, m, now)
                    again.place(now, stopAt, cruise); again.visible = !hidden
                    buses[buses.indexOf(b)] = again
                }
                b.phase != MovingBus.Phase.Driving -> {}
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
