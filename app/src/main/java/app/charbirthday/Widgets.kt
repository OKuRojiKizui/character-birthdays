package app.charbirthday

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews

abstract class BirthdayWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) {
        ids.forEach { Widgets.update(c, m, it, javaClass) }
        Alarms.hourly(c, Store.together().size > 1)
    }
    override fun onAppWidgetOptionsChanged(c: Context, m: AppWidgetManager, id: Int, o: Bundle) = Widgets.update(c, m, id, javaClass)
    override fun onDeleted(c: Context, ids: IntArray) = ids.forEach { Widgets.choose(it, null); Widgets.forget(it) }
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

    const val HOUR = 3600_000L

    /** Those who share a birthday, beginning with the one whose turn it is this hour. [taps]: how often "+1" was tapped. */
    fun turn(list: List<Character>, now: Long = System.currentTimeMillis(), taps: Int = 0): List<Character> =
        if (list.size < 2) list else ((now / HOUR + taps) % list.size).toInt().let { list.drop(it) + list.take(it) }

    private fun taps(widget: Int) = Store.prefs.getInt("widgetTaps$widget", 0)
    fun forget(widget: Int) = Store.prefs.edit().remove("widgetTaps$widget").apply()

    /** Shows the next of those who share the birthday, in this widget only. */
    fun next(c: Context, widget: Int) {
        val m = AppWidgetManager.getInstance(c) ?: return
        val kind = m.getAppWidgetInfo(widget)?.let { info -> kinds.find { it.name == info.provider.className } } ?: return
        Store.prefs.edit().putInt("widgetTaps$widget", (taps(widget) + 1) % 5040).apply() // divides evenly for up to 10 characters
        update(c, m, widget, kind)
    }

    fun updateAll(c: Context) {
        val m = AppWidgetManager.getInstance(c) ?: return
        val all = kinds.flatMap { k -> m.getAppWidgetIds(ComponentName(c, k)).map { it to k } }
        all.forEach { (id, k) -> update(c, m, id, k) }
        Alarms.hourly(c, all.isNotEmpty() && Store.together().size > 1)
    }

    fun update(c: Context, m: AppWidgetManager, id: Int, kind: Class<*>) {
        val o = m.getAppWidgetOptions(id)
        fun size(key: String, other: Int) = o.getInt(key).takeIf { it > 0 } ?: other
        val small = kind == CountWidget::class.java || kind == PhotoWidget::class.java
        val w = size(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, if (small) 160 else 330)
        val h = size(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, if (kind == ListWidget::class.java) 250 else 160)
        val pinned = Store.byId(chosen(id))
        val shared = if (pinned == null) turn(Store.together(), taps = taps(id)) else emptyList()
        val ch = pinned ?: shared.firstOrNull() ?: Store.lead()
        val more = (shared.size - 1).coerceAtLeast(0)
        m.updateAppWidget(id, both(c, kind, w, h, size(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, w), size(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, h), ch, more, id))
    }

    /** For the phone upright, [w] x [h], and on its side, where the widget gets a wider, lower box. */
    fun both(c: Context, kind: Class<*>, w: Int, h: Int, sideW: Int, sideH: Int, ch: Character?, more: Int, id: Int): RemoteViews {
        // Android refuses a widget whose pictures take more than one and a half screens, 4 bytes a dot; some room is left.
        val most = c.resources.displayMetrics.let { it.widthPixels.toLong() * it.heightPixels * 6 } * 95 / 100
        for (fine in listOf(1f, 0.8f, 0.65f, 0.5f, 0.4f)) {
            val art = WidgetArt(c, fine); val art2 = WidgetArt(c, fine)
            val views = RemoteViews(build(c, kind, sideW, sideH, ch, more, id, art), build(c, kind, w, h, ch, more, id, art2))
            if (art.used + art2.used <= most) return views
        }
        return WidgetArt(c, 0.3f).let { RemoteViews(build(c, kind, sideW, sideH, ch, more, id, it), build(c, kind, w, h, ch, more, id, WidgetArt(c, 0.3f))) }
    }

    /** [more]: how many others share the birthday of [ch]. The list works that out itself. */
    fun build(c: Context, kind: Class<*>, wDp: Int, hDp: Int, ch: Character?, more: Int = 0, id: Int = 0, art: WidgetArt = WidgetArt(c)): RemoteViews {
        val w = wDp.coerceIn(60, 900)
        val h = hDp.coerceIn(60, 900)
        return when (kind) {
            ListWidget::class.java -> list(c, art, w, h, id)
            CountWidget::class.java -> RemoteViews(c.packageName, R.layout.w_count).apply {
                setImageViewBitmap(R.id.image, art.sky(ch, w, h))
                setImageViewBitmap(R.id.caption, art.count(ch, w - 24, h - 20))
                badge(c, art, more, id)
                link(c, ch, more)
            }
            else -> card(c, art, ch, w, h, kind == PhotoCountWidget::class.java, more = more, id = id)
        }
    }

    /** [down]: where the card begins, below the top of the widget. */
    private fun RemoteViews.badge(c: Context, art: WidgetArt, more: Int, id: Int, down: Int = 0) {
        setViewVisibility(R.id.badge, if (more > 0) View.VISIBLE else View.GONE)
        if (more > 0) setImageViewBitmap(R.id.badge, art.badge(more))
        // Wide clear edges, so that a finger finds it.
        val d = c.resources.displayMetrics.density
        val near = (10 * d).toInt(); val far = (18 * d).toInt()
        setViewPadding(R.id.badge, far, down + near, near, far)
        setOnClickPendingIntent(R.id.badge, Notify.switch(c, id))
        setContentDescription(R.id.badge, t(R.string.widget_switch))
    }

    /** Makes "+1" behind the name take taps; [x] and [y] are its middle in the caption, in pixels from the left and from below. */
    private fun RemoteViews.nameBadge(c: Context, id: Int, x: Float, y: Float) {
        val d = c.resources.displayMetrics.density
        setViewVisibility(R.id.badge_place, View.VISIBLE)
        // The caption is 16 dp from the left and 12 from below; the part that takes taps is 52 x 44 dp.
        setViewPadding(R.id.badge_place, (x + (16 - 26) * d).toInt().coerceAtLeast(0), 0, 0, (y + (12 - 22) * d).toInt().coerceAtLeast(0))
        setOnClickPendingIntent(R.id.badge_name, Notify.switch(c, id))
        setContentDescription(R.id.badge_name, t(R.string.widget_switch))
    }
    private fun RemoteViews.link(c: Context, ch: Character?, more: Int) {
        setOnClickPendingIntent(R.id.root, Notify.open(c, ch?.id))
        setContentDescription(R.id.root, if (ch == null) t(R.string.widget_none) + ". " + t(R.string.widget_add) else if (!ch.known) "${ch.name}, ${ch.born}" else t(R.string.birthday_of, ch.name) + ": " + Dates.left(ch.daysLeft()) + if (more > 0) ", +$more" else "")
    }

    private fun card(c: Context, art: WidgetArt, ch: Character?, w: Int, h: Int, count: Boolean, top: Boolean = false, more: Int = 0, id: Int = 0) = RemoteViews(c.packageName, if (art.stands(ch, h)) R.layout.w_stand else if (top) R.layout.w_hero else R.layout.w_photo).apply {
        if (ch != null && art.stands(ch, h)) {
            setImageViewBitmap(R.id.image, art.ground(ch, w, h, top))
            // The launcher may give less height than it says. The left part then keeps its shape and nothing is cut off.
            val (used, other) = if (art.wide(w, h)) R.id.figure to R.id.figure_full else R.id.figure_full to R.id.figure
            setImageViewBitmap(used, art.figure(ch, w, h, top))
            // The launcher keeps the views when the widget is resized, so what the last shape used must be hidden.
            setViewVisibility(used, View.VISIBLE)
            setViewVisibility(other, View.GONE)
            setViewVisibility(R.id.badge_place, View.GONE)
        } else setImageViewBitmap(R.id.image, art.picture(ch, w, h, top))
        // The caption keeps the full width, so that a widget slightly off the reported size does not scale the words.
        val room = w - 32
        // Two pictures leave less room: beside them in a wide widget, only below them in others.
        val pair = ch != null && art.stands(ch, h) && art.pair(ch)
        val narrow = pair && art.wide(w, h)
        val right = art.wordsRight(ch, w, h) && (narrow || !pair)
        // In a small widget with two pictures both upper corners are taken, so "+1" goes behind the name.
        val inName = if (pair && !narrow) more else 0
        // On a low card a big number would stick out above it.
        val tall = (h * (1 - WidgetArt.LIFT)).toInt().let { if (it < 112 && art.stands(ch, h)) it else h }
        val today = ch != null && ch.known && ch.daysLeft() == 0
        val tone = if (ch != null && art.stands(ch, h)) art.sceneTone(ch) else art.tone(ch)
        setImageViewBitmap(R.id.caption, when {
            ch == null -> art.caption(t(R.string.widget_none), t(R.string.widget_add), room, h)
            !ch.known -> art.caption(ch.name, ch.born, room, tall, right = right, narrow = narrow)
            // A big number on a small square would sit on the face.
            count && (maxOf(w, h) < 230 || pair && !narrow) -> art.caption(ch.name, if (today) t(R.string.happy) else Dates.left(ch.daysLeft()), room, tall, tone = tone, more = inName, greet = today)
            count -> art.caption(ch.name, Dates.brief(ch.next()), room, tall, ch.daysLeft(), tone, right, narrow)
            else -> art.caption(ch.name, if (today) t(R.string.happy) else ch.born, room, tall, tone = tone, right = right, narrow = narrow, more = inName, greet = today)
        })
        badge(c, art, more - inName, id, if (art.stands(ch, h)) (h * WidgetArt.LIFT * c.resources.displayMetrics.density).toInt() else 0)
        art.mark?.let { (x, y) -> nameBadge(c, id, x, y) }
        link(c, ch, more)
    }
    private const val ROW = 50

    /** The next birthday as a picture, the ones after it as rows. */
    private fun list(c: Context, art: WidgetArt, w: Int, h: Int, id: Int): RemoteViews {
        val shared = Store.together()
        val room = ((h - 116) / ROW).coerceIn(0, 7)
        // They take turns only when not all of them fit.
        val more = (shared.size - 1 - room).coerceAtLeast(0)
        val all = Store.upcoming().let { if (more > 0) turn(shared, taps = taps(id)) + it.drop(shared.size) else it }.ifEmpty { Store.unknown() }
        val rows = all.drop(1).take(room)
        val hero = if (rows.isEmpty()) h else h - 12 - rows.size * ROW
        val stands = art.stands(all.firstOrNull(), hero)
        return RemoteViews(c.packageName, if (stands) R.layout.w_list_stand else R.layout.w_list).apply { fill(c, art, w, hero, all.firstOrNull(), rows, stands, more, id) }
    }

    private fun RemoteViews.fill(c: Context, art: WidgetArt, w: Int, h: Int, first: Character?, rows: List<Character>, stands: Boolean, more: Int, id: Int) {
        // Under a standing figure only the rows have a ground of their own.
        if (stands) setInt(R.id.rows, "setBackgroundResource", if (Store.dark) R.drawable.bg_ink_low else R.drawable.bg_paper_low)
        else setInt(R.id.root, "setBackgroundResource", if (Store.dark) R.drawable.bg_ink else R.drawable.bg_paper)
        setOnClickPendingIntent(R.id.root, Notify.open(c, null))
        removeAllViews(R.id.hero)
        addView(R.id.hero, card(c, art, first, w, h, true, rows.isNotEmpty(), more, id))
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