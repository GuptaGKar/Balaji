package com.balaji.provision.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.balaji.provision.ui.theme.BalajiDesign

/**
 * The order-success checkmark: a circular outline that draws itself, then a
 * checkmark that draws itself inside it.
 *
 * This is a *presentation* of a confirmed result, never a claim of one: callers must only
 * show it after the backend has confirmed the operation (see OrderPlacedDialog, which only
 * renders once the store has accepted the order).
 *
 * The two phases share one animated fraction so the sequence is deterministic: the ring
 * occupies the first ~40 % of the timeline and the check the remaining ~60 %, with a small
 * overlap so it reads as one continuous motion rather than two animations queued up.
 *
 * Respects the platform animator scale implicitly: with animations disabled the fraction
 * jumps to 1 and the completed mark is drawn immediately, so the meaning is never lost.
 *
 * @param play when false the mark renders in its completed state without animating.
 * @param container optional filled circle behind the ring.
 */
@Composable
fun SuccessCheckMark(
    modifier: Modifier = Modifier,
    size: Dp = 72.dp,
    ringColor: Color,
    checkColor: Color,
    containerColor: Color? = null,
    play: Boolean = true
) {
    // animateFloatAsState starts at its target, so the mark is "played" by starting the
    // target at 0 and flipping it to 1 once composed; [play] = false skips straight to the
    // completed state with no animation at all.
    var started by remember { mutableStateOf(!play) }
    val progress by animateFloatAsState(
        targetValue = if (started) 1f else 0f,
        animationSpec = tween(
            durationMillis = BalajiDesign.Motion.Success,
            easing = FastOutSlowInEasing
        ),
        label = "successCheckProgress"
    )
    LaunchedEffect(play) {
        if (play) started = true
    }

    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(size)) {
            val stroke = this.size.minDimension * 0.06f
            val inset = stroke
            val arcSize = Size(this.size.width - inset * 2, this.size.height - inset * 2)

            containerColor?.let { color ->
                drawCircle(color = color, radius = this.size.minDimension / 2f)
            }

            // Phase 1: ring draws clockwise from the top.
            val ringFraction = (progress / 0.4f).coerceIn(0f, 1f)
            if (ringFraction > 0f) {
                drawArc(
                    color = ringColor,
                    startAngle = -90f,
                    sweepAngle = 360f * ringFraction,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
            }

            // Phase 2: the check draws itself inside the finished ring.
            val checkFraction = ((progress - 0.35f) / 0.65f).coerceIn(0f, 1f)
            if (checkFraction > 0f) {
                val w = this.size.width
                val h = this.size.height
                val checkPath = Path().apply {
                    moveTo(w * 0.30f, h * 0.52f)
                    lineTo(w * 0.45f, h * 0.67f)
                    lineTo(w * 0.72f, h * 0.36f)
                }
                val measure = PathMeasure().apply { setPath(checkPath, false) }
                val drawn = Path()
                measure.getSegment(
                    startDistance = 0f,
                    stopDistance = measure.length * checkFraction,
                    destination = drawn,
                    startWithMoveTo = true
                )
                drawPath(
                    path = drawn,
                    color = checkColor,
                    style = Stroke(
                        width = stroke,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
            }
        }
    }
}
