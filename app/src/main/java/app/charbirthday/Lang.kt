package app.charbirthday

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The language of the app's own words. Names and notes that somebody typed are never changed. */
object Lang {
    /** Each language by its own name. The words are in res/values-*. */
    val all = listOf(
        "en" to "English", "th" to "ไทย", "ja" to "日本語", "ko" to "한국어", "zh-CN" to "简体中文", "zh-TW" to "繁體中文",
        "es" to "Español", "id" to "Bahasa Indonesia",
    )

    /** A language in use, with its date formats ready. */
    class Speech(val code: String, c: Context) {
        val locale: Locale = Locale.forLanguageTag(code)
        val config = Configuration(c.resources.configuration).apply { setLocale(this@Speech.locale) }
        val res: Resources = c.createConfigurationContext(config).resources
        private fun format(@StringRes id: Int) = DateTimeFormatter.ofPattern(res.getString(id), locale)
        val full = format(R.string.fmt_full)
        val brief = format(R.string.fmt_brief)
        val day = format(R.string.fmt_day)
        val month = format(R.string.fmt_month)
        /** Where people write the month before the day, 5/2 is the second of May. */
        val monthFirst = code.take(2) in listOf("ja", "ko", "zh")
    }

    private lateinit var app: Context
    private var speech by mutableStateOf<Speech?>(null)
    val now: Speech get() = speech!!

    /** What was picked in Settings; "" follows the phone. */
    var picked by mutableStateOf("")
        private set

    fun init(c: Context) {
        app = c.applicationContext
        // Phones that had the app before it knew other languages stay with English.
        if (!Store.prefs.contains("lang")) Store.prefs.edit().putString("lang", if (Store.prefs.contains("roster1")) "en" else "").apply()
        picked = Store.prefs.getString("lang", "")!!
        refresh()
    }

    fun pick(c: Context, code: String) {
        Store.prefs.edit().putString("lang", code).apply()
        picked = code
        refresh()
        Notify.createChannel(c)
        Widgets.updateAll(c)
    }

    /** Also when the phone's language may have changed. */
    fun refresh() {
        val s = Speech(picked.ifEmpty { ofPhone(Resources.getSystem().configuration.locales) }, app)
        // Chinese, Japanese and Korean share characters but not their shapes; the system font follows this.
        LocaleList.setDefault(LocaleList(s.locale))
        speech = s
    }

    /** The first of the phone's languages that the app has, else English. */
    fun ofPhone(list: LocaleList): String {
        for (i in 0 until list.size()) code(list[i])?.let { return it }
        return "en"
    }

    private fun code(l: Locale): String? = when (l.language) {
        "zh" -> if (l.script == "Hant" || l.script.isEmpty() && l.country in listOf("TW", "HK", "MO")) "zh-TW" else "zh-CN"
        "in" -> "id" // the old code for Indonesian
        else -> all.find { it.first == l.language }?.first
    }
}

/** The app's words in the language in use. On a screen they change by themselves when another one is picked. */
fun t(@StringRes id: Int, vararg with: Any): String = Lang.now.res.let { if (with.isEmpty()) it.getString(id) else it.getString(id, *with) }
fun tn(@PluralsRes id: Int, n: Int): String = Lang.now.res.getQuantityString(id, n, n)

/** For parts that bring their own words, such as the time picker. */
@Composable
fun InLanguage(content: @Composable () -> Unit) {
    val base = LocalContext.current
    val s = Lang.now
    val context = remember(base, s) { object : ContextWrapper(base) { override fun getResources() = s.res } }
    CompositionLocalProvider(LocalContext provides context, LocalConfiguration provides s.config, content = content)
}
