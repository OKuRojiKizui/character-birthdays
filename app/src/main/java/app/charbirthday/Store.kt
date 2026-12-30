package app.charbirthday

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.text.BreakIterator
import java.time.LocalDate
import java.time.DayOfWeek
import java.time.Month
import java.time.Year
import java.time.YearMonth
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.UUID

open class App : Application() {
    /** Tests begin without the characters that come with the app. */
    protected open fun fill() = Pack.open(this)

    override fun onConfigurationChanged(new: Configuration) {
        super.onConfigurationChanged(new)
        Lang.refresh()
    }

    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        if (!Store.prefs.getBoolean("roster1", false)) runCatching { Roster.seed(this) }
        fill()
        Notify.createChannel(this)
        Alarms.schedule(this)
        Face.learn(this, Store.characters.flatMap { it.images })
    }
}

/** images[0] is the main picture; fx/fy (0..1) say where the face is in it, see [Face]. day and month are 0 while the birthday is not known. */
data class Character(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val day: Int = 1,
    val month: Int = 1,
    val note: String = "",
    val notify: Boolean = true,
    val images: List<String> = emptyList(),
    val fx: Float = 0.5f,
    val fy: Float = 0.35f,
) {
    val known get() = month > 0
    /** Stands in for a picture. The whole first sign: an emoji is longer than one Char. */
    val initial get() = BreakIterator.getCharacterInstance().run { setText(name); name.take(next().coerceAtLeast(0)) }
    /** The birthday in words, also when it is not known. */
    val born get() = if (known) Dates.dayMonth(day, month) else Dates.UNKNOWN

    /** Only for a [known] birthday, as is [daysLeft]. */
    fun next(from: LocalDate = LocalDate.now()): LocalDate = Dates.next(day, month, from)
    fun daysLeft(from: LocalDate = LocalDate.now()): Int = ChronoUnit.DAYS.between(from, next(from)).toInt()
}

object Dates {
    val UNKNOWN get() = t(R.string.unknown)
    /** Month names, and the days of the week from Sunday. */
    val months get() = Month.entries.map { up(it.getDisplayName(TextStyle.FULL, Lang.now.locale)) }
    val week get() = (0L..6L).map { DayOfWeek.SUNDAY.plus(it).getDisplayName(TextStyle.SHORT, Lang.now.locale) }
    /** Spanish writes days and months small, but not at the start of a line. */
    private fun up(s: String) = s.replaceFirstChar { it.uppercase() }

    /** 29 February is celebrated on the 28th in ordinary years. */
    fun inYear(day: Int, month: Int, year: Int): LocalDate =
        if (month == 2 && day == 29 && !Year.isLeap(year.toLong())) LocalDate.of(year, 2, 28) else LocalDate.of(year, month, day)

    fun next(day: Int, month: Int, from: LocalDate): LocalDate {
        val t = inYear(day, month, from.year)
        return if (t.isBefore(from)) inYear(day, month, from.year + 1) else t
    }

    fun maxDay(month: Int) = Month.of(month).maxLength()
    fun valid(day: Int, month: Int) = month in 1..12 && day in 1..maxDay(month)
    fun dayMonth(day: Int, month: Int): String = Lang.now.day.format(LocalDate.of(2024, month, day)) // a leap year
    fun monthYear(m: YearMonth) = up(Lang.now.month.format(m))
    fun full(d: LocalDate) = up(Lang.now.full.format(d))
    fun brief(d: LocalDate) = up(Lang.now.brief.format(d))
    fun left(days: Int) = when (days) { 0 -> t(R.string.today); 1 -> t(R.string.tomorrow); else -> t(R.string.in_days, days) }
}

object Codec {
    fun toJson(list: List<Character>): String = JSONObject().put("version", 1).put("characters", JSONArray(list.map {
        JSONObject().put("id", it.id).put("name", it.name).put("day", it.day).put("month", it.month)
            .put("note", it.note).put("notify", it.notify).put("images", JSONArray(it.images))
            .put("fx", it.fx.toDouble()).put("fy", it.fy.toDouble())
    })).toString()

