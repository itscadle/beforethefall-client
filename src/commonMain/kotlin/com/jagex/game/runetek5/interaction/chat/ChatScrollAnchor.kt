package com.jagex.game.runetek5.interaction.chat

/**
 * The stock 634 chat rebuild (CS2 84) computes the scrollbar position from
 * varc 7 + new scroll height - varc 8. These values can refer to an earlier
 * layout, and a viewport resize can make a previously bottom-aligned history
 * look scrolled up. Only actual scrollbar input changes the follow intent.
 */
object ChatScrollAnchor {
	const val REBUILD_SCRIPT = 84L
	const val CHAT_HISTORY = (137 shl 16) or 58
	private const val SCROLL_Y = 7
	private const val SCROLL_HEIGHT = 8
	private var followingLatest = true

	fun reset() {
		followingLatest = true
	}

	/** Native scroll arrows (32/33), drag (35), wheel (36), and drag wrapper (1657). */
	fun isManualScroll(script: Long?, caller: Long?, widget: Int): Boolean =
		script == 37L && widget == CHAT_HISTORY &&
			(caller == 32L || caller == 33L || caller == 35L || caller == 36L || caller == 1657L)

	fun userScrolled(scrollY: Int, scrollHeight: Int, viewportHeight: Int) {
		followingLatest = scrollY >= (scrollHeight - viewportHeight).coerceAtLeast(0)
	}

	fun rebase(scrollY: Int, scrollHeight: Int, viewportHeight: Int, varcs: IntArray) {
		if (varcs.size <= SCROLL_HEIGHT || scrollHeight < 0 || viewportHeight < 0) {
			return
		}
		val bottom = (scrollHeight - viewportHeight).coerceAtLeast(0)
		// If you reached the bottom naturally (for example after filtering out
		// messages), the next message can safely be followed again.
		if (scrollY >= bottom) followingLatest = true
		// Subtract the viewport even when the old history was shorter than it;
		// the native scrollbar clamps the result after adding the height delta.
		varcs[SCROLL_Y] = if (followingLatest) scrollHeight - viewportHeight else scrollY.coerceIn(0, bottom)
		varcs[SCROLL_HEIGHT] = scrollHeight
	}
}
