package app.charbirthday

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.withContext

// Charcoal, paper white and pale blue, after the look of the game's own site.
val Ink = Color(0xFF1A1A1B)
val Coal = Color(0xFF2E2E31)
/** Page, words on it, and what lies on it; these follow the dark or light setting. */
val Paper get() = if (Store.dark) Color(0xFF121214) else Color(0xFFF6F6F7)
val Words get() = if (Store.dark) Color(0xFFF1F1F4) else Ink
val Sheet get() = if (Store.dark) Color(0xFF1F1F23) else Color.White
val Block get() = if (Store.dark) Color(0xFF2A2A2F) else Ink
val White = Color.White
val Mute = Color(0xFFB8BAC0)
val Soft get() = if (Store.dark) Color(0xFFA9ABB3) else Color(0xFF5C5D62)
val Line get() = if (Store.dark) Color(0xFF45464C) else Color(0xFFD1D1D1)
val Sky = Color(0xFF9FD4FF)
val Night = Brush.verticalGradient(listOf(Ink, Color(0xFF3D4E8C)))

/** Square corners with one large round one. */
fun cut(r: Int) = RoundedCornerShape(0.dp, 0.dp, r.dp, 0.dp)
/** A window with a round top, for portraits. */
val Arch = RoundedCornerShape(50, 50, 0, 0)
val Field = RoundedCornerShape(4.dp)
private const val DROP = 0.24f
private val Slant = GenericShape { s, _ -> lineTo(s.width, 0f); lineTo(s.width, s.height * (1 - DROP)); lineTo(0f, s.height); close() }

@OptIn(ExperimentalTextApi::class)
private fun anuphan(w: Int) = Font(R.font.anuphan, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
val Anuphan = FontFamily(anuphan(200), anuphan(300), anuphan(400), anuphan(500))

// Size and space make the order clear, not heavy strokes: thin numerals, light titles, medium labels.
val Numeral = TextStyle(fontFamily = Anuphan, fontWeight = FontWeight.ExtraLight, fontSize = 76.sp, lineHeight = 80.sp, letterSpacing = (-2).sp)
val Title = TextStyle(fontFamily = Anuphan, fontWeight = FontWeight.Light, fontSize = 30.sp, lineHeight = 42.sp)
val Head = TextStyle(fontFamily = Anuphan, fontWeight = FontWeight.Medium, fontSize = 17.sp, lineHeight = 26.sp)
val Strong = TextStyle(fontFamily = Anuphan, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 25.sp)
val Body = TextStyle(fontFamily = Anuphan, fontSize = 16.sp, lineHeight = 24.sp)

@Composable
fun AppTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = if (Store.dark) darkColorScheme(
        primary = Sky, onPrimary = Ink, primaryContainer = Sky, onPrimaryContainer = Ink, secondary = Soft,
        secondaryContainer = Line, onSecondaryContainer = Words, tertiaryContainer = Sky, onTertiaryContainer = Ink,
        background = Paper, onBackground = Words, surface = Sheet, onSurface = Words, onSurfaceVariant = Soft, outline = Color(0xFF7C7D82),
        surfaceContainer = Sheet, surfaceContainerHigh = Sheet, surfaceContainerHighest = Block,
    ) else lightColorScheme(
        primary = Ink, onPrimary = White, primaryContainer = Sky, onPrimaryContainer = Ink, secondary = Soft,
        secondaryContainer = Line, onSecondaryContainer = Ink, tertiaryContainer = Sky, onTertiaryContainer = Ink,
        background = Paper, onBackground = Ink, surface = White, onSurface = Ink, onSurfaceVariant = Soft, outline = Color(0xFF7C7D82),
        surfaceContainer = White, surfaceContainerHigh = White, surfaceContainerHighest = Paper,
    ),
    shapes = Shapes(extraSmall = Field, extraLarge = cut(32)),
    typography = Typography(bodyLarge = Body, bodyMedium = Body, labelLarge = Body.copy(fontWeight = FontWeight.Medium), headlineSmall = Head),
) { CompositionLocalProvider(LocalContentColor provides Words, LocalTextStyle provides Body, content = content) }