    fun fromJson(text: String): List<Character> {
        val a = JSONObject(text).getJSONArray("characters")
        return (0 until a.length()).map { a.getJSONObject(it) }.mapNotNull { o ->
            val day = o.getInt("day")
            val month = o.getInt("month")
            if (!Dates.valid(day, month) && (day != 0 || month != 0)) return@mapNotNull null
            val im = o.optJSONArray("images") ?: JSONArray()
            Character(
                o.getString("id"), o.getString("name"), day, month, o.optString("note"), o.optBoolean("notify", true),
                (0 until im.length()).map { im.getString(it) },
                o.optDouble("fx", 0.5).toFloat().coerceIn(0f, 1f), o.optDouble("fy", 0.35).toFloat().coerceIn(0f, 1f),
            )
        }.filter { it.id.isNotEmpty() }.distinctBy { it.id } // lists on screen need ids that differ
    }
}

object Store {
    lateinit var prefs: SharedPreferences
        private set
    lateinit var imageDir: File
        private set
    private lateinit var file: File
    private val cache = object : LruCache<String, Bitmap>(48 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024
    }

    var characters by mutableStateOf<List<Character>>(emptyList())
        private set

    fun init(c: Context) {
        prefs = c.getSharedPreferences("settings", Context.MODE_PRIVATE)
        darkNow = prefs.getBoolean("dark", true)
        Lang.init(c)
        imageDir = File(c.filesDir, "images").apply { mkdirs() }
        Face.init(c)
        val f = File(c.filesDir, "characters.json")
        file = f
        characters = if (!f.exists()) emptyList() else try {
            Codec.fromJson(f.readText())
        } catch (e: Exception) {
            // Keep the unreadable file rather than overwrite it on the next save.
            f.copyTo(File(c.filesDir, "characters.broken.json"), overwrite = true)
            emptyList()
        }
        // Pictures picked in an edit that was never saved.
        if (!File(c.filesDir, "characters.broken.json").exists()) {
            val used = characters.flatMap { it.images }.toSet()
            val old = System.currentTimeMillis() - 24 * 3600_000L
            imageDir.listFiles()?.forEach { if (it.name !in used && it.lastModified() < old) it.delete() }
        }
    }

    fun byId(id: String?) = characters.find { it.id == id }
    /** Those without a known birthday, by name. */
    fun unknown() = characters.filter { !it.known }.sortedBy { it.name.lowercase() }
    /** The one to show first: the next birthday, or anyone while no birthday is known. */
    fun lead(today: LocalDate = LocalDate.now()) = upcoming(today).firstOrNull() ?: unknown().firstOrNull()
    /** Those who share the next birthday. */
    fun together(today: LocalDate = LocalDate.now()) = upcoming(today).let { l -> l.takeWhile { it.daysLeft(today) == l[0].daysLeft(today) } }
    fun upcoming(today: LocalDate = LocalDate.now()) = characters.filter { it.known }.sortedWith(compareBy({ it.daysLeft(today) }, { it.name }))

    @Synchronized
    fun save(c: Context, list: List<Character>) {
        val dropped = characters.flatMap { it.images }.toSet() - list.flatMap { it.images }.toSet()
        // Write beside the old file and swap, so a crash never leaves half a file.
        val tmp = File(file.path + ".new")
        tmp.outputStream().use { it.write(Codec.toJson(list).toByteArray()); it.fd.sync() }
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        characters = list
        dropped.forEach { File(imageDir, it).delete() }
        Face.forget(dropped)
        Widgets.updateAll(c)
        Face.learn(c, list.flatMap { it.images })
    }

    /** Saves what [new] makes of the list. Nobody else can save in between, so no change is lost. */
    @Synchronized
    fun change(c: Context, new: (List<Character>) -> List<Character>) = save(c, new(characters))

    fun put(c: Context, ch: Character) = change(c) { l -> if (l.none { it.id == ch.id }) l + ch else l.map { if (it.id == ch.id) ch else it } }

    fun remove(c: Context, id: String) = change(c) { l -> l.filter { it.id != id } }

    /** Every character, picture and note, and copies of them made for sending. Settings such as the reminder time stay. */
    fun clear(c: Context) {
        Pack.off = true
        save(c, emptyList())
        imageDir.listFiles()?.forEach { it.delete() }
        File(c.filesDir, "characters.broken.json").delete()
        File(c.cacheDir, "share").deleteRecursively()
        cache.evictAll()
        prefs.edit().apply { prefs.all.keys.filter { it.startsWith("widget") }.forEach { remove(it) } }.apply()
        c.getSystemService(android.app.NotificationManager::class.java).cancelAll()
        Widgets.updateAll(c)
    }

