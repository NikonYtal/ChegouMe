package io.github.nikonytal.chegoume

import com.google.zxing.Binarizer
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader

private val HINTS = mapOf(DecodeHintType.TRY_HARDER to true, DecodeHintType.CHARACTER_SET to "UTF-8")

fun readQr(luma: ByteArray, side: Int): String? {
    val full = gray(luma, side)
    decode(HybridBinarizer(full))?.let { return it }
    decode(GlobalHistogramBinarizer(full))?.let { return it }
    val small = gray(halve(luma, side), side / 2)
    decode(HybridBinarizer(small))?.let { return it }
    decode(HybridBinarizer(gray(soften(luma, side), side)))?.let { return it }
    return decode(HybridBinarizer(small.invert()))
}

private fun gray(l: ByteArray, n: Int): LuminanceSource = PlanarYUVLuminanceSource(l, n, n, 0, 0, n, n, false)

private fun decode(b: Binarizer): String? = try { QRCodeReader().decode(BinaryBitmap(b), HINTS).text } catch (e: ReaderException) { null }

private fun halve(l: ByteArray, n: Int): ByteArray {
    val h = n / 2
    fun at(k: Int) = l[k].toInt() and 255
    return ByteArray(h * h) { i ->
        val k = i / h * 2 * n + i % h * 2
        ((at(k) + at(k + 1) + at(k + n) + at(k + n + 1)) / 4).toByte()
    }
}

private fun soften(l: ByteArray, n: Int): ByteArray {
    val out = l.copyOf()
    for (y in 1 until n - 1) for (x in 1 until n - 1) {
        var sum = 0
        for (dy in -1..1) { val k = (y + dy) * n + x; sum += (l[k - 1].toInt() and 255) + (l[k].toInt() and 255) + (l[k + 1].toInt() and 255) }
        out[y * n + x] = (sum / 9).toByte()
    }
    return out
}
