package com.nour.photo.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val AluminiumStops = arrayOf(
    0.00f to Color(0xFFE9EBED),
    0.10f to Color(0xFF8D9298),
    0.22f to Color(0xFFF5F6F7),
    0.34f to Color(0xFFA2A7AC),
    0.47f to Color(0xFFE2E5E7),
    0.60f to Color(0xFF7E848A),
    0.73f to Color(0xFFEFF0F1),
    0.86f to Color(0xFF9DA2A7),
    1.00f to Color(0xFFE9EBED)
)

/**
 * Universal Nour Sketch Rotary Knob (50% precision weighted delta rotation — zero linear sliders).
 */
@Composable
fun NourRotaryKnob(
    value: Float,
    onValueChange: (Float) -> Unit,
    accentColor: Color,
    modifier: Modifier = Modifier,
    size: Dp = 62.dp
) {
    val clamped = value.coerceIn(0f, 1f)
    val haptic = LocalHapticFeedback.current
    val currentValState = androidx.compose.runtime.rememberUpdatedState(clamped)

    Canvas(
        modifier = modifier
            .size(size)
            .pointerInput(Unit) {
                var lastBucket = -1
                val fullSweepPx = 360f * density // Slow, weighted precision: 360dp vertical drag = full 0..100%
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var prevY = down.position.y
                    var running = currentValState.value
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull() ?: break
                        if (!ch.pressed) break
                        ch.consume()
                        val dy = ch.position.y - prevY
                        prevY = ch.position.y
                        // Finger UP (dy < 0) = more, Finger DOWN (dy > 0) = less
                        running = (running + (-dy / fullSweepPx)).coerceIn(0f, 1f)
                        val b = (running * 20f).roundToInt()
                        if (b != lastBucket) {
                            lastBucket = b
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        onValueChange(running)
                    }
                }
            }
    ) {
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f
        val outerR = this.size.minDimension / 2f
        val puckR = outerR * 0.74f

        val tickCount = 21
        val litCount = (clamped * tickCount).roundToInt()
        for (i in 0..tickCount) {
            val deg = -135f + (i.toFloat() / tickCount) * 270f
            val rad = Math.toRadians((deg - 90f).toDouble())
            val r1 = outerR * 0.85f
            val r2 = if (i % 7 == 0) outerR * 0.98f else outerR * 0.93f
            drawLine(
                color = if (i <= litCount) accentColor else Color.White.copy(alpha = 0.22f),
                start = Offset(cx + (r1 * cos(rad)).toFloat(), cy + (r1 * sin(rad)).toFloat()),
                end = Offset(cx + (r2 * cos(rad)).toFloat(), cy + (r2 * sin(rad)).toFloat()),
                strokeWidth = if (i % 7 == 0) 1.8f else 1.1f,
                cap = StrokeCap.Round
            )
        }

        // Aluminium rim
        rotate(20f, Offset(cx, cy)) {
            drawCircle(
                brush = Brush.sweepGradient(colorStops = AluminiumStops, center = Offset(cx, cy)),
                radius = puckR,
                center = Offset(cx, cy)
            )
        }
        // Felt face
        val fr = puckR * 0.88f
        drawCircle(
            brush = Brush.radialGradient(
                0.0f to Color(0xFF2C2C2C),
                0.56f to Color(0xFF121212),
                1.0f to Color(0xFF060606),
                center = Offset(cx - fr * 0.24f, cy - fr * 0.40f),
                radius = fr * 1.15f
            ),
            radius = fr,
            center = Offset(cx, cy)
        )
        drawCircle(color = Color.White.copy(alpha = 0.08f), radius = fr, center = Offset(cx, cy), style = Stroke(1f))

        // Glowing LED indicator dot
        val angleDeg = -135f + clamped * 270f
        val rad = Math.toRadians(angleDeg.toDouble())
        val rr = puckR * 0.72f
        val dx = cx + (rr * sin(rad)).toFloat()
        val dy = cy - (rr * cos(rad)).toFloat()
        val dr = (puckR * 0.11f).coerceAtLeast(2.2f)
        drawCircle(
            brush = Brush.radialGradient(
                0f to accentColor.copy(alpha = 0.55f),
                1f to Color.Transparent,
                center = Offset(dx, dy),
                radius = dr * 2.6f
            ),
            radius = dr * 2.6f,
            center = Offset(dx, dy)
        )
        drawCircle(color = accentColor, radius = dr, center = Offset(dx, dy))
    }
}
