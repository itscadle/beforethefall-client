package com.jagex.game.runetek5.client.menu

/**
 * The stock 634 pool tentacle is a transient visual attack, not an interactable target.
 * A menu containing it otherwise closes when the temporary NPC is removed, including
 * the valid player options opened over the same tile.
 */
object HouseTentacleMenu {
	private const val OUBLIETTE_TENTACLE = 3580

	fun visible(npcId: Int): Boolean = npcId != OUBLIETTE_TENTACLE
}