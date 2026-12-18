package com.deskcompanion.robot.eyes

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp as lerpColor
import com.deskcompanion.core.theme.DeskColors
import com.deskcompanion.robot.brain.Dance
import com.deskcompanion.robot.brain.Expression
import com.deskcompanion.robot.brain.RobotState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/** Smoothed values carried from frame to frame; plain fields, so changing them never recomposes. */
private class Motion {
    var params = paramsFor(Expression.Neutral)
    var gazeX = 0f
    var gazeY = 0f
    var blink = 0f
    var lastNanos = 0L
}

/** The robot's two eyes. [state] is read while drawing only, so frames never recompose the screen. */
@Composable
fun RobotEyes(state: () -> RobotState, color: Color, modifier: Modifier = Modifier) {
    var frame by remember { mutableLongStateOf(0L) }
    // Compose's frame clock stops with the activity, so nothing animates in the background.
    LaunchedEffect(Unit) { while (true) withFrameNanos { frame = it } }
    val motion = remember { Motion() }
    Canvas(modifier) {
        val now = frame
        val s = state()
        val dt = ((now - motion.lastNanos) / 1_000_000f).coerceIn(0f, 100f)
        motion.lastNanos = now
        val ease = 1f - exp(-dt / 90f)
        val seconds = (now % 600_000_000_000L) / 1_000_000_000f

        var gx = s.gazeX
        var gy = s.gazeY
        when (s.expression) {
            Expression.LookAround -> gx = sin(seconds * 3f)
            Expression.EyeRoll -> {
                gx = cos(seconds * 4f) * 0.8f
                gy = sin(seconds * 4f) * 0.8f
            }
            Expression.LookingAway, Expression.Asleep -> { gx = 0f; gy = 0f }
            else -> Unit
        }
        motion.params = lerp(motion.params, paramsFor(s.expression), ease)
        motion.gazeX += (gx - motion.gazeX) * ease
        motion.gazeY += (gy - motion.gazeY) * ease
        motion.blink += ((if (s.blinking) 1f else 0f) - motion.blink) * (1f - exp(-dt / 30f))

        val unit = min(size.width / 2.3f, size.height / 1.7f)
        // 100 beats a minute is one beat every 0.6 s; sleeping breathes slowly instead.
        val beat = seconds * PI.toFloat() / 0.6f
        val dance = s.dance.takeIf { s.expression == Expression.Dancing }
        val sway = if (dance == Dance.Sway) sin(beat) else 0f
        val bob = when (s.expression) {
            Expression.Dancing -> if (dance == Dance.Bounce) -abs(sin(beat)) * unit * 0.12f else 0f
            Expression.Asleep -> sin(seconds * 1.4f) * unit * 0.04f
            else -> 0f
        }
        val move = Offset(
            (motion.gazeX * 0.18f + s.lean * 0.2f + sway * 0.22f) * unit,
            motion.gazeY * 0.12f * unit + bob,
        )
        val middle = center + move
        var p = motion.params
        if (dance == Dance.Winks) {
            // One eye closes into a smile on each beat, then the other.
            val closed = Eye(height = 0.5f, arc = 1f)
            p = if ((seconds / 0.6f).toInt() % 2 == 0) p.copy(left = closed) else p.copy(right = closed)
        }
        // Swaying tips the pair: one side up while the other goes down.
        val tip = sway * unit * 0.1f
        if (dance == Dance.Equalizer) {
            drawBars(middle + Offset(-unit * 0.55f, 0f), unit, beat, 0, color)
            drawBars(middle + Offset(unit * 0.55f, 0f), unit, beat, 3, color)
        } else {
            drawEye(p.left, middle + Offset(-unit * 0.55f, tip), unit, motion.blink, color, innerSide = 1f)
            drawEye(p.right, middle + Offset(unit * 0.55f, -tip), unit, motion.blink, color, innerSide = -1f)
        }
        drawOverlay(p.overlay, middle, unit, seconds, color)
    }
}

