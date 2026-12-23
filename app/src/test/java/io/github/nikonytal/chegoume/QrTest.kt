package io.github.nikonytal.chegoume

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QrTest {
    @Test fun vitrasaCodes() {
        assertEquals(8480, stopIdFromQr("https://infobus.vitrasa.es:8002/Default.aspx?parada=8480"))
        assertEquals(14264, stopIdFromQr("http://infobus.vitrasa.es:8002/Default.aspx?parada=14264\n"))
        assertEquals(8480, stopIdFromQr("HTTP://INFOBUS.VITRASA.ES:8002/DEFAULT.ASPX?PARADA=08480&x=1"))
        assertEquals(8820, stopIdFromQr("8820"))
    }

    @Test fun otherCodes() {
        for (t in listOf("", "hola", "https://example.com/?parada=8480", "https://vitrasa.es.example.com/?parada=8480",
            "https://vitrasa.es@example.com/?parada=8480", "https://infobus.vitrasa.es:8002/Default.aspx", "WIFI:S:casa;;", "123456789012")) assertNull(t, stopIdFromQr(t))
    }

    private fun photo(text: String, size: Double, turn: Double, tilt: Double, invert: Boolean = false): ByteArray {
        val m = com.google.zxing.qrcode.encoder.Encoder.encode(text, com.google.zxing.qrcode.decoder.ErrorCorrectionLevel.M).matrix
        val n = m.width; val side = 720; val rnd = java.util.Random(7)
        val c = Math.cos(Math.toRadians(turn)); val s = Math.sin(Math.toRadians(turn))
        fun ink(px: Double, py: Double): Double {
            val x = px - side / 2; val y = py - side / 2
            val w = 1 + tilt * y / side
            val u = (c * x + s * y) / w / size + 0.5; val v = (-s * x + c * y) / w / size + 0.5
            val i = Math.floor(u * n).toInt(); val j = Math.floor(v * n).toInt()
            val dark = i in 0 until n && j in 0 until n && m.get(i, j).toInt() == 1
            return if (dark != invert) 45.0 else 205.0
        }
        return ByteArray(side * side) { k ->
            val x = k % side; val y = k / side
            var sum = 0.0
            for (dy in -1..1) for (dx in -1..1) sum += ink(x + dx * 1.2, y + dy * 1.2)
            (sum / 9 * (0.55 + 0.45 * x / side) + rnd.nextGaussian() * 7).coerceIn(0.0, 255.0).toInt().toByte()
        }
    }

    @Test fun readsPhotos() {
        val url = "https://infobus.vitrasa.es:8002/Default.aspx?parada=8480"
        for (size in listOf(200.0, 330.0, 440.0)) for (turn in listOf(0.0, 17.0, 90.0, 200.0)) for (tilt in listOf(0.0, 0.3))
            assertEquals("tamaño $size giro $turn inclinación $tilt", url, readQr(photo(url, size, turn, tilt), 720))
        assertEquals(url, readQr(photo(url, 330.0, 5.0, 0.1, invert = true), 720))
        assertNull(readQr(ByteArray(720 * 720) { (it * 31 % 251).toByte() }, 720))
    }
}
