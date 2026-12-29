package app.charbirthday

import android.graphics.Bitmap
import android.graphics.Color
import androidx.core.graphics.ColorUtils
import kotlin.math.sqrt

/** Widget colours: a dark-to-deep background that white text is readable on, and a pale accent of the same hue. */
class Tone(val top: Int, val bottom: Int, val accent: Int) {
    companion object {
        val night = Tone(0xFF1A1A1B.toInt(), 0xFF3D4E8C.toInt(), 0xFF9FD4FF.toInt())
        private const val BINS = 24
        private val known = HashMap<String, Tone>()

        /** Same as [of], but only when it is already worked out. */
        @Synchronized
        fun ready(image: String?): Tone? = if (image == null) night else known[image]

        /** The colours of a stored picture; the app's own night blue where there is none. */
        @Synchronized
        fun of(image: String?): Tone {
            if (image == null) return night
            known[image]?.let { return it }
            return (Store.bitmap(image, 64) ?: return night).let(::from).also { known[image] = it }
        }

        fun from(picture: Bitmap): Tone {
            val b = Bitmap.createScaledBitmap(picture, 48, 48, true)
            val weight = FloatArray(BINS)
            val sat = FloatArray(BINS)
            val x = FloatArray(BINS) // hue offset inside the bin
            val hsv = FloatArray(3)
            for (py in 0 until 48) for (px in 0 until 48) {
                val c = b.getPixel(px, py)
                if (Color.alpha(c) < 128) continue
                Color.colorToHSV(c, hsv)
                val (h, s, v) = hsv
                if (s < 0.12f || v < 0.12f) continue
                // Skin is in every portrait and says nothing about the character.
                val skin = h in 8f..42f && s in 0.12f..0.6f && v > 0.55f
                val w = s * sqrt(v) * if (skin) 0.08f else 1f
                val i = (h / 360 * BINS).toInt().coerceIn(0, BINS - 1)
                weight[i] += w; sat[i] += w * s; x[i] += w * (h - i * 360f / BINS)
            }
            fun near(a: FloatArray, i: Int) = a[(i + BINS - 1) % BINS] * 0.5f + a[i] + a[(i + 1) % BINS] * 0.5f
            val best = (0 until BINS).maxByOrNull { near(weight, it) }!!
            // Black, white or grey pictures get charcoal.
            if (near(weight, best) < 25f || weight[best] == 0f) return Tone(0xFF1A1A1B.toInt(), 0xFF55565C.toInt(), 0xFFE3E5EA.toInt())
            val hue = best * 360f / BINS + x[best] / weight[best]
            val s = (sat[best] / weight[best]).coerceIn(0.35f, 0.68f)
            var v = 0.62f
            var bottom: Int
            do { bottom = Color.HSVToColor(floatArrayOf(hue, s, v)); v -= 0.02f } while (ColorUtils.calculateContrast(Color.WHITE, bottom) < 6.0)
            var pale = 0.34f
            var accent: Int
            do { accent = Color.HSVToColor(floatArrayOf(hue, pale, 1f)); pale -= 0.02f } while (pale > 0 && ColorUtils.calculateContrast(accent, bottom) < 4.5)
            return Tone(Color.HSVToColor(floatArrayOf(hue, s * 0.6f, 0.13f)), bottom, accent)
        }
    }
}