private fun DrawScope.drawEye(eye: Eye, at: Offset, unit: Float, blink: Float, color: Color, innerSide: Float) {
    val width = eye.width * unit
    val height = (eye.height * unit * (1f - blink * 0.92f)).coerceAtLeast(unit * 0.05f)
    val center = at + Offset(eye.dx * unit, eye.dy * unit)
    if (eye.arc > 0.5f) {
        drawArc(
            color, startAngle = 200f, sweepAngle = 140f, useCenter = false,
            topLeft = center - Offset(width / 2, unit * 0.15f), size = Size(width, unit * 0.6f),
            style = Stroke(unit * 0.12f, cap = StrokeCap.Round),
        )
        return
    }
    val topLeft = center - Offset(width / 2, height / 2)
    val radius = CornerRadius(min(width, height) * eye.corner)
    // A soft halo, then a lighter core: the glow of a little screen face.
    for ((grow, alpha) in listOf(0.12f to 0.08f, 0.06f to 0.18f)) {
        val g = unit * grow
        drawRoundRect(color.copy(alpha = alpha), topLeft - Offset(g, g), Size(width + 2 * g, height + 2 * g), CornerRadius(radius.x + g))
    }
    drawRoundRect(color, topLeft, Size(width, height), radius)
    drawRoundRect(
        lerpColor(color, Color.White, 0.35f),
        topLeft + Offset(width * 0.15f, height * 0.12f), Size(width * 0.7f, height * 0.5f), CornerRadius(radius.x * 0.7f),
    )
    val halo = unit * 0.13f
    if (eye.upperLid > 0.01f || abs(eye.slant) > 0.01f) {
        val edge = topLeft.y + height * eye.upperLid
        val tilt = height * eye.slant * 0.5f * innerSide
        drawPath(
            Path().apply {
                moveTo(topLeft.x - halo, topLeft.y - halo)
                lineTo(topLeft.x + width + halo, topLeft.y - halo)
                lineTo(topLeft.x + width + halo, edge - tilt)
                lineTo(topLeft.x - halo, edge + tilt)
                close()
            },
            DeskColors.Background,
        )
    }
    if (eye.lowerLid > 0.01f) {
        val top = topLeft.y + height * (1f - eye.lowerLid)
        drawOval(DeskColors.Background, Offset(topLeft.x - halo, top), Size(width + 2 * halo, height))
    }
}

/** An eye turned into three equaliser bars; [first] keeps the two eyes out of step. */
private fun DrawScope.drawBars(at: Offset, unit: Float, beat: Float, first: Int, color: Color) {
    val width = unit * 0.2f
    for (i in 0..2) {
        val level = 0.25f + 0.75f * abs(sin(beat * (1f + 0.35f * ((first + i) % 3)) + (first + i) * 1.1f))
        val height = unit * level
        val left = at.x + (i - 1) * unit * 0.27f - width / 2
        drawRoundRect(color, Offset(left, at.y + unit * 0.5f - height), Size(width, height), CornerRadius(width / 2))
    }
}

private fun DrawScope.drawOverlay(overlay: Overlay, middle: Offset, unit: Float, seconds: Float, color: Color) {
    val line = Stroke(unit * 0.045f, cap = StrokeCap.Round)
    when (overlay) {
        Overlay.None -> Unit
        Overlay.Sweat -> repeat(2) { i ->
            val fall = (seconds * 0.6f + i * 0.5f) % 1f
            val at = middle + Offset(unit * (if (i == 0) -1.05f else 1.05f), unit * (-0.45f + 0.7f * fall))
            val r = unit * 0.07f
            val drop = color.copy(alpha = 1f - fall)
            drawCircle(drop, r, at)
            drawPath(
                Path().apply {
                    moveTo(at.x, at.y - r * 2.4f); lineTo(at.x + r * 0.85f, at.y - r * 0.5f); lineTo(at.x - r * 0.85f, at.y - r * 0.5f); close()
                },
                drop,
            )
        }
        Overlay.Spirals -> for (side in listOf(-1f, 1f)) {
            val c = middle + Offset(side * unit * 0.55f, 0f)
            val path = Path()
            for (i in 0..60) {
                val angle = i * 0.35f + seconds * 8f * side
                val r = unit * 0.0055f * i
                val point = c + Offset(cos(angle) * r, sin(angle) * r)
                if (i == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
            }
            drawPath(path, DeskColors.Background, style = line)
        }
        Overlay.Zs -> repeat(2) { i ->
            val rise = (seconds * 0.4f + i * 0.5f) % 1f
            val z = unit * (0.1f + 0.08f * rise)
            val o = middle + Offset(unit * (0.75f + 0.25f * rise), -unit * (0.1f + 0.5f * rise))
            val path = Path().apply {
                moveTo(o.x, o.y); lineTo(o.x + z, o.y); lineTo(o.x, o.y + z); lineTo(o.x + z, o.y + z)
            }
            drawPath(path, color.copy(alpha = 1f - rise), style = line)
        }
        Overlay.Notes -> listOf(-1f, 1f).forEach { side ->
            val rise = (seconds * 0.5f + if (side > 0) 0.5f else 0f) % 1f
            val head = middle + Offset(side * unit * 1.02f, unit * (0.2f - 0.6f * rise))
            val faded = color.copy(alpha = 1f - rise)
            drawCircle(faded, unit * 0.06f, head)
            val top = head + Offset(unit * 0.055f, -unit * 0.22f)
            drawLine(faded, head + Offset(unit * 0.055f, 0f), top, line.width, StrokeCap.Round)
            drawLine(faded, top, top + Offset(unit * 0.08f, unit * 0.06f), line.width, StrokeCap.Round)
        }
        Overlay.Sparkles -> repeat(5) { i ->
            val angle = i * 1.26f + 0.4f
            val c = middle + Offset(cos(angle) * unit * 1.05f, sin(angle) * unit * 0.62f)
            val r = unit * 0.08f * (0.4f + 0.6f * abs(sin(seconds * 5f + i)))
            drawLine(color, c - Offset(r, 0f), c + Offset(r, 0f), line.width, StrokeCap.Round)
            drawLine(color, c - Offset(0f, r), c + Offset(0f, r), line.width, StrokeCap.Round)
        }
    }
}
