package app.charbirthday

import android.app.AlarmManager
import android.app.NotificationManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.widget.RemoteViews
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Mistakes that were found once and must not come back. */
class BugTest : Base() {
    private fun zip(json: String) = ByteArrayOutputStream().also { o -> ZipOutputStream(o).use { it.putNextEntry(ZipEntry("characters.json")); it.write(json.toByteArray()); it.closeEntry() } }.toByteArray()

    /** A list with the same id twice would stop the app on every start. */
    @Test fun sameIdTwiceInAFile() {
        val one = """{"id":"x","name":"A","day":1,"month":1}"""
        Backup.read(c, ByteArrayInputStream(zip("""{"version":1,"characters":[$one,${one.replace("\"A\"", "\"B\"")},{"id":"","name":"C","day":2,"month":2}]}""")))
        assertEquals(Store.characters.size, Store.characters.map { it.id }.distinct().size)
        assertTrue(Store.characters.none { it.id.isEmpty() })
    }

    /** Half an emoji is not a letter. */
    @Test fun initialIsAWholeSign() {
        assertEquals("L", Character(name = "Luna").initial)
        assertEquals("\uD83C\uDF82", Character(name = "\uD83C\uDF82 Luna").initial)
        assertEquals("", Character().initial)
    }

    /** An import in the background and a tap on Save at the same moment. */
    @Test fun nobodyIsLostWhenTwoSaveAtOnce() {
        val pool = java.util.concurrent.Executors.newFixedThreadPool(4)
        val all = (1..40).map { n -> pool.submit {
            if (n % 2 == 0) Store.put(c, Character(id = "$n", name = "No $n"))
            else Backup.read(c, ByteArrayInputStream(zip("""{"version":1,"characters":[{"id":"$n","name":"No $n","day":1,"month":1}]}""")))
        } }
        all.forEach { it.get() }
        pool.shutdown()
        assertEquals(40, Store.characters.size)
    }

    /** A picture file that is gone, for example after a broken move to another phone. */
    @Test fun lostPictureFiles() {
        val t = LocalDate.now()
        val ch = Character(name = "A", day = t.dayOfMonth, month = t.monthValue, images = listOf(picture(Color.CYAN), figure()))
        Store.save(c, listOf(ch, ch.copy(id = "b", images = listOf("not there"))))
        ch.images.forEach { File(Store.imageDir, it).delete() }
        Store.characters.forEach { p -> Widgets.kinds.forEach { k -> Widgets.both(c, k, 320, 160, 170, 180, p, 1, 0) } }
    }

    private fun figure(): String {
        val f = File(c.cacheDir, "tall.png")
        val b = Bitmap.createBitmap(700, 900, Bitmap.Config.ARGB_8888)
        Canvas(b).apply { val p = Paint().apply { color = Color.RED }; drawCircle(350f, 170f, 80f, p); drawRect(270f, 240f, 430f, 880f, p) }
        f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return Store.addImage(c, Uri.fromFile(f))
    }

    /** Android refuses a widget whose pictures need more than one and a half screens. */
    private fun fits(width: Int, height: Int) {
        val t = LocalDate.now().plusDays(5)
        val ch = Character(name = "Big", day = t.dayOfMonth, month = t.monthValue, images = listOf(picture(Color.CYAN), figure()))
        Store.save(c, listOf(ch) + (1..8).map { ch.copy(id = "$it", name = "No $it") })
        val dm = c.resources.displayMetrics
        val most = dm.widthPixels.toLong() * dm.heightPixels * 6
        val size = RemoteViews::class.java.getMethod("estimateMemoryUsage")
        for (k in Widgets.kinds) {
            val both = Widgets.both(c, k, width, height, (height * 1.05f).toInt(), (width * 0.55f).toInt(), ch, 1, 0)
            val need = (size.invoke(both) as Number).toLong()
            println("${k.simpleName} on ${dm.widthPixels}x${dm.heightPixels}: ${need / 1024} of ${most / 1024} KB")
            assertTrue("${k.simpleName} $need > $most", need <= most)
        }
    }
    @Test @Config(qualifiers = "w360dp-h800dp-xhdpi") fun bigWidgetOnASmallScreen() = fits(340, 660)
    @Test @Config(qualifiers = "w320dp-h640dp-hdpi") fun bigWidgetOnATinyScreen() = fits(300, 520)
    @Test @Config(qualifiers = "w393dp-h873dp-440dpi") fun bigWidgetOnAUsualScreen() = fits(370, 740)

    /** A new widget must begin to take turns without the app being opened. */
    @Test fun newWidgetTakesTurns() {
        val t = LocalDate.now().plusDays(3)
        val a = Character(name = "A", day = t.dayOfMonth, month = t.monthValue)
        Store.save(c, listOf(a, a.copy(id = "b", name = "B")))
        val am = shadowOf(c.getSystemService(AlarmManager::class.java))
        am.scheduledAlarms.clear()
        val m = AppWidgetManager.getInstance(c)
        val id = shadowOf(m).createWidget(PhotoWidget::class.java, R.layout.w_photo)
        shadowOf(m).addBoundWidget(id, android.appwidget.AppWidgetProviderInfo().apply { provider = ComponentName(c, PhotoWidget::class.java) })
        am.scheduledAlarms.clear()
        PhotoWidget().onUpdate(c, m, intArrayOf(id))
        assertTrue(am.scheduledAlarms.any { shadowOf(it.operation).savedIntent.action == "app.charbirthday.HOURLY" })
    }

