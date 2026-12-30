package app.charbirthday

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth

private fun Context.toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()

/** Today's date, refreshed when the app comes back to the front, and at midnight while it is open. */
@Composable
fun today(): LocalDate {
    var d by remember { mutableStateOf(LocalDate.now()) }
    val c = LocalContext.current
    LifecycleResumeEffect(Unit) { d = LocalDate.now(); onPauseOrDispose { } }
    // Not in the effect above: that one cleans up twice when a paused screen is closed.
    DisposableEffect(c) {
        val clock = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { d = LocalDate.now() } }
        ContextCompat.registerReceiver(c, clock, IntentFilter(Intent.ACTION_TIME_TICK).apply { addAction(Intent.ACTION_TIME_CHANGED); addAction(Intent.ACTION_TIMEZONE_CHANGED) }, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { c.unregisterReceiver(clock) }
    }
    return d
}

@Composable
fun HomeScreen(open: (String) -> Unit, add: () -> Unit) {
    val day = today()
    val all = Store.upcoming(day)
    val unknown = Store.unknown()
    var query by rememberSaveable { mutableStateOf<String?>(null) }
    val q = query
    BackHandler(q != null) { query = null }

    if (Store.characters.isEmpty()) return Column(
        Modifier.fillMaxSize().background(Ink).statusBarsPadding().padding(28.dp), Arrangement.Center, Alignment.CenterHorizontally,
    ) {
        androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.ic_star), null, Modifier.size(200.dp))
        Text(t(R.string.none_yet), style = Title, color = White)
        Text(t(R.string.none_yet_text), color = Mute, textAlign = TextAlign.Center)
        Spacer(Modifier.height(24.dp))
        Pill(t(R.string.add_character), bg = Sky, fg = Ink, onClick = add)
    }

    val list = rememberLazyListState()
    val past = with(LocalDensity.current) { 230.dp.roundToPx() }
    val covered by remember { derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > past } }
    val far by remember { derivedStateOf { list.firstVisibleItemIndex > 2 } }
    val scope = rememberCoroutineScope()
    // Room below the last card for the button that goes back up.
    LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(bottom = 72.dp)) {
        if (q == null) item(key = "hero") {
            val first = all.firstOrNull() ?: unknown.first()
            val tone = toneOf(first.images.firstOrNull())
            val party = first.known && first.daysLeft(day) == 0
            Box(Modifier.clickable { open(first.id) }) {
                Poster(first, first.images.firstOrNull(), 900, 380, line = tone.pale, modifier = Modifier.travels(first.id), party = party)
                // On the part of the picture that goes down furthest, below the face.
                if (party) Box(Modifier.fillMaxWidth().height(326.dp).padding(start = 20.dp, bottom = 14.dp), Alignment.BottomStart) {
                    Text(t(R.string.happy), Modifier.fillMaxWidth(0.62f), style = Title, color = White)
                }
                Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 322.dp)) {
                    Row(Modifier.heightIn(min = 84.dp), verticalAlignment = Alignment.Bottom) {
                        Label(if (party) t(R.string.birthday_today) else if (first.known) t(R.string.next_birthday) else Dates.UNKNOWN, Modifier.weight(1f), star = tone.onPage, alive = true)
                        if (first.known) BigCount(first.daysLeft(day), tone.onPage)
                    }
                    Text(first.name, style = Title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (first.known) Text(Dates.full(first.next(day)), color = Soft)
                }
                Row(Modifier.fillMaxWidth().statusBarsPadding().padding(16.dp), Arrangement.SpaceBetween) {
                    RoundIcon(Icons.Default.Search, t(R.string.search)) { query = "" }
                    RoundIcon(Icons.Default.Add, t(R.string.add_character), tone.pale, Ink, add)
                }
            }
        } else item(key = "search") {
            OutlinedTextField(
                q, { query = it }, Modifier.fillMaxWidth().background(Ink).statusBarsPadding().padding(16.dp), singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = Sheet, focusedContainerColor = Sheet),
                placeholder = { Text(t(R.string.search_hint)) }, shape = Field,
                trailingIcon = { IconButton({ query = null }) { Icon(Icons.Default.Close, t(R.string.search_close)) } },
            )
        }
        val people = if (q == null) all.drop(1) else (all + unknown).filter { it.name.contains(q.trim(), ignoreCase = true) }
        if (q == null && people.isNotEmpty()) item(key = "next") { Label(t(R.string.coming_up), Modifier.padding(start = 20.dp, top = 26.dp, bottom = 4.dp), Head) }
        if (q != null && people.isEmpty()) item(key = "none") { Text(t(R.string.no_match), Modifier.padding(20.dp), color = Soft) }
        items(people, key = { it.id }) { ch -> PersonCard(ch, day) { open(ch.id) } }
        val rest = if (q != null) emptyList() else if (all.isEmpty()) unknown.drop(1) else unknown
        if (rest.isNotEmpty()) item(key = "unknown") { Label(Dates.UNKNOWN, Modifier.padding(start = 20.dp, top = 26.dp, bottom = 4.dp), Head) }
        items(rest, key = { it.id }) { ch -> PersonCard(ch, day) { open(ch.id) } }
    }
    if (covered) StatusStrip()
    // In the middle: the names and days are on the right, the faces on the left.
    if (far) Box(Modifier.fillMaxSize().padding(bottom = 12.dp), Alignment.BottomCenter) {
        Box(Modifier.shadow(8.dp, CircleShape)) {
            RoundIcon(Icons.Default.KeyboardArrowUp, t(R.string.to_top), toneOf(Store.lead(day)?.images?.firstOrNull()).pale, Ink) { scope.launch { list.animateScrollToItem(0) } }
        }
    }
}

