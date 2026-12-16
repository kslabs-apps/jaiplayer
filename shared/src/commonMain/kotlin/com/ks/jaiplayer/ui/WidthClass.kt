package com.ks.jaiplayer.ui

/** The width classes every screen lays out by: compact under 600 dp, medium 600 to 840 dp, expanded over 840 dp. */
enum class WidthClass { Compact, Medium, Expanded }

fun widthClassOf(widthDp: Float): WidthClass = when {
    widthDp < 600f -> WidthClass.Compact
    widthDp <= 840f -> WidthClass.Medium
    else -> WidthClass.Expanded
}

/** The smallest window the app is laid out for; below this content would be cropped. */
const val MIN_WINDOW_WIDTH_DP = 480
const val MIN_WINDOW_HEIGHT_DP = 360
