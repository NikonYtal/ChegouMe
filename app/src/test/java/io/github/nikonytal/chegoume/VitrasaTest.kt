package io.github.nikonytal.chegoume

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VitrasaTest {
    private val page = javaClass.getResource("/vitrasa_parada.html")!!.readText()
    private fun read(html: String) = parseVitrasa(html) { t -> Regex("&#(\\d+);").replace(t) { it.groupValues[1].toInt().toChar().toString() } }

    @Test fun realPage() = assertEquals(
        listOf(
            Bus("4C", "Gregorio Espino por Urzáiz", 0), Bus("C1", "Praza América", 2), Bus("7", "Sobreira por Camelias", 3),
            Bus("C1", "Praza América", 18), Bus("A", "Peinador - Aeroporto", 29),
        ),
        read(page),
    )

    @Test fun noBusesIsNotAnError() = assertEquals(emptyList<Bus>(), read("<span>8820</span><span>Hora: 03:10</span>"))

    @Test fun anotherPageIsAnError() = assertNull(read("<h1>Servicio no disponible</h1>"))
}