@Composable
private fun BigCount(days: Int, color: Color, small: Color = Soft) = if (days < 2) Text(Dates.left(days), style = Title, color = color) else
    Row(Modifier.clearAndSetSemantics { contentDescription = Dates.left(days) }) {
        t(R.string.count_before).let { if (it.isNotEmpty()) Text(it, Modifier.alignByBaseline().padding(end = 8.dp), color = small) }
        Text("$days", Modifier.alignByBaseline().padding(end = 8.dp), style = Numeral, fontSize = if (days < 100) 76.sp else 58.sp, color = color)
        Text(t(R.string.count_after), Modifier.alignByBaseline(), color = small)
    }

@Composable
fun CalendarScreen(open: (String) -> Unit) {
    val day = today()
    var shown by rememberSaveable { mutableStateOf(day.withDayOfMonth(1).toString()) }
    var picked by rememberSaveable { mutableIntStateOf(day.dayOfMonth) }
    val ym = YearMonth.from(LocalDate.parse(shown))
    val born = Store.characters.filter { it.known }.groupBy { Dates.inYear(it.day, it.month, ym.year) }.filterKeys { YearMonth.from(it) == ym }.mapKeys { it.key.dayOfMonth }
    fun go(by: Long) {
        val m = ym.plusMonths(by)
        shown = m.atDay(1).toString()
        picked = if (m == YearMonth.from(day)) day.dayOfMonth else 0
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Column(Modifier.fillMaxWidth().background(Ink).statusBarsPadding().padding(16.dp), Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(Dates.monthYear(ym), Modifier.weight(1f), style = Title, color = White)
                RoundIcon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, t(R.string.month_before), Coal) { go(-1) }
                Spacer(Modifier.width(8.dp))
                RoundIcon(Icons.AutoMirrored.Filled.KeyboardArrowRight, t(R.string.month_after), Coal) { go(1) }
            }
            Row { Dates.week.forEach { Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, color = Mute, fontSize = 14.sp, maxLines = 1) } }
            val lead = ym.atDay(1).dayOfWeek.value % 7
            for (w in 0 until (lead + ym.lengthOfMonth() + 6) / 7) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (i in 0..6) {
                    val n = w * 7 + i - lead + 1
                    if (n !in 1..ym.lengthOfMonth()) Spacer(Modifier.weight(1f)) else {
                        val who = born[n].orEmpty()
                        val isToday = ym.atDay(n) == day
                        val shape = cut(14)
                        Box(
                            Modifier.weight(1f).height(58.dp).clip(shape).background(Coal)
                                .clickable { picked = n }
                                .clearAndSetSemantics { contentDescription = Dates.dayMonth(n, ym.monthValue) + who.joinToString("") { ", " + t(R.string.birthday_of, it.name) } + if (isToday) ", " + t(R.string.today) else "" },
                            Alignment.Center,
                        ) {
                            if (who.isEmpty()) Text("$n", color = White) else BirthdayCell(who, n)
                            // Drawn last, over the face.
                            if (n == picked) Box(Modifier.fillMaxSize().border(3.dp, Color.White, shape)) else if (isToday) Box(Modifier.fillMaxSize().border(2.dp, Mute, shape))
                        }
                    }
                }
            }
        }
        Column(Modifier.padding(vertical = 18.dp)) {
            val list = if (picked == 0) born.toSortedMap().values.flatten() else born[picked].orEmpty()
            Text(if (picked == 0) t(R.string.month_birthdays) else Dates.dayMonth(picked, ym.monthValue), Modifier.padding(horizontal = 20.dp), style = Head)
            if (list.isEmpty()) Text(if (picked == 0) t(R.string.month_none) else t(R.string.day_none), Modifier.padding(horizontal = 20.dp), color = Soft)
            list.forEach { ch -> PersonCard(ch, day) { open(ch.id) } }
        }
    }
}

