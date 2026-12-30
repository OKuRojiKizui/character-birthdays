package app.charbirthday

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.view.View
import android.widget.FrameLayout
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class EmptyApp : App() { override fun fill() = Unit }

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = EmptyApp::class, sdk = [34], qualifiers = "w390dp-h844dp-xhdpi")
abstract class Base {
    protected val c: Context get() = RuntimeEnvironment.getApplication()
    protected val shots = File("build/shots").apply { mkdirs() }

    @Before fun clean() {
        background = kotlinx.coroutines.Dispatchers.Unconfined
        Store.save(c, emptyList())
        Store.prefs.edit().remove("given").remove("givenDays").remove("packSaved").remove("packOff").commit()
        Lang.pick(c, "en")
    }

    protected fun openPack() = Backup.unpack(File("src/main/assets/pack.zip").inputStream()).let { Pack.add(c, it, Pack.marks(Store.characters + it)) }

    protected fun picture(color: Int): String {
        val f = File(c.cacheDir, "in$color.png")
        val b = Bitmap.createBitmap(600, 900, Bitmap.Config.ARGB_8888)
        Canvas(b).apply {
            drawColor(color)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.color = Color.WHITE; drawCircle(300f, 330f, 150f, p)
            p.color = Color.DKGRAY; drawRect(150f, 520f, 450f, 900f, p)
        }
        f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return Store.addImage(c, Uri.fromFile(f))
    }

    protected fun sample() {
        val t = LocalDate.now()
        fun at(name: String, days: Long, vararg im: String) = t.plusDays(days).let { Character(name = name, day = it.dayOfMonth, month = it.monthValue, note = "Sample note", images = im.toList()) }
        Store.save(c, listOf(at("Orion", 25), at("Lumia", 3, picture(0xFF6FA8AD.toInt()), picture(0xFFF6C9C1.toInt())), at("Seren", 12, picture(0xFFC9D5EA.toInt()))))
    }

    /** Draws a view through the graphics pipeline a phone uses; a plain bitmap canvas cannot draw layers. */
    protected fun photo(v: View): Bitmap {
        val node = android.graphics.RenderNode("photo").apply { setPosition(0, 0, v.width, v.height) }
        v.draw(node.beginRecording(v.width, v.height)); node.endRecording()
        android.media.ImageReader.newInstance(v.width, v.height, android.graphics.PixelFormat.RGBA_8888, 1).use { reader ->
            val r = android.graphics.HardwareRenderer().apply { setSurface(reader.surface); setContentRoot(node); createRenderRequest().setWaitForPresent(true).syncAndDraw() }
            val p = reader.acquireNextImage().planes[0]
            val wide = Bitmap.createBitmap(p.rowStride / p.pixelStride, v.height, Bitmap.Config.ARGB_8888).apply { copyPixelsFromBuffer(p.buffer) }
            r.destroy()
            return Bitmap.createBitmap(wide, 0, 0, v.width, v.height)
        }
    }

    protected fun draw(k: Class<*>, wDp: Int, hDp: Int, more: Int = 0): Bitmap {
        val w = wDp * 2; val h = hDp * 2
        val v = Widgets.build(c, k, wDp, hDp, Store.lead(), more).apply(c, FrameLayout(c))
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
        assertFalse(v.findViewById<View>(R.id.root).contentDescription.isNullOrEmpty() && k != ListWidget::class.java)
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
            Canvas(it).apply { clipPath(android.graphics.Path().apply { addRoundRect(0f, 0f, w.toFloat(), h.toFloat(), 40f, 40f, android.graphics.Path.Direction.CW) }); v.draw(this) }
        }
    }

    protected fun save(name: String, b: Bitmap) = File(shots, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }

}

class DataTest : Base() {
    @Test fun dates() {
        val d = LocalDate.of(2026, 12, 25)
        assertEquals(LocalDate.of(2026, 12, 25), Dates.next(25, 12, d))
        assertEquals(LocalDate.of(2027, 12, 24), Dates.next(24, 12, d))
        assertEquals(LocalDate.of(2027, 2, 28), Dates.next(29, 2, d))
        assertEquals(LocalDate.of(2028, 2, 29), Dates.next(29, 2, LocalDate.of(2027, 3, 1)))
        assertEquals("Monday, 28 December", Dates.full(LocalDate.of(2026, 12, 28)))
        assertFalse(Dates.valid(30, 2))
    }

    @Test fun alarmTime() {
        val now = LocalDateTime.of(2026, 12, 25, 8, 0)
        assertEquals(now.plusDays(1), Alarms.nextAt(LocalTime.of(8, 0), now))
        assertEquals(now.plusHours(1), Alarms.nextAt(LocalTime.of(9, 0), now))
    }

    @Test fun whoIsAnnounced() {
        val d = LocalDate.of(2026, 12, 25)
        val list = listOf(Character(name = "0", day = 25, month = 12), Character(name = "1", day = 26, month = 12), Character(name = "7", day = 1, month = 1), Character(name = "3", day = 28, month = 12), Character(name = "off", day = 25, month = 12, notify = false))
        assertEquals(listOf("0", "1", "7"), Notify.due(list, d) { true }.map { it.name })
        assertEquals(listOf("0"), Notify.due(list, d) { it == 0 }.map { it.name })
    }

