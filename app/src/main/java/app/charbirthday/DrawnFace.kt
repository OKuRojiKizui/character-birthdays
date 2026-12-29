package app.charbirthday

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import java.io.DataInputStream
import java.io.InputStream
import kotlin.math.abs

/** Where a face is, as fractions of the picture; [size] is its width as a fraction of the picture's short side, 0 if unknown. Not [sure]: too few signs of a face. [top]: how much of the picture above a cut-out figure is empty; 0 for a picture that fills its frame. */
data class Spot(val x: Float, val y: Float, val size: Float = 0f, val sure: Boolean = true, val top: Float = 0f) {
    /** A figure on a transparent ground. */
    val cutOut get() = top > 0
}

/**
 * Finds drawn faces with a trained cascade: lbpcascade_animeface, (C) 2011 nagadomi@nurs.or.jp, MIT License (see README).
 * A window of 24 x 24 dots slides over the picture at many sizes; each stage throws out most of what is no face.
 */
class DrawnFace(source: InputStream) {
    private class Stage(val limit: Float, val first: Int, val end: Int)

    private val stages: List<Stage>
    private val feature: IntArray
    private val masks: IntArray
    private val leaves: FloatArray
    private val rects: ByteArray

    init {
        val f = ArrayList<Int>(); val m = ArrayList<Int>(); val l = ArrayList<Float>()
        DataInputStream(source.buffered()).use { s ->
            stages = List(s.readInt()) {
                val limit = s.readFloat(); val first = f.size
                repeat(s.readInt()) { f += s.readInt(); repeat(8) { m += s.readInt() }; repeat(2) { l += s.readFloat() } }
                Stage(limit, first, f.size)
            }
            rects = ByteArray(s.readInt() * 4).also { s.readFully(it) }
        }
        feature = f.toIntArray(); masks = m.toIntArray(); leaves = l.toFloatArray()
    }

    private class Hit(val x: Float, val y: Float, val side: Float)

    /** Possible faces, the clearest first; [Spot.sure] when there are enough signs that it is one. Small things such as buttons need more. */
    fun find(picture: Bitmap): List<Spot> {
        val quick = look(picture, 480f, 0f).let(::groups).maxByOrNull { it.second }
        if (quick != null && quick.second >= CLEAR) return listOf(spot(picture, quick, true))
        return votes(picture).map { spot(picture, it, it.second >= ENOUGH) }.filter { it.sure || it.size >= 0.1f }
    }
    /** Looks at several sizes and with the picture turned, for heads held at a slant. A real face is found in most of them; a button or a pattern in few. */
    private fun votes(picture: Bitmap): List<Pair<Hit, Float>> =
        groups(LOOKS.flatMap { long -> TURNS.flatMap { look(picture, long, it) } }).sortedByDescending { it.second }

    private fun spot(p: Bitmap, g: Pair<Hit, Float>, sure: Boolean): Spot {
        val long = maxOf(p.width, p.height).toFloat()
        return Spot(g.first.x * long / p.width, g.first.y * long / p.height, g.first.side * long / minOf(p.width, p.height), sure)
    }

    /** Hits in the picture made [long] on its long side and turned; places and sizes as fractions of the long side. */
    private fun look(picture: Bitmap, long: Float, turn: Float): List<Hit> {
        val k = long / maxOf(picture.width, picture.height)
        val w = (picture.width * k).toInt().coerceAtLeast(1); val h = (picture.height * k).toInt().coerceAtLeast(1)
        val m = Matrix().apply { setScale(w / picture.width.toFloat(), h / picture.height.toFloat()); postRotate(turn, w / 2f, h / 2f) }
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(b).apply { drawColor(0xFF808080.toInt()); drawBitmap(picture, m, Paint(Paint.FILTER_BITMAP_FLAG)) }
        val back = Matrix().apply { setRotate(-turn, w / 2f, h / 2f) }
        return scan(b).mapNotNull { hit ->
            val at = floatArrayOf(hit.x, hit.y).also { back.mapPoints(it) }
            if (at[0] in 0f..w.toFloat() && at[1] in 0f..h.toFloat()) Hit(at[0] / long, at[1] / long, hit.side / long) else null
        }
    }
    private fun scan(base: Bitmap): List<Hit> {
        val out = ArrayList<Hit>()
        var f = 1f
        while (minOf(base.width, base.height) / f >= SIDE) {
            val w = (base.width / f).toInt(); val h = (base.height / f).toInt()
            val b = if (f == 1f) base else Bitmap.createScaledBitmap(base, w, h, true)
            val sum = sums(b, w, h)
            val step = if (f > 2f) 1 else 2
            for (y in 0..h - SIDE step step) for (x in 0..w - SIDE step step)
                if (isFace(sum, w + 1, x, y)) out += Hit((x + SIDE / 2f) * f, (y + SIDE / 2f) * f, SIDE * f)
            f *= 1.12f
        }
        return out
    }