/** A calendar day with a birthday: the face, the day under it, and how many more share the day. */
@Composable
private fun BoxScope.BirthdayCell(who: List<Character>, n: Int) {
    val ch = who[0]
    val image = ch.images.firstOrNull()
    FacePicture(image, Modifier.fillMaxSize(), ch, room = 1.8f)
    if (image == null) Text(ch.initial, Modifier.align(Alignment.TopCenter).padding(top = 4.dp), style = Title, fontSize = 24.sp, lineHeight = 32.sp, color = Sky)
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color(0xD9000000))))
    Text("$n", Modifier.align(Alignment.BottomStart).padding(start = 6.dp, bottom = 1.dp), style = Strong, fontSize = 14.sp, lineHeight = 20.sp, color = White)
    if (who.size > 1) Text("+${who.size - 1}", Modifier.align(Alignment.TopEnd).background(Ink).padding(horizontal = 4.dp), fontSize = 11.sp, lineHeight = 15.sp, color = White)
}

@Composable
fun DetailScreen(ch: Character, back: () -> Unit, edit: () -> Unit) {
    val day = today()
    val c = LocalContext.current
    var at by rememberSaveable(ch.id, ch.images.size) { mutableIntStateOf(0) }
    val i = at.coerceIn(0, maxOf(0, ch.images.size - 1))
    var ask by remember { mutableStateOf(false) }
    val tone = toneOf(ch.images.getOrNull(i))
    CompositionLocalProvider(LocalContentColor provides White) {
        BoxWithConstraints(Modifier.fillMaxSize().background(tone.dark)) {
            val tall = (maxHeight.value * 0.78f).toInt().coerceAtLeast(420)
            val scroll = rememberScrollState()
            val past = with(LocalDensity.current) { (tall - 130).dp.roundToPx() }
            val covered by remember { derivedStateOf { scroll.value > past } }
            Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                Box(Modifier.travels(ch.id)) {
                    Poster(ch, ch.images.getOrNull(i), 1200, tall, t(R.string.picture_of, ch.name), party = ch.known && ch.daysLeft(day) == 0)
                    Column(
                        Modifier.fillMaxWidth().align(Alignment.BottomStart)
                            .background(Brush.verticalGradient(0f to Color.Transparent, 0.45f to tone.dark.copy(alpha = 0.62f), 1f to tone.dark))
                            .padding(start = 20.dp, end = 20.dp, top = 90.dp, bottom = 12.dp),
                    ) {
                        if (ch.known && ch.daysLeft(day) == 0) Text(t(R.string.happy), style = Title, color = tone.pale)
                        Row(verticalAlignment = Alignment.Bottom) {
                            Label(if (ch.known) t(R.string.born, ch.born) else ch.born, Modifier.weight(1f).padding(bottom = 10.dp), star = tone.pale)
                            if (ch.known) BigCount(ch.daysLeft(day), if (ch.daysLeft(day) == 0) tone.pale else White, Color(0xFFDDE0E8))
                        }
                        Text(ch.name, style = Title, fontSize = 36.sp, lineHeight = 48.sp)
                    }
                }
                Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), Arrangement.spacedBy(20.dp)) {
                    if (!ch.known) Pill(t(R.string.add_birthday), Modifier.fillMaxWidth(), tone.pale, Ink, onClick = edit)
                    if (ch.note.isNotBlank()) Column { Text(t(R.string.my_note), color = tone.pale, fontSize = 14.sp); Text(ch.note) }
                    if (ch.images.size > 1) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(t(R.string.album), color = tone.pale, fontSize = 14.sp)
                            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
                                ch.images.forEachIndexed { n, name ->
                                    FacePicture(name, Modifier.size(68.dp, 104.dp).border(if (n == i) 3.dp else 1.dp, if (n == i) tone.pale else Color(0x66FFFFFF), Arch).padding(4.dp).clip(Arch).clickable(onClickLabel = t(R.string.show_picture, n + 1)) { at = n }, ch, t(R.string.picture_n, n + 1), 2.6f)
                                }
                            }
                        }
                        if (i > 0) Pill(t(R.string.use_as_main), Modifier.fillMaxWidth(), tone.pale, Ink) {
                            val name = ch.images[i]
                            runCatching { Store.put(c, ch.copy(images = listOf(name) + (ch.images - name), fx = Face.AUTO_X, fy = Face.AUTO_Y)) }
                                .onSuccess { at = 0 }.onFailure { c.toast(t(R.string.save_failed)) }
                        }
                    }
                    TextButton({ ask = true }) { Text(t(R.string.delete_character), color = Color(0xFFFFB4B4)) }
                    Spacer(Modifier.navigationBarsPadding())
                }
            }
            if (covered) StatusStrip(tone.dark)
            Row(Modifier.staysOnTop().fillMaxWidth().statusBarsPadding().padding(16.dp), Arrangement.SpaceBetween) {
                RoundIcon(Icons.AutoMirrored.Filled.ArrowBack, t(R.string.back), onClick = back)
                Pill(t(R.string.edit), bg = tone.pale, fg = Ink, onClick = edit)
            }
        }
    }
    if (ask) Confirm(t(R.string.delete_ask, ch.name), t(R.string.delete_text), t(R.string.delete), { ask = false }) { runCatching { Store.remove(c, ch.id) }.onSuccess { back() }.onFailure { c.toast(t(R.string.save_failed)) } }
}

