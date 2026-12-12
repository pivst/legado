package io.legado.app.ui.book.read.page

import org.junit.Assert.assertEquals
import org.junit.Test

class VisibleLineBoundsTest {
    @Test
    fun keepsOneLineInEachDirectionAcrossPageBoundaries() {
        val bounds = VisibleLineBounds().apply {
            include(206f, 238.8f, -200.5f, false)
            include(250f, 280f, -200.5f, false)
            include(16.9f, 46f, 70.4f, false)
        }
        // Translate fractional page offsets before rounding to match the rendered lines.
        assertEquals(-77, bounds.scrollOffset(true, 100, 10, false))
        assertEquals(72, bounds.scrollOffset(false, 100, 10, false))
    }

    @Test
    fun blockImagesUseFullHeightAndInlineImagesRetainTextOverlap() {
        val bounds = VisibleLineBounds().apply {
            include(10f, 30f, 0f, false)
            include(30f, 75f, 0f, true)
            include(75f, 110f, 0f, false)
        }
        assertEquals(-100, bounds.scrollOffset(true, 100, 10, false))
        assertEquals(100, bounds.scrollOffset(false, 100, 10, false))
        assertEquals(-65, bounds.scrollOffset(true, 100, 10, true))
        assertEquals(80, bounds.scrollOffset(false, 100, 10, true))
    }

    @Test
    fun missingOrOversizedLinesNeverStallOrReverseATap() {
        val empty = VisibleLineBounds()
        val exact = VisibleLineBounds().apply { include(10f, 110f, 0f, false) }
        val oversized = VisibleLineBounds().apply { include(0f, 160f, -20f, false) }
        for (bounds in listOf(empty, exact, oversized)) {
            for (textStyle in listOf(false, true)) {
                assertEquals(-100, bounds.scrollOffset(true, 100, 10, textStyle))
                assertEquals(100, bounds.scrollOffset(false, 100, 10, textStyle))
            }
        }
    }

    @Test
    fun unavailableViewportDoesNotScroll() {
        val bounds = VisibleLineBounds().apply { include(10f, 40f, 0f, false) }
        assertEquals(0, bounds.scrollOffset(true, 0, 10, true))
        assertEquals(0, bounds.scrollOffset(false, -1, 10, false))
    }
}
