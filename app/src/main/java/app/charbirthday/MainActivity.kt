package app.charbirthday

import android.Manifest
import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

class MainActivity : ComponentActivity() {
    private var link by mutableStateOf<String?>(null)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        enableEdgeToEdge(SystemBarStyle.dark(0), if (Store.dark) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0))
        if (state == null) link = intent.data?.schemeSpecificPart
        setContent { AppTheme { Root(link) { link = null } } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        link = intent.data?.schemeSpecificPart
    }

    override fun onResume() {
        super.onResume()
        Alarms.schedule(this)
        Widgets.updateAll(this)
    }
}

/** [detail] and [edit] hold a character id; edit == "" means a new one, BULK a pasted list, PICTURES many pictures. */
private const val BULK = "bulk"
private const val PICTURES = "pictures"

@Composable
fun Root(link: String? = null, startTab: Int = 0, linkUsed: () -> Unit = {}) {
    var tab by rememberSaveable { mutableIntStateOf(startTab) }
    var detail by rememberSaveable { mutableStateOf<String?>(null) }
    var edit by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(link) {
        if (link != null) {
            // Never throw away an edit in progress.
            if (edit == null) { tab = 0; detail = Store.byId(link)?.id }
            linkUsed()
        }
    }

    val shown = Store.byId(detail)
    BarIcons(statusDark = edit != null && !Store.dark, navDark = edit != null && !Store.dark)
    val kept = rememberSaveableStateHolder() // the list comes back where it was
    AskOnce()
    when {
        edit == BULK -> BulkScreen { edit = null }
        edit == PICTURES -> PicturesScreen { edit = null }
        edit != null -> EditScreen(Store.byId(edit), bulk = { edit = BULK }, pictures = { edit = PICTURES }) { edit = null }
        else -> Travel(shown?.id, detail = { id ->
            // A deleted character is still on screen while it fades out.
            var last by remember { mutableStateOf(Store.byId(id)) }
            Store.byId(id)?.let { last = it }
            BackHandler(shown != null) { detail = null }
            last?.let { DetailScreen(it, back = { detail = null }, edit = { edit = id }) }
        }, list = { kept.SaveableStateProvider("list") {
            BackHandler(tab != 0 && shown == null) { tab = 0 }
            Column(Modifier.fillMaxSize().background(Paper)) {
                Box(Modifier.weight(1f)) {
                    when (tab) {
                        0 -> HomeScreen(open = { detail = it }, add = { edit = "" })
                        1 -> CalendarScreen { detail = it }
                        else -> SettingsScreen()
                    }
                    if (tab != 0) StatusStrip()
                }
                TabBar(tab, if (tab == 0) toneOf(Store.lead()?.images?.firstOrNull()).pale else Sky, Modifier.staysOnTop()) { tab = it }
            }
        } })
    }
}

/** Clock and battery icons must stay readable on both the dark and the pale screens. */
@Composable
private fun BarIcons(statusDark: Boolean, navDark: Boolean) {
    val view = LocalView.current
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = statusDark
            isAppearanceLightNavigationBars = navDark
        }
    }
}

/** Asks for the notification permission once, when there is first something to announce. */
@Composable
private fun AskOnce() {
    val c = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Store.characters.isEmpty()) {
        if (Build.VERSION.SDK_INT >= 33 && Store.characters.isNotEmpty() && !Notify.allowed(c) && !Store.prefs.getBoolean("asked", false)) {
            Store.prefs.edit().putBoolean("asked", true).apply()
            ask.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

/** Shown when a widget is placed or reconfigured: whose birthday should it show? */
class WidgetConfigActivity : ComponentActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        enableEdgeToEdge(SystemBarStyle.dark(0), if (Store.dark) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0))
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0)
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        setResult(Activity.RESULT_CANCELED, result)
        if (id == 0) return finish()
        setContent {
            AppTheme {
                ConfigScreen { ch ->
                    Widgets.choose(id, ch)
                    val m = AppWidgetManager.getInstance(this)
                    m.getAppWidgetInfo(id)?.let { info ->
                        Widgets.kinds.find { it.name == info.provider.className }?.let { Widgets.update(this, m, id, it) }
                    }
                    setResult(Activity.RESULT_OK, result)
                    finish()
                }
            }
        }
    }
}

@Composable
fun ConfigScreen(pick: (String?) -> Unit) = Column(Modifier.fillMaxSize().background(Paper)) {
    Column(Modifier.fillMaxWidth().background(Ink).statusBarsPadding().padding(20.dp)) { Text("Who should this widget show?", style = Title, color = White) }
    LazyColumn(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)) {
        item {
            Column(Modifier.fillMaxWidth().clickable { pick(null) }.padding(vertical = 18.dp)) {
                Text("Next birthday", style = Head)
                Text("Moves on by itself after each birthday", color = Soft)
            }
        }
        items(Store.upcoming() + Store.unknown(), key = { it.id }) { ch ->
            Row(Modifier.fillMaxWidth().clickable { pick(ch.id) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Thumb(ch, 52)
                Spacer(Modifier.width(14.dp))
                Column { Text(ch.name, style = Strong); Text(ch.born, color = Soft) }
            }
        }
        item { Spacer(Modifier.navigationBarsPadding()) }
    }
}
