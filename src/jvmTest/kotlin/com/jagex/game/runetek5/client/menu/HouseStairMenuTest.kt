package com.jagex.game.runetek5.client.menu

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HouseStairMenuTest {
	@Test
	fun downwardStairOpeningUsesOnlyItsNativeFootprint() {
		for (id in listOf(13498, 13500, 13502, 13504, 13506)) {
			assertTrue(HouseStairMenu.floorHit(id, 11, 21, 10, 20, 12, 22))
			assertTrue(HouseStairMenu.floorHit(id, 10, 20, 10, 20, 12, 22))
			assertFalse(HouseStairMenu.floorHit(id, 13, 21, 10, 20, 12, 22))
			assertFalse(HouseStairMenu.floorHit(id, 11, 19, 10, 20, 12, 22))
			assertFalse(HouseStairMenu.floorHit(id, -1, -1, 10, 20, 12, 22))
		}
	}

	@Test
	fun upwardStairsAndOtherLocsKeepOriginalPicking() {
		for (id in listOf(13497, 13499, 13501, 13503, 13505, 15390, 0)) {
			assertFalse(HouseStairMenu.floorHit(id, 11, 21, 10, 20, 12, 22))
		}
	}
}
