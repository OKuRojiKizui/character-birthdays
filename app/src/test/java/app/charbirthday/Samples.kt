package app.charbirthday

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import java.io.File
import java.util.UUID

/** Drawn portraits for the tests. */
object Samples {
    /** A simple portrait under a star: background, hair and clothes colours. */
    fun draw(back: Long, hair: Long, cloth: Long): String {
        val b = Bitmap.createBitmap(900, 1200, Bitmap.Config.ARGB_8888)
        val g = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        fun on(color: Long) = p.apply { this.color = color.toInt() }
        g.drawColor(back.toInt())
        g.drawCircle(450f, 470f, 390f, on(0x40FFFFFF))
        g.drawRoundRect(235f, 250f, 665f, 900f, 215f, 215f, on(hair))
        g.drawRoundRect(190f, 800f, 710f, 1400f, 190f, 190f, on(cloth))
        g.drawRoundRect(395f, 660f, 505f, 860f, 55f, 55f, on(0xFFE8B79C))
        g.drawOval(300f, 330f, 600f, 720f, on(0xFFF7D2BC))
        g.drawPath(Path().apply { moveTo(285f, 520f); quadTo(290f, 280f, 450f, 280f); quadTo(610f, 280f, 615f, 520f); quadTo(560f, 430f, 470f, 400f); quadTo(400f, 480f, 285f, 520f); close() }, on(hair))
        g.drawOval(366f, 535f, 396f, 585f, on(0xFF2B1A1A))
        g.drawOval(504f, 535f, 534f, 585f, on(0xFF2B1A1A))
        p.style = Paint.Style.STROKE; p.strokeWidth = 8f; p.strokeCap = Paint.Cap.ROUND
        g.drawArc(415f, 610f, 485f, 655f, 20f, 140f, false, on(0xFFA8524C))
        p.style = Paint.Style.FILL
        g.drawPath(Path().apply { moveTo(700f, 170f); lineTo(718f, 222f); lineTo(770f, 240f); lineTo(718f, 258f); lineTo(700f, 310f); lineTo(682f, 258f); lineTo(630f, 240f); lineTo(682f, 222f); close() }, on(0xFFFFFFFF))
        val name = UUID.randomUUID().toString()
        File(Store.imageDir, name).outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return name
    }
}
