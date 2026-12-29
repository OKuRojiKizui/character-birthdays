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
    /** Once after every install or update. */
    fun open(c: Context) {
        val version = c.packageManager.getPackageInfo(c.packageName, 0).lastUpdateTime
        if (Store.prefs.getLong("pack", -1) == version) return
        CoroutineScope(background).launch {
            runCatching {
                val new = c.assets.open("pack.zip").use { Backup.unpack(it) }
                val marks = marks(Store.characters + new)
                withContext(Dispatchers.Main) { add(c, new, marks) }
                Store.prefs.edit().putLong("pack", version).apply()
            }
        }
    }

    /** What is in each picture file, to tell the same picture under another name. */
    fun marks(list: List<Character>) = list.flatMap { it.images }.associateWith { name ->
        runCatching { MessageDigest.getInstance("SHA-256").digest(File(Store.imageDir, name).readBytes()).take(12).joinToString("") { "%02x".format(it) } }.getOrDefault(name)
    }

    /** Nothing on the phone is changed or doubled, and what was deleted here does not come back. */
    fun add(c: Context, new: List<Character>, marks: Map<String, String>) {
        val given = Store.prefs.getStringSet("given", emptySet())!!.toMutableSet()
        val first = given.isEmpty()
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