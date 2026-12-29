package app.charbirthday

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import androidx.core.content.FileProvider
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** One .zip with every character and picture, to move to another phone. */
object Backup {
    private const val DATA = "characters.json"
    private const val MAX_ENTRY = 40L * 1024 * 1024

    fun write(out: OutputStream) = ZipOutputStream(out).use { z ->
        val list = Store.characters
        z.putNextEntry(ZipEntry(DATA))
        z.write(Codec.toJson(list).toByteArray())
        z.closeEntry()
        list.flatMap { it.images }.distinct().map { File(Store.imageDir, it) }.filter { it.exists() }.forEach { f ->
            z.putNextEntry(ZipEntry("images/${f.name}"))
            f.inputStream().use { it.copyTo(z) }
            z.closeEntry()
        }
    }

    /** Adds the file's characters; one that is already here is replaced by the file's version. Returns how many. */
    fun read(c: Context, input: InputStream): Int {
        val list = unpack(input)
        val ids = list.map { it.id }.toSet()
        Store.save(c, Store.characters.filter { it.id !in ids } + list)
        return list.size
    }

    /** The characters of a file, their pictures already copied into the app. [saved] is told when the file was made. */
    fun unpack(input: InputStream, saved: (Long) -> Unit = {}): List<Character> {
        val names = HashMap<String, String>() // name in the file -> name here (never a path from the file)
        try {
            var json: String? = null
            ZipInputStream(input).use { z ->
                while (true) {
                    val e = z.nextEntry ?: break
                    when {
                        e.name == DATA -> { saved(e.time); json = z.limited().toString(Charsets.UTF_8) }
                        e.name.startsWith("images/") && !e.isDirectory -> {
                            val here = UUID.randomUUID().toString()
                            val f = File(Store.imageDir, here)
                            f.writeBytes(z.limited())
                            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                            BitmapFactory.decodeFile(f.path, o)
                            if (o.outWidth > 0) names[e.name.removePrefix("images/")] = here else f.delete()
                        }
                    }
                }
            }
            return Codec.fromJson(json ?: error("not a backup")).map { ch -> ch.copy(images = ch.images.mapNotNull { names[it] }) }
        } catch (e: Exception) {
            names.values.forEach { File(Store.imageDir, it).delete() }
            throw e
        }
    }

    private fun InputStream.limited(): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        while (true) {
            val n = read(buf)
            if (n < 0) return out.toByteArray()
            out.write(buf, 0, n)
            check(out.size() <= MAX_ENTRY) { "file too large" }
        }
    }

    private fun shared(c: Context, name: String): File {
        val dir = File(c.cacheDir, "share")
        dir.deleteRecursively()
        dir.mkdirs()
        return File(dir, name)
    }

    fun dataFile(c: Context): File = shared(c, "character-birthdays.zip").also { f -> f.outputStream().use { write(it) } }

    /** The installed app's own APK, so that it can be sent straight from the phone. */
    fun appFile(c: Context): File = shared(c, "Hoshibi.apk").also { File(c.applicationInfo.sourceDir).copyTo(it, overwrite = true) }

    fun send(c: Context, f: File, mime: String) {
        val uri = FileProvider.getUriForFile(c, "${c.packageName}.files", f)
        val i = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        i.clipData = android.content.ClipData.newRawUri(null, uri)
        c.startActivity(Intent.createChooser(i, null))
    }
}
