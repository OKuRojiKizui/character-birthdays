package app.charbirthday

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A picked picture, already copied into the app; [who] is the id of its character, or "" when none is chosen. */
data class Found(val image: String, val file: String, val who: String)

object Pictures {
    private val gap = Regex("""[^\p{L}\p{M}\p{N}]+""")
    private fun words(s: String) = s.lowercase().split(gap).filter { it.isNotEmpty() }

    /** The character a file is named after: by whole name first, then by one part of a name that nobody else shares. */
    fun match(file: String, list: List<Character>): Character? {
        val parts = words(file.substringBeforeLast('.'))
        val have = (parts + parts.map { it.trimEnd { c -> c.isDigit() } }).toSet() // runa2 counts as runa
        val joined = parts.joinToString("")
        val whole = list.filter { ch ->
            val w = words(ch.name)
            w.isNotEmpty() && (have.containsAll(w) || w.joinToString("").let { it.length >= 5 && it in joined })
        }
        if (whole.isNotEmpty()) {
            val longest = whole.maxOf { it.name.length }
            return whole.filter { it.name.length == longest }.singleOrNull()
        }
        val part = list.filter { ch -> words(ch.name).any { it.length >= 3 && it in have } }
        if (part.isNotEmpty()) return part.singleOrNull()
        // Japanese has one sound for L and R: the game's own files say luna for Runa.
        val same = have.map { it.replace('l', 'r') }
        return list.filter { ch -> words(ch.name).any { it.length >= 3 && it.replace('l', 'r') in same } }.singleOrNull()
    }

    fun fileName(c: Context, uri: Uri): String = runCatching {
        c.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull() ?: uri.lastPathSegment.orEmpty()

    /** Puts each picture at the end of its character's album; the first one becomes the main picture if there was none. */
    fun save(c: Context, found: List<Found>) {
        val by = found.groupBy({ it.who }, { it.image })
        Store.save(c, Store.characters.map { ch -> by[ch.id]?.let { ch.copy(images = ch.images + it) } ?: ch })
    }
}

private val foundSaver = listSaver<MutableState<List<Found>>, String>(
    save = { s -> s.value.flatMap { listOf(it.image, it.file, it.who) } },
    restore = { l -> mutableStateOf(l.chunked(3).map { Found(it[0], it[1], it[2]) }) },
)

private fun pictures(n: Int) = if (n == 1) "1 picture" else "$n pictures"

@Composable
fun PicturesScreen(start: List<Found> = emptyList(), close: () -> Unit) {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    var found by rememberSaveable(saver = foundSaver) { mutableStateOf(start) }
    var busy by remember { mutableStateOf("") }
    var ask by remember { mutableStateOf(false) }
    val leave = { if (found.isNotEmpty() || busy.isNotEmpty()) ask = true else close() }
    BackHandler { leave() }
    // The system photo picker hides real file names, so this uses the file picker.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            var failed = 0
            val new = mutableListOf<Found>()
            uris.forEachIndexed { n, uri ->
                busy = "Reading picture ${n + 1} of ${uris.size}"
                val f = withContext(background) {
                    runCatching {
                        val file = Pictures.fileName(c, uri)
                        Found(Store.addImage(c, uri), file, Pictures.match(file, Store.characters)?.id.orEmpty())
                    }.getOrNull()
                }
                if (f == null) failed++ else new += f
            }
            // Those that need a choice come first.
            found = (found + new).sortedBy { it.who.isNotEmpty() }
            busy = ""
            if (failed > 0) Toast.makeText(c, "Pictures that could not be opened: $failed", Toast.LENGTH_LONG).show()
        }
    }
    val people = Store.characters.sortedBy { it.name.lowercase() }
    val ready = found.filter { f -> people.any { it.id == f.who } }

    Column(Modifier.fillMaxSize().background(Paper).systemBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp), Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Add pictures", Modifier.weight(1f), style = Title)
            TextButton(leave) { Text("Cancel") }
        }
        Text("Choose many pictures at once. Each one goes to the character in its file name, such as Mitsukoe Runa.png or runa2.jpg. You can change any match before saving.", color = Soft)
        Pill(busy.ifEmpty { if (found.isEmpty()) "Choose pictures" else "Choose more pictures" }, Modifier.fillMaxWidth(), enabled = busy.isEmpty()) { picker.launch(arrayOf("image/*")) }
        if (found.isNotEmpty()) {
            Pill(if (ready.isEmpty()) "Add pictures" else "Add ${pictures(ready.size)}", Modifier.fillMaxWidth(), Sky, Ink, ready.isNotEmpty() && busy.isEmpty()) {
                runCatching { Pictures.save(c, ready) }
                    .onSuccess { Toast.makeText(c, "Added ${pictures(ready.size)}", Toast.LENGTH_LONG).show(); close() }
                    .onFailure { Toast.makeText(c, "Could not save. The phone may be out of space.", Toast.LENGTH_LONG).show() }
            }
            if (ready.size < found.size) Text("${pictures(found.size - ready.size)} without a character will be skipped", style = Strong)
        }
        found.forEach { f ->
            key(f.image) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FacePicture(f.image, Modifier.size(68.dp, 92.dp).clip(Arch), room = 2.4f)
                    Column(Modifier.padding(start = 14.dp), Arrangement.spacedBy(6.dp)) {
                        Text(f.file, color = Soft, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Choice(people.find { it.id == f.who }?.name ?: "Choose a character", "Character for ${f.file}:", listOf("Skip this picture") + people.map { it.name }, Modifier.fillMaxWidth()) { i ->
                            val who = if (i == 0) "" else people[i - 1].id
                            found = found.map { if (it.image == f.image) it.copy(who = who) else it }
                        }
                    }
                }
            }
        }
    }
    if (ask) Confirm("Discard these pictures?", "They will not be added to your characters.", "Discard", { ask = false }, close)
}
