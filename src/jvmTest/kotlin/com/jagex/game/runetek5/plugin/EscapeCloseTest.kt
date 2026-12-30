package com.jagex.game.runetek5.plugin

import com.jagex.game.runetek5.client.features.EscapeClose
import com.jagex.game.runetek5.client.features.KeyRemapping
import com.jagex.game.runetek5.plugin.api.ClientApi
import com.jagex.game.runetek5.plugin.api.GameState
import com.jagex.game.runetek5.plugin.api.InterfaceVisitor
import com.jagex.game.runetek5.plugin.api.Widget
import com.jagex.game.runetek5.plugin.api.events.KeyInput
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EscapeCloseTest {
	private val shortcut = EscapeClose.Shortcut()
	private var closes = 0

	private data class OpenInterface(val id: Int, val parent: Int, val type: Int)

	private fun client(
		state: GameState = GameState.LOGGED_IN,
		text: String? = "Player: ",
		draft: String? = "",
		hidden: Boolean = false,
		root: Int = 548,
		interfaces: List<OpenInterface> = listOf(OpenInterface(762, (root shl 16) or 18, 0)),
	): ClientApi {
		val widget = Proxy.newProxyInstance(Widget::class.java.classLoader, arrayOf(Widget::class.java)) { _, method, _ ->
			when (method.name) {
				"text" -> text
				"isHidden" -> hidden
				else -> error("Unexpected widget call: ${method.name}")
			}
		} as Widget
		return Proxy.newProxyInstance(ClientApi::class.java.classLoader, arrayOf(ClientApi::class.java)) { _, method, args ->
			when (method.name) {
				"gameState" -> state
				"widget" -> widget
				"varcString" -> draft
				"topInterface" -> root
				"openInterfaces" -> {
					val visitor = args!![0] as InterfaceVisitor
					interfaces.forEach { visitor.visit(it.id, it.parent, it.type) }
					null
				}
				else -> error("Unexpected client call: ${method.name}")
			}
		} as ClientApi
	}

	private fun key(client: ClientApi, enabled: Boolean = true, code: Int = KeyRemapping.ESCAPE, type: Int = KeyInput.PRESSED, consumed: Boolean = false, modifiers: Int = 0): KeyInput {
		val event = KeyInput().apply {
			keyCode = code
			this.type = type
			this.consumed = consumed
			this.modifiers = modifiers
		}
		shortcut.keyInput(client, event, enabled) { closes++ }
		return event
	}

	@Test
	fun disabledDoesNotConsumeOrClose() {
		assertFalse(key(client(), enabled = false).consumed)
		assertEquals(0, closes)
	}

	@Test
	fun closesBankOnOnePressAndNotAgainUntilRelease() {
		assertTrue(key(client()).consumed)
		assertTrue(key(client()).consumed)
		assertEquals(1, closes)
		assertFalse(key(client(), type = KeyInput.RELEASED).consumed)
		assertTrue(key(client()).consumed)
		assertEquals(2, closes)
	}

	@Test
	fun resizableModalCloses() {
		assertTrue(key(client(root = 746)).consumed)
		assertEquals(1, closes)
	}

	@Test
	fun nonModalAndUnrelatedKeysAreUntouched() {
		assertFalse(key(client(), code = KeyRemapping.SPACE).consumed)
		assertFalse(key(client(interfaces = listOf(OpenInterface(762, (548 shl 16) or 18, 1)))).consumed)
		assertEquals(0, closes)
	}

	@Test
	fun noModalOrLobbyDoesNotClose() {
		assertFalse(key(client(interfaces = emptyList())).consumed)
		shortcut.reset()
		assertFalse(key(client(state = GameState.LOBBY)).consumed)
		assertEquals(0, closes)
	}

	@Test
	fun dialogueTakesPriorityEvenWithBankOpen() {
		val bank = OpenInterface(762, (548 shl 16) or 18, 0)
		val dialogue = OpenInterface(228, KeyRemapping.DIALOGUE_PARENTS[0], 0)
		assertFalse(key(client(interfaces = listOf(bank, dialogue))).consumed)
		assertEquals(0, closes)
	}

	@Test
	fun inputPromptsAndDraftsAreUntouched() {
		for (c in listOf(client(text = "Enter amount:"), client(hidden = true), client(draft = "hello"), client(text = null))) {
			shortcut.reset()
			assertFalse(key(c).consumed)
		}
		assertEquals(0, closes)
	}

	@Test
	fun otherPluginConsumptionAndModifiersTakePriority() {
		assertTrue(key(client(), consumed = true).consumed)
		shortcut.reset()
		assertFalse(key(client(), modifiers = 4).consumed)
		assertEquals(0, closes)
	}

	@Test
	fun releaseAndTypedEventDoNotClose() {
		assertFalse(key(client(), type = KeyInput.RELEASED).consumed)
		assertFalse(key(client(), type = KeyInput.TYPED).consumed)
		assertEquals(0, closes)
	}
}
