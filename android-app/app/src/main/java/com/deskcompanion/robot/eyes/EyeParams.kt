package com.deskcompanion.robot.eyes

import com.deskcompanion.robot.brain.Expression

/** One eye, in fractions of the base eye size. [slant] > 0 lifts the inner corner of the upper lid (worry). */
data class Eye(
    val width: Float = 0.8f,
    val height: Float = 1f,
    val corner: Float = 0.35f,
    val upperLid: Float = 0f,
    val lowerLid: Float = 0f,
    val slant: Float = 0f,
    val dx: Float = 0f,
    val dy: Float = 0f,
    /** 1 draws a smiling closed eye (a curve) instead of the shape. */
    val arc: Float = 0f,
)

enum class Overlay { None, Spirals, Zs, Notes, Sparkles, Sweat }

data class EyeParams(val left: Eye, val right: Eye, val overlay: Overlay = Overlay.None)

private fun both(eye: Eye, overlay: Overlay = Overlay.None) = EyeParams(eye, eye, overlay)

fun paramsFor(expression: Expression): EyeParams = when (expression) {
    Expression.Neutral, Expression.LookAround -> both(Eye())
    Expression.Happy -> both(Eye(height = 0.8f, lowerLid = 0.45f, corner = 0.5f))
    Expression.Annoyed -> both(Eye(upperLid = 0.45f, slant = -0.3f))
    Expression.Content -> both(Eye(width = 0.9f, height = 0.5f, arc = 1f))
    Expression.Dizzy -> both(Eye(width = 0.9f, height = 0.9f, corner = 0.5f), Overlay.Spirals)
    Expression.Startled -> both(Eye(width = 0.65f, height = 1.15f, corner = 0.5f))
    Expression.Squint -> both(Eye(height = 0.45f, upperLid = 0.15f))
    Expression.Focused -> both(Eye(height = 0.75f, upperLid = 0.15f, lowerLid = 0.1f))
    Expression.Dancing -> both(Eye(height = 0.85f, lowerLid = 0.3f, corner = 0.5f), Overlay.Notes)
    Expression.Asleep -> both(Eye(width = 0.85f, height = 0.1f, corner = 0.5f, dy = 0.2f), Overlay.Zs)
    Expression.Wink -> EyeParams(Eye(), Eye(height = 0.5f, arc = 1f))
    Expression.CrossEyed -> EyeParams(Eye(dx = 0.25f), Eye(dx = -0.25f))
    Expression.EyeRoll -> both(Eye(height = 0.8f, corner = 0.5f, dy = -0.3f))
    Expression.Worried -> both(Eye(height = 0.9f, upperLid = 0.3f, slant = 0.35f))
    Expression.Surprised -> both(Eye(width = 0.95f, height = 1.3f, corner = 0.5f))
    Expression.Yawning -> both(Eye(width = 0.9f, height = 0.25f, corner = 0.5f, dy = -0.1f))
    Expression.Suspicious -> EyeParams(Eye(height = 0.45f, upperLid = 0.2f), Eye(height = 0.7f, upperLid = 0.35f))
    Expression.Sleepy -> both(Eye(upperLid = 0.55f, slant = 0.15f))
    Expression.LookingAway -> both(Eye(width = 0.65f, height = 0.75f, dx = 0.3f, dy = -0.25f))
    Expression.Sweating -> both(Eye(height = 0.6f, upperLid = 0.2f, slant = 0.25f), Overlay.Sweat)
    Expression.Celebrating -> both(Eye(height = 0.75f, lowerLid = 0.5f, corner = 0.5f), Overlay.Sparkles)
}

private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t

private fun lerp(a: Eye, b: Eye, t: Float) = Eye(
    width = mix(a.width, b.width, t),
    height = mix(a.height, b.height, t),
    corner = mix(a.corner, b.corner, t),
    upperLid = mix(a.upperLid, b.upperLid, t),
    lowerLid = mix(a.lowerLid, b.lowerLid, t),
    slant = mix(a.slant, b.slant, t),
    dx = mix(a.dx, b.dx, t),
    dy = mix(a.dy, b.dy, t),
    arc = mix(a.arc, b.arc, t),
)

/** Shapes blend; the overlay (spirals, notes…) switches to the target's at once. */
fun lerp(from: EyeParams, to: EyeParams, t: Float): EyeParams =
    EyeParams(lerp(from.left, to.left, t), lerp(from.right, to.right, t), to.overlay)
