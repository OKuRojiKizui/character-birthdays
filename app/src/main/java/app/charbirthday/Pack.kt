package app.charbirthday

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.security.MessageDigest

/** Characters and pictures that come with the app. Each new version adds what this phone does not have yet. */
object Pack {
    /** Set by "Delete all data": somebody who starts over, perhaps for another game, gets no characters with updates. */
    var off: Boolean
        get() = Store.prefs.getBoolean("packOff", false)
        set(v) = Store.prefs.edit().putBoolean("packOff", v).apply()

    /** Once after every install or update. */
    fun open(c: Context) {
        if (off) return
        val version = c.packageManager.getPackageInfo(c.packageName, 0).lastUpdateTime
        if (Store.prefs.getLong("pack", -1) == version) return
        CoroutineScope(background).launch {
            runCatching {
                load(c)
                Store.prefs.edit().putLong("pack", version).apply()
            }
        }
    }

    private suspend fun load(c: Context, all: Boolean = false) = take(c, c.assets.open("pack.zip"), all)

    /** What an update brought: new characters, new pictures, and birthdays filled in or corrected. */
    data class Added(val characters: Int, val pictures: Int, val birthdays: Int)

    /** Adds from a file made with "Save backup". */
    suspend fun take(c: Context, file: InputStream, all: Boolean = false): Added {
        var saved = 0L
        val new = file.use { f -> Backup.unpack(f) { saved = it } }
        val marks = marks(Store.characters + new)
        return withContext(Dispatchers.Main) { add(c, new, marks, all, saved) }
    }

    /** Brings all of them back after "Delete all data". */
    suspend fun restore(c: Context) {
        restoring = true
        try {
            withContext(background) { load(c, true) }
            off = false
        } finally { restoring = false }
    }
    var restoring by mutableStateOf(false)
        private set

    /** What is in each picture file, to tell the same picture under another name. */
    fun marks(list: List<Character>) = list.flatMap { it.images }.associateWith { name ->
        runCatching { MessageDigest.getInstance("SHA-256").digest(File(Store.imageDir, name).readBytes()).take(12).joinToString("") { "%02x".format(it) } }.getOrDefault(name)
    }

    /**
     * Nothing is doubled, and what was deleted here does not come back, except with [all]. A birthday that is known here changes only
     * if it is still the one the app gave, so not after somebody typed another, and only for a file [saved] later than the last one.
     */
    fun add(c: Context, new: List<Character>, marks: Map<String, String>, all: Boolean = false, saved: Long = 0): Added = synchronized(Store) {
        // Everything was deleted while the pictures were being read.
        if (off && !all) { new.flatMap { it.images }.forEach { File(Store.imageDir, it).delete() }; return@synchronized Added(0, 0, 0) }
        val given = if (all) mutableSetOf() else Store.prefs.getStringSet("given", emptySet())!!.toMutableSet()
        val first = given.isEmpty() && !all
        val list = Store.characters.toMutableList()
        val days = Roster.days + Store.prefs.getStringSet("givenDays", emptySet())!!.associate { it.substringBeforeLast(' ') to it.substringAfterLast(' ') }
        val gave = days.toMutableMap()
        val later = saved > Store.prefs.getLong("packSaved", 0)
        var characters = 0; var pictures = 0; var birthdays = 0
        for (n in new) {
            val i = list.indexOfFirst { it.id == n.id }.takeIf { it >= 0 } ?: list.indexOfFirst { it.name.trim().equals(n.name.trim(), ignoreCase = true) }
            if (i >= 0) {
                val old = list[i]
                val have = old.images.map { marks[it] }
                val more = n.images.filter { marks[it] !in have && "${n.id} ${marks[it]}" !in given }
                var ch = old.copy(images = old.images + more)
                val ours = later && old.known && old.id == n.id && days[n.id] == "${old.day}/${old.month}"
                if (n.known && (!old.known || ours) && (old.day != n.day || old.month != n.month)) { ch = ch.copy(day = n.day, month = n.month); birthdays++ }
                if (n.known && (later || !old.known)) gave[n.id] = "${n.day}/${n.month}"
                pictures += more.size
                if (old.images.isEmpty() && more.isNotEmpty()) ch = ch.copy(fx = n.fx, fy = n.fy)
                list[i] = ch
            // The names the app had before it came with pictures: a missing one was deleted.
            } else if (n.id !in given && !(first && n.id in Roster.ids)) {
                list += n
                characters++; pictures += n.images.size
                if (n.known) gave[n.id] = "${n.day}/${n.month}"
            }
            given += n.id
            n.images.forEach { given += "${n.id} ${marks[it]}" }
        }
        if (list != Store.characters) Store.save(c, list)
        Store.prefs.edit().putStringSet("given", given).putStringSet("givenDays", gave.map { "${it.key} ${it.value}" }.toSet()).apply()
        // After a new start with the characters in the app, a newer file has to count again.
        if (all) Store.prefs.edit().putLong("packSaved", saved).remove("packFile").apply() else if (later) Store.prefs.edit().putLong("packSaved", saved).apply()
        val used = list.flatMap { it.images }.toSet()
        new.flatMap { it.images }.filter { it !in used }.forEach { File(Store.imageDir, it).delete() }
        Added(characters, pictures, birthdays)
    }
}