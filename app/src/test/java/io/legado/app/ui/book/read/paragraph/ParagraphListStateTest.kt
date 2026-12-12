package io.legado.app.ui.book.read.paragraph

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ParagraphListStateTest {
    private fun text(id: String) = ParagraphItem(id, "正文", chapterPosition = 0)
    private fun image(id: String) = ParagraphItem(id, "", imageSrc = "cover.jpg", chapterPosition = 0)

    @Test
    fun mixedItemsKeepImageNumberingAndFirstMatchingId() {
        val rows = ParagraphListState(listOf(text("a"), image("b"), image("c"), text("a"), image("d")))
        assertEquals(0, rows.indexOf("a"))
        assertEquals(4, rows.indexOf("d"))
        assertEquals(-1, rows.indexOf("missing"))
        assertEquals(-1, rows.indexOf(null))
        assertEquals(listOf(1, 2, 3), listOf(1, 2, 4).map(rows::imageNumber))

        val next = ParagraphListState(listOf(image("d"), text("a")))
        assertEquals(1, next.imageNumber(0))
        assertEquals(1, next.indexOf("a"))
        assertEquals(-1, next.indexOf("b"))
        assertEquals(-1, ParagraphListState(emptyList()).indexOf("a"))
    }

    @Test
    fun followingAndBindingNeverRescanTheChapter() {
        val items = object : AbstractList<ParagraphItem>() {
            var reads = 0
            override val size = 4096
            override fun get(index: Int): ParagraphItem {
                reads++
                return image(index.toString())
            }
        }
        val rows = ParagraphListState(items)
        for (position in items.indices.reversed()) {
            assertEquals(position, rows.indexOf(position.toString()))
            assertEquals(position + 1, rows.imageNumber(position))
        }
        assertEquals(items.size, items.reads)
    }

    @Test
    fun repeatedScrollSkipsLookupAndOnlyPageChangesNeedFormatting() {
        val rows = ParagraphListState(listOf(text("a")))
        var lookups = 0
        fun update(position: Int) = rows.changedProgressPage(position) {
            lookups++
            it / 100
        }
        assertEquals(0, update(0))
        repeat(100) { assertNull(update(0)) }
        assertEquals(1, lookups)
        assertNull(update(60))
        assertNull(update(60))
        assertEquals(2, lookups)
        assertEquals(1, update(100))
        assertEquals(0, update(60))

        // The same ID and coordinate can move to another page after a font or viewport change.
        val reflow = ParagraphListState(rows.items)
        assertEquals(2, reflow.changedProgressPage(60) { it / 30 })
        assertEquals(-1, reflow.changedProgressPage(61) { -1 })
    }
}
