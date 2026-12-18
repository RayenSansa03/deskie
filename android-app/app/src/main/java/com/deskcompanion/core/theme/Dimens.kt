package com.deskcompanion.core.theme

import androidx.compose.ui.unit.dp

/** 8 dp grid. Screens use these, never raw numbers. */
object Space {
    val S = 8.dp
    val M = 16.dp
    val L = 24.dp
    val XL = 32.dp
}

object Radius {
    val Small = 8.dp
    val Large = 16.dp
}

object Sizes {
    /** Comfortably above the 48 dp minimum: the phone is tapped on a stand, at arm's length. */
    val Touch = 56.dp
    val Icon = 24.dp
    val IconLarge = 40.dp
    val Stroke = 2.dp
    val Bar = 64.dp
    val Tile = 96.dp
    val TileMinWidth = 144.dp
    val Camera = 320.dp
    val Panel = 104.dp
    val Swipe = 80.dp
}

/** Short and quiet, per the brief: 150-250 ms. */
object Motion {
    const val FAST_MS = 150
    const val BASE_MS = 200
}
