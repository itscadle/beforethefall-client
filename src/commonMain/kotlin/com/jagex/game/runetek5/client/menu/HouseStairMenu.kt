package com.jagex.game.runetek5.client.menu

/**
 * Downward POH stairs model the visible rails above the floor and the steps below it.
 * The normal mesh pick misses the opening itself; allow the ground ray to select only
 * these native staircase footprints. Other objects retain their original mesh picking.
 */
object HouseStairMenu {
	fun floorHit(id: Int, tileX: Int, tileY: Int, startX: Int, startY: Int, endX: Int, endY: Int): Boolean {
		return (id == 13498 || id == 13500 || id == 13502 || id == 13504 || id == 13506) &&
			tileX in startX..endX && tileY in startY..endY
	}
}
