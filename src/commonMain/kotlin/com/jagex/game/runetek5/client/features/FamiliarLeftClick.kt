package com.jagex.game.runetek5.client.features

import com.jagex.game.runetek5.core.constants.MiniMenuAction
import com.jagex.game.runetek5.plugin.api.ClientApi
import com.jagex.game.runetek5.plugin.api.MenuEntry
import com.jagex.game.runetek5.plugin.api.Npc
import com.jagex.game.runetek5.plugin.api.NpcDefinition
import com.jagex.game.runetek5.plugin.api.Plugin
import com.jagex.game.runetek5.plugin.api.PluginApi
import com.jagex.game.runetek5.plugin.api.PluginConfig
import com.jagex.game.runetek5.plugin.api.PluginContext
import com.jagex.game.runetek5.plugin.api.PluginDescriptor
import com.jagex.game.runetek5.plugin.api.events.EventListener
import com.jagex.game.runetek5.plugin.api.events.Events
import com.jagex.game.runetek5.plugin.api.events.SettingChanged
import kotlin.jvm.JvmField

/** Optional left-click suppression for scene familiars, without modifying the context menu. */
object FamiliarLeftClick : Plugin {
	@JvmField
	val DESCRIPTOR = PluginDescriptor("familiarleftclick", "Hide left-click familiar options", "1", PluginApi.VERSION, "Makes familiars right-click only. Choose all, other players' or your own familiar in Settings. The right-click menu stays unchanged.", "itscadle")

	internal enum class Scope(val label: String) {
		ALL("Hide all"),
		OTHERS("Hide others"),
		MINE("Hide yours"),
	}

	private var context: PluginContext? = null
	private var enabled = false
	private var scope = Scope.ALL

	private val settingListener = EventListener<SettingChanged> { event ->
		if (event.pluginId == DESCRIPTOR.id) context?.config()?.let(::readSettings)
	}

	override fun start(context: PluginContext) {
		this.context = context
		context.settings().toggle("enabled", DESCRIPTOR.name, false)
		context.settings().choice("scope", "Familiars", Scope.ALL.label, Scope.entries.map { it.label }.toTypedArray())
		readSettings(context.config())
		context.events().subscribe(Events.SETTING_CHANGED, settingListener)
	}

	override fun stop() {
		context = null
		enabled = false
		scope = Scope.ALL
	}

	private fun readSettings(config: PluginConfig) {
		enabled = config.getBoolean("enabled", false)
		val value = config.get("scope", Scope.ALL.label)
		scope = Scope.entries.firstOrNull { it.label == value } ?: Scope.ALL
	}

	private fun follower(type: NpcDefinition?): Boolean =
		type != null && (0 until 5).any { type.action(it).equals(EntityHider.INTERACT, ignoreCase = true) }

	private fun npcAction(clickType: Int): Boolean = when (if (clickType >= 2000) clickType - 2000 else clickType) {
		MiniMenuAction.OPNPC1, MiniMenuAction.OPNPC2, MiniMenuAction.OPNPC3,
		MiniMenuAction.OPNPC4, MiniMenuAction.OPNPC5, MiniMenuAction.OPNPC6, MiniMenuAction.TGT_NPC -> true
		else -> false
	}

	/**
	 * Revision 634 sends the local follower's type in varp 1174, not its world index.
	 * The PvP form has the next ID and same name. Never guess which of multiple
	 * matching actors is the player's own: leave those entries alone in scoped modes.
	 * Hide all does not need ownership information.
	 */
	private fun matchesLocalType(npc: Npc, local: NpcDefinition): Boolean =
		npc.typeId() == local.id() || (npc.typeId() == local.id() + 1 && npc.name() == local.name())

	internal fun blocked(client: ClientApi, entry: MenuEntry, scope: Scope): Boolean {
		if (!npcAction(entry.clickType())) return false
		val npc = client.npcByIndex(entry.entityUid().toInt()) ?: return false
		if (!follower(npc.type())) return false
		if (scope == Scope.ALL) return true
		val localId = client.varp(EntityHider.FOLLOWER_VARP)
		if (localId <= 0) return scope == Scope.OTHERS
		val local = client.npcType(localId) ?: return false
		if (!matchesLocalType(npc, local)) return scope == Scope.OTHERS
		var count = 0
		for (i in 0 until client.npcCount()) {
			val candidate = client.npc(i) ?: continue
			if (follower(candidate.type()) && matchesLocalType(candidate, local) && ++count > 1) return false
		}
		return count == 1 && scope == Scope.MINE
	}

	/** Find another default without removing or reordering a single right-click entry. */
	internal fun <T : MenuEntry> firstAllowed(entries: Sequence<T>, blocked: (T) -> Boolean): T? =
		entries.firstOrNull { !blocked(it) }

	/** Run only for the default click, after all menu swaps and Shift-click selection. */
	fun blocksDefault(entry: MenuEntry?): Boolean =
		enabled && entry != null && context?.client()?.let { blocked(it, entry, scope) } == true
}
