package app.charbirthday

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.math.abs

/** Where the face is in a picture, as fractions of its width and height, so that crops keep it and words stay off it. */
object Face {
    /** What a character holds until somebody taps the face in the edit screen: "find it yourself". */
    const val AUTO_X = 0.5f
    const val AUTO_Y = 0.35f
    private val known = ConcurrentHashMap<String, Spot>()
    private lateinit var notes: SharedPreferences // what was found, so that each picture is searched only once
    private val turn = ReentrantLock(true) // first come, first served: a picture on screen does not wait for all of [learn]
    private lateinit var drawn: Lazy<DrawnFace>
    private lateinit var marked: Lazy<KnownFaces>

    fun init(c: Context) {
        notes = c.getSharedPreferences("faces4", Context.MODE_PRIVATE)
        c.deleteSharedPreferences("faces2") // found by version 1.7
        drawn = lazy { DrawnFace(c.resources.openRawResource(R.raw.animeface)) }
        marked = lazy { KnownFaces(c.resources.openRawResource(R.raw.known_faces)) }
    }

    fun of(ch: Character, image: String?): Spot {
        val found = guess(image)
        if (image == null || image != ch.images.firstOrNull() || (ch.fx == AUTO_X && ch.fy == AUTO_Y)) return found
        // The tapped point wins; the size found still holds if the tap was on that face.
        val same = abs(ch.fx - found.x) < found.size * 0.6f && abs(ch.fy - found.y) < found.size * 0.6f
        return Spot(ch.fx, ch.fy, if (same) found.size else 0f, top = found.top)
    }

    /** The search takes a second or so. The main thread does not wait for it and gets a quick guess until [learn] is done. */
    fun guess(image: String?, wait: Boolean = Looper.myLooper() != Looper.getMainLooper()): Spot {
        val none = Spot(AUTO_X, AUTO_Y)
        if (image == null) return none
        (known[image] ?: noted(image))?.let { return it }
        if (!wait) return Store.bitmap(image, 128)?.let(::from)?.let { Spot(it.first, it.second) } ?: none
        turn.withLock {
            known[image]?.let { return it }
            val s = search(Store.decode(image, 600) ?: return none) ?: none
            known[image] = s
            notes.edit().putString(image, "${s.x} ${s.y} ${s.size} ${s.top}").apply()
            return s
        }
    }

    private fun noted(image: String): Spot? = notes.getString(image, null)?.split(" ")?.mapNotNull { it.toFloatOrNull() }
        ?.takeIf { it.size == 4 }?.let { Spot(it[0], it[1], it[2], top = it[3]) }?.also { known[image] = it }

    fun forget(images: Collection<String>) {
        val e = notes.edit()
        images.forEach { known.remove(it); e.remove(it) }
        e.apply()
    }

    /** Searches the pictures not searched yet, then brings the widgets up to date. */
    fun learn(c: Context, images: List<String>) {
        val new = images.filter { known[it] == null && noted(it) == null }
        if (new.isNotEmpty()) CoroutineScope(background).launch { runCatching { new.forEach { guess(it, true) }; Widgets.updateAll(c) } }
    }

    fun search(picture: Bitmap): Spot? = (marked.value.find(picture) ?: hunt(picture))?.copy(top = empty(picture))

    /** The share of the picture above a cut-out figure. */
    private fun empty(picture: Bitmap): Float {
        if (!picture.hasAlpha()) return 0f
        val b = Bitmap.createScaledBitmap(picture, 64, 96, true)
        val rows = (0 until 96).map { y -> (0 until 64).count { Color.alpha(b.getPixel(it, y)) > 128 } }
        if (rows.sum() > 64 * 96 * 0.7f) return 0f
        return rows.indexOfFirst { it >= 3 }.coerceAtLeast(0).toFloat().coerceAtLeast(0.3f) / 96f
    }

