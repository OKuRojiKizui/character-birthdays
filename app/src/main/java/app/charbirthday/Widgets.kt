package app.charbirthday

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews

abstract class BirthdayWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) = ids.forEach { Widgets.update(c, m, it, javaClass) }
    override fun onAppWidgetOptionsChanged(c: Context, m: AppWidgetManager, id: Int, o: Bundle) = Widgets.update(c, m, id, javaClass)
    override fun onDeleted(c: Context, ids: IntArray) = ids.forEach { Widgets.choose(it, null) }
}

class PhotoCountWidget : BirthdayWidget()
class CountWidget : BirthdayWidget()
class PhotoWidget : BirthdayWidget()
class ListWidget : BirthdayWidget()

object Widgets {
    val kinds = listOf(PhotoCountWidget::class.java, CountWidget::class.java, PhotoWidget::class.java, ListWidget::class.java)

    /** null = always the next birthday. */
    fun choose(widget: Int, character: String?) =
        Store.prefs.edit().apply { if (character == null) remove("widget$widget") else putString("widget$widget", character) }.apply()

    fun chosen(widget: Int): String? = Store.prefs.getString("widget$widget", null)

    fun updateAll(c: Context) {
        val m = AppWidgetManager.getInstance(c) ?: return
        kinds.forEach { k -> m.getAppWidgetIds(ComponentName(c, k)).forEach { update(c, m, it, k) } }
    }

    fun update(c: Context, m: AppWidgetManager, id: Int, kind: Class<*>) {
        val o = m.getAppWidgetOptions(id)
        fun size(key: String, other: Int) = o.getInt(key).takeIf { it > 0 } ?: other
        val small = kind == CountWidget::class.java || kind == PhotoWidget::class.java
        val w = size(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, if (small) 160 else 330)
        val h = size(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, if (kind == ListWidget::class.java) 250 else 160)
        val ch = Store.byId(chosen(id)) ?: Store.lead()
        // A phone on its side gives the widget a wider, lower box.
        val side = build(c, kind, size(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, w), size(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, h), ch)
        m.updateAppWidget(id, RemoteViews(side, build(c, kind, w, h, ch)))
    }

    fun build(c: Context, kind: Class<*>, wDp: Int, hDp: Int, ch: Character?): RemoteViews {
        val art = WidgetArt(c)
        val w = wDp.coerceIn(60, 900)
        val h = hDp.coerceIn(60, 900)
        return when (kind) {
            ListWidget::class.java -> list(c, art, w, h)
            CountWidget::class.java -> RemoteViews(c.packageName, R.layout.w_count).apply {
                setImageViewBitmap(R.id.image, art.sky(ch, w, h))
                setImageViewBitmap(R.id.caption, art.count(ch, w - 24, h - 20))
                link(c, ch)
            }
            else -> card(c, art, ch, w, h, kind == PhotoCountWidget::class.java)
        }
    }

    private fun RemoteViews.link(c: Context, ch: Character?) {
        setOnClickPendingIntent(R.id.root, Notify.open(c, ch?.id))
        setContentDescription(R.id.root, if (ch == null) t(R.string.widget_none) + ". " + t(R.string.widget_add) else if (!ch.known) "${ch.name}, ${ch.born}" else t(R.string.birthday_of, ch.name) + ": " + Dates.left(ch.daysLeft()))
    }

    private fun card(c: Context, art: WidgetArt, ch: Character?, w: Int, h: Int, count: Boolean, top: Boolean = false) = RemoteViews(c.packageName, if (art.stands(ch, h)) R.layout.w_stand else if (top) R.layout.w_hero else R.layout.w_photo).apply {
        if (ch != null && art.stands(ch, h)) {
            setImageViewBitmap(R.id.image, art.ground(ch, w, h, top))
            // The launcher may give less height than it says. The left part then keeps its shape and nothing is cut off.
            setImageViewBitmap(if (art.wide(w, h)) R.id.figure else R.id.figure_full, art.figure(ch, w, h, top))
        } else setImageViewBitmap(R.id.image, art.picture(ch, w, h, top))
        // The caption keeps the full width, so that a widget slightly off the reported size does not scale the words.
        val room = w - 32
        // Two pictures leave less room: beside them in a wide widget, only below them in others.
        val pair = ch != null && art.stands(ch, h) && art.pair(ch)
        val narrow = pair && art.wide(w, h)
        val right = art.wordsRight(ch, w, h) && (narrow || !pair)
        // On a low card a big number would stick out above it.
        val tall = (h * (1 - WidgetArt.LIFT)).toInt().let { if (it < 112 && art.stands(ch, h)) it else h }
        setImageViewBitmap(R.id.caption, when {
            ch == null -> art.caption(t(R.string.widget_none), t(R.string.widget_add), room, h)
            !ch.known -> art.caption(ch.name, ch.born, room, tall, right = right, narrow = narrow)
            // A big number on a small square would sit on the face.
            count && (maxOf(w, h) < 230 || pair && !narrow) -> art.caption(ch.name, if (ch.daysLeft() == 0) t(R.string.birthday_today) else Dates.left(ch.daysLeft()), room, tall)
            count -> art.caption(ch.name, Dates.brief(ch.next()), room, tall, ch.daysLeft(), if (art.stands(ch, h)) art.sceneTone(ch) else art.tone(ch), right, narrow)
            else -> art.caption(ch.name, if (ch.daysLeft() == 0) t(R.string.birthday_today) else ch.born, room, tall, right = right, narrow = narrow)
        })
        link(c, ch)
    }
    private const val ROW = 50

    /** The next birthday as a picture, the ones after it as rows. */
    private fun list(c: Context, art: WidgetArt, w: Int, h: Int): RemoteViews {
        val all = Store.upcoming().ifEmpty { Store.unknown() }
        val rows = all.drop(1).take(((h - 116) / ROW).coerceIn(0, 7))
        val hero = if (rows.isEmpty()) h else h - 12 - rows.size * ROW
        val stands = art.stands(all.firstOrNull(), hero)
        return RemoteViews(c.packageName, if (stands) R.layout.w_list_stand else R.layout.w_list).apply { fill(c, art, w, hero, all.firstOrNull(), rows, stands) }
    }

    private fun RemoteViews.fill(c: Context, art: WidgetArt, w: Int, h: Int, first: Character?, rows: List<Character>, stands: Boolean) {
        // Under a standing figure only the rows have a ground of their own.
        if (stands) setInt(R.id.rows, "setBackgroundResource", if (Store.dark) R.drawable.bg_ink_low else R.drawable.bg_paper_low)
        else setInt(R.id.root, "setBackgroundResource", if (Store.dark) R.drawable.bg_ink else R.drawable.bg_paper)
        setOnClickPendingIntent(R.id.root, Notify.open(c, null))
        removeAllViews(R.id.hero)
        addView(R.id.hero, card(c, art, first, w, h, true, rows.isNotEmpty()))
        removeAllViews(R.id.rows)
        setViewVisibility(R.id.rows, if (rows.isEmpty()) View.GONE else View.VISIBLE)
        rows.forEach { ch ->
            addView(R.id.rows, RemoteViews(c.packageName, R.layout.w_row).apply {
                setImageViewBitmap(R.id.image, art.row(ch, w - 32, ROW))
                setContentDescription(R.id.image, "${ch.name}, ${ch.born}" + if (ch.known) ", ${Dates.left(ch.daysLeft())}" else "")
                setOnClickPendingIntent(R.id.image, Notify.open(c, ch.id))
            })
        }
    }
}