    /** Flying east can jump over the reminder time. */
    @Test fun reminderSurvivesAChangeOfTimeZone() {
        shadowOf(c as android.app.Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val t = LocalDate.now()
        Store.save(c, listOf(Character(name = "A", day = t.dayOfMonth, month = t.monthValue)))
        Store.hour = 0; Store.minute = 0
        Store.prefs.edit().putString("notified", t.minusDays(1).toString()).commit()
        val n = shadowOf(c.getSystemService(NotificationManager::class.java))
        SystemReceiver().onReceive(c, Intent(Intent.ACTION_TIMEZONE_CHANGED))
        assertEquals(1, n.size())
        c.getSystemService(NotificationManager::class.java).cancelAll()
        SystemReceiver().onReceive(c, Intent(Intent.ACTION_TIMEZONE_CHANGED)) // but only once a day
        assertEquals(0, n.size())
        Store.hour = 8
    }
}

class BugScreenTest : Base() {
    @get:Rule val ui = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    /** The tapped face belongs to the first picture, not to the one that takes its place. */
    @Test fun faceIsForgottenWithItsPicture() {
        val ch = Character(name = "A", images = listOf(picture(Color.CYAN), picture(Color.YELLOW)), fx = 0.1f, fy = 0.9f)
        Store.save(c, listOf(ch))
        ui.setContent { AppTheme { EditScreen(ch, {}, {}) { } } }
        ui.onNodeWithContentDescription("Remove picture 1").performScrollTo().performClick()
        ui.onNodeWithText("Save").performScrollTo().performClick(); ui.waitForIdle()
        assertEquals(1, Store.characters.single().images.size)
        assertEquals(Face.AUTO_X, Store.characters.single().fx)
    }

    /** Pictures that an update adds while the form is open stay. */
    @Test fun savingKeepsWhatCameMeanwhile() {
        val ch = Character(id = "z", name = "A", images = listOf(picture(Color.CYAN)))
        Store.save(c, listOf(ch))
        ui.setContent { AppTheme { EditScreen(ch, {}, {}) { } } }
        ui.onNodeWithText("A").performTextReplacement("A two")
        val new = picture(Color.YELLOW)
        Store.save(c, listOf(ch.copy(images = ch.images + new)))
        ui.onNodeWithText("Save").performScrollTo().performClick(); ui.waitForIdle()
        assertEquals("A two", Store.characters.single().name)
        assertEquals(ch.images + new, Store.characters.single().images)
        assertTrue(File(Store.imageDir, new).exists())
    }

    /** Work begun in Settings goes on when another tab is opened. */
    @Test fun leavingSettingsDoesNotStopTheWork() {
        Pack.off = true
        val wait = java.util.concurrent.CountDownLatch(1)
        val worker = java.util.concurrent.Executors.newFixedThreadPool(4)
        ui.setContent { AppTheme { Root(startTab = 2) } }
        ui.waitForIdle()
        background = object : kotlinx.coroutines.CoroutineDispatcher() {
            override fun dispatch(context: kotlin.coroutines.CoroutineContext, block: Runnable) = worker.execute { wait.await(); block.run() }
        }
        ui.onNodeWithText("Add the original characters").performScrollTo().performClick(); ui.waitForIdle()
        ui.onNodeWithText("Birthdays").performClick(); ui.waitForIdle()
        assertTrue(Pack.restoring)
        ui.mainClock.autoAdvance = false // the screen is not looked at any more
        wait.countDown()
        for (i in 1..200) { shadowOf(android.os.Looper.getMainLooper()).idle(); if (!Pack.restoring) break; Thread.sleep(100) }
        assertFalse(Pack.off)
        assertEquals(34, Store.characters.size)
        Store.save(c, emptyList()) // so that the worker does not go on looking for faces
    }

    /** The button is there only far down, and goes all the way back. */
    @Test fun backToTheTop() {
        Store.save(c, (1..30).map { Character(id = "$it", name = "No $it", day = it, month = 5) })
        ui.setContent { AppTheme { Root() } }
        ui.waitForIdle()
        ui.onNodeWithContentDescription("Back to top").assertDoesNotExist()
        ui.onNode(hasScrollToIndexAction()).performScrollToIndex(28); ui.waitForIdle()
        ui.onNodeWithContentDescription("Search characters").assertDoesNotExist()
        ui.onNodeWithContentDescription("Back to top").performClick(); ui.waitForIdle()
        ui.onNodeWithContentDescription("Search characters").assertIsDisplayed()
        ui.onNodeWithContentDescription("Back to top").assertDoesNotExist()
    }

    /** Turning the phone must not take the two buttons out of an untouched form. */
    @Test fun untouchedFormAfterTurning() {
        val again = StateRestorationTester(ui)
        again.setContent { AppTheme { EditScreen(null, {}, {}) { } } }
        ui.onNodeWithText("Add several at once").assertExists()
        again.emulateSavedInstanceStateRestore()
        ui.onNodeWithText("Add several at once").assertExists()
    }
}
