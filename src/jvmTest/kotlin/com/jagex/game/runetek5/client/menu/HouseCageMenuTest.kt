package com.jagex.game.runetek5.client.menu

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HouseCageMenuTest {
	@Test
	fun allFiveCageMaterialsHideConstructionOutsideBuildMode() {
		for (cage in 13313..13325 step 3) {
			assertFalse(HouseCageMenu.visible(cage, 3) { false })
			assertFalse(HouseCageMenu.visible(cage, 4) { false })
			assertFalse(HouseCageMenu.visible(cage + 1, 4) { false })
			assertTrue(HouseCageMenu.visible(cage, 3) { true })
			assertTrue(HouseCageMenu.visible(cage, 4) { true })
			assertTrue(HouseCageMenu.visible(cage + 1, 4) { true })
		}
	}

	@Test
	fun cageEscapeAndUnrelatedObjectsKeepTheirNativeOptionIndices() {
		for (cage in 13313..13325 step 3) {
			for (option in 0..2) assertTrue(HouseCageMenu.visible(cage + 1, option) { false })
			assertTrue(HouseCageMenu.visible(cage + 2, 0) { false })
		}
		assertTrue(HouseCageMenu.visible(13312, 3) { error("Unrelated varbit lookup") })
		assertTrue(HouseCageMenu.visible(13328, 4) { error("Unrelated varbit lookup") })
	}
}
