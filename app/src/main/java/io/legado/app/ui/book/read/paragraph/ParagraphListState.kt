package io.legado.app.ui.book.read.paragraph

/** Belongs to one completed layout. Reflow can change page boundaries without changing item IDs. */
internal class ParagraphListState(val items: List<ParagraphItem>) {
    private val positions = HashMap<String, Int>(items.size)
    private val imageNumbers: IntArray?
    private var lastPosition = 0
    private var lastPage: Int? = null

    init {
        var numbers: IntArray? = null
        var count = 0
        for ((position, item) in items.withIndex()) {
            positions.getOrPut(item.id) { position }
            if (item.isImage) {
                if (numbers == null) numbers = IntArray(items.size)
                numbers[position] = ++count
            }
        }
        imageNumbers = numbers
    }

    fun indexOf(itemId: String?): Int = itemId?.let { positions[it] } ?: -1

    fun imageNumber(position: Int): Int = imageNumbers?.get(position) ?: 0

    /** A scroll can stay within one paragraph, or cross several paragraphs on the same page. */
    inline fun changedProgressPage(position: Int, pageIndexAt: (Int) -> Int): Int? {
        if (lastPage != null && position == lastPosition) return null
        lastPosition = position
        val page = pageIndexAt(position)
        if (page == lastPage) return null
        lastPage = page
        return page
    }
}
