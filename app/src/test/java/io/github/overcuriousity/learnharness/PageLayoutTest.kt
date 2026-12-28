package io.github.overcuriousity.learnharness

import org.junit.Assert.assertEquals
import org.junit.Test

class PageLayoutTest {
    @Test
    fun normalSizeIsTheApprovedLayout() {
        assertEquals(930, layoutWidth(viewWidthPx = 1404, displayShortSidePx = 1404, percent = 100))
        assertEquals(1240, layoutWidth(viewWidthPx = 1872, displayShortSidePx = 1404, percent = 100))
        assertEquals(930, layoutWidth(viewWidthPx = 1860, displayShortSidePx = 1860, percent = 100))
    }

    @Test
    fun largerSizesNarrowTheLayout() {
        assertEquals(845, layoutWidth(1404, 1404, 110))
        assertEquals(744, layoutWidth(1404, 1404, 125))
        assertEquals(620, layoutWidth(1404, 1404, 150))
    }

    @Test
    fun splitScreenKeepsTheTextSize() = assertEquals(465, layoutWidth(702, 1404, 100))
}
