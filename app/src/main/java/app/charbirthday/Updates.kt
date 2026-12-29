package app.charbirthday

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** A published version: its number, what is new, and where its APK is. */
data class Release(val version: String, val notes: String, val url: String, val size: Long)

/** Looks for a newer version on GitHub when asked to, and hands it to Android to install. Sends nothing about the user. */
object Updates {
    sealed interface State
    data object Idle : State
    data object Checking : State
    data object Latest : State
    data class Found(val r: Release) : State
    data class Loading(val r: Release, val part: Float) : State
    data class Ready(val r: Release, val file: File) : State
    data class Failed(val why: Int) : State

    data class Asset(val mark: String, val url: String, val size: Long)

    /** The characters alone, without a new version of the app; [done] is null when there was nothing new. */
    sealed interface People { data object Idle : People; data object Working : People; data class Done(val done: Pack.Added?) : People; data class Failed(val why: Int) : People }

    var people by mutableStateOf<People>(People.Idle)
    var state by mutableStateOf<State>(Idle)
    private const val MAX = 200L * 1024 * 1024
    private class Problem(val why: Int) : Exception()

    fun version(c: Context): String = c.packageManager.getPackageInfo(c.packageName, 0).versionName.orEmpty()

    /** 1.10 comes after 1.9. */
    fun newer(a: String, b: String): Boolean {
        fun parts(s: String) = s.trim().trimStart('v', 'V').substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val x = parts(a); val y = parts(b)
        for (i in 0 until maxOf(x.size, y.size)) { val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }; if (d != 0) return d > 0 }
        return false
    }

    /** Reads GitHub's answer about the latest release; null when it has no APK. */
    fun parse(json: String): Release? {
        val o = JSONObject(json)
        val files = o.getJSONArray("assets")
        val apk = (0 until files.length()).map { files.getJSONObject(it) }.firstOrNull { it.getString("name").endsWith(".apk") } ?: return null
        return Release(o.getString("tag_name").trimStart('v', 'V'), o.optString("body").trim().take(1500), apk.getString("browser_download_url"), apk.optLong("size"))
    }

    /** The file added last to the release "characters"; null when it has none. */
    fun parseData(json: String): Asset? {
        val files = JSONObject(json).getJSONArray("assets")
        return (0 until files.length()).map { files.getJSONObject(it) }.filter { it.getString("name").endsWith(".zip", true) && it.optString("state", "uploaded") == "uploaded" }
            .maxByOrNull { it.optString("updated_at") }?.let { Asset("${it.optLong("id")} ${it.optString("updated_at")}", it.getString("browser_download_url"), it.optLong("size")) }
    }

    private fun connect(address: String, api: String): HttpURLConnection {
        if (!address.startsWith("https://") && !api.startsWith("http://")) throw Problem(R.string.e_unsafe)
        return (URL(address).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000; readTimeout = 30_000
            setRequestProperty("User-Agent", "Hoshibi")
        }
    }

    /** Runs outside the screen, so leaving Settings does not stop a download. */
    private fun run(failed: (Int) -> Unit = { state = Failed(it) }, job: suspend () -> Unit) = CoroutineScope(Dispatchers.Main).launch {
        try { job() } catch (e: Problem) { failed(e.why) } catch (e: Exception) { failed(R.string.e_offline) }
    }

    fun check(c: Context) {
        if (state is Checking || state is Loading) return
        val api = c.getString(R.string.update_api)
        if (api.isEmpty()) { state = Failed(R.string.e_not_set); return }
        state = Checking
        run {
            val r = withContext(Dispatchers.IO) { ask(api, api)?.let { parse(it) } }
            state = if (r != null && newer(r.version, version(c))) Found(r) else Latest
        }
    }

    private fun ask(address: String, api: String): String? {
        val h = connect(address, api)
        try {
            return when (h.responseCode) {
                200 -> h.inputStream.use { it.readBytes() }.toString(Charsets.UTF_8)
                404 -> null // nothing published yet
                403, 429 -> throw Problem(R.string.e_too_many)
                else -> throw Problem(R.string.e_page)
            }
        } finally { h.disconnect() }
    }

    /** Fetches the newest characters, which are published as one more release with the tag "characters". */
    fun characters(c: Context) {
        if (people is People.Working) return
        val api = c.getString(R.string.update_api)
        if (api.isEmpty()) { people = People.Failed(R.string.e_not_set); return }
        people = People.Working
        run({ people = People.Failed(it) }) {
            val a = withContext(Dispatchers.IO) { ask(api.removeSuffix("latest") + "tags/characters", api)?.let { parseData(it) } }
            if (a == null || a.mark == Store.prefs.getString("packFile", "")) { people = People.Done(null); return@run }
            val f = withContext(Dispatchers.IO) { download(c, a.url, a.size, "data", "characters.zip") { } }
            val added = try { withContext(Dispatchers.IO) { Pack.take(c, f.inputStream()) } } catch (e: Exception) { throw Problem(R.string.e_data) } finally { f.delete() }
            Store.prefs.edit().putString("packFile", a.mark).apply()
            people = People.Done(added.takeIf { it != Pack.Added(0, 0, 0) })
        }
    }

    private suspend fun download(c: Context, url: String, size: Long, folder: String, name: String, step: suspend (Float) -> Unit): File {
        val dir = File(c.cacheDir, folder).apply { deleteRecursively(); mkdirs() }
        val f = File(dir, name)
        val h = connect(url, c.getString(R.string.update_api))
        try {
            if (h.responseCode != 200) throw Problem(R.string.e_download)
            val all = h.contentLengthLong.takeIf { it > 0 } ?: size
            if (all > dir.usableSpace) throw Problem(R.string.e_space)
            var n = 0L; var shown = 0L
            h.inputStream.use { i -> f.outputStream().use { o ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val k = i.read(buf); if (k < 0) break
                    o.write(buf, 0, k); n += k
                    if (n > MAX) throw Problem(R.string.e_large)
                    if (all > 0 && n - shown > all / 100) { shown = n; step((n / all.toFloat()).coerceAtMost(1f)) }
                }
            } }
            if (all > 0 && n != all) throw Problem(R.string.e_cut)
        } finally { h.disconnect() }
        return f
    }

    fun load(c: Context, r: Release) {
        if (state is Loading) return
        state = Loading(r, 0f)
        run {
            val f = withContext(Dispatchers.IO) {
                val f = download(c, r.url, r.size, "update", "Hoshibi-${r.version.filter { it.isLetterOrDigit() || it == '.' }}.apk") { p -> withContext(Dispatchers.Main) { state = Loading(r, p) } }
                verify(c, f)
                f
            }
            state = Ready(r, f)
            install(c, f)
        }
    }

    /** Only this same app, newer and signed with the same key. Android checks the key again. */
    private fun verify(c: Context, f: File) {
        val m = c.packageManager
        val new = m.getPackageArchiveInfo(f.path, PackageManager.GET_SIGNING_CERTIFICATES)
        val now = m.getPackageInfo(c.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        val a = new?.signingInfo?.apkContentsSigners?.map { it.toCharsString() }; val b = now.signingInfo?.apkContentsSigners?.map { it.toCharsString() }
        if (new == null || new.packageName != c.packageName || new.longVersionCode <= now.longVersionCode || (a != null && a != b)) {
            f.delete()
            throw Problem(R.string.e_wrong)
        }
    }

    fun install(c: Context, f: File) {
        val uri = FileProvider.getUriForFile(c, "${c.packageName}.files", f)
        c.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun UpdateSection() {
    // The section is the last on the page and grows; keep its button in sight.
    val place = remember { BringIntoViewRequester() }
    val kind = Updates.state::class
    LaunchedEffect(kind) { if (Updates.state !is Updates.Idle) { withFrameNanos { }; place.bringIntoView() } }
    UpdateParts(Modifier.bringIntoViewRequester(place))
}

@Composable
private fun UpdateParts(modifier: Modifier) = Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
    val c = LocalContext.current
    val version = remember { Updates.version(c) }
    Label(t(R.string.updates), style = Head)
    Text(t(R.string.version_is, version) + " " + t(if (Pack.off) R.string.updates_keep else R.string.updates_bring), color = Soft, fontSize = 14.sp)
    val wide = Modifier.fillMaxWidth()
    when (val s = Updates.state) {
        is Updates.Found -> {
            Text(t(R.string.update_found, s.r.version), style = Strong)
            if (s.r.notes.isNotEmpty()) Text(s.r.notes)
            if (version.endsWith("-beta")) Text(t(R.string.update_trial), color = Soft)
            else Pill(t(R.string.update) + if (s.r.size > 0) " (${(s.r.size / 1048576).coerceAtLeast(1)} MB)" else "", wide, Sky, Ink) { Updates.load(c.applicationContext, s.r) }
        }
        is Updates.Loading -> {
            Text(t(R.string.update_loading, s.r.version, (s.part * 100).toInt()), style = Strong)
            LinearProgressIndicator({ s.part }, wide, Sky, Line)
        }
        is Updates.Ready -> {
            Text(t(R.string.update_ready, s.r.version))
            Pill(t(R.string.install), wide, Sky, Ink) { Updates.install(c.applicationContext, s.file) }
        }
        else -> {
            if (s is Updates.Latest) Text(t(R.string.update_latest), style = Strong)
            if (s is Updates.Failed) Text(t(s.why), style = Strong)
            OutlinePill(t(if (s is Updates.Checking) R.string.update_checking else R.string.update_check), wide) { Updates.check(c.applicationContext) }
        }
    }
    // Somebody who emptied the app, perhaps for another game, is not offered these characters.
    if (!Pack.off) {
        Text(t(R.string.people_text), color = Soft, fontSize = 14.sp)
        when (val p = Updates.people) {
            is Updates.People.Done -> Text(p.done?.let { t(R.string.people_done, tn(R.plurals.characters, it.characters).trim(), tn(R.plurals.pictures, it.pictures).trim(), it.birthdays) } ?: t(R.string.people_latest), style = Strong)
            is Updates.People.Failed -> Text(t(p.why), style = Strong)
            else -> Unit
        }
        OutlinePill(t(if (Updates.people is Updates.People.Working) R.string.people_updating else R.string.people_update), wide) { Updates.characters(c.applicationContext) }
    }
}
