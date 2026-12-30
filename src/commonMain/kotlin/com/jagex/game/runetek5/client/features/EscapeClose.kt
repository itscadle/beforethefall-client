package com.jagex.game.runetek5.client.features

import ModalInterfaceClose
import com.jagex.game.runetek5.config.iftype.SubInterfaceType
import com.jagex.game.runetek5.plugin.api.ClientApi
import com.jagex.game.runetek5.plugin.api.GameState
import com.jagex.game.runetek5.plugin.api.InterfaceVisitor
import com.jagex.game.runetek5.plugin.api.Plugin
import com.jagex.game.runetek5.plugin.api.PluginApi
import com.jagex.game.runetek5.plugin.api.PluginContext
import com.jagex.game.runetek5.plugin.api.PluginDescriptor
import com.jagex.game.runetek5.plugin.api.events.EventListener
import com.jagex.game.runetek5.plugin.api.events.Events
import com.jagex.game.runetek5.plugin.api.events.GameStateChanged
import com.jagex.game.runetek5.plugin.api.events.KeyInput
import com.jagex.game.runetek5.plugin.api.events.SettingChanged
import kotlin.jvm.JvmField

/** Optional modern convenience: Escape closes ordinary game modals using the original Close Modal action. */
object EscapeClose : Plugin {

	@JvmField
	val DESCRIPTOR: PluginDescriptor = PluginDescriptor("escapeclose", "Esc to close interfaces", "1", PluginApi.VERSION, "Press Escape to close the bank and other game interfaces. Does not close dialogue or text entry.", "itscadle")

	private var context: PluginContext? = null
	private var enabled: Boolean = false
	private val shortcut = Shortcut()

	private val inputListener: EventListener<KeyInput> = EventListener { event ->
		context?.client()?.let { client -> shortcut.keyInput(client, event, enabled) { ModalInterfaceClose.closeInterface() } }
	}

	private val settingListener: EventListener<SettingChanged> = EventListener { event ->
		if (event.pluginId == DESCRIPTOR.id) {
			enabled = context?.config()?.getBoolean("enabled", false) ?: false
		}
	}

	private val stateListener: EventListener<GameStateChanged> = EventListener { _ -> shortcut.reset() }

	override fun start(context: PluginContext) {
		this.context = context
		context.settings().toggle("enabled", "Esc to close interfaces", false)
		enabled = context.config().getBoolean("enabled", false)
		shortcut.reset()
		context.events().subscribe(Events.SETTING_CHANGED, settingListener)
		context.events().subscribe(Events.KEY_INPUT, inputListener)
		context.events().subscribe(Events.GAME_STATE_CHANGED, stateListener)
	}

	override fun stop() {
		context = null
		enabled = false
		shortcut.reset()
	}

	/** The same key must not close a second interface when the keyboard repeats a held press. */
	internal class Shortcut {
		private var held: Boolean = false
		private var closed: Boolean = false

		fun reset() {
			held = false
			closed = false
		}

		fun keyInput(client: ClientApi, event: KeyInput, enabled: Boolean, close: () -> Unit) {
			if (event.keyCode != KeyRemapping.ESCAPE) {
				return
			}
			if (event.type == KeyInput.RELEASED) {
				reset()
				return
			}
			if (event.type != KeyInput.PRESSED) {
				return
			}
			if (held) {
				if (closed && enabled) {
					event.consume()
				}
				return
			}
			held = true
			if (!enabled || event.consumed || event.modifiers != 0 || !canClose(client)) {
				return
			}
			closed = true
			event.consume()
			close()
		}
	}

	/** Only a modal in the game window, with the ordinary empty chat line available, can be closed. */
	internal fun canClose(client: ClientApi): Boolean {
		if (client.gameState() !== GameState.LOGGED_IN || PluginManagerScreen.open || FairyRings.typing ||
			(KeyRemapping.enabled && KeyRemapping.typing) || !client.varcString(KeyRemapping.CHAT_INPUT_VARC).isNullOrEmpty() ||
			!KeyRemapping.chatboxFocused(client)
		) {
			return false
		}
		val top = client.topInterface()
		var modal = false
		var dialogue = false
		client.openInterfaces(
			InterfaceVisitor { _, parent, type ->
				if (parent in KeyRemapping.DIALOGUE_PARENTS) {
					dialogue = true
				}
				if (parent ushr 16 == top && type == SubInterfaceType.MODAL.id) {
					modal = true
				}
			},
		)
		return modal && !dialogue
	}
}
