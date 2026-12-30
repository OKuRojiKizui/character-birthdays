package app.charbirthday

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.text.TextPaint
import androidx.core.graphics.ColorUtils
import kotlin.math.ceil

/**
 * Draws what the widgets show. Widgets cannot use the app's own font for live text, so words are drawn into pictures.
 * [fine] below 1 draws everything coarser, for phones that allow a widget little memory; the widget makes it as large again.
 */
class WidgetArt(private val c: Context, private val fine: Float = 1f) {
    private val d = c.resources.displayMetrics.density * fine
    /** Bytes in the pictures drawn so far. */
    var used = 0L
        private set

    private fun blank(w: Int, h: Int): Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { used += it.byteCount }
    private val words = d * c.resources.configuration.fontScale.coerceIn(0.85f, 1.3f)
    private val face = c.resources.getFont(R.font.anuphan)

    private fun pen(size: Float, weight: Int, color: Long) = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = face
        fontVariationSettings = "'wght' $weight"
        textSize = size * words
        this.color = color.toInt()
        textLocale = Lang.now.locale
    }

    private val Paint.line get() = fontMetrics.descent - fontMetrics.ascent
    private fun Paint.tall(t: String) = Rect().also { getTextBounds(t, 0, t.length, it) }.height().toFloat()

    /** Shrinks a little to make a long name fit, then cuts it. */
    private fun fit(t: String, p: TextPaint, width: Float): String {
        val w = p.measureText(t)
        if (w <= width) return t
        p.textSize *= (width / w).coerceIn(0.75f, 1f)
        if (p.measureText(t) <= width + 1) return t
        return t.take(p.breakText(t, true, (width - p.measureText("…")).coerceAtLeast(0f), null)).trimEnd() + "…"
    }
    private fun star(g: Canvas, x: Float, y: Float, r: Float, tone: Tone) {
        val k = r * 0.1f
        g.drawPath(Path().apply {
            moveTo(x, y - r); quadTo(x + k, y - k, x + r, y); quadTo(x + k, y + k, x, y + r); quadTo(x - k, y + k, x - r, y); quadTo(x - k, y - k, x, y - r); close()
        }, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tone.accent })
    }

    private fun night(g: Canvas, w: Int, h: Int, tone: Tone) = g.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply {
        shader = LinearGradient(0f, 0f, 0f, h.toFloat(), tone.top, tone.bottom, Shader.TileMode.CLAMP)
    })

    /** Android 11 and older do not round a widget's corners, so the picture has to. */
    private fun canvas(b: Bitmap, k: Float, top: Boolean) = Canvas(b).apply {
        if (Build.VERSION.SDK_INT < 31) clipPath(Path().apply {
            addRoundRect(RectF(0f, 0f, b.width.toFloat(), b.height.toFloat() * if (top) 2 else 1), 20 * k, 20 * k, Path.Direction.CW)
        })
    }

    private fun scale(wDp: Int, hDp: Int) = minOf(d, 900f * fine / maxOf(wDp, hDp))

    /** The colours of the picture [ch] shows today. */
    fun tone(ch: Character?) = Tone.of(ch?.let { Store.widgetImage(it).first })

    /** The character is always on the left and the words on the right. Small widgets have no room for sides. */
    fun wordsRight(ch: Character?, wDp: Int, hDp: Int) = ch != null && (wide(wDp, hDp) || wDp >= 230)

    /** Wide widgets have the character on one side and the words on the other. */
    fun wide(wDp: Int, hDp: Int) = wDp > hDp * 1.4f

    /** The character's picture, darker where the words go. [top]: only the upper corners are round. */
    fun picture(ch: Character?, wDp: Int, hDp: Int, top: Boolean = false, round: Boolean = true): Bitmap {
        val k = scale(wDp, hDp)
        val w = (wDp * k).toInt(); val h = (hDp * k).toInt()
        val out = blank(w, h)
        val g = if (round) canvas(out, k, top) else Canvas(out)
        val wide = wide(wDp, hDp)
        val (name, face) = ch?.let { Store.widgetImage(it) } ?: (null to Spot(0.5f, 0.5f))
        val tone = Tone.of(name)
        // Stretched over a wide widget, a picture would show only a nose, so it gets the left part and fades out.
        val pw = if (wide) minOf(w * 0.58f, h * 1.15f).toInt() else w
        val b = Store.cropped(name, pw, h, face, if (!wide && wDp >= 230) 0.3f else 0.5f, if (wide) 0.48f else 0.36f, if (wide) 2.4f else 3.5f)
        if (b != null) {
            night(g, w, h, tone)
            val all = RectF(0f, 0f, pw.toFloat(), h.toFloat())
            g.saveLayer(all, null)
            g.drawBitmap(b, 0f, 0f, null)
            if (pw < w) g.drawRect(all, Paint().apply {
                shader = LinearGradient(pw.toFloat(), 0f, pw * 0.55f, 0f, intArrayOf(0, 0x59000000, 0xFF000000.toInt()), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            })
            g.restore()
            val dark = intArrayOf(0x00, 0x1F, 0x85, 0xE6).map { ColorUtils.setAlphaComponent(tone.top, it) }.toIntArray()
            val at = floatArrayOf(0.35f, 0.55f, 0.76f, 1f)
            if (!wide) g.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply { shader = LinearGradient(0f, 0f, 0f, h.toFloat(), dark, at, Shader.TileMode.CLAMP) })
        } else {
            night(g, w, h, tone)
            val mid = if (!wide) 0.5f else if (ch != null) 0.23f else 0.77f
            if (ch != null) {
                val p = pen(1f, 200, 0x2EFFFFFF).apply { textSize = h * 0.62f; textAlign = Paint.Align.CENTER }
                val t = ch.initial
                g.drawText(t, w * mid, h * (if (wide) 0.5f else 0.36f) + p.tall(t) / 2, p)
            }
            val s = minOf(1f, h / k / 130)
            listOf(Triple(.30f, .24f, 12f), Triple(.40f, .46f, 5f), Triple(.17f, .13f, 4f), Triple(-.33f, .20f, 7f), Triple(-.24f, .44f, 4f), Triple(-.41f, .42f, 3f)).forEach { (x, y, r) ->
                star(g, w * mid + (if (wide) h * 1.1f else w.toFloat()) * x, h * (if (wide) y * 1.4f else y), r * k * s, tone)
            }
        }
        return out
    }

    /** Whether [ch] has a cut-out figure, which can stand out of its card. A low widget has no room for that. */
    fun stands(ch: Character?, hDp: Int) = ch != null && hDp >= 100 && Store.scene(ch).figure != null

    /** Whether the figure stands in front of a second picture. */
    fun pair(ch: Character) = Store.scene(ch).let { it.back != null && it.figure != null }

    private fun sceneTone(s: Store.Scene) = Tone.of((s.back ?: s.figure)?.first)
    fun sceneTone(ch: Character) = sceneTone(Store.scene(ch))

    private fun cardShape(w: Float, h: Float, r: Float, top: Boolean) = (if (top) 0f else r).let { low ->
        Path().apply { addRoundRect(RectF(0f, h * LIFT, w, h), floatArrayOf(r, r, r, r, low, low, low, low), Path.Direction.CW) }
    }

    /** The picture behind a figure: how wide it is on the card, the part shown, and where the face ends on the right and below. */
    private class Behind(val width: Float, val part: Rect, val faceRight: Float, val faceBottom: Float)

    private fun behind(back: Pair<String, Spot>, w: Float, h: Float, wide: Boolean): Behind? {
        val b = Store.bitmap(back.first, 200) ?: return null
        val face = back.second
        val high = h * (1 - LIFT)
        val width = if (wide) minOf(w * 0.68f, high * 1.6f) else w
        val r = Face.window(b.width, b.height, width.toInt(), high.toInt(), face, if (wide) 0.25f else 0.29f, if (wide) 0.5f else 0.42f, 2.5f)
        val k = width / r.width()
        val half = (if (face.size > 0) face.size * minOf(b.width, b.height) * k else width * 0.36f) / 2 * if (wide) 1.35f else 1.1f // with some hair
        return Behind(width, r, (face.x * b.width - r.left) * k + half, h * LIFT + (face.y * b.height - r.top) * k + half)
    }

    /**
     * The card a figure stands in, with the second picture on it if there is one. A widget cannot draw outside its own space, so
     * the card is lower than the widget and the rest stays transparent. [top]: something goes on below, only the upper corners are round.
     */
    fun ground(ch: Character, wDp: Int, hDp: Int, top: Boolean = false): Bitmap {
        val k = scale(wDp, hDp)
        val w = wDp * k; val h = hDp * k; val lift = h * LIFT
        val scene = Store.scene(ch)
        val tone = sceneTone(scene)
        val out = blank(w.toInt(), h.toInt())
        val g = Canvas(out)
        val card = cardShape(w, h, 20 * k, top)
        g.drawPath(card, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = LinearGradient(0f, lift, 0f, h, tone.top, tone.bottom, Shader.TileMode.CLAMP) })
        val wide = wide(wDp, hDp)
        val place = scene.back?.let { behind(it, w, h, wide) } ?: return out
        val small = Store.bitmap(scene.back.first, 200) ?: return out
        val b = Store.decode(scene.back.first, (minOf(small.width, small.height) * place.width / place.part.width()).toInt().coerceAtLeast(1)) ?: return out
        val s = place.width / place.part.width() * small.width / b.width
        val all = RectF(0f, lift, place.width, h)
        g.saveLayer(all, null)
        g.drawPath(card, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                setLocalMatrix(Matrix().apply { setScale(s, s); postTranslate(-place.part.left * place.width / place.part.width(), lift - place.part.top * place.width / place.part.width()) })
            }
            isFilterBitmap = true
        })
        if (wide) g.drawRect(all, Paint().apply {
            shader = LinearGradient(place.width, 0f, place.width * 0.6f, 0f, 0, 0xFF000000.toInt(), Shader.TileMode.CLAMP)
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        })
        g.restore()
        return out
    }

    /** The cut-out figure over its [ground], as high as the widget; in a wide widget only the left part. Beside a second picture it keeps clear of the face there. */
    fun figure(ch: Character, wDp: Int, hDp: Int, top: Boolean = false): Bitmap {
        val k = scale(wDp, hDp)
        val full = wDp * k; val h = hDp * k; val r = 20 * k
        val wide = wide(wDp, hDp)
        val scene = Store.scene(ch)
        val back = scene.back?.let { behind(it, full, h, wide) }
        val w = if (!wide) full else if (back != null) minOf(full * 0.76f, h * 1.85f) else minOf(full * 0.58f, h * 1.15f)
        val out = blank(w.toInt(), h.toInt())
        val g = Canvas(out)
        val (name, face) = scene.figure ?: return out
        val small = Store.bitmap(name, 200) ?: return out
        val to = w * if (wide) 0.88f else 0.98f
        val place = if (back != null) Figure(small, face).place(h, back.faceBottom.coerceIn(h * LIFT, h * 0.85f), (back.faceRight + to) / 2, minOf(back.faceRight, w * 0.62f), to, if (wide) 3.4f else 4f)
        else Figure(small, face).place(h, h * LIFT, w * if (!wide && wDp >= 230) 0.32f else if (wide) 0.45f else 0.5f, w * 0.02f, w * if (wide) 0.8f else 0.98f, if (wide) 2.9f else 3.4f)
        val b = Store.decode(name, (minOf(small.width, small.height) * place.scale).toInt().coerceAtLeast(1)) ?: return out
        val s = place.scale * small.width / b.width
        g.drawBitmap(b, Matrix().apply { setScale(s, s); postTranslate(place.x, place.y) }, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        if (wide) g.drawRect(0f, 0f, w, h, Paint().apply {
            shader = LinearGradient(w, 0f, w * 0.84f, 0f, 0, 0xFF000000.toInt(), Shader.TileMode.CLAMP)
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        })
        // Below, the figure ends with the card.
        val low = if (top) 0f else r
        g.drawPath(Path().apply {
            addRoundRect(RectF(0f, -r, if (wide) w + r else w, h), floatArrayOf(0f, 0f, 0f, 0f, low, low, low, low), Path.Direction.CW)
            fillType = Path.FillType.INVERSE_WINDING
        }, Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) })
        if (!wide) g.drawPath(cardShape(w, h, r, top), Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, 0f, h, intArrayOf(0x00, 0x1F, 0x85, 0xE6).map { ColorUtils.setAlphaComponent(sceneTone(scene).top, it) }.toIntArray(), floatArrayOf(0.45f, 0.6f, 0.78f, 1f), Shader.TileMode.CLAMP)
        })
        return out
    }
    fun sky(ch: Character?, wDp: Int, hDp: Int): Bitmap {
        val tone = tone(ch)
        val k = scale(wDp, hDp)
        val out = blank((wDp * k).toInt(), (hDp * k).toInt())
        val g = canvas(out, k, false)
        night(g, out.width, out.height, tone)
        listOf(Triple(.87f, .13f, 8f), Triple(.94f, .30f, 3f), Triple(.12f, .15f, 5f), Triple(.06f, .36f, 3f)).forEach { (x, y, r) -> star(g, out.width * x, out.height * y, r * k, tone) }
        return out
    }

    /**
     * Name and [below], with the count of [days] above them if given; at the left edge, or the [right] one. On the day itself the
     * greeting comes first, so that it reads "Happy birthday", name: in place of the count, or in a small widget [below] above the name.
     */
    fun caption(name: String, below: String, wDp: Int, hDp: Int, days: Int? = null, tone: Tone = Tone.night, right: Boolean = false, narrow: Boolean = false, more: Int = 0, greet: Boolean = false): Bitmap {
        val w = wDp * d
        val big = wDp > 150 && hDp >= 100
        val n = pen(if (big) 20f else 16f, 400, 0xFFFFFFFF)
        val s = pen(if (big) 13f else 12f, 400, if (greet) tone.accent.toLong() else 0xFFDDE0E8)
        val today = days == 0
        val count = days?.let { if (today) t(R.string.happy) else "$it" } ?: ""
        val unit = if (days == null || today) "" else tn(R.plurals.day_unit, days)
        val p = pen(if (hDp < 84) 23f else if (hDp < 100) 32f else if (today) 28f else if (hDp < 140) 44f else 58f, if (today) 300 else 250, if (today) tone.accent.toLong() else 0xFFFFFFFF)
        val room = if (narrow) w * 0.46f else if (wide(wDp + 32, hDp)) w * 0.52f else if (right) w * 0.6f else w
        // Beside two pictures there is little room, so the greeting takes two lines where it can.
        val lines = if (today && narrow && hDp >= 140) halves(count, p) else listOf(count.replace(BREAK, ""))
        if (today) p.textSize *= ((if (narrow) w * 0.33f else room) / lines.maxOf { p.measureText(it) }).coerceAtMost(1f)
        val badge = if (more > 0) More(more, n) else null
        val extra = badge?.let { it.space + it.width } ?: 0f
        val name2 = fit(name, n, room - extra)
        val sub = fit(below.replace(BREAK, ""), s, room)
        val box = Rect().also { p.getTextBounds(lines[0], 0, lines[0].length, it) }
        val step = p.textSize * 1.15f
        if (lines.size > 1) box.bottom = Rect().also { p.getTextBounds(lines[1], 0, lines[1].length, it) }.bottom
        val top = if (days == null) 0f else box.height() + step * (lines.size - 1) + (if (today) 3 else 6) * d
        val out = blank(w.toInt(), ceil(top + n.line + s.line).toInt())
        val g = Canvas(out)
        val y = -box.top.toFloat()
        fun x(width: Float) = if (right) w - width else 0f
        val countW = p.measureText(lines[0])
        val cx = x(if (unit.isEmpty()) countW else countW + 5 * d + s.measureText(unit))
        g.drawText(lines[0], if (right) cx else -box.left.toFloat(), y, p)
        if (lines.size > 1) g.drawText(lines[1], x(p.measureText(lines[1])), y + step, p)
        g.drawText(unit, cx + countW + 5 * d, y, s)
        val nx = x(n.measureText(name2) + extra)
        val base = top + (if (greet) s.line else 0f) - n.fontMetrics.ascent
        g.drawText(name2, nx, base, n)
        badge?.draw(g, nx + n.measureText(name2) + badge.space, base, n)
        g.drawText(sub, x(s.measureText(sub)), top + (if (greet) 0f else n.line) - s.fontMetrics.ascent, s)
        return out
    }

    /** Two lines of about the same length, or one if there is no place to break. */
    private fun halves(text: String, p: Paint) = text.indices.filter { text[it] == ' ' || text.startsWith(BREAK, it) }
        .map { listOf(text.take(it), text.drop(it + 1)).map { half -> half.replace(BREAK, "") } }
        .minByOrNull { pair -> pair.maxOf { p.measureText(it) } } ?: listOf(text)

    /** "+1": how many more share the birthday. */
    fun badge(more: Int): Bitmap {
        val p = pen(12f, 500, 0xFFFFFFFF)
        val t = "+$more"
        val h = p.line + 2 * d; val w = maxOf(p.measureText(t) + 14 * d, h)
        return blank(ceil(w).toInt(), ceil(h).toInt()).also {
            Canvas(it).apply {
                drawRoundRect(0f, 0f, w, h, h / 2, h / 2, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xD91A1A1B.toInt() })
                drawText(t, (w - p.measureText(t)) / 2, h / 2 + p.tall("1") / 2, p)
            }
        }
    }

    /** Where the middle of the last "+1" is, in pixels of the screen from the left and from the bottom of the picture it was drawn in. */
    var mark: Pair<Float, Float>? = null
        private set

    /** "+1" after a name: how many more share the birthday. */
    private inner class More(more: Int, name: TextPaint) {
        val text = "+$more"
        val pen = TextPaint(name).apply { textAlign = Paint.Align.LEFT; textSize = name.textSize * 0.72f; fontVariationSettings = "'wght' 500"; color = 0xFFFFFFFF.toInt() }
        val height = pen.textSize * 1.5f
        val width = maxOf(pen.measureText(text) + pen.textSize * 0.9f, height)
        val space = 6 * d

        /** [base]: the line the name stands on. */
        fun draw(g: Canvas, x: Float, base: Float, name: TextPaint) {
            val mid = base - name.tall("H") / 2
            g.drawRoundRect(x, mid - height / 2, x + width, mid + height / 2, height / 2, height / 2, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x47FFFFFF })
            g.drawText(text, x + (width - pen.measureText(text)) / 2, mid + pen.tall("1") / 2, pen)
            mark = (x + width / 2) / fine to (g.height - mid) / fine
        }
    }
    /** The count in the middle with the name under it. */
    fun count(ch: Character?, wDp: Int, hDp: Int): Bitmap {
        val w = wDp * d; val h = hDp * d
        val out = blank(w.toInt(), h.toInt())
        val g = Canvas(out)
        val days = ch?.takeIf { it.known }?.daysLeft()
        val small = (hDp / 95f).coerceIn(0.6f, 1f)
        val n = pen(15f * small, 400, 0xFFFFFFFF)
        val s = pen(13f * small, 400, tone(ch).accent.toLong())
        // Without characters the two lines swap places.
        val lines = if (ch == null) listOf(t(R.string.widget_none) to n, t(R.string.widget_add) to s)
        else if (days == null) listOf(ch.born to s, ch.name to n)
        else listOf((if (days == 0) t(R.string.happy).replace(BREAK, "") else tn(R.plurals.day_unit, days)) to s, ch.name to n)
        val big = when (days) { null -> if (ch == null) "" else "?"; 0 -> t(R.string.today); else -> "$days" }
        val p = pen(1f, if (days == 0) 300 else 200, if (days == 0) tone(ch).accent.toLong() else 0xFFFFFFFF)
        p.textSize = (h - n.line - s.line).coerceAtLeast(d)
        p.measureText(big).let { if (it > w * 0.74f) p.textSize *= w * 0.74f / it }
        val box = Rect().also { p.getTextBounds(big, 0, big.length, it) }
        val gap = 4 * d * small
        var y = (h - box.height() - (if (big.isEmpty()) 0f else gap) - s.line - n.line) / 2
        listOf(p, n, s).forEach { it.textAlign = Paint.Align.CENTER }
        g.drawText(big, w / 2, y - box.top, p)
        y += box.height() + if (big.isEmpty()) 0f else gap
        for ((text, pen) in lines) {
            val line = pen.line
            g.drawText(fit(text, pen, w * 0.96f), w / 2, y - pen.fontMetrics.ascent, pen)
            y += line
        }
        return out
    }
    /** One line of the list: portrait, name and date, days left. */
    fun row(ch: Character, wDp: Int, hDp: Int): Bitmap {
        val w = (wDp * d).toInt(); val h = (hDp * d).toInt()
        val out = blank(w, h)
        val g = Canvas(out)
        val fw = 38 * d; val fh = 46 * d // the frame; the picture is inside it with a small gap
        val line = d; val inset = 2.5f * d
        val pw = (fw - 2 * inset).toInt(); val ph = (fh - 2 * inset).toInt()
        fun arch(w: Float, h: Float) = Path().apply { val r = w / 2; addRoundRect(0f, 0f, w, h, floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f), Path.Direction.CW) }
        val image = ch.images.firstOrNull()
        val tone = Tone.of(image)
        val face = Store.cropped(image, pw, ph, Face.of(ch, image), room = 2f)
        g.save(); g.translate(line / 2, (h - fh + line) / 2)
        // In the character's colour, light on dark and dark on light, so that a dark picture does not melt into the ground; thin and half clear, to stay behind the words.
        g.drawPath(arch(fw - line, fh - line), Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = line; color = if (Store.dark) ColorUtils.setAlphaComponent(tone.accent, 0x73) else ColorUtils.setAlphaComponent(tone.bottom, 0x80) })
        g.restore()
        g.save(); g.translate(inset, (h - ph) / 2f)
        val arch = arch(pw.toFloat(), ph.toFloat())
        // Also behind a picture: a cut-out figure has no ground of its own.
        g.drawPath(arch, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = LinearGradient(0f, 0f, 0f, ph.toFloat(), if (face == null) tone.top else tone.bottom, tone.bottom, Shader.TileMode.CLAMP) })
        if (face != null) g.drawPath(arch, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(face, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) })
        if (face == null) {
            val i = pen(15f, 400, 0xFFFFFFFF).apply { textAlign = Paint.Align.CENTER }
            g.drawText(ch.initial, pw / 2f, ph * 0.54f + i.tall("M") / 2, i)
        }
        g.restore()
        val words = if (Store.dark) 0xFFF1F1F4 else 0xFF1A1A1B
        val n = pen(15f, 450, words); val s = pen(12.5f, 400, if (Store.dark) 0xFFA9ABB3 else 0xFF5C5D62); val e = pen(14f, 400, words)
        val left = if (!ch.known) "" else ch.daysLeft().let { if (it > 1) t(R.string.n_days, it) else Dates.left(it) }
        val x = fw + 11 * d
        val end = e.measureText(left)
        val name = fit(ch.name, n, w - x - end - 10 * d)
        val y = (h - n.line - s.line) / 2
        g.drawText(name, x, y - n.fontMetrics.ascent, n)
        g.drawText(if (ch.known) Dates.brief(ch.next()) else ch.born, x, y + n.line - s.fontMetrics.ascent, s)
        g.drawText(left, w - end, h / 2f + e.tall("0") / 2, e)
        return out
    }

    companion object {
        /** How much of a widget is above the card a figure stands in. */
        const val LIFT = 0.2f
        /** Zero-width space: where a greeting written without spaces may be broken. */
        private const val BREAK = "\u200B"
    }
}
