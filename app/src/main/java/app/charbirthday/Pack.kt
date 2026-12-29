package app.charbirthday

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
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

    private suspend fun load(c: Context, all: Boolean = false) {
        val new = c.assets.open("pack.zip").use { Backup.unpack(it) }
        val marks = marks(Store.characters + new)
        withContext(Dispatchers.Main) { add(c, new, marks, all) }
    }

    /** Brings all of them back after "Delete all data". */
    suspend fun restore(c: Context) {
        withContext(background) { load(c, true) }
        off = false
    }

    /** What is in each picture file, to tell the same picture under another name. */
    fun marks(list: List<Character>) = list.flatMap { it.images }.associateWith { name ->
        runCatching { MessageDigest.getInstance("SHA-256").digest(File(Store.imageDir, name).readBytes()).take(12).joinToString("") { "%02x".format(it) } }.getOrDefault(name)
    }

    /** Nothing on the phone is changed or doubled, and what was deleted here does not come back, except with [all]. */
    fun add(c: Context, new: List<Character>, marks: Map<String, String>, all: Boolean = false) {
        // Everything was deleted while the pictures were being read.
        if (off && !all) return new.flatMap { it.images }.forEach { File(Store.imageDir, it).delete() }
        val given = if (all) mutableSetOf() else Store.prefs.getStringSet("given", emptySet())!!.toMutableSet()
        val first = given.isEmpty() && !all
        val list = Store.characters.toMutableList()
        for (n in new) {
            val i = list.indexOfFirst { it.id == n.id }.takeIf { it >= 0 } ?: list.indexOfFirst { it.name.trim().equals(n.name.trim(), ignoreCase = true) }
            if (i >= 0) {
                val old = list[i]
                val have = old.images.map { marks[it] }
                val more = n.images.filter { marks[it] !in have && "${n.id} ${marks[it]}" !in given }
                var ch = old.copy(images = old.images + more)
                if (!old.known) ch = ch.copy(day = n.day, month = n.month)
                if (old.images.isEmpty() && more.isNotEmpty()) ch = ch.copy(fx = n.fx, fy = n.fy)
                list[i] = ch
            // The names the app had before it came with pictures: a missing one was deleted.
            } else if (n.id !in given && !(first && n.id in Roster.ids)) list += n
            given += n.id
            n.images.forEach { given += "${n.id} ${marks[it]}" }
        }
        if (list != Store.characters) Store.save(c, list)
        Store.prefs.edit().putStringSet("given", given).apply()
        val used = list.flatMap { it.images }.toSet()
        new.flatMap { it.images }.filter { it !in used }.forEach { File(Store.imageDir, it).delete() }
    }
}