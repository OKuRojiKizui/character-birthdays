package app.charbirthday

import android.app.AlarmManager
import android.graphics.Color
import org.junit.Assert.*
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDate

/** Characters who share a birthday, and characters that come without a new version of the app. */
class ShareTest : Base() {
    private fun on(name: String, days: Long, vararg im: String) = LocalDate.now().plusDays(days).let { Character(id = name, name = name, day = it.dayOfMonth, month = it.monthValue, images = im.toList(), fy = 0.3f) }

    @Test fun widgetsTakeTurns() {
        val a = on("Anna", 5); val b = on("Bea", 5); val x = on("Cleo", 9)
        Store.save(c, listOf(x, b, a))
        assertEquals(listOf("Anna", "Bea"), Store.together().map { it.name })
        val hours = (0L..5L).map { Widgets.turn(Store.together(), it * Widgets.HOUR + 5).first().name }
        assertEquals(listOf("Anna", "Bea", "Anna", "Bea", "Anna", "Bea"), hours)
        assertEquals(hours[1], Widgets.turn(Store.together(), 2 * Widgets.HOUR - 1).first().name) // the same all through an hour
        assertEquals(listOf("Anna", "Bea", "Anna"), (0..2).map { Widgets.turn(Store.together(), 0, it).first().name })
        assertEquals(emptyList<Character>(), Widgets.turn(emptyList()))
        Store.save(c, listOf(x)); assertEquals(1, Store.together().size)
        Store.save(c, emptyList()); assertEquals(0, Store.together().size)
        // The alarm comes while it is needed only.
        fun hourly() = shadowOf(c.getSystemService(AlarmManager::class.java)).scheduledAlarms.count { shadowOf(it.operation).savedIntent.action == "app.charbirthday.HOURLY" }
        Alarms.hourly(c, true); Alarms.hourly(c, true); assertEquals(1, hourly())
        Alarms.hourly(c, false); assertEquals(0, hourly())
    }

    @Test fun badgeIsShown() {
        val im = Samples.draw(0xFFFFB3A6, 0xFF7A2F3A, 0xFFFFE3DC)
        Store.save(c, listOf(on("Anna", 5, im), on("Bea", 5), on("Cleo", 9)))
        fun badge(k: Class<*>, w: Int, h: Int, more: Int) = Widgets.build(c, k, w, h, Store.lead(), more).apply(c, android.widget.FrameLayout(c)).findViewById<android.view.View>(R.id.badge).visibility == android.view.View.VISIBLE
        for (k in Widgets.kinds.take(3)) for ((w, h) in listOf(330 to 160, 160 to 160, 110 to 80, 60 to 60)) { assertTrue(badge(k, w, h, 1)); assertFalse(badge(k, w, h, 0)); save("b-${k.simpleName}-$w-$h", draw(k, w, h, 1)) }
        // A long name leaves room for it.
        Store.save(c, listOf(on("Anna Maria von Battenberg", 5, im), on("Bea", 5)))
        for (k in Widgets.kinds.take(3)) for ((w, h) in listOf(330 to 160, 160 to 160)) save("b-long-${k.simpleName}-$w", draw(k, w, h, 1))
        Store.save(c, listOf(on("Anna", 5, im), on("Bea", 5), on("Cleo", 9)))
        // The list shows both when there is room, and takes turns when there is not.
        assertFalse(badge(ListWidget::class.java, 330, 330, 0)); assertTrue(badge(ListWidget::class.java, 330, 160, 0))
        save("b-list-low", draw(ListWidget::class.java, 330, 160))
    }

    /** A tap on "+1" changes that widget at once, and no other. */
    @Test fun tapShowsTheNext() {
        Store.save(c, listOf(on("Anna", 5), on("Bea", 5)))
        val m = android.appwidget.AppWidgetManager.getInstance(c)
        val (one, two) = shadowOf(m).createWidgets(CountWidget::class.java, R.layout.w_count, 2).toList()
        for (id in listOf(one, two)) shadowOf(m).addBoundWidget(id, android.appwidget.AppWidgetProviderInfo().apply { provider = android.content.ComponentName(c, CountWidget::class.java) })
        fun said(id: Int): String { Widgets.update(c, m, id, CountWidget::class.java); return shadowOf(m).getViewFor(id).findViewById<android.view.View>(R.id.root).contentDescription.toString().substringBefore("\u0027") }
        val first = said(one); assertEquals(first, said(two))
        fun tap(id: Int) { assertTrue(shadowOf(m).getViewFor(id).findViewById<android.view.View>(R.id.badge).performClick()); shadowOf(android.os.Looper.getMainLooper()).idle() }
        tap(one); assertEquals(setOf("Anna", "Bea"), setOf(first, said(one))); assertEquals(first, said(two))
        tap(one); assertEquals(first, said(one))
    }