/** A stored picture, filling its box with the face in view; plain colour while loading or when there is none. */
@Composable
fun Picture(name: String?, px: Int, modifier: Modifier, of: Character? = null, label: String? = null) {
    val shown by produceState<Pair<ImageBitmap, Spot>?>(null, name, px, of?.fx, of?.fy, of?.images?.firstOrNull()) {
        value = withContext(background) { Store.bitmap(name, px)?.let { it.asImageBitmap() to if (of != null) Face.of(of, name) else Face.guess(name) } }
    }
    Canvas(modifier.background(Night).then(if (label != null) Modifier.semantics { contentDescription = label; role = Role.Image } else Modifier)) {
        val (b, face) = shown ?: return@Canvas
        if (size.minDimension < 1) return@Canvas
        val r = Face.window(b.width, b.height, size.width.toInt(), size.height.toInt(), face)
        drawImage(b, IntOffset(r.left, r.top), IntSize(r.width(), r.height()), dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.Medium)
    }
}

/** A small picture: close to the face, [room] face widths across. */
@Composable
fun FacePicture(name: String?, modifier: Modifier, of: Character? = null, label: String? = null, room: Float = 2f) =
    BoxWithConstraints(modifier.background(Night).then(if (label != null) Modifier.semantics { contentDescription = label; role = Role.Image } else Modifier)) {
        val w = constraints.maxWidth; val h = constraints.maxHeight
        val shown by produceState<ImageBitmap?>(null, name, w, h, of?.fx, of?.fy, of?.images?.firstOrNull()) {
            value = withContext(background) { Store.cropped(name, w, h, if (of != null) Face.of(of, name) else Face.guess(name), room = room)?.asImageBitmap() }
        }
        shown?.let { Image(it, null, Modifier.fillMaxSize()) }
    }

/** The whole picture with a ring on the face; a tap moves the ring. */
@Composable
fun FacePicker(ch: Character, pick: (Float, Float) -> Unit) {
    val name = ch.images[0]
    val shown by produceState<Pair<ImageBitmap, Spot>?>(null, name, ch.fx, ch.fy) {
        value = withContext(background) { Store.bitmap(name, 900)?.let { it.asImageBitmap() to Face.of(ch, name) } }
    }
    val (b, face) = shown ?: return Spacer(Modifier.fillMaxWidth().height(300.dp).background(Night))
    BoxWithConstraints(Modifier.fillMaxWidth(), Alignment.Center) {
        val ratio = b.width / b.height.toFloat()
        val w = minOf(maxWidth, 360.dp * ratio)
        Canvas(Modifier.size(w, w / ratio).semantics { contentDescription = t(R.string.face_hint) }.pointerInput(name) {
            detectTapGestures { pick((it.x / size.width).coerceIn(0f, 1f), (it.y / size.height).coerceIn(0f, 1f)) }
        }) {
            drawImage(b, dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.Medium)
            val c = Offset(size.width * face.x, size.height * face.y)
            drawCircle(Color(0x80000000), 34.dp.toPx(), c, style = Stroke(6.dp.toPx()))
            drawCircle(Sky, 34.dp.toPx(), c, style = Stroke(3.dp.toPx()))
        }
    }
}

/** A four-pointed star centred at [c]. */
private fun DrawScope.star(c: Offset, r: Float, color: Color) = drawPath(Path().apply {
    moveTo(c.x, c.y - r)
    val k = r * 0.1f
    quadraticTo(c.x + k, c.y - k, c.x + r, c.y)
    quadraticTo(c.x + k, c.y + k, c.x, c.y + r)
    quadraticTo(c.x - k, c.y + k, c.x - r, c.y)
    quadraticTo(c.x - k, c.y - k, c.x, c.y - r)
}, color)

@Composable
fun Spark(size: Int, color: Color = LocalContentColor.current) = Canvas(Modifier.size(size.dp)) { star(center, this.size.minDimension / 2, color) }

/** Dark strip behind the white clock and battery, for when pale content has scrolled under them. */
@Composable
fun StatusStrip(color: Color = Ink) = Spacer(Modifier.fillMaxWidth().background(color).statusBarsPadding())

/** Small heading led by a star. With [alive] the star twinkles. */
@Composable
fun Label(text: String, modifier: Modifier = Modifier, style: TextStyle = Strong, star: Color = LocalContentColor.current, alive: Boolean = false) = Row(modifier, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
    if (alive) {
        val clock = twinkleClock()
        Canvas(Modifier.size(13.dp)) { glow(clock.value, 1).let { star(center, size.minDimension / 2 * (0.6f + 0.4f * it), star.copy(alpha = it)) } }
    } else Spark(11, star)
    Text(text, style = style)
}