    private fun hunt(picture: Bitmap): Spot? {
        val found = drawn.value.find(picture)
        found.firstOrNull()?.let { if (it.sure) return it }
        val (x, y) = from(picture) ?: return found.firstOrNull()
        // A doubtful face counts where the other way of looking points as well; then the truth is about halfway.
        val short = minOf(picture.width, picture.height)
        val near = found.find { maxOf(abs(x - it.x) * picture.width, abs(y - it.y) * picture.height) / short < it.size * 0.8f }
        return if (near == null) Spot(x, y) else Spot((near.x + x) / 2, (near.y + y) / 2, near.size * 1.25f)
    }
    /**
     * The part of a [bw] x [bh] picture to show in [w] x [h] with the face at [ax], [ay]. With [room], the part is closer: that
     * many face widths across its short side. A face near the edge gets a closer part too, so that it can still be in its place.
     */
    fun window(bw: Int, bh: Int, w: Int, h: Int, s: Spot, ax: Float = 0.5f, ay: Float = 0.45f, room: Float = 0f): Rect {
        val most = minOf(bw / w.toFloat(), bh / h.toFloat())
        var k = most
        if (room > 0) {
            val face = s.size * minOf(bw, bh) / minOf(w, h) // the scale at which the face alone fills the short side
            k = if (face > 0) minOf(most, face * room) else most * 0.8f
            val fits = minOf(minOf(s.x / ax, (1 - s.x) / (1 - ax)) * bw / w, minOf(s.y / ay, (1 - s.y) / (1 - ay)) * bh / h)
            k = minOf(k, maxOf(fits, k * 0.55f, face * 1.25f))
        }
        val cw = (w * k).toInt().coerceIn(1, bw); val ch = (h * k).toInt().coerceIn(1, bh)
        val x = (bw * s.x - cw * ax).toInt().coerceIn(0, bw - cw)
        // A figure under much empty room would seem to have slipped down.
        val under = if (s.top > 0) minOf(bh * s.top - ch * 0.06f, bh * s.y - ch * 0.3f) else 0f
        val y = maxOf(bh * s.y - ch * ay, under).toInt().coerceIn(0, bh - ch)
        return Rect(x, y, x + cw, y + ch)
    }
    /** The second choice: the head of a cut-out figure, else the spot with the most skin colour and fine drawing. */
    fun from(picture: Bitmap): Pair<Float, Float>? {
        val k = 96f / maxOf(picture.width, picture.height)
        val w = (picture.width * k).toInt().coerceAtLeast(8)
        val h = (picture.height * k).toInt().coerceAtLeast(8)
        val b = Bitmap.createScaledBitmap(picture, w, h, true)
        head(b)?.let { return it }
        val skin = Array(h + 1) { FloatArray(w + 1) } // running sums from the top left corner
        val detail = Array(h + 1) { FloatArray(w + 1) }
        val hsv = FloatArray(3)
        fun light(c: Int) = (Color.red(c) * 0.3f + Color.green(c) * 0.59f + Color.blue(c) * 0.11f) / 255
        for (y in 0 until h) for (x in 0 until w) {
            val c = b.getPixel(x, y)
            Color.colorToHSV(c, hsv)
            val s = if (Color.alpha(c) > 128 && hsv[0] in 8f..50f && hsv[1] in 0.1f..0.6f && hsv[2] > 0.6f) 1f else 0f
            val l = light(c)
            val e = abs(l - light(b.getPixel(minOf(x + 1, w - 1), y))) + abs(l - light(b.getPixel(x, minOf(y + 1, h - 1))))
            skin[y + 1][x + 1] = s + skin[y][x + 1] + skin[y + 1][x] - skin[y][x]
            detail[y + 1][x + 1] = minOf(e, 0.4f) + detail[y][x + 1] + detail[y + 1][x] - detail[y][x]
        }
        val r = (minOf(w, h) * 0.15f).toInt().coerceAtLeast(2)
        fun mean(a: Array<FloatArray>, x: Int, y: Int): Float {
            val x0 = maxOf(0, x - r); val x1 = minOf(w, x + r + 1); val y0 = maxOf(0, y - r); val y1 = minOf(h, y + r + 1)
            return (a[y1][x1] - a[y0][x1] - a[y1][x0] + a[y0][x0]) / ((2 * r + 1) * (2 * r + 1))
        }
        var best = 0f; var at: Pair<Float, Float>? = null
        for (y in 0 until h) for (x in 0 until w) {
            val sk = mean(skin, x, y)
            if (sk < 0.15f) continue
            val score = sk * (0.05f + mean(detail, x, y)) * (1f - 0.6f * y / h)
            if (score > best) { best = score; at = (x + 0.5f) / w to (y + 0.5f) / h }
        }
        return at
    }

    /** A standing figure on a transparent ground has its head at the top. Thin things held up, such as a sword, do not count. */
    private fun head(b: Bitmap): Pair<Float, Float>? {
        val rows = (0 until b.height).map { y -> (0 until b.width).filter { Color.alpha(b.getPixel(it, y)) > 128 } }
        val top = rows.indexOfFirst { it.size >= 4 }; val end = rows.indexOfLast { it.isNotEmpty() }
        if (top < 0 || rows.sumOf { it.size } > b.width * b.height * 0.6f || end - top < b.height / 2) return null
        val part = rows.subList(top, top + maxOf(3, (end - top) * 14 / 100)).flatten().sorted()
        return (part[part.size / 2] + 0.5f) / b.width to (top + (end - top) * 0.09f) / b.height
    }
}