    @Test fun notificationAndSnooze() {
        val app = c as Application
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val t = LocalDate.now()
        Store.save(c, listOf(Character(name = "Lumia", day = t.dayOfMonth, month = t.monthValue, images = listOf(picture(Color.CYAN)))))
        AlarmReceiver().onReceive(c, Intent("app.charbirthday.DAILY"))
        val n = shadowOf(c.getSystemService(NotificationManager::class.java)).allNotifications.single()
        assertEquals("Today is Lumia's birthday", n.extras.getString("android.title"))
        assertEquals(1, n.actions.size)
        val alarms = shadowOf(c.getSystemService(AlarmManager::class.java))
        val before = alarms.scheduledAlarms.size
        AlarmReceiver().onReceive(c, shadowOf(n.actions[0].actionIntent).savedIntent)
        assertEquals(before + 1, alarms.scheduledAlarms.size)
    }

    @Test fun dataMovesToAnotherPhone() {
        sample()
        val was = Store.characters
        val zip = ByteArrayOutputStream().also { Backup.write(it) }.toByteArray()
        Store.save(c, emptyList())
        assertEquals(0, Store.imageDir.list()!!.size)
        assertEquals(3, Backup.read(c, ByteArrayInputStream(zip)))
        assertEquals(was.map { it.name to it.images.size }, Store.characters.map { it.name to it.images.size })
        assertNotNull(Store.bitmap(Store.characters[1].images[0], 200))
        Backup.read(c, ByteArrayInputStream(zip)) // again: replaces, no duplicates
        assertEquals(3, Store.characters.size)
        assertEquals(3, Store.imageDir.list()!!.size)
        assertThrows(Exception::class.java) { Backup.read(c, ByteArrayInputStream("junk".toByteArray())) }
        assertEquals(3, Store.characters.size)
        Store.init(c) // restart
        assertEquals(3, Store.characters.size)
    }

    @Test fun manyAtOnce() {
        val r = Bulk.parse("""
            Sigrid Ulvhern 5 กุมภาพันธ์
            Anna M. Battenberg  22 พฤศจิกายน
            ลูเมีย 25/12
            2B 9 ก.พ. 2550
            Zero 12 5 พ.ค.
            Mai 30-3-2008
            Ren 14 May
            Nono 31ธันวาคม
            ไม่มีวันเกิด
            Bad 31 กุมภาพันธ์
            Old 1/1
            ren 1/1
        """, listOf(Character(name = "OLD")))
        assertEquals(listOf("Sigrid Ulvhern 5/2", "Anna M. Battenberg 22/11", "ลูเมีย 25/12", "2B 9/2", "Zero 12 5/5", "Mai 30/3", "Ren 14/5", "Nono 31/12"), r.added.map { "${it.name} ${it.day}/${it.month}" })
        assertEquals(listOf("ไม่มีวันเกิด", "Bad 31 กุมภาพันธ์"), r.unread)
        assertEquals(listOf("Old", "ren"), r.known)
    }

    @Test fun birthdayMayBeUnknown() {
        val t = LocalDate.now()
        val a = Character(name = "Known", day = t.dayOfMonth, month = t.monthValue); val b = Character(name = "Later", day = 0, month = 0, images = listOf(picture(Color.CYAN)))
        Store.save(c, listOf(b, a))
        val zip = ByteArrayOutputStream().also { Backup.write(it) }.toByteArray()
        Store.init(c) // restart
        assertEquals(listOf("Later", "Known"), Store.characters.map { it.name })
        assertEquals(listOf("Known"), Store.upcoming().map { it.name }); assertEquals(listOf("Later"), Store.unknown().map { it.name })
        assertEquals("Known", Store.lead()!!.name)
        for (d in 0L..400) assertTrue(Notify.due(Store.characters, t.plusDays(d)) { true }.none { it.name == "Later" })
        Store.save(c, emptyList())
        assertEquals(2, Backup.read(c, ByteArrayInputStream(zip)))
        val got = Store.unknown().single(); assertEquals(1, got.images.size); assertFalse(got.known)
        // The day is learned: it counts from then on.
        Store.put(c, got.copy(day = t.dayOfMonth, month = t.monthValue))
        assertEquals(2, Notify.due(Store.characters, t) { true }.size)
        // Damaged dates are still refused.
        assertEquals(0, Codec.fromJson("""{"characters":[{"id":"x","name":"x","day":0,"month":5},{"id":"y","name":"y","day":31,"month":2}]}""").size)
        val r = Bulk.parse("Kotoha\nMai 30/3\nBad 31/2\nKnown\n---", listOf(a), true)
        assertEquals(listOf("Kotoha 0/0", "Mai 30/3"), r.added.map { "${it.name} ${it.day}/${it.month}" })
        assertEquals(listOf("Bad 31/2", "---"), r.unread); assertEquals(listOf("Known"), r.known)
    }

    @Test fun englishDatesInLists() {
        val r = Bulk.parse("A 5 February\nB 5 Feb\nC 28 December 2008\nD 14 Sept\nE 1 may", emptyList())
        assertEquals(listOf("A 5/2", "B 5/2", "C 28/12", "D 14/9", "E 1/5"), r.added.map { "${it.name} ${it.day}/${it.month}" })
    }