    /** Running sums of the grey picture, its greys spread evenly first. */
    private fun sums(b: Bitmap, w: Int, h: Int): IntArray {
        val p = IntArray(w * h).also { b.getPixels(it, 0, w, 0, 0, w, h) }
        val n = IntArray(256)
        for (i in p.indices) { val c = p[i]; p[i] = ((c shr 16 and 255) * 299 + (c shr 8 and 255) * 587 + (c and 255) * 114) / 1000; n[p[i]]++ }
        var run = 0
        val even = IntArray(256) { run += n[it]; (run * 255L / p.size).toInt() }
        val sum = IntArray((w + 1) * (h + 1))
        for (y in 0 until h) { var row = 0; for (x in 0 until w) { row += even[p[y * w + x]]; sum[(y + 1) * (w + 1) + x + 1] = sum[y * (w + 1) + x + 1] + row } }
        return sum
    }

    private fun isFace(sum: IntArray, wide: Int, x: Int, y: Int): Boolean {
        for (s in stages) {
            var score = 0f
            for (i in s.first until s.end) {
                val r = feature[i] * 4
                val w = rects[r + 2].toInt(); val h = rects[r + 3].toInt()
                val o = (y + rects[r + 1]) * wide + x + rects[r]
                val dy = h * wide
                fun cell(cx: Int, cy: Int): Int { val a = o + cx * w + cy * dy; return sum[a + w + dy] - sum[a + dy] - sum[a + w] + sum[a] }
                val c = cell(1, 1)
                val code = (if (cell(0, 0) >= c) 128 else 0) or (if (cell(1, 0) >= c) 64 else 0) or (if (cell(2, 0) >= c) 32 else 0) or
                    (if (cell(2, 1) >= c) 16 else 0) or (if (cell(2, 2) >= c) 8 else 0) or (if (cell(1, 2) >= c) 4 else 0) or
                    (if (cell(0, 2) >= c) 2 else 0) or (if (cell(0, 1) >= c) 1 else 0)
                score += leaves[i * 2 + if (masks[i * 8 + (code shr 5)] and (1 shl (code and 31)) != 0) 0 else 1]
            }
            if (score < s.limit - 1e-5f) return false
        }
        return true
    }

    /** A real face is hit many times over, at neighbouring places and sizes. */
    private fun groups(hits: List<Hit>): List<Pair<Hit, Float>> {
        val left = hits.toMutableList(); val out = ArrayList<Pair<Hit, Float>>()
        while (left.isNotEmpty()) {
            fun near(a: Hit) = left.filter { abs(it.x - a.x) < a.side * 0.25f && abs(it.y - a.y) < a.side * 0.25f && it.side / a.side in 0.65f..1.55f }
            val g = left.map(::near).maxBy { it.size }
            out += Hit(g.map { it.x }.average().toFloat(), g.map { it.y }.average().toFloat(), g.map { it.side }.average().toFloat()) to g.size.toFloat()
            left.removeAll(g.toSet())
        }
        return out
    }

    private companion object {
        const val SIDE = 24
        const val CLEAR = 8f
        const val ENOUGH = 10f
        val LOOKS = floatArrayOf(400f, 560f, 780f)
        val TURNS = floatArrayOf(0f, -20f, 20f, -40f, 40f)
    }
}