    /** Copies a picked picture into the app, at most 1600 px on its long side. Keeps transparency. */
    fun addImage(c: Context, uri: Uri): String {
        val bmp = ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.contentResolver, uri)) { d, info, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val k = 1600f / maxOf(info.size.width, info.size.height)
            if (k < 1f) d.setTargetSize((info.size.width * k).toInt().coerceAtLeast(1), (info.size.height * k).toInt().coerceAtLeast(1))
        }
        val name = UUID.randomUUID().toString()
        @Suppress("DEPRECATION")
        val format = if (bmp.hasAlpha()) Bitmap.CompressFormat.WEBP else Bitmap.CompressFormat.JPEG
        File(imageDir, name).outputStream().use { bmp.compress(format, 90, it) }
        Face.guess(name, true)
        return name
    }

    /** Decodes a stored picture so that its short side is at least [px], when the original is that large. */
    fun bitmap(name: String?, px: Int): Bitmap? {
        if (name == null) return null
        val key = "$name@$px"
        return cache.get(key) ?: decode(name, px)?.also { cache.put(key, it) }
    }

    private fun size(name: String): Pair<Int, Int>? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(File(imageDir, name).path, o)
        return if (o.outWidth > 0) o.outWidth to o.outHeight else null
    }

    /** As [bitmap], without keeping it in memory. */
    fun decode(name: String, px: Int): Bitmap? {
        val short = size(name)?.let { minOf(it.first, it.second) } ?: return null
        var s = 1
        while (short / (s * 2) >= px) s *= 2
        return BitmapFactory.decodeFile(File(imageDir, name).path, BitmapFactory.Options().apply { inSampleSize = s })
    }

    /** Crops a picture to exactly w x h around the face; see [Face.window]. */
    fun cropped(name: String?, w: Int, h: Int, face: Spot, ax: Float = 0.5f, ay: Float = 0.45f, room: Float = 0f): Bitmap? {
        if (name == null || w < 1 || h < 1) return null
        val key = "$name $w $h $face $ax $ay $room"
        cache.get(key)?.let { return it }
        val (bw, bh) = size(name) ?: return null
        // Reads the picture just finely enough for the part that is shown.
        val b = decode(name, (minOf(bw, bh) / Face.window(bw, bh, w, h, face, ax, ay, room).let { it.width() / w.toFloat() }).toInt().coerceAtLeast(1)) ?: return null
        val r = Face.window(b.width, b.height, w, h, face, ax, ay, room)
        return Bitmap.createScaledBitmap(Bitmap.createBitmap(b, r.left, r.top, r.width(), r.height()), w, h, true).also { cache.put(key, it) }
    }

    /** The picture a widget shows today: the main one, or a daily turn through the album. */
    fun widgetImage(ch: Character, today: LocalDate = LocalDate.now()): Pair<String?, Spot> {
        val i = if (rotate && ch.images.size > 1) (today.toEpochDay() % ch.images.size).toInt() else 0
        val image = ch.images.getOrNull(i)
        return image to Face.of(ch, image)
    }

    /** What a card shows: a standing figure, a picture that fills the card, or both when the album has both kinds. */
    class Scene(val back: Pair<String, Spot>?, val figure: Pair<String, Spot>?)

    fun scene(ch: Character, today: LocalDate = LocalDate.now()): Scene {
        val (figures, backs) = ch.images.map { it to Face.of(ch, it) }.partition { it.second.cutOut }
        fun turn(l: List<Pair<String, Spot>>) = if (l.isEmpty()) null else l[if (rotate) (today.toEpochDay() % l.size).toInt() else 0]
        return Scene(turn(backs), turn(figures))
    }

    private var darkNow by mutableStateOf(true)
    /** Dark pages, in the app and in the list widget. */
    var dark: Boolean
        get() = darkNow
        set(v) { darkNow = v; prefs.edit().putBoolean("dark", v).apply() }

    var rotate: Boolean
        get() = prefs.getBoolean("rotate", true)
        set(v) = prefs.edit().putBoolean("rotate", v).apply()
    var hour: Int
        get() = prefs.getInt("hour", 8)
        set(v) = prefs.edit().putInt("hour", v).apply()
    var minute: Int
        get() = prefs.getInt("minute", 0)
        set(v) = prefs.edit().putInt("minute", v).apply()

    fun offsetOn(days: Int) = prefs.getBoolean("before$days", days != 7)
    fun setOffset(days: Int, on: Boolean) = prefs.edit().putBoolean("before$days", on).apply()
}