    /** What comes with the app fills in what is missing; the phone's own data wins and deleted things stay deleted. */
    @Test fun packAddsWhatIsMissing() {
        background = object : kotlinx.coroutines.CoroutineDispatcher() { override fun dispatch(context: kotlin.coroutines.CoroutineContext, block: Runnable) = Unit } // no search for faces here
        // A new phone.
        Roster.seed(c); openPack()
        assertEquals(34, Store.characters.size); assertEquals(17, Store.upcoming().size)
        fun files() = Store.imageDir.list()!!.toSet()
        fun shown() = Store.characters.flatMap { it.images }
        assertEquals(62, shown().size); assertEquals(shown().toSet(), files())
        for (i in shown()) assertNotNull(Store.bitmap(i, 64))
        // The next version with the same data changes nothing.
        val was = Store.characters
        openPack(); assertEquals(was, Store.characters); assertEquals(shown().toSet(), files())
        // Own changes and deletions survive it.
        val nono = was.single { it.name == "Haibara Nono" }; val yuki = was.single { it.name == "Sakaba Yuki" }
        val own = picture(5)
        Store.save(c, was.filter { it.name != "Kurosagi Mio" }.map { when (it.id) { nono.id -> it.copy(images = listOf(own, it.images[1]), note = "mine", day = 30); yuki.id -> it.copy(day = 3, month = 4); else -> it } })
        val changed = Store.characters
        openPack(); assertEquals(changed, Store.characters); assertEquals(shown().toSet(), files())
        // A phone that had 1.9: names only, one deleted, one added by hand without a picture.
        Store.save(c, emptyList()); Store.prefs.edit().remove("given").commit()
        Roster.seed(c)
        Store.save(c, Store.characters.filter { it.name != "Asakura Mai" } + Character(id = "own", name = "sakaba yuki", day = 3, month = 4) + Character(name = "Mine"))
        openPack()
        assertEquals(34, Store.characters.size) // 16 + 17 (one of them is "own") + Mine
        assertTrue(Store.characters.none { it.name == "Asakura Mai" })
        Store.byId("own")!!.let { assertEquals(2, it.images.size); assertEquals(3, it.day) }
        assertEquals(2, Store.characters.single { it.name == "Haibara Nono" }.images.size)
        // The phone the data came from: the same pictures are not doubled.
        Store.save(c, emptyList()); Store.prefs.edit().remove("given").commit()
        Backup.read(c, File("src/main/assets/pack.zip").inputStream())
        val source = Store.characters
        openPack(); assertEquals(source, Store.characters); assertEquals(62, files().size)
    }

    /** After "Delete all data" nothing is left, and an update adds nothing until it is asked to. */
    @Test fun everythingCanBeDeleted() {
        background = object : kotlinx.coroutines.CoroutineDispatcher() { override fun dispatch(context: kotlin.coroutines.CoroutineContext, block: Runnable) = Unit }
        Roster.seed(c); openPack()
        Store.save(c, Store.characters + Character(name = "Mine", images = listOf(picture(7)), note = "secret"))
        Backup.dataFile(c); Widgets.choose(5, Store.characters[0].id); Store.hour = 21
        Store.clear(c)
        assertEquals(0, Store.characters.size); assertEquals(0, Store.imageDir.list()!!.size)
        assertFalse(File(c.cacheDir, "share").exists()); assertNull(Widgets.chosen(5)); assertEquals(21, Store.hour)
        Store.hour = 8
        Store.init(c); assertEquals(0, Store.characters.size) // restart
        openPack(); assertEquals(0, Store.characters.size); assertEquals(0, Store.imageDir.list()!!.size) // update
        // Another game: own characters stay alone.
        Store.put(c, Character(name = "Hero", day = 4, month = 5))
        openPack(); assertEquals(listOf("Hero"), Store.characters.map { it.name })
        // The original ones come back beside them, also those deleted before.
        val new = Backup.unpack(File("src/main/assets/pack.zip").inputStream())
        Pack.add(c, new, Pack.marks(new), true); Pack.off = false
        assertEquals(35, Store.characters.size); assertEquals(62, Store.imageDir.list()!!.size)
        val was = Store.characters; openPack(); assertEquals(was, Store.characters)
    }

    @Test fun versionsAreCompared() {
        for ((a, b) in listOf("1.10" to "1.9", "v2.0" to "1.10", "1.10.1" to "1.10", "1.11" to "1.10-beta")) { assertTrue(Updates.newer(a, b)); assertFalse(Updates.newer(b, a)) }
        for (s in listOf("1.10", "v1.10", "1.10.0", "1.10-beta")) assertFalse(Updates.newer(s, "1.10"))
        val r = Updates.parse("""{"tag_name":"v1.11","body":"New","assets":[{"name":"notes.txt","browser_download_url":"x","size":1},{"name":"CharacterBirthday-1.11.apk","browser_download_url":"https://e/a.apk","size":5}]}""")
        assertEquals(Release("1.11", "New", "https://e/a.apk", 5), r)
        assertNull(Updates.parse("""{"tag_name":"v1","assets":[]}"""))
    }
    @Test fun picturesFindTheirCharacter() {
        Roster.seed(c)
        fun who(f: String) = Pictures.match(f, Store.characters)?.name
        for (ch in Store.characters) {
            assertEquals(ch.name, who("${ch.name}.png"))
            assertEquals(ch.name, who(ch.name.lowercase().replace(" ", "_") + "_02.jpg"))
            assertEquals(ch.name, who(ch.name.replace(" ", "") + ".webp"))
        }
        assertEquals("Mitsukoe Runa", who("Runa Mitsukoe (1).png"))
        assertEquals("Mitsukoe Runa", who("runa2.jpg"))
        assertEquals("Shiranui Ren", who("ren.png"))
        assertEquals("Anna M. Battenberg", who("Anna.png"))
        for (f in listOf("children.png", "IMG_20261227.jpg", "Runa and Ren.png", "m.png", "", ".png")) assertNull(f, who(f))
        // The game's own file names.
        for ((f, n) in listOf("luna" to "Mitsukoe Runa", "mai" to "Asakura Mai", "erin" to "Tanaka Erin", "anna" to "Anna M. Battenberg", "chikage" to "Takarabe Chikage", "shion" to "Nowatari Shion")) {
            assertEquals(n, who("$f.webp")); assertEquals(n, who("$f-effect.webp"))
        }
        assertEquals("Shiranui Ren", who("ren-effect (1).webp"))
        for (f in listOf("maintenance", "lea", "luise-effect", "intern-a", "clerical", "assistant-cat", "general-affairs")) assertNull(f, who("$f.webp"))
        val more = Store.characters + Character(name = "Runa Other") + Character(name = "ลูเมีย")
        assertNull(Pictures.match("runa.png", more))
        assertEquals("ลูเมีย", Pictures.match("ลูเมีย 1.png", more)?.name)
    }

