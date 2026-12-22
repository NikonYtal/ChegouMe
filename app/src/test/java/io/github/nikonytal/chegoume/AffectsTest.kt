package io.github.nikonytal.chegoume

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Con los avisos que Vitrasa tenía publicados el 19-12-2026. */
class AffectsTest {
    private val notices = javaClass.getResource("/vitrasa_avisos.txt")!!.readText().split('\u0001')
        .mapIndexed { i, s -> Notice("v$i", NoticeKind.Bus, s.substringBefore('\u0002'), "", s.substringAfter('\u0002'), "Vitrasa") }
    private val heads = mapOf(
        "6" to listOf("BEADE - PIZARRO por J. FUENTE", "BEADE por JENARO FTE.", "H. A. CUNQUEIRO por J. FUENTE"),
        "25" to listOf("CABRAL - CAEIRO", "PIZARRO 7"), "16" to listOf("ESTACION TREN (GUIXAR)", "HISPANIDAD - COIA"),
        "24" to listOf("ESTACION TREN", "J. FUENTE - POULO"), "9B" to listOf("GARCIA BARBON", "RABADEIRA por RINXELA"),
        "H1" to listOf("AREAL", "HOSPITAL ALVARO CUNQUEIRO"), "11" to listOf("CABRAL por STA MARINA", "SAN MIGUEL por FLORIDA"),
        "12A" to listOf("HOSPITAL MEIXOEIRO", "MUIÑOS"), "17" to listOf("MATAMÁ", "RÍOS - A GUÍA"), "5B" to listOf("NAVIA por CASTELAO", "S. BADIA - TVA DE VIGO"),
        "C1" to listOf("PRAZA AMÉRICA"), "10" to listOf("TEIS"), "15C" to listOf("UNIVERSIDADE"), "A" to listOf("UNIVERSIDADE"), "7" to listOf("ZAMANS"),
    )
    private fun of(line: String, head: String) = notices.mapNotNull { Affects.detour(it, line, head, heads[line]!!) }

    @Test fun detours() {
        for ((l, hs) in heads) for (h in hs) println("$l $h -> ${of(l, h)}")
        assertEquals(1, of("6", "BEADE - PIZARRO por J. FUENTE").size); assertTrue(of("6", "BEADE por JENARO FTE.").isEmpty())
        assertEquals(1, of("25", "CABRAL - CAEIRO").size); assertTrue(of("25", "PIZARRO 7").isEmpty())
        assertTrue("Padre Seixas" in of("16", "ESTACION TREN (GUIXAR)").single()); assertTrue(of("16", "HISPANIDAD - COIA").isEmpty())
        assertEquals(1, of("11", "SAN MIGUEL por FLORIDA").size); assertEquals(1, of("11", "CABRAL por STA MARINA").size)
        assertEquals(1, of("24", "J. FUENTE - POULO").size)
        for (l in listOf("C1", "10", "15C", "A", "7", "17", "5B")) for (h in heads[l]!!) assertTrue(l, of(l, h).isEmpty())
    }

    @Test fun deadStops() {
        val names = mapOf(14376 to "Rúa da Pateira 20", 14140 to "Avda. de E. Martínez Garrido 30", 3060 to "Rúa da Ceboleira 30", 120 to "Avda. do Alcalde Lavadores 8",
            8140 to "Rúa de Severino Cobas 14", 3070 to "Rúa da Ceboleira 49", 14139 to "Avda. de E. Martínez Garrido 27", 140 to "Avda. do Alcalde Lavadores 29",
            14377 to "Rúa da Pateira 5", 160 to "Avda. do Alcalde Lavadores 67", 14245 to "Avda. de García Barbón 43", 6370 to "Rúa de Pablo Iglesias (Río)",
            6360 to "Rúa de Pablo Iglesias (Colexio)", 6380 to "Rúa de Pablo Iglesias 2", 14175 to "Rúa do Padre Seixas 32", 3090 to "Avda. de Cesáreo Vázquez 182")
        val dead = notices.flatMap { Affects.deadStops(it, names) }
        println(dead)
        assertEquals(setOf(14376, 3060, 120, 8140, 3070, 140, 160, 14245, 6370, 6360), dead.map { it.id }.toSet())
        assertEquals("25", dead.first { it.id == 120 }.line); assertEquals("6", dead.first { it.id == 140 }.line); assertNull(dead.first { it.id == 14245 }.line)
    }

    /** Recorrido recto hacia el este por la "Rúa Larga". */
    private val route = RoutePattern("99", "X", listOf(Triple(42.23, -8.75, 0), Triple(42.23, -8.70, 4122)), listOf(1 to 0, 2 to 1000, 3 to 2000, 4 to 3000))
    private val names = mapOf(1 to "Rúa Larga 1", 2 to "Rúa Larga 20", 3 to "Rúa Larga 40", 4 to "Rúa Nova 3")
    private fun at(m: Int, kind: NoticeKind, place: String, source: String, stop: Int = 2000, min: Int = 5) =
        Affects.onRoute(route, stop, min, listOf(Notice("n", kind, "Aviso", place, "", source, 42.2301, -8.75 + m * 0.05 / 4122, 1, 0)), names, 10_000)

    @Test fun places() {
        assertEquals("Puede desviarse", at(2300, NoticeKind.Closed, "Rúa Larga 50", "Concello de Vigo").single().title)
        assertTrue(at(2300, NoticeKind.Closed, "Rúa do Lado 3", "Concello de Vigo").isEmpty())          // la calle de al lado
        assertTrue(at(2300, NoticeKind.Closed, "Rúa Larga 50, por Morcego", "Concello de Vigo").isEmpty())
        assertEquals("Puede retrasarse", at(2500, NoticeKind.Accident, "VG-20, km 4,6, hacia el sureste", "DGT").single().title)
        assertTrue(at(2500, NoticeKind.Accident, "VG-20, km 4,6, hacia el norte", "DGT").isEmpty())       // un puente que cruza
        assertTrue(at(2500, NoticeKind.Accident, "VG-20, km 4,6, hacia el oeste", "DGT").isEmpty())       // el otro sentido
        assertTrue(at(100, NoticeKind.Accident, "VG-20, hacia el este", "DGT", stop = 3000, min = 2).isEmpty())   // ya lo ha pasado
        assertNotNull(at(1500, NoticeKind.Accident, "VG-20, hacia el este", "DGT").single())
    }
}
