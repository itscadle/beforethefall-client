package com.jagex.game.runetek5.client.menu

/**
 * The five 634 oubliette cage types have static construction options in the cache.
 * Only expose these options while the player's native building-mode varbit is set.
 * Keep original option indices so the ordinary escape actions send unchanged packets.
 */
object HouseCageMenu {
	const val BUILD_MODE_VARBIT = 2176

	fun visible(id: Int, option: Int, buildingMode: () -> Boolean): Boolean {
		if (id !in 13313..13327) return true
		val piece = (id - 13313) % 3
		val construction = (piece == 0 && option == 3) || (piece != 2 && option == 4)
		return !construction || buildingMode()
	}
}
