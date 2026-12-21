package com.balaji.provision.ui.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Ink-spreading theme transition - two visual stages of one theme change.
 *
 * The switch lives on Profile, so the reveal plays there first; when the customer comes back to
 * Home, a second reveal continues the change across the Home page. After that the new theme is
 * simply the theme - no replay on navigation or start-up, because the only entry point is
 * [ThemeTransitionController.trigger] from the Profile switch.
 *
 * How it works without a flash: the theme state flips in the same frame the reveal starts, but
 * the overlay covers the whole screen with the *previous* theme's background and opens a
 * growing circular hole onto the already-new content underneath. So the visible effect is the
 * new theme spreading as ink from the switch - and the global switch itself is never seen,
 * because it happens behind full coverage. (The older implementation did it the other way
 * round - a target-colour circle over the old content, theme applied only at full coverage -
 * which both showed flat colour instead of revealed content and depended on the asynchronous
 * DataStore write landing exactly at coverage; the current design needs no such timing luck.)
 *
 * Motion is suppressed entirely by the caller under reduced-motion settings: the theme simply
 * changes.
 */
object ThemeTransition {

    /** Current transition state. */
    sealed interface State {
        data object Idle : State

        /**
         * The previous theme's background covers the screen and a circular hole reveals the new
         * theme from [origin].
         *
         * [id] is a serial: a rapid second toggle must restart the spread (new origin, new
         * cover) rather than resume the old one, and the overlay uses it as its animation key.
         */
        data class Revealing(
            val id: Long,
            val origin: Offset,
            val coverColor: Color,
            val isHomeStage: Boolean
        ) : State
    }

    /** Longest time one frame may advance the spread; two 60 Hz frames. */
    internal const val MAX_FRAME_STEP_MILLIS = 32L

    /** Points on the blot's outline: smooth enough for a full-screen edge, cheap every frame. */
    internal const val INK_EDGE_POINTS = 72

    /**
     * How far the ink edge sits from a perfect circle at [angle], as a factor of the radius.
     *
     * Whole-number waves, so the outline closes without a step. They drift slightly with
     * [progress], which makes the fingers of ink creep instead of only scaling up. The factor
     * stays within 0.9..1.1, so [Config.maxRadiusFactor] still guarantees full coverage.
     */
    fun inkEdgeFactor(angle: Float, progress: Float): Float =
        1f + 0.045f * sin(3f * angle + 1.3f + progress) +
            0.032f * sin(7f * angle + 0.4f - 2f * progress) +
            0.018f * sin(13f * angle + 2.1f + 3f * progress)

    /** Configuration for the ink-spread animation. */
    data class Config(
        /** Duration of one reveal, in ms. Emphasised-decelerate pacing - quick, not rushed. */
        val durationMillis: Int = 750,
        /** Extra radius beyond the farthest corner, so a slightly-off origin still finishes. */
        val maxRadiusFactor: Float = 1.4f
    )

    /**
     * Calculates the radius that reaches the screen's farthest corner from [origin].
     */
    fun maxCoverRadius(screenSize: Size, origin: Offset, factor: Float = Config().maxRadiusFactor): Float {
        val corners = listOf(
            Offset(0f, 0f),
            Offset(screenSize.width, 0f),
            Offset(0f, screenSize.height),
            Offset(screenSize.width, screenSize.height)
        )
        var maxDist = 0f
        for (corner in corners) {
            val dx = origin.x - corner.x
            val dy = origin.y - corner.y
            val dist = sqrt(dx * dx + dy * dy)
            if (dist > maxDist) maxDist = dist
        }
        return maxDist * factor
    }
}

/**
 * Controller for the two-stage theme transition. Obtained via
 * [rememberThemeTransitionController]. Plain, synchronous, no Compose inside - unit-testable.
 */