private val draftSaver = listSaver<MutableState<Character>, Any>(
    save = { s -> s.value.let { listOf(it.id, it.name, it.day, it.month, it.note, it.notify, ArrayList(it.images), it.fx, it.fy) } },
    restore = { l ->
        @Suppress("UNCHECKED_CAST")
        mutableStateOf(Character(l[0] as String, l[1] as String, l[2] as Int, l[3] as Int, l[4] as String, l[5] as Boolean, l[6] as List<String>, l[7] as Float, l[8] as Float))
    },
)

@Composable
fun EditScreen(old: Character?, bulk: () -> Unit, pictures: () -> Unit, close: () -> Unit) {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    val start = remember { old ?: LocalDate.now().let { Character(day = it.dayOfMonth, month = it.monthValue) } }
    var d by rememberSaveable(saver = draftSaver) { mutableStateOf(start) }
    var busy by remember { mutableStateOf(false) }
    var ask by remember { mutableStateOf(false) }
    val leave = { if (d.copy(id = "") != start.copy(id = "")) ask = true else close() }
    BackHandler { leave() }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            busy = true
            val added = withContext(background) { uris.mapNotNull { runCatching { Store.addImage(c, it) }.getOrNull() } }
            d = d.copy(images = d.images + added)
            busy = false
            if (added.size < uris.size) c.toast(t(R.string.pictures_failed, uris.size - added.size))
        }
    }
    val field = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = Sheet, focusedContainerColor = Sheet)

    Column(Modifier.fillMaxSize().background(Paper).systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(20.dp), Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(t(if (old == null) R.string.add_character else R.string.edit_character), Modifier.weight(1f), style = Title)
            TextButton(leave) { Text(t(R.string.cancel)) }
        }
        // Leaving for the list screen would drop a half-filled form, so offer it only on an untouched one.
        if (old == null && d.copy(id = start.id) == start) {
            OutlinePill(t(R.string.several_characters), Modifier.fillMaxWidth(), bulk)
            if (Store.characters.isNotEmpty()) OutlinePill(t(R.string.several_pictures), Modifier.fillMaxWidth(), pictures)
        }
        if (d.images.isNotEmpty()) {
            FacePicker(d) { x, y -> d = d.copy(fx = x, fy = y) }
            Text(t(R.string.face_help), color = Soft, fontSize = 14.sp)
            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
                d.images.forEachIndexed { n, name ->
                    Box {
                        FacePicture(name, Modifier.size(80.dp, 116.dp).border(if (n == 0) 3.dp else 1.dp, if (n == 0) Sky else Line, Arch).padding(4.dp).clip(Arch).clickable {
                            if (n > 0) d = d.copy(images = listOf(name) + (d.images - name), fx = Face.AUTO_X, fy = Face.AUTO_Y)
                        }, d, t(R.string.picture_n, n + 1), 2.6f)
                        IconButton({ d = d.copy(images = d.images - name).let { if (n == 0) it.copy(fx = Face.AUTO_X, fy = Face.AUTO_Y) else it } }, Modifier.align(Alignment.TopEnd).size(40.dp)) {
                            Icon(Icons.Default.Close, t(R.string.remove_picture, n + 1), Modifier.background(Ink, RoundedCornerShape(12.dp)).padding(3.dp).size(18.dp), White)
                        }
                    }
                }
            }
        }
        Pill(t(if (busy) R.string.adding_pictures else R.string.choose_pictures), Modifier.fillMaxWidth(), enabled = !busy) {
            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        OutlinedTextField(d.name, { d = d.copy(name = it.take(60)) }, Modifier.fillMaxWidth(), label = { Text(t(R.string.name)) }, singleLine = true, shape = Field, colors = field)
        Text(t(R.string.birthday), style = Strong)
        SwitchRow(t(R.string.not_known), !d.known) { off ->
            val now = LocalDate.now()
            d = if (off) d.copy(day = 0, month = 0) else if (start.known) d.copy(day = start.day, month = start.month) else d.copy(day = now.dayOfMonth, month = now.monthValue)
        }
        if (!d.known) Text(t(R.string.not_known_text), color = Soft, fontSize = 14.sp)
        else Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Choice("${d.day}", t(R.string.day), (1..Dates.maxDay(d.month)).map { "$it" }, Modifier.weight(1f)) { d = d.copy(day = it + 1) }
            Choice(Dates.months[d.month - 1], t(R.string.month), Dates.months, Modifier.weight(2f)) { d = d.copy(month = it + 1, day = minOf(d.day, Dates.maxDay(it + 1))) }
        }
        OutlinedTextField(d.note, { d = d.copy(note = it.take(500)) }, Modifier.fillMaxWidth(), label = { Text(t(R.string.note)) }, minLines = 2, shape = Field, colors = field)
        if (d.known) SwitchRow(t(R.string.notify_me), d.notify) { d = d.copy(notify = it) }
        Pill(t(R.string.save), Modifier.fillMaxWidth(), Sky, Ink, d.name.isNotBlank() && !busy) {
            runCatching {
                // Pictures that an update added while this was open.
                val new = Store.byId(d.id)?.images.orEmpty() - start.images.toSet() - d.images.toSet()
                Store.put(c, d.copy(name = d.name.trim(), note = d.note.trim(), images = d.images + new))
            }.onSuccess { close() }.onFailure { c.toast(t(R.string.save_failed)) }
        }
    }
    if (ask) Confirm(t(R.string.discard_ask), t(R.string.discard_text), t(R.string.discard), { ask = false }, close)
}

