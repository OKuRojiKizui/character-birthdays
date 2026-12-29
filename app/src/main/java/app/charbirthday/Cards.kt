package app.charbirthday

import android.content.Context
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.withContext
import java.time.LocalDate

val Tone.pale get() = Color(accent)
val Tone.deep get() = Color(bottom)
val Tone.dark get() = Color(top)
/** The shade of the hue that is readable on the page. */
val Tone.onPage get() = if (Store.dark) pale else deep

/** The colours of a stored picture, worked out off the main thread. */
@Composable
fun toneOf(image: String?): Tone {
    val t by produceState(Tone.ready(image) ?: Tone.night, image) { value = withContext(background) { Tone.of(image) } }
    return t
}

private class CardArt(val picture: ImageBitmap, val wordsRight: Boolean)

private val made = LruCache<String, CardArt>(12)

private fun cardArt(c: Context, ch: Character, w: Int, h: Int): CardArt {
    val key = "${ch.images.firstOrNull()} ${ch.fx} ${ch.fy} ${ch.name.take(1)} $w $h"
    made.get(key)?.let { return it }
    val one = ch.copy(images = ch.images.take(1)) // the main picture, not the widget's turn through the album
    val art = WidgetArt(c)
    return CardArt(art.picture(one, w, h, round = false).asImageBitmap(), art.wordsRight(one, w, h)).also { made.put(key, it) }
}

/** A character as a wide picture, drawn like the widgets: the face on one side, the words on the other. */
@Composable
fun PersonCard(ch: Character, day: LocalDate, open: () -> Unit) = BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 5.dp)) {
    val c = LocalContext.current
    val w = maxWidth.value.toInt()
    val h = (112 * LocalDensity.current.fontScale.coerceAtLeast(1f)).toInt()
    val art by produceState<CardArt?>(null, ch, w, h) { value = withContext(background) { cardArt(c, ch, w, h) } }
    val right = art?.wordsRight == true
    Box(Modifier.travels(ch.id).fillMaxWidth().height(h.dp).clip(cut(28)).background(Ink).clickable(onClick = open)) {
        art?.let { Image(it.picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        Column(
            Modifier.fillMaxWidth(0.56f).align(if (right) Alignment.CenterEnd else Alignment.CenterStart).padding(horizontal = 16.dp).alpha(if (art == null) 0f else 1f),
            horizontalAlignment = if (right) Alignment.End else Alignment.Start,
        ) {
            val days = if (ch.known) ch.daysLeft(day) else null
            if (days == null) Unit
            else if (days < 2) Text(Dates.left(days), style = Title, fontSize = 26.sp, lineHeight = 34.sp, color = toneOf(ch.images.firstOrNull()).pale, maxLines = 1)
            else Row {
                Text("$days", Modifier.alignByBaseline(), style = Numeral, fontSize = 36.sp, lineHeight = 40.sp, letterSpacing = (-1).sp, fontWeight = FontWeight.Light, color = White)
                Text(" " + tn(R.plurals.day_unit, days), Modifier.alignByBaseline(), color = White, fontSize = 13.sp)
            }
            Text(ch.name, style = Strong, color = White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (ch.known) Dates.brief(ch.next(day)) else Dates.UNKNOWN, color = Color(0xFFDDE0E8), fontSize = 13.sp, lineHeight = 18.sp)
        }
    }
}