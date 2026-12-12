package io.legado.app.service

import io.legado.app.data.entities.BookChapter
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class ReadAloudTextChunksTest {
    @Test fun `only the next chapter of the speaking book can be prefetched`() {
        val current = BookChapter(bookUrl = "speaking", index = 2)
        assertTrue(isNextSpeechChapter(current, current.copy(index = 3)))
        assertFalse(isNextSpeechChapter(current, current.copy(index = 3, bookUrl = "other")))
        for (index in listOf(1, 2, 4, 99)) {
            assertFalse(isNextSpeechChapter(current, current.copy(index = index)))
        }
    }

    @Test fun `two page prefetch does not synthesize the partial last paragraph`() {
        val prefix = "第一段\n\n第二段\n下页还有"
        assertEquals(listOf("第一段", "第二段"), completePrefetchItems(prefix, false))
        assertEquals(listOf("第一段", "第二段", "下页还有"), completePrefetchItems(prefix, true))
        assertTrue(completePrefetchItems("跨三页的段落", false).isEmpty())
        assertEquals(listOf("第1页", "第2页"), completePrefetchItems("第1页\n第2页\n", false))
        assertEquals(10, completePrefetchItems("一段\n".repeat(20), false).size)
    }

    @Test fun `progress publishes each new offset once including after resume and seek`() {
        val updates = HttpTtsProgress(400, 0)
        val offsets = (0L until 100_000L step 100L).mapNotNull { updates.changedOffset(it, 100_000) }
        assertEquals((0 until 400).toList(), offsets)
        assertEquals(400, updates.changedOffset(100_000, 100_000))
        assertNull(updates.changedOffset(100_000, 100_000))
        assertEquals(40, updates.changedOffset(10_000, 100_000))
        assertEquals(40, HttpTtsProgress(400, 0).changedOffset(10_000, 100_000))
        val pending = HttpTtsProgress(400, 120)
        assertEquals(120, pending.changedOffset(0, -1))
        repeat(100) { assertNull(pending.changedOffset(0, -1)) }
        assertEquals(260, pending.changedOffset(500, 1000))
    }

    @Test fun `equal distance keeps the earlier boundary and runs keep their closing quotes`() {
        val tie = "甲".repeat(379) + "。" + "乙".repeat(39) + "！" + "丙".repeat(400)
        assertEquals(380, splitReadAloudText(tie, 400).first().end)
        val run = "甲".repeat(298) + "。\n" + "\r\n".repeat(55) + "”" + "乙".repeat(400)
        assertEquals(411, splitReadAloudText(run, 400).first().end)
    }

    @Test fun `smart mode keeps short chapters whole and balances longer chapters`() {
        for (length in listOf(1, 400, 1200, 1201, 2000, 2400, 2401, 10000)) {
            val text = "甲".repeat(length)
            val chunks = splitReadAloudText(text)
            assertEquals(text, chunks.joinToString("") { it.text })
            assertTrue(chunks.all { it.text.length <= 1500 })
            if (length <= 1200) assertEquals(1, chunks.size)
            if (length in 1201..2400) assertEquals(2, chunks.size)
        }
    }

    @Test
    fun `short paragraphs merge with original newlines preserved`() {
        val text = List(20) { "甲".repeat(49) + "\n" }.joinToString("")
        val chunks = splitReadAloudText(text, 400)
        assertEquals(listOf(400, 400, 200), chunks.map { it.text.length })
        assertEquals(listOf(0, 400, 800), chunks.map { it.start })
        assertEquals(text, chunks.joinToString("") { it.text })
        assertTrue(chunks.first().text.count { it == '\n' } > 1)
    }

    @Test
    fun `splitting depends on chapter text and not screen page boundaries`() {
        val text = ("短段落。\n" + "很长的正文。".repeat(80) + "\n").repeat(5)
        val expected = splitReadAloudText(text, 400)
        for (pageSize in listOf(131, 287, 613)) {
            val pages = text.chunked(pageSize)
            assertEquals(expected, splitReadAloudText(pages.joinToString(""), 400))
        }
    }

    @Test
    fun `long paragraph splits at sentence end with closing quote`() {
        val text = "甲".repeat(360) + "。”" + "乙".repeat(600)
        val chunks = splitReadAloudText(text, 400)
        assertEquals(362, chunks.first().end)
        assertTrue(chunks.first().text.endsWith("。”"))
        assertEquals(text, chunks.joinToString("") { it.text })
    }

    @Test
    fun `no punctuation still stays bounded without losing text`() {
        val text = "甲".repeat(2101)
        val chunks = splitReadAloudText(text, 400)
        assertEquals(listOf(400, 400, 400, 400, 400, 101), chunks.map { it.text.length })
        assertEquals(text, chunks.joinToString("") { it.text })
    }

    @Test
    fun `unicode surrogate pairs are never cut in half`() {
        val text = "甲".repeat(399) + "😀" + "乙".repeat(600)
        val chunks = splitReadAloudText(text, 400)
        assertEquals(399, chunks.first().end)
        chunks.forEach {
            assertFalse(Character.isHighSurrogate(it.text.last()))
            assertFalse(Character.isLowSurrogate(it.text.first()))
        }
        assertEquals(text, chunks.joinToString("") { it.text })
    }

    @Test
    fun `start within merged block sends only unread suffix and advances without extra newline`() {
        val text = ("甲".repeat(49) + "\n").repeat(20)
        val chunks = splitReadAloudText(text, 400)
        for (position in listOf(0, 50, 399, 400, 450, 799, 800, 999)) {
            val index = chunks.chunkIndexAt(position)
            val first = chunks[index]
            val suffix = first.text.substring(position - first.start) +
                chunks.drop(index + 1).joinToString("") { it.text }
            assertEquals(text.substring(position), suffix)
            if (index < chunks.lastIndex) assertEquals(first.end, chunks[index + 1].start)
        }
    }

    @Test
    fun `partial audio progress covers the suffix only and clamps invalid durations`() {
        assertEquals(120, httpTtsProgressOffset(400, 120, 0, 1000))
        assertEquals(260, httpTtsProgressOffset(400, 120, 500, 1000))
        assertEquals(400, httpTtsProgressOffset(400, 120, 1000, 1000))
        assertEquals(120, httpTtsProgressOffset(400, 120, 50, -1))
        assertEquals(400, httpTtsProgressOffset(400, 120, 9999, 1000))
    }

    @Test
    fun `empty text and short chapter flush safely`() {
        assertTrue(splitReadAloudText("", 400).isEmpty())
        assertEquals(listOf(ReadAloudTextChunk("短篇。\n", 0)), splitReadAloudText("短篇。\n", 400))
        assertEquals(100, normalizeReadAloudTarget(Int.MIN_VALUE))
        assertEquals(1200, normalizeReadAloudTarget(Int.MAX_VALUE))
    }

    @Test
    fun `random chapter chunks are lossless contiguous and below Fish limit`() {
        val random = Random(418)
        val symbols = listOf("甲", "乙", "。", "！", "？", "\n", "\r\n", "😀", "𠀀", " ”", "…")
        repeat(100) {
            val text = buildString { repeat(random.nextInt(1, 5000)) { append(symbols.random(random)) } }
            val target = listOf(100, 200, 300, 400, 500, 600, 800, 1000).random(random)
            val chunks = splitReadAloudText(text, target)
            for (limit in 0..2) {
                assertEquals(chunks.take(limit), splitReadAloudText(text, target, limit))
            }
            assertEquals(text, chunks.joinToString("") { it.text })
            var end = 0
            chunks.forEach {
                assertEquals(end, it.start)
                assertTrue(it.text.isNotEmpty())
                assertTrue(it.text.length <= target * 5 / 4)
                assertTrue(it.text.length < 2000)
                assertFalse(Character.isHighSurrogate(it.text.last()))
                assertFalse(Character.isLowSurrogate(it.text.first()))
                end = it.end
            }
            assertEquals(text.length, end)
        }
    }
}