    @Test fun picturesAreAddedToAlbums() {
        sample()
        val (none, two) = Store.characters
        val old = two.images
        val a = picture(1); val b = picture(2); val x = picture(3)
        Pictures.save(c, listOf(Found(a, "a", none.id), Found(b, "b", two.id), Found(x, "x", none.id)))
        assertEquals(listOf(a, x), Store.byId(none.id)!!.images)
        assertEquals(old + b, Store.byId(two.id)!!.images)
    }

    @Test fun rosterComesOnceAndRepeatsYearly() {
        Roster.seed(c)
        assertEquals(17, Store.characters.size)
        val ids = Store.characters.map { it.id }
        val zip = ByteArrayOutputStream().also { Backup.write(it) }.toByteArray()
        Store.save(c, emptyList())
        Roster.seed(c)
        assertEquals(ids, Store.characters.map { it.id })
        Backup.read(c, ByteArrayInputStream(zip))
        assertEquals(17, Store.characters.size)
        val runa = Store.characters.single { it.name == "Mitsukoe Runa" }
        for (y in 2026..2030) assertEquals(LocalDate.of(y, 12, 28), runa.next(LocalDate.of(y - 1, 12, 29)))
    }
}

class ScreenTest : Base() {
    @get:Rule val ui = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private fun shot(name: String) {
        ui.waitForIdle()
        Thread.sleep(400) // pictures decode on another thread
        ui.waitForIdle()
        // Travelling pictures need the hardware way of drawing.
        ui.runOnUiThread { save(name, photo(ui.activity.window.decorView)) }

    }

    @Test fun emptyStart() { ui.setContent { AppTheme { Root() } }; shot("0-empty") }

    @Test fun trialSamples() {
        Roster.seed(c); openPack()

        ui.setContent { AppTheme { Root() } }
        shot("6-trial")
    }

    @Test fun addMany() {
        Roster.seed(c)
        ui.setContent { AppTheme { Root() } }
        shot("7-roster")
        ui.onNodeWithContentDescription("Add character").performClick()
        shot("8-add")
        ui.onNodeWithText("Add several at once").performClick()
        ui.onNodeWithText("Names and birthdays").performTextInput("Lumia 25/12\nSeren 3 January\nHaibara Nono 31/12\nSomeone")
        shot("9-many")
        ui.onNodeWithText("Add 2 characters").performScrollTo().performClick()
        ui.waitForIdle()
        assertEquals(19, Store.characters.size)
    }

    @Test fun addManyPictures() {
        Roster.seed(c)
        val runa = Store.characters.single { it.name == "Mitsukoe Runa" }
        ui.setContent { AppTheme { PicturesScreen(listOf(Found(picture(0xFFF6C9C1.toInt()), "IMG_0001.jpg", ""), Found(picture(0xFF6FA8AD.toInt()), "Mitsukoe Runa.png", runa.id))) { } } }
        shot("10-pictures")
        ui.onNodeWithText("Add 1 picture").assertExists()
        ui.onNodeWithContentDescription("Character for IMG_0001.jpg: Choose a character").performClick()
        ui.onNodeWithText("Asakura Mai").performScrollTo().performClick()
        ui.onNodeWithText("Add 2 pictures").performClick()
        ui.waitForIdle()
        assertEquals(setOf("Asakura Mai", "Mitsukoe Runa"), Store.characters.filter { it.images.size == 1 }.map { it.name }.toSet())
    }

    @Test fun lightAndDark() {
        assertTrue(Store.dark)
        sample()
        ui.setContent { AppTheme { Root() } }
        ui.onNodeWithText("Settings").performClick()
        ui.onNodeWithText("Dark background").performScrollTo().performClick()
        shot("11-light-settings")
        assertFalse(Store.dark)
        Store.init(c) // restart
        assertFalse(Store.dark)
        ui.onNodeWithText("Calendar").performClick(); shot("11-light-calendar")
        ui.onNodeWithText("Birthdays").performClick(); shot("11-light-home")
        ui.onNodeWithContentDescription("Add character").performClick(); shot("11-light-edit")
        Store.dark = true
    }

    @Test fun unknownBirthdays() {
        ui.setContent { AppTheme { Root() } }
        ui.onNodeWithText("Add character").performClick()
        ui.onNodeWithText("Character name").performTextInput("Kotoha")
        ui.onNodeWithText("I do not know it yet").performScrollTo().performClick()
        ui.onNodeWithText("Notify me of this birthday").assertDoesNotExist()
        shot("12-unknown-edit")
        ui.onNodeWithText("Save").performScrollTo().performClick()
        shot("12-unknown-alone")
        assertFalse(Store.characters.single().known)
        val kotoha = Store.characters
        sample()
        Store.save(c, Store.characters + kotoha + Character(name = "Luise", day = 0, month = 0, images = listOf(picture(0xFFC9A86A.toInt()))))
        ui.waitForIdle()
        ui.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Luise")); shot("12-unknown-list")
        ui.onNodeWithText("Calendar").performClick(); shot("12-unknown-calendar")
        ui.onNodeWithText("Birthdays").performClick()
        ui.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Luise"))
        ui.onNodeWithText("Luise").performClick(); shot("12-unknown-detail")
        ui.onNodeWithText("Add birthday").performScrollTo().performClick()
        ui.onNodeWithText("I do not know it yet").performScrollTo().performClick()
        ui.onNodeWithText("Save").performScrollTo().performClick()
        ui.waitForIdle()
        assertEquals(0, Store.characters.single { it.name == "Luise" }.daysLeft())
    }