/** The big portrait on top of a screen. With a [line] colour it is cut off along a slope. Without a picture: a night sky and the initial. */
@Composable
fun Poster(ch: Character, image: String?, px: Int, height: Int, label: String? = null, line: Color? = null, modifier: Modifier = Modifier, party: Boolean = false) = Box(modifier.fillMaxWidth().height(height.dp)) {
    Box(if (line != null) Modifier.fillMaxSize().clip(Slant) else Modifier.fillMaxSize()) {
        Picture(image, px, Modifier.fillMaxSize(), ch, label)
        if (image == null) {
            Text(ch.initial, Modifier.align(BiasAlignment(0f, -0.1f)).clearAndSetSemantics { }, style = Numeral, fontSize = 170.sp, lineHeight = 220.sp, color = Color(0x26FFFFFF))
        }
        // Uncut, the figure fills the screen and leaves no room for stars beside it.
        val stars = image == null || line != null
        if (stars) Twinkle(ch, image)
        if (party) {
            // Behind the greeting; here it ends with the slope.
            if (line != null) Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.5f to Color.Transparent, 0.85f to toneOf(image).dark.copy(alpha = 0.7f))))
            if (stars) StarRain(ch, image)
        }
        // Keeps the clock and battery readable over a pale picture.
        Box(Modifier.fillMaxWidth().height(110.dp).background(Brush.verticalGradient(listOf(Color(0x99000000), Color.Transparent))))
    }
    if (line != null) Canvas(Modifier.fillMaxSize()) { drawLine(line, Offset(0f, size.height), Offset(size.width, size.height * (1 - DROP)), 3.dp.toPx()) }
}

/** Whether the half beside the face is the right one. Null without a picture, or while the face is still being looked for. */
@Composable
private fun freeRight(ch: Character, image: String?): Boolean? {
    val right by produceState<Boolean?>(null, ch, image) { value = if (image == null) null else withContext(background) { Face.of(ch, image).x < 0.5f } }
    return right
}

/** On a birthday: a few small stars drifting down. Beside a figure they keep to the outer edge, so that none crosses it. */
@Composable
private fun StarRain(ch: Character, image: String?) {
    val clock = rainClock()
    val color = toneOf(image).pale
    val right = freeRight(ch, image)
    if (image != null && right == null) return
    Canvas(Modifier.fillMaxSize()) {
        val from = if (right == true) 0.72f else 0.03f
        val room = if (image == null) 0.94f else 0.25f
        for (n in 0 until if (image == null) 16 else 9) {
            // Spread evenly without looking regular; whole rounds only, so that the end meets the beginning.
            val x = from + room * (n * 0.7549f % 1f)
            val y = (clock.value * (1 + n % 2) + n * 0.5698f) % 1f
            val sway = kotlin.math.sin((clock.value * 2 + n * 0.13f) * 2 * Math.PI.toFloat()) * 5.dp.toPx()
            val clear = minOf(1f, y * 6, (1 - y) * 4)
            star(Offset(size.width * x + sway, size.height * y), (3 + n % 3 * 1.5f).dp.toPx(), (if (n % 3 == 0) Color.White else color).copy(alpha = 0.75f * clear))
        }
    }
}

private val nightStars = listOf(Triple(.74f, .30f, 30f), Triple(.86f, .47f, 13f), Triple(.62f, .56f, 9f), Triple(.20f, .40f, 15f), Triple(.30f, .70f, 22f), Triple(.12f, .62f, 7f), Triple(.45f, .27f, 7f))
private val fewStars = listOf(Triple(.80f, .30f, 9f), Triple(.91f, .46f, 5f), Triple(.66f, .20f, 5f), Triple(.13f, .30f, 7f), Triple(.07f, .50f, 4f), Triple(.36f, .16f, 4f))