class ThemeTransitionController internal constructor(
    private val onStateChange: (ThemeTransition.State) -> Unit
) {

    private var revealSerial = 0L
    private var currentReveal: ThemeTransition.State.Revealing? = null

    /** Stage 2 to play when Home becomes visible, armed the moment the toggle happens. */
    private var pendingHomeReveal: HomeReveal? = null

    private data class HomeReveal(val origin: Offset, val coverColor: Color)

    /**
     * Centre of Home's profile button, in root coordinates. Home reports it while on screen; the
     * Home stage spreads from here, and falls back to the switch position if it is unknown.
     */
    var homeOrigin: Offset? = null

    val hasPendingHomeReveal: Boolean get() = pendingHomeReveal != null

    /** True while the Home stage is armed or playing: the return to Home must not cross-fade. */
    val ownsReturnToHome: Boolean
        get() = hasPendingHomeReveal || currentReveal?.isHomeStage == true

    /**
     * Stage 1: the customer toggled the theme on Profile.
     *
     * [coverColor] must be the background the screen is showing now - the *old* theme - captured
     * by the caller before [applyTheme]. [applyTheme] runs immediately: the overlay is laid over
     * the screen in the same frame, so the switch is masked rather than delayed. A second
     * toggle while a reveal is running supersedes both the running reveal and the pending Home
     * stage and restarts from the new position - predictable, not queued.
     *
     * The Home stage is armed here, before the first spread finishes. If the customer leaves
     * Profile while the spread is still running, Home takes over the same spread; if they stay,
     * the armed entry simply waits and plays the moment Home becomes visible. Nothing animates
     * in the background either way.
     */
    fun trigger(origin: Offset, coverColor: Color, applyTheme: () -> Unit) {
        applyTheme()
        pendingHomeReveal = HomeReveal(origin, coverColor)
        startReveal(origin, coverColor, isHomeStage = false)
    }

    /**
     * Stage 2: Home is now visible and a reveal is pending from the Profile toggle. Plays once,
     * then the transition is over. No-op when nothing is pending, which is what keeps the
     * animation off every other visit to Home.
     */
    fun onHomeVisible() {
        val pending = pendingHomeReveal ?: return
        pendingHomeReveal = null
        startReveal(homeOrigin ?: pending.origin, pending.coverColor, isHomeStage = true)
    }

    /** Called by the host overlay when the spread has fully revealed the screen. */
    internal fun finishReveal() {
        if (currentReveal == null) return
        currentReveal = null
        onStateChange(ThemeTransition.State.Idle)
    }

    private fun startReveal(origin: Offset, coverColor: Color, isHomeStage: Boolean) {
        revealSerial += 1
        val state = ThemeTransition.State.Revealing(revealSerial, origin, coverColor, isHomeStage)
        currentReveal = state
        onStateChange(state)
    }
}

/** CompositionLocal providing the transition controller. */
private val LocalThemeTransitionController = staticCompositionLocalOf<ThemeTransitionController?> { null }

/**
 * Provides the theme transition controller and draws the ink-reveal overlay above [content].
 * Wrap the customer shell with this; the controller is null-safe everywhere else, so callers
 * outside the host fall back to an instant theme change.
 */
@Composable
fun ThemeTransitionHost(
    config: ThemeTransition.Config = ThemeTransition.Config(),
    content: @Composable () -> Unit
) {
    val transitionState = remember { mutableStateOf<ThemeTransition.State>(ThemeTransition.State.Idle) }
    val screenSize = remember { mutableStateOf(Size.Zero) }
    // Origins are captured in root coordinates, but this host sits below the status bar, so the
    // spread started that much too low until its own offset was taken off.
    val hostOffset = remember { mutableStateOf(Offset.Zero) }

    val controller = remember {
        ThemeTransitionController { transitionState.value = it }
    }

    CompositionLocalProvider(LocalThemeTransitionController provides controller) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { screenSize.value = Size(it.width.toFloat(), it.height.toFloat()) }
                .onGloballyPositioned { hostOffset.value = it.positionInRoot() }
        ) {
            content()

            // Drawn above everything in the shell (nav pill and coach marks included) while a
            // reveal runs; a plain drawing Box, so touches pass straight through to the content.
            (transitionState.value as? ThemeTransition.State.Revealing)?.let { reveal ->
                InkRevealOverlay(
                    reveal = reveal.copy(origin = reveal.origin - hostOffset.value),
                    screenSize = screenSize.value,
                    config = config,
                    onFinished = { controller.finishReveal() }
                )
            }
        }
    }
}