    @Test fun namesOnly() {
        ui.setContent { AppTheme { BulkScreen { } } }
        ui.onNodeWithText("Names and birthdays").performTextInput("Kotoha\nLuise\nSeren 3 January")
        ui.onNodeWithText("Add 1 character").assertExists()
        ui.onNodeWithText("Also add names without a birthday").performScrollTo().performClick()
        shot("12-unknown-many")
        ui.onNodeWithText("Add 3 characters").performScrollTo().performClick()
        ui.waitForIdle()
        assertEquals(listOf("Kotoha", "Luise"), Store.unknown().map { it.name })
    }

    @Test fun deleteAll() {
        sample()
        ui.setContent { AppTheme { Root(startTab = 2) } }
        ui.onNodeWithText("Add the original characters").assertDoesNotExist()
        ui.onNodeWithText("Delete all data").performScrollTo().performClick()
        shot("13-delete-ask")
        ui.onNodeWithText("Cancel").performClick(); ui.waitForIdle()
        assertEquals(3, Store.characters.size)
        ui.onNodeWithText("Delete all data").performScrollTo().performClick()
        ui.onNodeWithText("Delete all").performClick(); ui.waitForIdle()
        assertEquals(0, Store.characters.size)
        ui.onNodeWithText("Delete all data").assertDoesNotExist()
        ui.onNodeWithText("Add the original characters").performScrollTo(); shot("13-deleted")
        ui.onNodeWithText("Birthdays").performClick(); shot("13-deleted-home")
        ui.onNodeWithText("No characters yet").assertIsDisplayed()
    }

    @Test fun birthdayIsCelebrated() {
        val d = LocalDate.now()
        val ch = Character(name = "Lumia", day = d.dayOfMonth, month = d.monthValue, images = listOf(Samples.draw(0xFFFFB3A6, 0xFF7A2F3A, 0xFFFFE3DC)), fy = 0.3f)
        Store.save(c, listOf(ch))
        ui.setContent { AppTheme { Root() } }
        ui.onNodeWithText("Happy birthday").assertIsDisplayed(); shot("15-party-home")
        ui.onNodeWithText("Lumia").performClick(); shot("15-party-detail")
        ui.onNodeWithText("Happy birthday").assertExists()
        ui.onNodeWithContentDescription("Back").performClick()
        d.plusDays(1).let { Store.save(c, listOf(ch.copy(day = it.dayOfMonth, month = it.monthValue))) }
        ui.waitForIdle(); ui.onNodeWithText("Happy birthday").assertDoesNotExist()
    }

    @Test fun listStaysWhereItWas() {
        Roster.seed(c)
        ui.setContent { AppTheme { Root() } }
        val name = Store.upcoming()[12].name
        ui.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(name))
        ui.onNodeWithText(name).performClick()
        ui.onNodeWithContentDescription("Back").performClick()
        ui.onNodeWithText(name).assertIsDisplayed()
        // Deleting goes back to the list as well.
        ui.onNodeWithText(name).performClick()
        ui.onNodeWithText("Delete this character").performScrollTo().performClick()
        ui.onNodeWithText("Delete").performClick()
        ui.onNodeWithText(name).assertDoesNotExist()
        assertEquals(16, Store.characters.size)
    }

    @Test fun walkThrough() {
        sample()
        ui.setContent { AppTheme { Root() } }
        shot("1-home")
        ui.onNodeWithText("Calendar").performClick(); shot("2-calendar")
        ui.onNodeWithText("Settings").performClick(); shot("5-settings")
        ui.onNodeWithText("Import data").performScrollTo(); shot("5-settings-end")
        ui.onNodeWithText("Birthdays").performClick()
        ui.onNodeWithText("Lumia").performClick(); shot("3-detail")
        ui.onNodeWithText("Edit").performClick(); shot("4-edit")
        ui.onNodeWithText("Lumia").performTextReplacement("Lumia Two")
        ui.onNodeWithText("Save").performScrollTo().performClick()
        ui.waitForIdle()
        assertTrue(Store.characters.any { it.name == "Lumia Two" && it.images.size == 2 })
    }

}

class WidgetTest : Base() {
    private val sizes = listOf(330 to 160, 160 to 160, 160 to 160, 330 to 270)
    private fun all(tag: String) = Widgets.kinds.zip(sizes).forEach { (k, s) -> save("w-$tag-${k.simpleName}", draw(k, s.first, s.second)) }

    private fun people(first: Long, vararg im: String) {
        val t = LocalDate.now()
        fun at(name: String, days: Long, im: List<String>) = t.plusDays(days).let { Character(name = name, day = it.dayOfMonth, month = it.monthValue, images = im, fy = 0.3f) }
        Store.save(c, listOf(at("Anna M. Battenberg", first, im.toList()), at("Seren", first + 9, listOf(Samples.draw(0xFF8FC7CA, 0xFF16414C, 0xFFE6F6F4))), at("Sigrid Ulvhern", first + 120, emptyList()), at("Kael", first + 130, emptyList())))
    }

