package io.legado.app.service

import io.legado.app.data.entities.BookChapter
import io.legado.app.ui.book.read.page.entities.TextChapter

/** Original chapter offsets, including paragraph separators; never add synthetic newlines. */
internal data class ReadAloudTextChunk(val text: String, val start: Int) {
    val end: Int get() = start + text.length
}

internal const val DEFAULT_READ_ALOUD_TARGET = 1200

internal fun normalizeReadAloudTarget(value: Int): Int = value.coerceIn(100, 1200)

/**
 * Merge across screen pages. Prefer a paragraph, then a sentence boundary within 75–125%
 * of the target. Long paragraphs fall back to a clause boundary or a Unicode-safe cut.
 * With a limit, use the full chapter to set boundaries but build only the requested prefix.
 */
internal fun splitReadAloudText(
    text: String,
    target: Int = DEFAULT_READ_ALOUD_TARGET,
    limit: Int = Int.MAX_VALUE,
): List<ReadAloudTextChunk> {
    if (limit <= 0) return emptyList()
    // 1200 selects chapter-aware mode; fixed targets retain their old boundaries.
    val automatic = target == DEFAULT_READ_ALOUD_TARGET
    if (automatic && text.length <= 1200) return if (text.isEmpty()) emptyList() else listOf(ReadAloudTextChunk(text, 0))
    val parts = (text.length + 1199) / 1200
    val size = if (automatic) (text.length + parts - 1) / parts else normalizeReadAloudTarget(target)
    val minimum = size * 3 / 4
    val maximum = size * 5 / 4
    val result = ArrayList<ReadAloudTextChunk>()
    var start = 0
    while (start < text.length && result.size < limit) {
        if (text.length - start <= maximum) {
            result.add(ReadAloudTextChunk(text.substring(start), start))
            break
        }
        val lower = start + minimum
        val upper = minOf(start + maximum, text.length)
        val preferred = start + size
        fun boundary(characters: String): Int? {
            var best: Int? = null
            var end = lower
            for (candidate in lower..upper) {
                if (text[candidate - 1] !in characters) continue
                // Consecutive separators can share a closing quote or newline run.
                end = maxOf(candidate, end)
                while (end < upper && text[end] in "”’\"』」）)]\r\n") end++
                if (best == null || kotlin.math.abs(end - preferred) < kotlin.math.abs(best - preferred)) {
                    best = end
                }
                if (end >= preferred) break
            }
            return best
        }
        var end = boundary("\n") ?: boundary("。！？.!?；;…")
            ?: boundary("，,：:、 ") ?: preferred
        if (end < text.length && Character.isHighSurrogate(text[end - 1]) &&
            Character.isLowSurrogate(text[end])) end--
        result.add(ReadAloudTextChunk(text.substring(start, end), start))
        start = end
    }
    return result
}

internal fun isNextSpeechChapter(current: BookChapter, candidate: BookChapter): Boolean =
    candidate.bookUrl == current.bookUrl && candidate.index == current.index + 1

internal fun pagedPrefetchTexts(chapter: TextChapter, mergeTarget: Int, byPage: Boolean): List<String> {
    if (mergeTarget > 0) {
        val text = chapter.getNeedReadAloud(0, false, 0)
        return splitReadAloudText(text, mergeTarget, limit = 2).map { it.text }
    }
    // Keep the two-page budget, but don't synthesize a fragment that playback won't reuse.
    val prefix = chapter.getNeedReadAloud(0, byPage, 0, 1)
    return completePrefetchItems(prefix, chapter.pageSize <= 2)
}

internal fun completePrefetchItems(prefix: String, atChapterEnd: Boolean): List<String> {
    val complete = if (atChapterEnd) prefix else prefix.substringBeforeLast('\n', "")
    return complete.splitToSequence('\n').filter { it.isNotEmpty() }
        .take(NEXT_CHAPTER_TTS_PREFETCH_ITEM_LIMIT).toList()
}

/** A new playback job (including resume) must always publish its first position. */
internal class HttpTtsProgress(private val length: Int, private val skipped: Int) {
    private var previous = -1

    fun changedOffset(positionMs: Long, durationMs: Long): Int? {
        val next = httpTtsProgressOffset(length, skipped, positionMs, durationMs)
        if (next == previous) return null
        previous = next
        return next
    }
}

internal fun List<ReadAloudTextChunk>.chunkIndexAt(position: Int): Int =
    indexOfLast { it.start <= position }.coerceAtLeast(0)

/** HTTP audio has no word timestamps: interpolate only the actually requested suffix. */
internal fun httpTtsProgressOffset(length: Int, skipped: Int, positionMs: Long, durationMs: Long): Int {
    val offset = skipped.coerceIn(0, length)
    if (durationMs <= 0) return offset
    return offset + ((length - offset).toLong() * positionMs.coerceIn(0, durationMs) / durationMs).toInt()
}
