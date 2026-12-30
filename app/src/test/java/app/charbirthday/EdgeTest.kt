package app.charbirthday

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.widget.FrameLayout
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random

/** Strange input: damaged files, odd pictures, very long names, every size of widget. The numbers are random but the same each time. */
class EdgeDataTest : Base() {
    private fun zip(vararg parts: Pair<String, ByteArray>) = ByteArrayOutputStream().also { o ->
        ZipOutputStream(o).use { z -> parts.forEach { (n, b) -> z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } }
    }.toByteArray()

    /** Every birthday on every day of eight years, two of them leap years. */
    @Test fun everyBirthdayOnEveryDay() {
        val all = (1..12).flatMap { m -> (1..Dates.maxDay(m)).map { it to m } }
        var d = LocalDate.of(2026, 1, 1)
        while (d.year < 2034) {
            for ((day, month) in all) {
                val n = Dates.next(day, month, d)
                val left = java.time.temporal.ChronoUnit.DAYS.between(d, n)
                assertTrue("$day/$month from $d", left in 0..365)
                assertTrue(n.monthValue == month && (n.dayOfMonth == day || day == 29 && n.dayOfMonth == 28))
            }
            d = d.plusDays(1)
        }
    }

    /** A damaged file is refused or read in part. What is here stays, and what was read of it is tidied up. */
    @Test fun damagedFiles() {
        sample()
        val good = ByteArrayOutputStream().also { Backup.write(it) }.toByteArray()
        val was = Store.characters.map { it.id }.toSet(); val files = Store.imageDir.list()!!.size
        val r = Random(1)
        repeat(120) { n ->
            val bad = if (n % 2 == 0) good.copyOf(r.nextInt(good.size)) else good.copyOf().also { b -> repeat(1 + r.nextInt(20)) { b[r.nextInt(b.size)] = r.nextInt().toByte() } }
            val before = Store.imageDir.list()!!.size
            val ok = runCatching { Backup.read(c, ByteArrayInputStream(bad)) }.isSuccess
            assertTrue(Store.characters.map { it.id }.containsAll(was))
            Store.characters.forEach { assertTrue(it.day == 0 && it.month == 0 || Dates.valid(it.day, it.month)) }
            if (!ok) assertEquals("left behind by try $n", before, Store.imageDir.list()!!.size)
            Codec.fromJson(Codec.toJson(Store.characters)) // can still be saved
        }
        assertTrue(files > 0)
    }

    @Test fun damagedLists() {
        val text = Codec.toJson(listOf(Character(id = "a", name = "A", day = 3, month = 4, images = listOf("x")), Character(id = "b", name = "B")))
        val r = Random(2); val signs = "{}[]\",:0123456789-eE.null NaN\\"
        repeat(6000) {
            val s = StringBuilder(text).apply { repeat(1 + r.nextInt(4)) { setCharAt(r.nextInt(length), signs[r.nextInt(signs.length)]) } }.toString()
            runCatching { Codec.fromJson(s) }.onSuccess { l -> Codec.toJson(l); l.forEach { assertTrue(it.fx in 0f..1f && it.fy in 0f..1f) } }.onFailure { assertTrue("$it", it is Exception) }
        }
    }

    /** Paths in a file lead nowhere, and a file without a list adds nothing. */
    @Test fun wickedFiles() {
        val png = File(Store.imageDir, picture(Color.CYAN)).readBytes()
        val outside = File(c.filesDir, "evil")
        val list = """{"characters":[{"id":"x","name":"X","day":1,"month":1,"images":["../evil","../../evil","no"]}]}""".toByteArray()
        assertEquals(1, Backup.read(c, ByteArrayInputStream(zip("images/../evil" to png, "images/../../evil" to png, "characters.json" to list))))
        assertFalse(outside.exists()); assertFalse(File(c.filesDir.parentFile, "evil").exists())
        assertTrue(Store.byId("x")!!.images.all { it.matches(Regex("[0-9a-f-]{36}")) })
        for (b in listOf(ByteArray(0), zip("a" to ByteArray(3)), zip("characters.json" to "[]".toByteArray()), zip("characters.json" to ByteArray(0)))) assertThrows(Exception::class.java) { Backup.read(c, ByteArrayInputStream(b)) }
    }