    @Test fun widgets() {
        all("empty")
        people(3); all("plain")
        people(128, Samples.draw(0xFFFFFFFF, 0xFF7A2F3A, 0xFFFFFFFF)); all("white")
        people(0, Samples.draw(0xFFFFB3A6, 0xFF7A2F3A, 0xFFFFE3DC)); all("today")
        // Nobody has a known birthday, with and without a picture.
        val none = Character(name = "Kotoha", day = 0, month = 0)
        Store.save(c, listOf(none, none.copy(id = "2", name = "Luise"))); all("unknown")
        Store.save(c, listOf(none.copy(images = listOf(Samples.draw(0xFFFFB3A6, 0xFF7A2F3A, 0xFFFFE3DC))), none.copy(id = "2", name = "Luise"))); all("unknown2")
        for (k in Widgets.kinds) for ((w, h) in listOf(110 to 80, 60 to 60, 400 to 600)) draw(k, w, h)
        people(0, Samples.draw(0xFFFFB3A6, 0xFF7A2F3A, 0xFFFFE3DC))
        // Resized to odd shapes: must not crash.
        for (k in Widgets.kinds) for ((w, h) in listOf(110 to 80, 160 to 330, 400 to 80, 60 to 60, 400 to 600)) save("x-${k.simpleName}-$w-$h", draw(k, w, h))
    }

    /** On the day the greeting comes before the name and stays beside a standing figure, in every language. */
    @Test fun greetingOnTheDay() {
        val t = LocalDate.now()
        val tall = File(c.cacheDir, "stand.png").let { f ->
            val b = Bitmap.createBitmap(700, 900, Bitmap.Config.ARGB_8888)
            Canvas(b).apply { val p = Paint().apply { color = Color.RED }; drawCircle(350f, 170f, 80f, p); drawRect(270f, 240f, 430f, 880f, p) }
            f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            Store.addImage(c, Uri.fromFile(f))
        }
        val art = WidgetArt(c)
        Store.save(c, listOf(Character(id = "a", name = "Anna", day = t.dayOfMonth, month = t.monthValue, images = listOf(Samples.draw(0xFF303050, 0xFF7A2F3A, 0xFF304060), tall))))
        for (code in Lang.all.map { it.first }) {
            Lang.pick(c, code); all("greet-$code")
            val words = art.caption("Anna", "x", 298, 160, 0, right = true, narrow = true)
            for (px in 0 until (words.width * 0.65f).toInt() step 2) for (py in 0 until words.height step 2) assertEquals(code, 0, Color.alpha(words.getPixel(px, py)))
        }
    }
    /** A wide picture with a drawn head at [at] of its width. */
    private fun scene(at: Float): String {
        val head = Store.bitmap(Samples.draw(0xFF303050, 0xFF7A2F3A, 0xFF304060), 900)!!
        val b = Bitmap.createBitmap(1400, 1200, Bitmap.Config.ARGB_8888)
        Canvas(b).apply { drawColor(0xFF303050.toInt()); drawBitmap(head, 1400 * at - head.width / 2f, 0f, null) }
        val f = File(c.cacheDir, "scene$at.png"); f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return Store.addImage(c, Uri.fromFile(f))
    }