@Composable
fun Choice(value: String, label: String, options: List<String>, modifier: Modifier, pick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton({ open = true }, Modifier.fillMaxWidth().height(56.dp).clearAndSetSemantics { contentDescription = "$label $value" }, shape = Field, border = BorderStroke(1.dp, Color(0xFF7C7D82)), colors = ButtonDefaults.outlinedButtonColors(Sheet, Words)) {
            Text(value, Modifier.weight(1f))
        }
        DropdownMenu(open, { open = false }, Modifier.heightIn(max = 500.dp)) {
            options.forEachIndexed { i, o -> DropdownMenuItem({ Text(o) }, { open = false; pick(i) }) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen() {
    val c = LocalContext.current
    var tick by remember { mutableIntStateOf(0) } // settings live in preferences; bump to re-read
    var clock by remember { mutableStateOf(false) }
    var wipe by remember { mutableStateOf(false) }
    var allowed by remember { mutableStateOf(Notify.allowed(c)) }
    LifecycleResumeEffect(Unit) { allowed = Notify.allowed(c); onPauseOrDispose { } }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        allowed = Notify.allowed(c)
        if (!ok) c.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName))
    }
    // Not tied to this screen: it goes on when another tab is opened.
    fun work(fail: Int, job: suspend () -> Unit) = CoroutineScope(Dispatchers.Main).launch { runCatching { job() }.onFailure { c.toast(t(fail)) } }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) work(R.string.backup_failed) {
            withContext(background) { Backup.write(c.contentResolver.openOutputStream(uri)!!) }
            c.toast(t(R.string.backup_saved))
        }
    }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) work(R.string.import_failed) {
            val n = withContext(background) { c.contentResolver.openInputStream(uri)!!.use { Backup.read(c, it) } }
            c.toast(t(R.string.imported, tn(R.plurals.characters, n)))
        }
    }

    val scroll = rememberScrollState() // outside the key, so that the page stays where it is
    key(tick, Pack.restoring) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
            Text(t(R.string.tab_settings), Modifier.fillMaxWidth().background(Ink).statusBarsPadding().padding(horizontal = 20.dp, vertical = 14.dp), style = Title, color = White)
            Column(Modifier.padding(20.dp), Arrangement.spacedBy(24.dp)) {
            if (!allowed) Column(Modifier.fillMaxWidth().background(Sky, cut(32)).padding(20.dp), Arrangement.spacedBy(10.dp)) {
                Text(t(R.string.notify_off), color = Ink, style = Strong)
                Pill(t(R.string.notify_turn_on)) {
                    if (Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else c.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName))
                }
            }
            CompositionLocalProvider(LocalContentColor provides White) {
                Column(Modifier.fillMaxWidth().background(if (Store.dark) Sheet else Ink, cut(32)).padding(horizontal = 20.dp, vertical = 16.dp)) {
                    Label(t(R.string.notify_when), style = Head)
                    listOf(0 to R.string.before_0, 1 to R.string.before_1, 7 to R.string.before_7).forEach { (n, name) ->
                        SwitchRow(t(name), Store.offsetOn(n), dark = true) { Store.setOffset(n, it); tick++ }
                    }
                    Row(Modifier.fillMaxWidth().clickable { clock = true }.heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(t(R.string.time), Modifier.weight(1f))
                        Text("%02d:%02d".format(Store.hour, Store.minute), Modifier.background(White, cut(12)).padding(horizontal = 14.dp, vertical = 6.dp), style = Head, color = Ink)
                    }
                    Store.upcoming().firstOrNull()?.let { ch ->
                        TextButton({ if (allowed) Notify.show(c, ch, ch.next()) else c.toast(t(R.string.notify_first)) }) { Text(t(R.string.notify_test), color = Sky) }
                    }
                }
            }
            Column {
                Label(t(R.string.appearance), style = Head)
                SwitchRow(t(R.string.dark), Store.dark) { Store.dark = it; Widgets.updateAll(c) }
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Label(t(R.string.language), style = Head)
                val codes = listOf("") + Lang.all.map { it.first }
                val names = listOf(t(R.string.language_phone)) + Lang.all.map { it.second }
                Choice(names[codes.indexOf(Lang.picked).coerceAtLeast(0)], t(R.string.language), names, Modifier.fillMaxWidth()) { Lang.pick(c, codes[it]) }
                Text(t(R.string.language_text), color = Soft, fontSize = 14.sp)
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Label(t(R.string.widgets), style = Head)
                SwitchRow(t(R.string.rotate), Store.rotate) { Store.rotate = it; Widgets.updateAll(c); tick++ }
                Text(t(R.string.widget_place), color = Soft, fontSize = 14.sp)
                val m = AppWidgetManager.getInstance(c)
                Widgets.kinds.zip(listOf(R.string.w_photo_count, R.string.w_count, R.string.w_photo, R.string.w_list)).chunked(2).forEach { pair ->
                    Pair2 { mod ->
                        pair.forEach { (kind, name) ->
                            OutlinePill(t(name), mod()) {
                                if (!m.isRequestPinAppWidgetSupported || !m.requestPinAppWidget(ComponentName(c, kind), null, null)) c.toast(t(R.string.widget_by_hand))
                            }
                        }
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Label(t(R.string.send_title), style = Head)
                Text(t(R.string.send_text), color = Soft, fontSize = 14.sp)
                Pair2 { mod ->
                    Pill(t(R.string.send_app), mod()) { work(R.string.send_app_failed) { Backup.send(c, withContext(background) { Backup.appFile(c) }, "application/vnd.android.package-archive") } }
                    Pill(t(R.string.send_data), mod()) { work(R.string.send_data_failed) { Backup.send(c, withContext(background) { Backup.dataFile(c) }, "application/zip") } }
                }
                Pair2 { mod ->
                    OutlinePill(t(R.string.backup), mod()) { save.launch("character-birthdays-${LocalDate.now()}.zip") }
                    OutlinePill(t(R.string.import_data), mod()) { load.launch(arrayOf("*/*")) }
                }
                Text(t(R.string.privacy), color = Soft, fontSize = 14.sp)
            }
            UpdateSection()
            if (Store.characters.isNotEmpty() || Pack.off) Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Label(t(R.string.start_over), style = Head)
                if (Store.characters.isNotEmpty()) {
                    Text(t(R.string.wipe_text), color = Soft, fontSize = 14.sp)
                    OutlinePill(t(R.string.wipe), Modifier.fillMaxWidth()) { wipe = true }
                }
                if (Pack.off) {
                    Text(t(R.string.originals_text), color = Soft, fontSize = 14.sp)
                    OutlinePill(t(if (Pack.restoring) R.string.originals_adding else R.string.originals), Modifier.fillMaxWidth()) {
                        if (!Pack.restoring) work(R.string.originals_failed) { Pack.restore(c); c.toast(t(R.string.originals_added)) }
                    }
                }
            }
            }
        }
    }

    if (wipe) Confirm(
        t(R.string.wipe_ask), t(R.string.wipe_warning, tn(R.plurals.characters, Store.characters.size)), t(R.string.wipe_yes), { wipe = false },
    ) { runCatching { Store.clear(c) }.onSuccess { c.toast(t(R.string.wipe_done)) }.onFailure { c.toast(t(R.string.wipe_failed)) }; tick++ }
    if (clock) {
        val time = rememberTimePickerState(Store.hour, Store.minute, true)
        AlertDialog(
            onDismissRequest = { clock = false },
            // A phone on its side has no room for the clock face.
            text = { InLanguage { if (LocalConfiguration.current.screenHeightDp < 480) TimeInput(time) else TimePicker(time) } },
            confirmButton = { TextButton({ Store.hour = time.hour; Store.minute = time.minute; Alarms.schedule(c); clock = false; tick++ }) { Text(t(R.string.ok)) } },
            dismissButton = { TextButton({ clock = false }) { Text(t(R.string.cancel)) } },
        )
    }
}

@Composable
private fun Pair2(content: @Composable (@Composable () -> Modifier) -> Unit) = Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(12.dp)) {
    content { Modifier.weight(1f).fillMaxHeight() }
}
