package io.github.overcuriousity.learnharness

import kotlin.math.roundToInt

/** CSS pixels across the display's short side at normal text size; the look was approved at this width. */
private const val NORMAL_SHORT_SIDE = 930

/**
 * How many CSS pixels wide the page is laid out. It depends on the screen
 * only, not on the density Android reports, and a window that covers part of
 * the screen gets a narrower page instead of smaller text.
 */
fun layoutWidth(viewWidthPx: Int, displayShortSidePx: Int, percent: Int): Int =
    (viewWidthPx.toDouble() * NORMAL_SHORT_SIDE * 100 / (displayShortSidePx.toDouble() * percent)).roundToInt()
