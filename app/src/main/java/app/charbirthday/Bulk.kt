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

/** Reads one character per line: a name, then a day and month such as "5 February", "5 Feb", "5/2", "5 กุมภาพันธ์" or "5 ก.พ.". */
object Bulk {
    class Result(val added: List<Character>, val known: List<String>, val unread: List<String>)

    private val line = Regex("""^(.+?)[\s,:\-–]+(\d{1,2})(?:\s*[/.\-\s]\s*|(?=\D))(\S+?)(?:[\s/.\-]+\d{4})?$""")
    private val english = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
    private val thai = listOf("มกราคม", "กุมภาพันธ์", "มีนาคม", "เมษายน", "พฤษภาคม", "มิถุนายน", "กรกฎาคม", "สิงหาคม", "กันยายน", "ตุลาคม", "พฤศจิกายน", "ธันวาคม")
    private val thaiShort = listOf("มค", "กพ", "มีค", "เมย", "พค", "มิย", "กค", "สค", "กย", "ตค", "พย", "ธค")

    private fun month(t: String): Int {
        t.toIntOrNull()?.let { return it }
        val s = t.replace(".", "").replace(",", "")
        return listOf(thai.indexOf(s), thaiShort.indexOf(s), english.indexOf(s.lowercase().take(3))).max() + 1
    }

    /** [nameOnly]: a line without any number is a name whose birthday is not known. */
    fun parse(text: String, existing: List<Character>, nameOnly: Boolean = false): Result {
        val seen = existing.map { it.name.trim().lowercase() }.toMutableSet()
        val added = mutableListOf<Character>()
        val known = mutableListOf<String>()
        val unread = mutableListOf<String>()
        text.lines().map { it.trim() }.filter { it.isNotEmpty() }.forEach { l ->
            val m = line.find(l)
            val day = m?.groupValues?.get(2)?.toIntOrNull() ?: 0
            val month = m?.let { month(it.groupValues[3]) } ?: 0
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
    val ids by lazy { all(emptyList()).map { it.id }.toSet() }

    fun seed(c: Context) {
        Store.save(c, Store.characters + all(Store.characters))
        Store.prefs.edit().putBoolean("roster1", true).apply()
    }
}

fun characters(n: Int) = if (n == 1) "1 character" else "$n characters"

@Composable
fun BulkScreen(close: () -> Unit) {
    val c = LocalContext.current
    var text by rememberSaveable { mutableStateOf("") }
    var ask by remember { mutableStateOf(false) }
    val leave = { if (text.isNotBlank()) ask = true else close() }
    BackHandler { leave() }
    var nameOnly by rememberSaveable { mutableStateOf(false) }
    val r = remember(text, nameOnly, Store.characters) { Bulk.parse(text, Store.characters, nameOnly) }

    Column(Modifier.fillMaxSize().background(Paper).systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(20.dp), Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Add several", Modifier.weight(1f), style = Title)
            TextButton(leave) { Text("Cancel") }
        }
        Text("Type or paste one character per line: the name, then the day and month, such as 5 February, 5 Feb or 5/2. You can add pictures later.", color = Soft)
        OutlinedTextField(
            text, { text = it }, Modifier.fillMaxWidth(), label = { Text("Names and birthdays") }, minLines = 6, maxLines = 12, shape = Field,
            colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = Sheet, focusedContainerColor = Sheet),
        )
        if (text.lines().any { Bulk.isName(it) }) SwitchRow("Also add names without a birthday", nameOnly) { nameOnly = it }
        Pill(if (r.added.isEmpty()) "Add characters" else "Add ${characters(r.added.size)}", Modifier.fillMaxWidth(), Sky, Ink, r.added.isNotEmpty()) {
            runCatching { Store.save(c, Store.characters + r.added) }
                .onSuccess { Toast.makeText(c, "Added ${characters(r.added.size)}", Toast.LENGTH_LONG).show(); close() }
                .onFailure { Toast.makeText(c, "Could not save. The phone may be out of space.", Toast.LENGTH_LONG).show() }
        }
        Lines("No birthday found, so these lines will be skipped", r.unread)
        Lines("Already in the app, so these will be skipped", r.known)
        Lines("Will be added", r.added.map { "${it.name}, ${it.born}" })
    }
    if (ask) Confirm("Discard this list?", "The names you typed will not be saved.", "Discard", { ask = false }, close)
}

@Composable
private fun Lines(title: String, lines: List<String>) {
    if (lines.isNotEmpty()) Column { Text(title, style = Strong); lines.forEach { Text(it, color = Soft) } }
}
