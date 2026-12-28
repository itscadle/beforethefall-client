package com.jagex.game.runetek5.interaction.chat

import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertEquals

class ChatScrollAnchorTest {
	@BeforeTest
	fun reset() = ChatScrollAnchor.reset()

	private fun nativeTarget(varcs: IntArray, newHeight: Int, viewport: Int): Int =
		(varcs[7] + newHeight - varcs[8]).coerceIn(0, (newHeight - viewport).coerceAtLeast(0))

	@Test
	fun staleScrollStateDoesNotMoveTheChatAwayFromNewestMessages() {
		val varcs = IntArray(9)
		varcs[7] = 300
		varcs[8] = 700
		assertEquals(328, nativeTarget(varcs, 728, 140))
		ChatScrollAnchor.rebase(560, 700, 140, varcs)
		assertEquals(588, nativeTarget(varcs, 728, 140))
	}

	@Test
	fun manuallyReadingHistoryKeepsTheSameDistanceFromTheEnd() {
		val varcs = IntArray(9)
		ChatScrollAnchor.userScrolled(350, 700, 140)
		ChatScrollAnchor.rebase(350, 700, 140, varcs)
		assertEquals(378, nativeTarget(varcs, 728, 140))
		assertEquals(210, (728 - 140) - nativeTarget(varcs, 728, 140))
	}

	@Test
	fun initiallyShortHistoryFollowsNewestWhenItGrows() {
		val varcs = IntArray(9)
		ChatScrollAnchor.rebase(0, 112, 140, varcs)
		assertEquals(14, nativeTarget(varcs, 154, 140))
	}

	@Test
	fun repeatedMessageBurstsFollowTheBottomWithoutDrifting() {
		val varcs = IntArray(9)
		for (viewport in listOf(84, 140, 266)) {
			var height = 1400
			var y = height - viewport
			repeat(200) {
				ChatScrollAnchor.rebase(y, height, viewport, varcs)
				val nextHeight = if (it % 2 == 0) height - 14 else height + 14
				y = nativeTarget(varcs, nextHeight, viewport)
				height = nextHeight
				assertEquals(height - viewport, y)
			}
		}
	}

	@Test
	fun invalidCachedPositionsAreClampedToTheActualWidget() {
		val varcs = IntArray(9)
		ChatScrollAnchor.userScrolled(0, 280, 140)
		ChatScrollAnchor.rebase(-20, 280, 140, varcs)
		assertEquals(0, varcs[7])
		ChatScrollAnchor.rebase(999, 280, 140, varcs)
		assertEquals(140, varcs[7])
	}

	@Test
	fun resizeDoesNotMakeFollowingLiveChatLookLikeManualHistoryScrolling() {
		val varcs = IntArray(9)
		ChatScrollAnchor.rebase(560, 700, 140, varcs)
		ChatScrollAnchor.rebase(560, 700, 84, varcs)
		assertEquals(616, nativeTarget(varcs, 700, 84))
	}

	@Test
	fun onlyNativeInputSwitchesToManualScrollAndBottomResumesFollowing() {
		val history = ChatScrollAnchor.CHAT_HISTORY
		for (caller in listOf(32L, 33L, 35L, 36L, 1657L)) {
			assertTrue(ChatScrollAnchor.isManualScroll(37, caller, history))
		}
		assertFalse(ChatScrollAnchor.isManualScroll(37, 72, history))
		assertFalse(ChatScrollAnchor.isManualScroll(37, 36, history + 1))
		val varcs = IntArray(9)
		ChatScrollAnchor.userScrolled(200, 700, 140)
		ChatScrollAnchor.rebase(200, 700, 140, varcs)
		assertEquals(214, nativeTarget(varcs, 714, 140))
		ChatScrollAnchor.userScrolled(574, 714, 140)
		ChatScrollAnchor.rebase(574, 714, 140, varcs)
		assertEquals(588, nativeTarget(varcs, 728, 140))
	}
}