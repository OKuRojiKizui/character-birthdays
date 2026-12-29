package app.charbirthday

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.UUID

/**
 * Reads one character per line: a name, then a day and month such as "5 February", "5 Feb", "5/2", "5 กุมภาพันธ์", "5 ก.พ.", "5 de febrero",
 * "2月5日" or "2월 5일". Every way is understood in every language; only 5/2 depends on it, see [Lang.Speech.monthFirst].
 */
object Bulk {
    class Result(val added: List<Character>, val known: List<String>, val unread: List<String>)

    private val line = Regex("""^(.+?)[\s,:\-–，：、]+(\d{1,2})(?:\s*[/.\-\s]\s*|(?=\D))(?:de\s+)?(\S+?)(?:(?:\s+de)?[\s/.\-]+\d{4})?$""")
    /** Month and day with their signs, also right after the name. */
    private val signs = Regex("""^(.+?)[\s,:\-–，：、]*(?:\d{4}\s*[年년]\s*)?(\d{1,2})\s*[月월]\s*(\d{1,2})\s*[日号號일]?$""")
    /** How a month begins in English, Spanish and Indonesian. */
    private val latin = listOf("jan ene", "feb", "mar", "apr abr", "may mei", "jun", "jul", "aug ago agu", "sep", "oct okt", "nov", "dec dic des")
    private val thai = listOf("มกราคม", "กุมภาพันธ์", "มีนาคม", "เมษายน", "พฤษภาคม", "มิถุนายน", "กรกฎาคม", "สิงหาคม", "กันยายน", "ตุลาคม", "พฤศจิกายน", "ธันวาคม")
    private val thaiShort = listOf("มค", "กพ", "มีค", "เมย", "พค", "มิย", "กค", "สค", "กย", "ตค", "พย", "ธค")

    private fun month(t: String): Int {
        t.toIntOrNull()?.let { return it }
        val s = t.replace(".", "").replace(",", "")
        val start = s.lowercase().take(3)
        return listOf(thai.indexOf(s), thaiShort.indexOf(s), latin.indexOfFirst { start in it.split(' ') }).max() + 1
    }

    /** [nameOnly]: a line without any number is a name whose birthday is not known. */
    fun parse(text: String, existing: List<Character>, nameOnly: Boolean = false): Result {
        val seen = existing.map { it.name.trim().lowercase() }.toMutableSet()
        val added = mutableListOf<Character>()
        val known = mutableListOf<String>()
        val unread = mutableListOf<String>()
        text.lines().map { it.trim() }.filter { it.isNotEmpty() }.forEach { l ->
            val signed = signs.find(l)
            val m = signed ?: line.find(l)
            val a = m?.groupValues?.get(2)?.toIntOrNull() ?: 0
            val b = m?.let { month(it.groupValues[3]) } ?: 0
            val swap = signed != null || Lang.now.monthFirst && m?.groupValues?.get(3)?.toIntOrNull() != null
            val day = if (swap) b else a
            val month = if (swap) a else b
            val bare = nameOnly && isName(l)
            if (!bare && (m == null || !Dates.valid(day, month))) unread += l
            else {
                val name = (if (bare) l else m!!.groupValues[1]).trim().replace(Regex("""\s+"""), " ").take(60)
                if (seen.add(name.lowercase())) added += (if (bare) Character(name = name, day = 0, month = 0) else Character(name = name, day = day, month = month)) else known += name
            }
        }
        return Result(added, known, unread)
    }

    fun isName(line: String) = line.none { it.isDigit() } && line.any { it.isLetter() }
}

/** The characters the app comes with. Added once; one that is deleted later stays deleted. */
object Roster {
    private const val LIST = """
        Sigrid Ulvhern 5 กุมภาพันธ์
        Natsume Souka 9 กุมภาพันธ์
        Hanamori Moa 27 กุมภาพันธ์
        Nagatani Kanon 13 มีนาคม
        Asakura Mai 30 มีนาคม
        Enryu Koyomi 30 เมษายน
        Shiranui Ren 14 พฤษภาคม
        Takarabe Chikage 1 กรกฎาคม
        Fujiwara Riria 14 กันยายน
        Nowatari Shion 17 กันยายน
        Akitsu Akina 22 กันยายน
        Kagamihara Haru 11 ตุลาคม
        Keikou Mayoi 24 ตุลาคม
        Tanaka Erin 1 พฤศจิกายน
        Anna M. Battenberg 22 พฤศจิกายน
        Mitsukoe Runa 28 ธันวาคม
        Haibara Nono 31 ธันวาคม
    """

    /** Same id on every phone, so data moved between phones replaces these instead of doubling them. */
    private fun all(but: List<Character>) = Bulk.parse(LIST, but).added.map { it.copy(id = UUID.nameUUIDFromBytes("roster:${it.name}".toByteArray()).toString()) }
    /** Their birthdays, by id. */
    val days by lazy { all(emptyList()).associate { it.id to "${it.day}/${it.month}" } }
    val ids get() = days.keys

    fun seed(c: Context) {
        Store.save(c, Store.characters + all(Store.characters))
        Store.prefs.edit().putBoolean("roster1", true).apply()
    }
}


@Composable
fun BulkScreen(close: () -> Unit) {
    val c = LocalContext.current
    var text by rememberSaveable { mutableStateOf("") }
    var ask by remember { mutableStateOf(false) }
    val leave = { if (text.isNotBlank()) ask = true else close() }
    BackHandler { leave() }
    var nameOnly by rememberSaveable { mutableStateOf(false) }
    val r = remember(text, nameOnly, Store.characters, Lang.now) { Bulk.parse(text, Store.characters, nameOnly) }

    Column(Modifier.fillMaxSize().background(Paper).systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(20.dp), Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(t(R.string.several_title), Modifier.weight(1f), style = Title)
            TextButton(leave) { Text(t(R.string.cancel)) }
        }
        Text(t(R.string.several_text), color = Soft)
        OutlinedTextField(
            text, { text = it }, Modifier.fillMaxWidth(), label = { Text(t(R.string.several_field)) }, minLines = 6, maxLines = 12, shape = Field,
            colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = Sheet, focusedContainerColor = Sheet),
        )
        if (text.lines().any { Bulk.isName(it) }) SwitchRow(t(R.string.several_names), nameOnly) { nameOnly = it }
        Pill(if (r.added.isEmpty()) t(R.string.several_button) else t(R.string.add_n, tn(R.plurals.characters, r.added.size)), Modifier.fillMaxWidth(), Sky, Ink, r.added.isNotEmpty()) {
            runCatching { Store.save(c, Store.characters + r.added) }
                .onSuccess { Toast.makeText(c, t(R.string.added_n, tn(R.plurals.characters, r.added.size)), Toast.LENGTH_LONG).show(); close() }
                .onFailure { Toast.makeText(c, t(R.string.save_failed), Toast.LENGTH_LONG).show() }
        }
        Lines(t(R.string.lines_unread), r.unread)
        Lines(t(R.string.lines_known), r.known)
        Lines(t(R.string.lines_new), r.added.map { "${it.name}, ${it.born}" })
    }
    if (ask) Confirm(t(R.string.discard_list_ask), t(R.string.discard_list_text), t(R.string.discard), { ask = false }, close)
}

@Composable
private fun Lines(title: String, lines: List<String>) {
    if (lines.isNotEmpty()) Column { Text(title, style = Strong); lines.forEach { Text(it, color = Soft) } }
}