/**
 * Retrieves the theme transition controller for triggering transitions.
 * Returns null if not inside a [ThemeTransitionHost].
 */
@Composable
fun rememberThemeTransitionController(): ThemeTransitionController? =
    LocalThemeTransitionController.current

/**
 * The ink-reveal overlay: [ThemeTransition.State.Revealing.coverColor] covers the screen, minus
 * a growing ink-edged hole at the origin that shows the page underneath.
 *
 * One path with an even-odd fill (full rect + blot) is reused across frames - the animation
 * value is read in the draw phase, so the spread never recomposes anything.
 */
@Composable
private fun InkRevealOverlay(
    reveal: ThemeTransition.State.Revealing,
    screenSize: Size,
    config: ThemeTransition.Config,
    onFinished: () -> Unit
) {
    val maxRadius = ThemeTransition.maxCoverRadius(screenSize, reveal.origin, config.maxRadiusFactor)

    // Keyed on the reveal serial: a rapid second toggle restarts the spread from its own
    // origin and cover instead of continuing the previous animation.
    val progress = remember(reveal.id) { mutableFloatStateOf(0f) }
    LaunchedEffect(reveal.id) {
        // Advanced by capped frame steps rather than by wall clock. Building Home takes one long
        // frame, and a clock-driven animation spent most of its time inside it: the screen stayed
        // covered and then opened all at once. A slow frame now delays the ink, never skips it.
        var elapsed = 0f
        var last = withFrameMillis { it }
        while (elapsed < config.durationMillis) {
            val now = withFrameMillis { it }
            elapsed += (now - last).coerceIn(0L, ThemeTransition.MAX_FRAME_STEP_MILLIS).toFloat()
            last = now
            val t = (elapsed / config.durationMillis).coerceAtMost(1f)
            // Decelerate: fast ink, soft landing.
            progress.floatValue = 1f - (1f - t) * (1f - t)
        }
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawWithCache {
                val path = Path()
                onDrawBehind {
                    val p = progress.floatValue
                    path.rewind()
                    path.fillType = PathFillType.EvenOdd
                    path.addRect(Rect(0f, 0f, size.width, size.height))
                    if (p > 0f) path.addInkBlot(reveal.origin, p * maxRadius, p)
                    drawPath(path, reveal.coverColor)
                }
            }
    )
}

/** Closed blot outline, smoothed through segment midpoints so the edge has no corners. */
private fun Path.addInkBlot(origin: Offset, radius: Float, progress: Float) {
    val n = ThemeTransition.INK_EDGE_POINTS
    fun point(i: Int): Offset {
        val angle = (2.0 * PI * (i % n) / n).toFloat()
        val r = radius * ThemeTransition.inkEdgeFactor(angle, progress)
        return Offset(origin.x + r * cos(angle), origin.y + r * sin(angle))
    }
    val start = (point(n - 1) + point(0)) / 2f
    moveTo(start.x, start.y)
    for (i in 0 until n) {
        val control = point(i)
        val end = (control + point(i + 1)) / 2f
        quadraticBezierTo(control.x, control.y, end.x, end.y)
    }
    close()
}

/**
 * Modifier to capture a composable's global screen position for use as the
 * ink-spread origin. Usage:
 *
 *   Switch(..., modifier = Modifier.captureThemeTransitionOrigin { bounds ->
 *       // store bounds for later use
 *   })
 */
fun Modifier.captureThemeTransitionOrigin(
    onPositioned: (Rect) -> Unit
): Modifier = this.onGloballyPositioned { coordinates ->
    val bounds = coordinates.boundsInRoot()
    onPositioned(bounds)
}
