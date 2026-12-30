package com.jagex.game.runetek5.plugin

import com.jagex.game.runetek5.client.features.FamiliarLeftClick
import com.jagex.game.runetek5.client.features.FamiliarLeftClick.Scope
import com.jagex.game.runetek5.client.features.MouseTooltips
import com.jagex.game.runetek5.client.menu.MiniMenuEntry
import kotlin.test.assertNull
import com.jagex.game.runetek5.core.constants.MiniMenuAction
import com.jagex.game.runetek5.plugin.api.ClientApi
import com.jagex.game.runetek5.plugin.api.MenuEntry
import com.jagex.game.runetek5.plugin.api.Npc
import com.jagex.game.runetek5.plugin.api.NpcDefinition
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertSame
import kotlin.test.assertEquals

class FamiliarLeftClickTest {
	private inline fun <reified T> proxy(crossinline call: (String, Array<out Any?>?) -> Any?): T =
		Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, args ->
			call(method.name, args)
		} as T

	private fun definition(id: Int, name: String, follower: Boolean = true): NpcDefinition =
		proxy { method, args -> when (method) {
			"id" -> id
			"name" -> name
			"action" -> if (args!![0] == 0 && follower) "Interact" else null
			else -> error(method)
		} }

	private fun npc(index: Int, def: NpcDefinition): Npc = proxy { method, _ -> when (method) {
		"index" -> index
		"typeId" -> def.id()
		"name" -> def.name()
		"type" -> def
		else -> error(method)
	} }

	private val yak = definition(6873, "Pack yak")
	private val mine = npc(12, yak)
	private val other = npc(13, definition(6836, "War tortoise"))
	private val ordinary = npc(14, definition(100, "Shopkeeper", false))

	private fun client(vararg npcs: Npc, local: Int = 6873): ClientApi =
		proxy { method, args -> when (method) {
			"npcByIndex" -> npcs.firstOrNull { it.index() == args!![0] }
			"npcType" -> if (args!![0] == yak.id()) yak else null
			"varp" -> local
			"npcCount" -> npcs.size
			"npc" -> npcs[args!![0] as Int]
			else -> error(method)
		} }

	private fun entry(index: Int, action: Int = MiniMenuAction.OPNPC1): MenuEntry =
		proxy { method, _ -> when (method) {
			"clickType" -> action
			"entityUid" -> index.toLong()
			else -> error(method)
		} }

	@Test
	fun offByDefault() {
		assertFalse(FamiliarLeftClick.blocksDefault(entry(12)))
	}

	@Test
	fun allHidesBothOwnersAndAllNpcActionsButNotOtherEntities() {
		val client = client(mine, other, ordinary)
		for (action in listOf(MiniMenuAction.OPNPC1, MiniMenuAction.OPNPC2, MiniMenuAction.OPNPC3,
			MiniMenuAction.OPNPC4, MiniMenuAction.OPNPC5, MiniMenuAction.OPNPC6, MiniMenuAction.TGT_NPC,
			MiniMenuAction.OPNPC1 + 2000)) {
			assertTrue(FamiliarLeftClick.blocked(client, entry(12, action), Scope.ALL))
			assertTrue(FamiliarLeftClick.blocked(client, entry(13, action), Scope.ALL))
			assertFalse(FamiliarLeftClick.blocked(client, entry(14, action), Scope.ALL))
		}
		assertFalse(FamiliarLeftClick.blocked(client, entry(12, MiniMenuAction.WALK), Scope.ALL))
		assertFalse(FamiliarLeftClick.blocked(client, entry(12, MiniMenuAction.OPPLAYER1), Scope.ALL))
		assertFalse(FamiliarLeftClick.blocked(client, entry(99), Scope.ALL))
	}

	@Test
	fun ownershipModes() {
		val client = client(mine, other)
		assertTrue(FamiliarLeftClick.blocked(client, entry(12), Scope.MINE))
		assertFalse(FamiliarLeftClick.blocked(client, entry(13), Scope.MINE))
		assertFalse(FamiliarLeftClick.blocked(client, entry(12), Scope.OTHERS))
		assertTrue(FamiliarLeftClick.blocked(client, entry(13), Scope.OTHERS))
	}

	@Test
	fun unsummonedMeansAllFollowersAreOtherPlayers() {
		val client = client(mine, other, local = 0)
		assertTrue(FamiliarLeftClick.blocked(client, entry(12), Scope.OTHERS))
		assertFalse(FamiliarLeftClick.blocked(client, entry(12), Scope.MINE))
	}

	@Test
	fun sameTypeIsAmbiguousButHideAllStillWorks() {
		val client = client(mine, npc(15, yak), other)
		for (id in listOf(12, 15)) {
			assertFalse(FamiliarLeftClick.blocked(client, entry(id), Scope.MINE))
			assertFalse(FamiliarLeftClick.blocked(client, entry(id), Scope.OTHERS))
			assertTrue(FamiliarLeftClick.blocked(client, entry(id), Scope.ALL))
		}
		assertTrue(FamiliarLeftClick.blocked(client, entry(13), Scope.OTHERS))
	}

	@Test
	fun combatVariantMatchesLocalSpecies() {
		val variant = npc(16, definition(6874, "Pack yak"))
		val client = client(variant, other)
		assertTrue(FamiliarLeftClick.blocked(client, entry(16), Scope.MINE))
		assertFalse(FamiliarLeftClick.blocked(client, entry(16), Scope.OTHERS))
	}

	@Test
	fun allEightPackYaksWalkAndTooltipReflectsTheActualDefault() {
		val herd = (1..8).map { npc(it, yak) }.toTypedArray()
		val client = client(*herd)
		val interactions = herd.map { MiniMenuEntry("Interact", "Pack yak", 0, MiniMenuAction.OPNPC1, -1, it.index().toLong(), 0, 0, true, true, 0, false) }
		val walk = MiniMenuEntry("Walk here", "", 0, MiniMenuAction.WALK, -1, 0, 0, 0, true, true, 0, false)
		val menu = interactions + walk
		MouseTooltips.recordDefault(interactions.first(), 1)
		assertEquals("Interact Pack yak", MouseTooltips.currentTooltip())
		assertTrue(interactions.all { FamiliarLeftClick.blocked(client, it, Scope.ALL) })
		val actual = FamiliarLeftClick.firstAllowed(menu.asSequence()) { FamiliarLeftClick.blocked(client, it, Scope.ALL) }
		assertSame(walk, actual)
		MouseTooltips.recordDefault(actual, 1)
		assertNull(MouseTooltips.currentTooltip())
		assertEquals(9, menu.size)
		assertTrue(interactions.all { it.clickType() == MiniMenuAction.OPNPC1 && it.option() == "Interact" })
		MouseTooltips.recordDefault(null, -1)
	}

	@Test
	fun onlyDefaultChangesAndRightClickEntriesStayInOriginalOrder() {
		val client = client(mine, ordinary)
		val interact = entry(12)
		val examine = entry(12, MiniMenuAction.OPNPC6)
		val shop = entry(14)
		val walk = entry(0, MiniMenuAction.WALK)
		val entries = listOf(interact, shop, walk, examine)
		val fallback = FamiliarLeftClick.firstAllowed(entries.asSequence()) { FamiliarLeftClick.blocked(client, it, Scope.ALL) }
		assertSame(shop, fallback)
		assertSame(interact, entries[0])
		assertSame(examine, entries[3])
		assertEquals(4, entries.size)
		assertSame(walk, FamiliarLeftClick.firstAllowed(sequenceOf(examine, walk)) { FamiliarLeftClick.blocked(client, it, Scope.ALL) })
	}
}
