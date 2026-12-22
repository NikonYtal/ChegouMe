package com.example.myapplication

import kotlin.math.abs

/**
 * Sitúa un bus de verdad. Con los minutos de una sola parada el error puede ser de cientos de metros, porque cada calle
 * va a su ritmo. Así que se pregunta a las paradas de antes: si en una ya no sale, la ha pasado; si en la siguiente le
 * queda 0 o 1 minuto, está justo antes. [query] devuelve los minutos de esta línea en una parada (null = sin datos).
 */
class BusLocator(stops: List<Pair<Int, Int>>, private val stopAt: Double, private val query: suspend (stopId: Int, upTo: Int) -> List<Int>?) {
    private val before = stops.filter { it.second < stopAt - 20 }

    /** [all]: minutos en la parada elegida de todos los buses; [k]: cuál buscamos. Devuelve true si lo ha situado. */
    suspend fun locate(bus: MovingBus, all: List<Int>, k: Int, cruise: Double, clock: () -> Double): Boolean {
        val mT = all[k]
        val old = bus.fix
        val guess = if (old != null) bus.target(clock(), stopAt, cruise) else stopAt - firstGuess(mT) * cruise
        var loI = if (old != null) before.indexOfLast { it.second <= old.lo + 0.5 } else -1
        var hiI = before.size; var hiM = mT
        var i = before.indexOfFirst { it.second > guess }.let { if (it < 0) before.size - 1 else it }.coerceAtLeast(loI + 1)
        var left = if (old == null) 6 else 3
        while (left-- > 0 && i in (loI + 1) until hiI) {
            val s = before[i]
            val there = query(s.first, mT) ?: return false
            val dist = (stopAt - s.second) / (cruise * 60)         // minutos de esa parada a la nuestra, más o menos
            // Cada bus que anuncia esa parada se asigna al que mejor cuadra en la nuestra
            val m = there.filter { e -> e <= mT && all.indices.minByOrNull { j -> abs(all[j] - e - dist) } == k && mT - e <= dist * 3 + 2 }
                .minByOrNull { abs(mT - it - dist) }
            if (m == null) { loI = i; i++ }
            else {
                hiI = i; hiM = m
                if (m <= 1 && loI == i - 1) break
                // Cuántas paradas atrás: las que recorrería en esos minutos
                val back = s.second - firstGuess(m) * cruise
                i = before.indexOfLast { it.second <= back }.coerceIn(loI + 1, i - 1 + if (loI + 1 > i - 1) 1 else 0)
            }
        }
        val now = clock()
        val hi = if (hiI < before.size) before[hiI].second.toDouble() else stopAt
        val lo = if (loI >= 0) before[loI].second.toDouble() else 0.0
        if (hiI == 0 && hiM > 0) {                                  // ni siquiera ha salido de cabecera
            bus.departAt = now + firstGuess(hiM); bus.fix = null
            return true
        }
        bus.departAt = null
        val v = if (mT - hiM >= 2) ((stopAt - hi) / ((mT - hiM) * 60.0)).coerceIn(2.0, 9.0) else cruise
        val sameHi = old != null && abs(old.hi - hi) < 1
        bus.fix = if (sameHi && old!!.hiMin == hiM) {
            // Nada nuevo salvo quizá otra parada pasada: sigue la cuenta que llevaba
            if (lo > old.lo + 1 && old.d + old.v * (now - old.t) < lo) BusFix(lo + 10, now, v, lo, hi, hiM, now)
            else BusFix(old.d, old.t, old.v, lo, hi, hiM, now)
        } else {
            val rem = if (sameHi && hiM == old!!.hiMin - 1) (if (hiM == 0) 22.0 else hiM * 60 + 13.0) else firstGuess(hiM)
            BusFix((hi - rem * v).coerceIn(lo, (hi - 6).coerceAtLeast(lo)), now, v, lo, hi, hiM, now)
        }
        return true
    }
}
