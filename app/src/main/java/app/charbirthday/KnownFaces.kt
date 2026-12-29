package app.charbirthday

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import java.io.DataInputStream
import java.io.InputStream
import kotlin.math.abs

/** Game pictures whose face no search finds (masks, helmets, hidden eyes), marked by hand. They are recognised by their colours on a grid of 16 x 16. */
class KnownFaces(source: InputStream) {
    private class Entry(val ratio: Float, val spot: Spot, val look: ByteArray)

    private val all = DataInputStream(source.buffered()).use { s ->
        List(s.readInt()) { Entry(s.readFloat(), Spot(s.readFloat(), s.readFloat(), s.readFloat()), ByteArray(SIZE).also { s.readFully(it) }) }
    }

    fun find(picture: Bitmap): Spot? {
        val ratio = picture.width / picture.height.toFloat()
        val near = all.filter { abs(it.ratio / ratio - 1) < 0.02f }.ifEmpty { return null }
        val look = look(picture)
        return near.map { it to far(it.look, look) }.minBy { it.second }.takeIf { it.second < LIMIT }?.first?.spot
    }

    companion object {
        private const val N = 16
        const val SIZE = N * N * 3
        const val LIMIT = 2.5f

        /** Mean difference of two looks, 0 to 255. */
        fun far(a: ByteArray, b: ByteArray) = a.indices.sumOf { abs((a[it].toInt() and 255) - (b[it].toInt() and 255)) } / SIZE.toFloat()

        fun look(picture: Bitmap): ByteArray {
            val fine = N * 8
            val b = Bitmap.createBitmap(fine, fine, Bitmap.Config.ARGB_8888)
            var p = picture
            while (minOf(p.width, p.height) >= fine * 2) p = Bitmap.createScaledBitmap(p, p.width / 2, p.height / 2, true)
            Canvas(b).apply { drawColor(0xFF808080.toInt()); drawBitmap(p, null, RectF(0f, 0f, fine.toFloat(), fine.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG)) }
            val px = IntArray(fine * fine).also { b.getPixels(it, 0, fine, 0, 0, fine, fine) }
            val sum = IntArray(SIZE)
            for (y in 0 until fine) for (x in 0 until fine) {
                val c = px[y * fine + x]; val at = (y / 8 * N + x / 8) * 3
                sum[at] += c shr 16 and 255; sum[at + 1] += c shr 8 and 255; sum[at + 2] += c and 255
            }
            return ByteArray(SIZE) { (sum[it] / 64).toByte() }
        }
    }
}