    @Test fun wordsStayOffTheFace() {
        val art = WidgetArt(c)
        for (at in listOf(0.25f, 0.75f)) {
            val im = scene(at)
            val (x, y) = Face.guess(im)
            assertEquals(at, x, 0.1f)
            assertEquals(0.44f, y, 0.12f)
            val ch = Character(name = "Face", images = listOf(im))
            // Wherever the face is in the picture, it is shown on the left and the words on the right.
            assertTrue(art.wordsRight(ch, 330, 160))
            assertFalse(art.wordsRight(ch, 160, 160))
            val shown = art.picture(ch, 330, 112, round = false)
            val hair = (0 until shown.width step 4).filter { px -> (0 until shown.height step 4).any { shown.getPixel(px, it).let { c -> Color.red(c) in 100..140 && Color.green(c) in 30..65 && Color.blue(c) in 40..75 } } }
            assertTrue("$at $hair", hair.isNotEmpty() && hair.average() < shown.width * 0.36f)
            val words = art.caption("Face", "1 January", 298, 160, 12, right = true)
            for (px in 0 until words.width * 2 / 5 step 3) for (py in 0 until words.height step 3) assertEquals(0, Color.alpha(words.getPixel(px, py)))
        }
        assertTrue(art.wordsRight(Character(name = "No picture"), 330, 160))
        assertFalse(art.wordsRight(null, 330, 160))
        assertEquals(Spot(Face.AUTO_X, Face.AUTO_Y), Face.guess(null))
        assertNull(Face.from(Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }))
    }

    /** The portraits in the list have a frame that is clear on the dark and the light ground. */
    @Test fun rowsHaveAFrame() {
        val was = Store.dark
        val art = WidgetArt(c); val d = c.resources.displayMetrics.density
        val black = Samples.draw(0xFF101010, 0xFF181818, 0xFF101014)
        for ((dark, ground) in listOf(true to 0xFF1A1A1B.toInt(), false to Color.WHITE)) {
            Store.dark = dark
            for (im in listOf(listOf(black), listOf(scene(0.25f)), emptyList())) {
                val b = art.row(Character(name = "Frame", images = im), 298, 50)
                val edge = b.getPixel((0.7f * d).toInt(), b.height * 2 / 3)
                assertTrue("$dark $im", androidx.core.graphics.ColorUtils.calculateContrast(androidx.core.graphics.ColorUtils.compositeColors(edge, ground), ground) in 1.8..5.0)
                assertEquals(0, Color.alpha(b.getPixel((1.7f * d).toInt(), b.height * 2 / 3))) // the gap
            }
            people(3, black); save("w-frame-$dark", draw(ListWidget::class.java, 330, 330))
        }
        Store.dark = was
    }

    /** A cut-out figure rises above its card; other pictures fill the widget. */
    @Test fun figuresStandOutOfTheCard() {
        val f = File(c.cacheDir, "figure.png")
        val b = Bitmap.createBitmap(700, 900, Bitmap.Config.ARGB_8888)
        Canvas(b).apply { val p = Paint().apply { color = Color.RED }; drawCircle(350f, 170f, 80f, p); drawRect(270f, 240f, 430f, 880f, p) }
        f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val t = LocalDate.now().plusDays(12)
        val figure = Character(name = "Figure", day = t.dayOfMonth, month = t.monthValue, images = listOf(Store.addImage(c, Uri.fromFile(f))))
        val art = WidgetArt(c)
        assertTrue(art.stands(figure, 160))
        for (im in listOf(scene(0.25f), picture(Color.CYAN))) assertFalse(art.stands(figure.copy(images = listOf(im)), 160))
        assertFalse(art.stands(figure.copy(images = emptyList()), 160)); assertFalse(art.stands(null, 160)); assertFalse(art.stands(figure, 90))
        for ((w, h) in listOf(330 to 160, 330 to 100, 160 to 160, 160 to 300)) for (top in listOf(false, true)) {
            val s = art.ground(figure, w, h, top).copy(Bitmap.Config.ARGB_8888, true).also { Canvas(it).drawBitmap(art.figure(figure, w, h, top), 0f, 0f, null) }
            val above = (s.height * 0.12f).toInt()
            assertTrue("$w $h", (0 until s.width).any { s.getPixel(it, above).let { p -> Color.alpha(p) > 200 && Color.red(p) > 200 && Color.green(p) < 60 } }) // the head
            assertTrue("$w $h", (0 until s.width).all { Color.alpha(s.getPixel(it, 0)) == 0 }) // is not cut off
            assertEquals("$w $h", 0, s.getPixel(s.width - 3, above)) // nothing beside it
            assertEquals("$w $h", 255, Color.alpha(s.getPixel(s.width - 3, s.height / 2))) // the card
            assertEquals("$w $h", if (top) 255 else 0, Color.alpha(s.getPixel(s.width - 1, s.height - 1))) // its corner
        }
        // Words stay on a low card.
        for (h in 100..160 step 5) { val card = (h * 0.8f).toInt(); assertTrue("$h", art.caption("Figure", "1 January", 298, if (card < 112) card else h, 128, right = true).height / c.resources.displayMetrics.density + 12 <= card + 2) }
        Store.save(c, listOf(figure, figure.copy(id = "b"), figure.copy(id = "d")))
        for (k in Widgets.kinds) for ((w, h) in listOf(110 to 80, 330 to 270, 60 to 60, 400 to 600)) save("s-${k.simpleName}-$w-$h", draw(k, w, h))
    }

    /** With both kinds in the album the figure stands to the right of the face in the other picture. */
    @Test fun bothPicturesAreShown() {
        val f = File(c.cacheDir, "green.png")
        val b = Bitmap.createBitmap(700, 900, Bitmap.Config.ARGB_8888)
        Canvas(b).apply { val p = Paint().apply { color = Color.GREEN }; drawCircle(350f, 170f, 80f, p); drawRect(270f, 240f, 430f, 880f, p) }
        f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val t = LocalDate.now().plusDays(12)
        val back = scene(0.25f)
        val both = Character(name = "Both", day = t.dayOfMonth, month = t.monthValue, images = listOf(back, Store.addImage(c, Uri.fromFile(f))))
        val art = WidgetArt(c)
        assertTrue(art.pair(both)); assertFalse(art.pair(both.copy(images = listOf(back))))
        for ((w, h) in listOf(330 to 160, 330 to 112, 160 to 170)) {
            val g = art.ground(both, w, h); val s = art.figure(both, w, h)
            // Hair of the picture behind, from the scene; green of the figure.
            val hair = (0 until g.width / 2).filter { x -> (g.height / 4 until g.height).any { y -> g.getPixel(x, y).let { Color.red(it) in 100..140 && Color.green(it) in 30..65 && Color.blue(it) in 40..75 } } }
            val green = (0 until s.width).filter { x -> (0 until s.height / 2).any { y -> s.getPixel(x, y).let { Color.alpha(it) > 200 && Color.green(it) > 200 && Color.red(it) < 60 } } }
            assertTrue("$w $h", hair.isNotEmpty() && green.isNotEmpty())
            assertTrue("$w $h ${hair.average()} ${green.first()}", green.first() > hair.average())
        }
        Store.save(c, listOf(both)); all("both")
    }

    /** The launcher keeps the views when a widget is resized: nothing of the old shape may stay behind. */
    @Test fun resizingLeavesNothingBehind() {
        val f = File(c.cacheDir, "blue.png")
        val b = Bitmap.createBitmap(700, 900, Bitmap.Config.ARGB_8888)
        Canvas(b).apply { val p = Paint().apply { color = Color.BLUE }; drawCircle(350f, 170f, 80f, p); drawRect(270f, 240f, 430f, 880f, p) }
        f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val t = LocalDate.now().plusDays(12)
        val figure = Character(name = "Figure", day = t.dayOfMonth, month = t.monthValue, images = listOf(Store.addImage(c, Uri.fromFile(f))))
        val both = figure.copy(id = "b", name = "Both", images = listOf(scene(0.25f)) + figure.images)
        val plain = figure.copy(id = "p", name = "Plain", images = listOf(scene(0.25f)))
        val d = c.resources.displayMetrics.density
        fun shot(v: android.view.View, w: Int, h: Int): Bitmap {
            val pw = (w * d).toInt(); val ph = (h * d).toInt()
            v.measure(android.view.View.MeasureSpec.makeMeasureSpec(pw, android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec(ph, android.view.View.MeasureSpec.EXACTLY))
            v.layout(0, 0, pw, ph)
            return Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) }
        }
        fun taps(v: android.view.View) = v.findViewById<android.view.View>(R.id.badge_place)?.visibility
        val shapes = listOf(330 to 160, 330 to 300, 160 to 160, 330 to 90)
        for (k in Widgets.kinds) for (first in listOf(figure, both)) for (then in listOf(figure, both, plain)) for (from in shapes) for (to in shapes) {
            val say = "${k.simpleName} ${first.name} $from ${then.name} $to"
            val parent = android.widget.FrameLayout(c)
            Store.save(c, listOf(first))
            val old = Widgets.build(c, k, from.first, from.second, first, 1)
            Store.save(c, listOf(then))
            val new = Widgets.build(c, k, to.first, to.second, then, 1)
            if (old.layoutId != new.layoutId) continue // then the launcher makes new views
            val kept = old.apply(c, parent).also { shot(it, from.first, from.second) }
            new.reapply(c, kept)
            val fresh = new.apply(c, parent)
            assertTrue(say, shot(kept, to.first, to.second).sameAs(shot(fresh, to.first, to.second)))
            assertEquals(say, taps(fresh), taps(kept))
        }
    }

    /** A face stays in its place in a small picture,even near an edge, and the part never leaves the picture. */
    @Test fun smallPicturesHaveTheFaceInTheMiddle() {
        for (x in listOf(0.2f, 0.5f, 0.8f)) for (y in listOf(0.18f, 0.5f, 0.8f)) for (size in listOf(0f, 0.08f, 0.16f)) for ((bw, bh) in listOf(1244 to 1600, 1600 to 900)) for ((w, h) in listOf(92 to 116, 116 to 116)) {
            val r = Face.window(bw, bh, w, h, Spot(x, y, size), room = 2f)
            val say = "$x $y $size $bw $w $r"
            assertTrue(say, r.left >= 0 && r.top >= 0 && r.right <= bw && r.bottom <= bh)
            assertEquals(say, w / h.toFloat(), r.width() / r.height().toFloat(), 0.03f)
            val off = if (size == 0f) 0.2f else 0.03f // without a known size the part is not made as close
            assertEquals(say, 0.5f, (bw * x - r.left) / r.width(), off)
            assertEquals(say, 0.45f, (bh * y - r.top) / r.height(), off)
        }
        // A tap wins, and what was found is kept for the next start.
        val im = scene(0.25f)
        val found = Face.guess(im)
        assertEquals(0.7f, Face.of(Character(name = "T", images = listOf(im), fx = 0.7f, fy = 0.2f), im).x)
        Store.init(c)
        assertEquals(found.x, Face.guess(im).x)
    }

    @Test fun coloursFollowThePicture() {
        fun hue(c: Int) = FloatArray(3).also { Color.colorToHSV(c, it) }[0]
        fun flat(c: Long) = Tone.from(Bitmap.createBitmap(90, 120, Bitmap.Config.ARGB_8888).apply { eraseColor(c.toInt()) })
        for (h in 0 until 360 step 15) for (s in listOf(0.3f, 1f)) for (v in listOf(0.3f, 1f)) {
            val t = flat(Color.HSVToColor(floatArrayOf(h.toFloat(), s, v)).toLong())
            for (back in listOf(t.top, t.bottom)) assertTrue("$h", androidx.core.graphics.ColorUtils.calculateContrast(Color.WHITE, back) >= 4.5)
            assertTrue("$h", androidx.core.graphics.ColorUtils.calculateContrast(t.accent, t.bottom) >= 4.5)
        }
        assertEquals(120f, hue(flat(0xFF20C020).bottom), 8f)
        assertEquals(280f, hue(flat(0xFFAA00FF).bottom), 8f)
        for (grey in listOf(0xFFFFFFFF, 0xFF000000, 0xFF808080, 0x00FFFFFF)) assertEquals(0xFF55565C.toInt(), flat(grey).bottom)
        assertSame(Tone.night, Tone.of(null))
        assertSame(Tone.night, Tone.of("gone"))
        // Skin around a red dress: the dress decides.
        val b = Bitmap.createBitmap(90, 90, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFFF7D2BC.toInt()) }
        Canvas(b).drawRect(0f, 65f, 90f, 90f, Paint().apply { color = 0xFFC01040.toInt() })
        assertEquals(344f, hue(Tone.from(b).bottom), 10f)
    }

    @Test fun colourSheets() {
        listOf(Triple(0xFFFFFFFF, 0xFFC2304A, 0xFF7A1530), Triple(0xFFDDEFE3, 0xFF2F6B4A, 0xFFE8F4EC), Triple(0xFFF4E3B0, 0xFFE0B040, 0xFFFFFFFF), Triple(0xFFE9DDF7, 0xFF7B4FB0, 0xFF3A2560), Triple(0xFFE4E4E6, 0xFF303034, 0xFFFAFAFA))
            .forEachIndexed { i, (a, b, d) -> people(if (i == 1) 0 else 12, Samples.draw(a, b, d)); all("tone$i") }
    }

    /** Pictures for the widget picker, copied by hand to res/drawable-xhdpi. */
    @Test fun previews() {
        people(3, Samples.draw(0xFFC9D5EA, 0xFF39466B, 0xFFFFFFFF))
        Store.save(c, Store.characters.mapIndexed { i, ch -> ch.copy(name = listOf("Lumia", "Seren", "Orion", "Kael")[i]) })
        all("preview")
    }
}