package com.jagex.game.runetek5.client.menu

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HouseTentacleMenuTest {
	@Test
	fun temporaryTentacleDoesNotGenerateAStaleNpcMenuEntry() {
		assertFalse(HouseTentacleMenu.visible(3580))
		assertTrue(HouseTentacleMenu.visible(3581))
		assertTrue(HouseTentacleMenu.visible(3579))
		assertTrue(HouseTentacleMenu.visible(1323))
	}
}