/** Slowly twinkling stars: a sky of them where there is no picture, a few small ones beside the face where there is. */
@Composable
private fun Twinkle(ch: Character, image: String?) {
    val clock = twinkleClock()
    val tone = toneOf(image)
    val right = freeRight(ch, image)
    Canvas(Modifier.fillMaxSize()) {
        // Beside the face means the half away from it.
        val stars = if (image == null) nightStars else right?.let { r -> fewStars.filter { (it.first > 0.6f) == r } } ?: emptyList()
        stars.forEachIndexed { n, (x, y, r) ->
            val g = glow(clock.value, n)
            star(Offset(size.width * x, size.height * y), r.dp.toPx() * (0.8f + 0.2f * g), (if (image == null) Color(0xFFC9D6FF) else tone.pale).copy(alpha = g))
        }
    }
}

@Composable
fun Thumb(ch: Character, size: Int) = Box(Modifier.size((size * 0.84f).dp, (size * 1.14f).dp).border(1.dp, Line, Arch).padding(3.dp).clip(Arch), Alignment.Center) {
    FacePicture(ch.images.firstOrNull(), Modifier.fillMaxSize(), ch)
    if (ch.images.isEmpty()) Text(ch.initial, style = Head, color = White)
}

@Composable
fun RoundIcon(icon: ImageVector, label: String, bg: Color = Ink.copy(alpha = 0.85f), fg: Color = White, onClick: () -> Unit) =
    IconButton(onClick, Modifier.size(48.dp), colors = IconButtonDefaults.iconButtonColors(bg, fg)) { Icon(icon, label) }

@Composable
fun Pill(text: String, modifier: Modifier = Modifier, bg: Color = Block, fg: Color = White, enabled: Boolean = true, onClick: () -> Unit) =
    Button(
        onClick, modifier.heightIn(min = 52.dp).drawWithContent {
            drawContent()
            // Hairline just inside the edge.
            val i = 4.dp.toPx()
            val o = cut(14).createOutline(Size(size.width - i * 2, size.height - i * 2), layoutDirection, this)
            translate(i, i) { drawOutline(o, fg.copy(alpha = if (enabled) 0.35f else 0f), style = Stroke(1.dp.toPx())) }
        },
        enabled, cut(18), ButtonDefaults.buttonColors(bg, fg), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
    ) { Text(text, textAlign = TextAlign.Center) }

@Composable
fun OutlinePill(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) =
    OutlinedButton(onClick, modifier.heightIn(min = 52.dp), shape = cut(18), border = androidx.compose.foundation.BorderStroke(1.5.dp, if (Store.dark) Soft else Ink), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)) {
        Text(text, textAlign = TextAlign.Center, color = Words)
    }

@Composable
fun SwitchRow(text: String, on: Boolean, dark: Boolean = false, change: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(role = Role.Switch) { change(!on) }.heightIn(min = 56.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    val dark = dark || Store.dark
    Text(text, Modifier.weight(1f))
    Switch(on, null, colors = SwitchDefaults.colors(
        checkedThumbColor = if (dark) Ink else White, checkedTrackColor = if (dark) Sky else Ink,
        uncheckedThumbColor = if (dark) Mute else Soft, uncheckedTrackColor = if (dark) Coal else Paper, uncheckedBorderColor = if (dark) Mute else Soft,
    ))
}

@Composable
fun TabBar(tab: Int, accent: Color, modifier: Modifier = Modifier, pick: (Int) -> Unit) = Row(modifier.fillMaxWidth().background(Ink).navigationBarsPadding().height(68.dp), verticalAlignment = Alignment.CenterVertically) {
    listOf(R.string.tab_birthdays, R.string.tab_calendar, R.string.tab_settings).forEachIndexed { i, name ->
        Row(Modifier.weight(1f).fillMaxHeight().selectable(i == tab, role = Role.Tab) { pick(i) }, Arrangement.Center, Alignment.CenterVertically) {
            if (i == tab) { Spark(10, accent); Spacer(Modifier.width(7.dp)) }
            Text(t(name), style = Strong, color = if (i == tab) accent else White, maxLines = 1)
        }
    }
}

@Composable
fun Confirm(title: String, text: String, yes: String, close: () -> Unit, action: () -> Unit) = AlertDialog(
    onDismissRequest = close,
    title = { Text(title) },
    text = { Text(text) },
    confirmButton = { TextButton({ close(); action() }) { Text(yes) } },
    dismissButton = { TextButton(close) { Text(t(R.string.cancel)) } },
)
