package app.charbirthday

import android.graphics.Bitmap
import android.graphics.Color

/** The outline of a cut-out figure without the loose stars around it, and where to put it so that nothing above its card is cut off. */
class Figure(picture: Bitmap, private val face: Spot) {
    /** Where the picture's top left corner goes, and how much larger the picture is drawn. */
    class Place(val x: Float, val y: Float, val scale: Float)

    private val k = 160f / maxOf(picture.width, picture.height)
    private val w = (picture.width * k).toInt().coerceAtLeast(1)
    private val h = (picture.height * k).toInt().coerceAtLeast(1)
    private val left = IntArray(h) { w }
    private val right = IntArray(h) { -1 }
    private val top: Int
    private val bottom: Int

    init {
        val b = Bitmap.createScaledBitmap(picture, w, h, true)
        val solid = BooleanArray(w * h) { Color.alpha(b.getPixel(it % w, it / w)) > 60 }
        // Everything that hangs together with the face.
        val cx = (face.x * w).toInt(); val cy = (face.y * h).toInt()
        val start = solid.indices.filter { solid[it] }.minByOrNull { (it % w - cx) * (it % w - cx) + (it / w - cy) * (it / w - cy) }
        val todo = ArrayDeque<Int>()
        if (start != null) { todo += start; solid[start] = false }
        while (todo.isNotEmpty()) {
            val at = todo.removeLast(); val x = at % w; val y = at / w
            if (x < left[y]) left[y] = x
            if (x > right[y]) right[y] = x
            for (ny in maxOf(0, y - 1)..minOf(h - 1, y + 1)) for (nx in maxOf(0, x - 1)..minOf(w - 1, x + 1)) if (solid[ny * w + nx]) { solid[ny * w + nx] = false; todo += ny * w + nx }
        }
        top = right.indexOfFirst { it >= 0 }.coerceAtLeast(0)
        bottom = right.indexOfLast { it >= 0 } + 1
    }

    /**
     * Places the figure in a space [high] tall whose card begins at [lift]: the face [room] times in the height and at [at] from
     * the left. What rises above the card stays between [from] and [to]; for that the figure is moved, then made smaller.
     */
    fun place(high: Float, lift: Float, at: Float, from: Float, to: Float, room: Float): Place {
        val wide = if (face.size > 0) face.size * minOf(w, h) else (bottom - top) * 0.15f
        val margin = high * 0.025f
        var s = high / (room * wide)
        // It must still reach the bottom of the card, and a tiny face helps nobody.
        val least = maxOf(s * 0.5f, high / (bottom - top).coerceAtLeast(1) * 1.02f)
        while (true) {
            val y = margin - top * s
            val above = (top until h).takeWhile { it * s + y < lift + margin }.filter { right[it] >= 0 }
            val l = above.minOfOrNull { left[it] } ?: 0; val r = (above.maxOfOrNull { right[it] } ?: 0) + 1
            val fits = (r - l) * s <= to - from && face.y * h * s + y <= high * 0.52f
            val low = from - l * s; val top = to - r * s
            val x = (at - face.x * w * s).let { if (low <= top) it.coerceIn(low, top) else (low + top) / 2 }
            if (fits && abs(x + face.x * w * s - at) < (to - from) * 0.3f || s * 0.96f < least)
                return Place(minOf(x, to - (face.x * w + wide * 0.75f) * s), y, s * k) // whatever else must go, the face stays in
            s *= 0.96f
        }
    }

    private fun abs(v: Float) = if (v < 0) -v else v
}