    /** The list is read again at every letter typed, so even nonsense must be quick. */
    @Test fun strangeListsAreReadQuickly() {
        val r = Random(3); val signs = "ab 12/-.,:年月日월일กพ\t–'😀"
        repeat(3000) {
            val s = String(CharArray(r.nextInt(60)) { signs[r.nextInt(signs.length)] })
            Bulk.parse(s, emptyList(), it % 2 == 0).added.forEach { ch -> assertTrue(ch.name.isNotBlank()); assertTrue(!ch.known || Dates.valid(ch.day, ch.month)) }
        }
        for (l in listOf("a".repeat(4000), "1 ".repeat(2000), " ,".repeat(2000) + "x", "a" + " ".repeat(4000) + "b", "12/".repeat(1500), "年1".repeat(1500), "a" + "-".repeat(4000) + "5")) {
            val t = System.nanoTime(); Bulk.parse(l, emptyList())
            val ms = (System.nanoTime() - t) / 1_000_000
            println("line of ${l.length} '${l.take(6)}': $ms ms"); assertTrue("$ms ms for ${l.take(8)}", ms < 1500)
        }
        val t = System.nanoTime()
        assertEquals(2000, Bulk.parse((1..2000).joinToString("\n") { "Name $it x ${it % 28 + 1} May" }, emptyList()).added.size)
        println("2000 lines: ${(System.nanoTime() - t) / 1_000_000} ms")
    }

    private fun odd(w: Int, h: Int, color: Int): String {
        val f = File(c.cacheDir, "odd.png")
        f.outputStream().use { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return Store.addImage(c, Uri.fromFile(f))
    }

    /** One dot, a hair, nothing to see at all: each in every widget, at every size and with every kind of day. */
    @Test fun oddPicturesInEveryWidget() {
        val t = LocalDate.now()
        val odd = listOf(odd(1, 1, Color.RED), odd(1, 3000, Color.GREEN), odd(3000, 1, Color.BLUE), odd(3, 5, Color.WHITE), odd(400, 600, 0), odd(2400, 300, Color.GRAY))
        val names = listOf("W".repeat(60), "ก็".repeat(30), "👩‍👩‍👧‍👦 x", " ", "月".repeat(60))
        val sizes = listOf(40 to 40, 60 to 900, 900 to 60, 110 to 110, 160 to 160, 229 to 100, 250 to 99, 330 to 160, 330 to 400, 900 to 900)
        var n = 0
        for (images in odd.map { listOf(it) } + listOf(odd, emptyList(), listOf("missing"))) for (days in listOf(0L, 1L, 364L, null)) {
            val d = t.plusDays(days ?: 0); val ch = Character(id = "x", name = names[n++ % names.size], day = if (days == null) 0 else d.dayOfMonth, month = if (days == null) 0 else d.monthValue, images = images)
            Store.save(c, listOf(ch) + if (n % 3 == 0) listOf(ch.copy(id = "y"), ch.copy(id = "z")) else emptyList())
            for ((w, h) in sizes) for (k in Widgets.kinds) try {
                Widgets.build(c, k, w, h, ch, n % 3).apply(c, FrameLayout(c))
            } catch (e: Throwable) { throw AssertionError("${k.simpleName} $w x $h, ${images.size} pictures, days $days, ${ch.name.take(4)}", e) }
        }
        Store.save(c, emptyList())
        for ((w, h) in sizes) for (k in Widgets.kinds) Widgets.build(c, k, w, h, null).apply(c, FrameLayout(c))
    }

    /** Several hundred characters. */
    @Test fun aLongList() {
        val list = (1..600).map { Character(id = "$it", name = "No $it", day = it % 28 + 1, month = it % 12 + 1) }
        val t = System.nanoTime()
        Store.save(c, list); Store.init(c)
        assertEquals(list, Store.characters)
        repeat(20) { Store.upcoming(); Store.together(); Store.unknown() }
        val ms = (System.nanoTime() - t) / 1_000_000
        println("600 characters: $ms ms"); assertTrue(ms < 3000)
    }

    /** Answers that are not from GitHub, such as the sign-in page of a hotel. */
    @Test fun strangeAnswers() {
        for (s in listOf("", "<html>", "[]", "{}", """{"assets":{}}""", """{"tag_name":"v2","assets":[{"name":"a.apk"}]}""")) {
            assertTrue(runCatching { Updates.parse(s) }.let { it.isSuccess || it.exceptionOrNull() is Exception })
            assertTrue(runCatching { Updates.parseData(s) }.let { it.isSuccess || it.exceptionOrNull() is Exception })
        }
        for (s in listOf("", "v", "..", "1..2", "99999999999.1", "abc")) { Updates.newer(s, "1.14"); assertFalse(s, Updates.newer(s, s)) }
    }
}