    private fun file(list: List<Character>): ByteArray { val was = Store.characters; Store.save(c, list); val b = ByteArrayOutputStream().also { Backup.write(it) }.toByteArray(); Store.save(c, was); return b }
    private fun take(b: ByteArray, saved: Long, all: Boolean = false): Pack.Added = Backup.unpack(ByteArrayInputStream(b)).let { Pack.add(c, it, Pack.marks(Store.characters + it), all, saved) }

    @Test fun correctedBirthdaysArrive() {
        Store.prefs.edit().remove("givenDays").remove("packSaved").remove("packFile").commit()
        Roster.seed(c)
        fun of(name: String) = Store.characters.single { it.name == name }
        fun day(name: String) = of(name).let { "${it.day}/${it.month}" }
        val base = Store.characters
        val none = Character(id = "new", name = "Kotoha", day = 0, month = 0)
        val first = file(base + none)
        assertEquals(Pack.Added(1, 0, 0), take(first, 100))
        // This phone's owner changed one of them.
        Store.put(c, of("Tanaka Erin").copy(day = 9, month = 9))
        // The next file corrects two, fills in one and brings a new one.
        val fixed = base.map { when (it.name) { "Asakura Mai" -> it.copy(day = 31); "Tanaka Erin" -> it.copy(day = 2); else -> it } } + none.copy(day = 3, month = 4) + Character(id = "n2", name = "Luise", day = 5, month = 5, images = emptyList())
        val second = file(fixed)
        assertEquals(Pack.Added(1, 0, 2), take(second, 200))
        assertEquals(listOf("31/3", "9/9", "3/4", "5/5"), listOf("Asakura Mai", "Tanaka Erin", "Kotoha", "Luise").map { day(it) })
        // The older file inside an app update does not turn that back.
        assertEquals(Pack.Added(0, 0, 0), take(first, 100)); assertEquals("31/3", day("Asakura Mai")); assertEquals("3/4", day("Kotoha"))
        // Again the same, and a later correction of the correction.
        assertEquals(Pack.Added(0, 0, 0), take(second, 200))
        assertEquals(1, take(file(fixed.map { if (it.name == "Asakura Mai") it.copy(day = 29) else it }), 300).birthdays); assertEquals("29/3", day("Asakura Mai"))
        // Deleted here: stays deleted.
        Store.remove(c, "n2"); take(second, 400); assertTrue(Store.characters.none { it.name == "Luise" })
        // A character of one's own with the same name keeps its day.
        Store.save(c, Store.characters.filter { it.id != "new" } + Character(id = "mine", name = "kotoha", day = 1, month = 1))
        take(file(fixed), 500); assertEquals(1, Store.byId("mine")!!.day)
        Store.prefs.edit().remove("givenDays").remove("packSaved").commit()
    }

    @Test fun picturesArriveOnce() {
        Store.prefs.edit().remove("givenDays").remove("packSaved").commit()
        val x = Character(id = "x", name = "X", day = 1, month = 2, images = listOf(picture(Color.CYAN)))
        val one = file(listOf(x)); take(one, 10)
        val two = ByteArrayOutputStream().also { Store.save(c, listOf(Store.byId("x")!!.let { it.copy(images = it.images + picture(Color.RED)) })); Backup.write(it) }.toByteArray()
        Store.save(c, emptyList()); Store.prefs.edit().remove("given").commit(); take(one, 10)
        assertEquals(Pack.Added(0, 1, 0), take(two, 20)); assertEquals(2, Store.byId("x")!!.images.size)
        assertEquals(Pack.Added(0, 0, 0), take(two, 30)); assertEquals(2, Store.imageDir.list()!!.size)
    }

    @Test fun fileTellsWhenItWasMade() {
        Store.save(c, listOf(Character(name = "A")))
        var at = 0L
        Backup.unpack(ByteArrayInputStream(ByteArrayOutputStream().also { Backup.write(it) }.toByteArray())) { at = it }
        assertTrue(Math.abs(System.currentTimeMillis() - at) < 60_000)
    }

    @Test fun newestDataFileIsChosen() {
        val a = Updates.parseData("""{"tag_name":"characters","assets":[{"id":1,"name":"character-birthdays-2026-12-29.zip","updated_at":"2026-12-29T05:00:00Z","browser_download_url":"https://e/1","size":5},{"id":2,"name":"character-birthdays-2027-01-02.zip","updated_at":"2027-01-02T05:00:00Z","browser_download_url":"https://e/2","size":6},{"id":3,"name":"x.txt","updated_at":"2028-01-02T05:00:00Z","browser_download_url":"https://e/3","size":6}]}""")!!
        assertEquals("https://e/2", a.url); assertEquals(6, a.size)
        assertNull(Updates.parseData("""{"assets":[]}"""))
    }
}