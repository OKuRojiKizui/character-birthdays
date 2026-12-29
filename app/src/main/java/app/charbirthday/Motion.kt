@file:OptIn(ExperimentalSharedTransitionApi::class)

package app.charbirthday

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlin.math.PI
import kotlin.math.sin

/** Where pictures and files are read. Tests swap it, because Compose's test clock reports finished work on the worker's own thread. */
var background: CoroutineDispatcher = Dispatchers.IO

/** The running change between the list and one character. Null where there is none, as in tests of a single screen. */
class Motion(val shared: SharedTransitionScope, val seen: AnimatedVisibilityScope)

val LocalMotion = compositionLocalOf<Motion?> { null }
private const val MOVE = 380

/** Shows [list], or [detail] of the character with id [open]; the character's picture travels between them. */
@Composable
fun Travel(open: String?, list: @Composable () -> Unit, detail: @Composable (String) -> Unit) = SharedTransitionLayout {
    val shared = this
    AnimatedContent(open, transitionSpec = { fadeIn(tween(MOVE)) togetherWith fadeOut(tween(MOVE)) using null }, label = "travel") { id ->
        CompositionLocalProvider(LocalMotion provides Motion(shared, this)) { if (id == null) list() else detail(id) }
    }
}

/** Marks a character's picture, so that it grows out of the list into its own screen and back. */
@Composable
fun Modifier.travels(id: String): Modifier {
    val m = LocalMotion.current ?: return this
    return with(m.shared) { this@travels.sharedBounds(rememberSharedContentState("person $id"), m.seen, boundsTransform = { _, _ -> tween(MOVE, easing = FastOutSlowInEasing) }) }
}

/** Keeps bars and buttons above a travelling picture. */
@Composable
fun Modifier.staysOnTop(): Modifier {
    val m = LocalMotion.current ?: return this
    return with(m.shared) { with(m.seen) { this@staysOnTop.renderInSharedTransitionScopeOverlay(zIndexInOverlay = 1f).animateEnterExit(fadeIn(tween(MOVE)), fadeOut(tween(MOVE))) } }
}

/** A slow clock, 0 to 1 again and again. Read it while drawing, so that only the drawing repeats. */
@Composable
fun twinkleClock(): State<Float> = rememberInfiniteTransition(label = "stars").animateFloat(0f, 1f, infiniteRepeatable(tween(7000, easing = LinearEasing)), label = "stars")

/** How bright star number [n] is now: each one swells and fades in its own time. */
fun glow(clock: Float, n: Int): Float = 0.65f + 0.35f * sin(2 * PI * (clock * (1 + n % 2) + n * 0.37)).toFloat()

/** For the stars that fall on a birthday. */
@Composable
fun rainClock(): State<Float> = rememberInfiniteTransition(label = "rain").animateFloat(0f, 1f, infiniteRepeatable(tween(14000, easing = LinearEasing)), label = "rain")
