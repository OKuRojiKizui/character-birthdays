package app.charbirthday

import android.os.LocaleList
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.YearMonth

class LangTest : Base() {
    /** Every language has every text, with the same places for names and numbers. */
    @Test fun allTextsInAllLanguages() {
        val folders = mapOf("en" to "values", "th" to "values-th", "ja" to "values-ja", "ko" to "values-ko", "zh-CN" to "values-zh", "zh-TW" to "values-zh-rTW", "es" to "values-es", "id" to "values-in")
        assertEquals(Lang.all.map { it.first }.toSet(), folders.keys)
        val name = Regex("""<(?:string|plurals) name="(\w+)"""")
        fun names(folder: String) = name.findAll(File("src/main/res/$folder/strings.xml").readText()).map { it.groupValues[1] }.toList()
        for (f in folders.values) assertEquals(f, names("values"), names(f))

        val place = Regex("""%\d.[sd]""")
        val ids = R.string::class.java.fields.filter { it.name in names("values") }
        assertTrue(ids.size > 160)
        fun texts(code: String) = Lang.Speech(code, c).res.let { r -> ids.associate { it.name to r.getString(it.getInt(null)) } }
        val en = texts("en")
        for (code in folders.keys - "en") {
            val own = texts(code)
            for ((n, text) in own) assertEquals("$code $n", place.findAll(en[n]!!).map { it.value }.toSet(), place.findAll(text).map { it.value }.toSet())
            // Few words are the same as in English; a whole language falling back would be.
            val same = own.filter { it.value == en[it.key] && !it.key.startsWith("fmt_") }.keys
            assertTrue("$code $same", same.size <= 6)
        }
    }

    @Test fun datesInAllLanguages() {
        val d = LocalDate.of(2026, 12, 28)
        val full = mapOf(
            "en" to "Monday, 28 December", "th" to "วันจันทร์ที่ 28 ธันวาคม", "ja" to "12月28日 月曜日", "ko" to "12월 28일 월요일",
            "zh-CN" to "12月28日 星期一", "zh-TW" to "12月28日 星期一", "es" to "Lunes, 28 de diciembre", "id" to "Senin, 28 Desember",
        )
        for ((code, _) in Lang.all) {
            Lang.pick(c, code)
            println("$code | ${Dates.brief(d)} | ${Dates.dayMonth(29, 2)} | ${Dates.monthYear(YearMonth.of(2026, 12))} | ${Dates.week} | ${Dates.months} | ${tn(R.plurals.characters, 1)} | ${tn(R.plurals.characters, 2)}")
            assertEquals(full[code], Dates.full(d))
            assertEquals(12, Dates.months.toSet().size); assertEquals(7, Dates.week.toSet().size)
            // The dates the app writes can be pasted back.
            for (m in 1..12) assertEquals("$code $m", m to 7, Bulk.parse("Lumia ${Dates.dayMonth(7, m)}", emptyList()).added.singleOrNull()?.let { it.month to it.day })
        }
    }

    @Test fun listsInOtherLanguages() {
        fun read(text: String) = Bulk.parse(text, emptyList()).added.map { "${it.name} ${it.day}/${it.month}" }
        val every = "夏目想香 2月9日\n桜12月3日\n鈴、2008年5月2日\n하나 2월 9일\nZero 12 5月2日\nLuna 5 de febrero de 2008\nSol 9 ene\nBudi 17 Agustus"
        val got = listOf("夏目想香 9/2", "桜 3/12", "鈴 2/5", "하나 9/2", "Zero 12 2/5", "Luna 5/2", "Sol 9/1", "Budi 17/8")
        for ((code, _) in Lang.all) { Lang.pick(c, code); assertEquals(code, got, read(every)) }
        for (code in listOf("ja", "ko", "zh-CN", "zh-TW")) { Lang.pick(c, code); assertEquals(listOf("A 25/12", "B 5/2"), read("A 12/25\nB 5 February\nC 25/12")) }
        for (code in listOf("en", "th", "es", "id")) { Lang.pick(c, code); assertEquals(listOf("C 25/12"), read("A 12/25\nC 25/12")) }
    }

    @Test fun languageOfThePhone() {
        for ((phone, app) in listOf("ja-JP" to "ja", "zh-CN" to "zh-CN", "zh-HK" to "zh-TW", "zh-Hant-TW" to "zh-TW", "zh-Hans-SG" to "zh-CN", "id-ID" to "id", "es-MX" to "es", "fr-FR" to "en", "fr-FR,ko-KR" to "ko", "th-TH" to "th"))
            assertEquals(phone, app, Lang.ofPhone(LocaleList.forLanguageTags(phone)))
        // Kept over a restart, and what was typed is not touched.
        Store.save(c, listOf(Character(name = "Birthday", day = 1, month = 2, note = "Settings")))
        val was = Store.characters
        Lang.pick(c, "ja"); Store.init(c)
        assertEquals("ja", Lang.now.code); assertEquals(was, Store.characters)
        // A phone that had an earlier version stays with English; a new one follows the phone.
        Store.prefs.edit().remove("lang").putBoolean("roster1", true).commit(); Store.init(c); assertEquals("en", Lang.picked)
        Store.prefs.edit().remove("lang").remove("roster1").commit(); Store.init(c); assertEquals("", Lang.picked)
        Store.prefs.edit().putBoolean("roster1", true).commit()
    }

    @Test fun widgetsInAllLanguages() {
        val image = Samples.draw(0xFFFFB3A6, 0xFF7A2F3A, 0xFFFFE3DC)
        val sizes = listOf(330 to 160, 160 to 160, 160 to 160, 330 to 270)
        for ((code, _) in Lang.all.drop(1)) {
            Lang.pick(c, code)
            for (days in listOf(12L, 0L)) {
                val t = LocalDate.now().plusDays(days)
                val ch = Character(name = "Anna M. Battenberg", day = t.dayOfMonth, month = t.monthValue, images = listOf(image), fy = 0.3f)
                Store.save(c, listOf(ch, ch.copy(id = "2", name = "Seren", images = emptyList())))
                Widgets.kinds.zip(sizes).forEach { (k, s) -> save("w-$code-$days-${k.simpleName}", draw(k, s.first, s.second)) }
                for (k in Widgets.kinds) for ((w, h) in listOf(110 to 80, 400 to 80, 60 to 60)) draw(k, w, h)
            }
        }
    }
}

class LangScreenTest : Base() {
    @get:Rule val ui = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @Test fun languageIsPickedInSettings() {
        sample()
        ui.setContent { AppTheme { Root(startTab = 2) } }
        ui.onNodeWithContentDescription("Language English").performScrollTo().performClick()
        ui.onNodeWithText("ไทย").performScrollTo().performClick(); ui.waitForIdle()
        assertEquals("th", Lang.now.code)
        ui.onNodeWithText("ล้างข้อมูลทั้งหมด").assertExists()
        fun tab(id: Int) = ui.onNode(hasText(t(id)) and isSelectable())
        for ((code, _) in Lang.all.drop(1)) {
            ui.runOnUiThread { Lang.pick(c, code) }; ui.waitForIdle()
            tab(R.string.tab_calendar).performClick(); ui.waitForIdle()
            ui.onNodeWithText(Dates.monthYear(YearMonth.now())).assertExists()
            tab(R.string.tab_birthdays).performClick(); ui.waitForIdle()
            ui.onNodeWithText("Lumia").assertExists()
            tab(R.string.tab_settings).performClick(); ui.waitForIdle()
            ui.onNodeWithText(t(R.string.wipe)).assertExists()
        }
        assertEquals(listOf("Orion", "Lumia", "Seren"), Store.characters.map { it.name })
        assertEquals("Sample note", Store.characters[0].note)
    }
}
