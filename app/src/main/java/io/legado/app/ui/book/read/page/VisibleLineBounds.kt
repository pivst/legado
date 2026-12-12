package io.legado.app.ui.book.read.page

/** Only the two edges and the presence of block images affect a tap in scroll mode. */
internal class VisibleLineBounds {
    private var empty = true
    private var firstBottom = 0
    private var lastTop = 0
    private var hasImage = false

    fun include(top: Float, bottom: Float, relativeOffset: Float, isImage: Boolean) {
        if (empty) {
            firstBottom = (bottom + relativeOffset).toInt()
            empty = false
        }
        lastTop = (top + relativeOffset).toInt()
        if (isImage) hasImage = true
    }

    fun scrollOffset(forward: Boolean, visibleHeight: Int, paddingTop: Int, isTextStyle: Boolean): Int {
        if (visibleHeight <= 0) return 0
        val distance = when {
            empty || (hasImage && !isTextStyle) -> visibleHeight
            forward -> lastTop - paddingTop
            else -> visibleHeight - (firstBottom - paddingTop)
        }
        // Keeping an oversized line could stall the tap or even reverse its direction.
        val step = if (distance in 1..visibleHeight) distance else visibleHeight
        return if (forward) -step else step
    }
}
