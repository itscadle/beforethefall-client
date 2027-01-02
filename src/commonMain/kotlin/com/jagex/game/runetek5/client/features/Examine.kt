package com.jagex.game.runetek5.client.features

import com.jagex.game.runetek5.plugin.api.ClientApi
import com.jagex.game.runetek5.plugin.api.Plugin
import com.jagex.game.runetek5.plugin.api.PluginApi
import com.jagex.game.runetek5.plugin.api.PluginConfig
import com.jagex.game.runetek5.plugin.api.PluginContext
import com.jagex.game.runetek5.plugin.api.PluginDescriptor
import com.jagex.game.runetek5.plugin.api.Widget
import com.jagex.game.runetek5.plugin.api.events.ChatMessage
import com.jagex.game.runetek5.plugin.api.events.ClientTick
import com.jagex.game.runetek5.plugin.api.events.EventListener
import com.jagex.game.runetek5.plugin.api.events.Events
import com.jagex.game.runetek5.plugin.api.events.MenuOptionClicked
import com.jagex.game.runetek5.plugin.api.events.SettingChanged
import kotlin.jvm.JvmField
import kotlin.jvm.JvmStatic

/**
 * Not part of the original client: RuneLite's Examine. Examining an item adds a line after its examine text
 * with its exchange guide price, times the stack examined: "Price of 1,000 x Feather: GE average
 * 3,000 (3 ea)". Coins and items without a GE guide price get no supplementary line.
 * A server's own GE guide price line is authoritative; wait briefly for it before showing the optional
 * client-side price line. A built-in plugin
 * (BuiltinPlugins, docs/PLUGINS.md).
 */
object Examine : Plugin {

	@JvmField
	val DESCRIPTOR: PluginDescriptor = PluginDescriptor("examine", "Examine", "1", PluginApi.VERSION, "Adds an exchangeable item's GE guide price after its examine text when the server does not provide one.", "Pixel")

	/** The plugin manager's switch. */
	@JvmField var enabled: Boolean = true

	/** Void's ChatType.ItemExamine. */
	const val ITEM_EXAMINE: Int = 27

	const val COINS: Int = 995

	/** RuneLite's examine highlight in the opaque chat box. */
	const val HIGHLIGHT: String = "<col=0000ff>"

	/** How long a click waits for its examine text. */
	const val WAIT_MILLIS: Long = 5_000L

	private const val NATIVE_PRICE_GRACE_MILLIS: Long = 300L
	private const val NATIVE_PRICE_PREFIX: String = "GE guide price:"

	/** The item examined, its quantity and when; -1 for none. */
	@JvmField var pendingItem: Int = -1
	@JvmField var pendingQuantity: Int = 1
	@JvmField var pendingAt: Long = 0L

	/** An optional price line awaiting the server's authoritative reply, null for none. */
	@JvmField var queued: String? = null
	private var queuedAt: Long = 0L

	@JvmField var clock: () -> Long = { lang.currentTimeMillis() }

	private var context: PluginContext? = null

	private val clickListener: EventListener<MenuOptionClicked> = EventListener { event -> if (enabled) context?.client()?.let { clicked(it, event) } }

	private val chatListener: EventListener<ChatMessage> = EventListener { event -> if (enabled) context?.client()?.let { chat(it, event) } }

	private val settingListener: EventListener<SettingChanged> = EventListener { event ->
		if (event.pluginId == DESCRIPTOR.id) {
			context?.config()?.let { readSettings(it) }
		}
	}

	private val tickListener: EventListener<ClientTick> = EventListener { _ -> context?.client()?.let { flush(it) } }

	override fun start(context: PluginContext) {
		this.context = context
		// RuneLite's Examine has no settings: only the switch
		context.settings().toggle("enabled", "Examine", true)
		readSettings(context.config())
		context.events().subscribe(Events.SETTING_CHANGED, settingListener)
		context.events().subscribe(Events.MENU_OPTION_CLICKED, clickListener)
		context.events().subscribe(Events.CHAT_MESSAGE, chatListener)
		context.events().subscribe(Events.CLIENT_TICK, tickListener)
	}

	override fun stop() {
		context = null
		pendingItem = -1
		queued = null
	}

	@JvmStatic
	fun readSettings(config: PluginConfig) {
		enabled = config.getBoolean("enabled", true)
		if (!enabled) {
			pendingItem = -1
			queued = null
		}
	}

	/** RuneLite's onMenuOptionClicked: an item's Examine, with the stack in its slot. */
	@JvmStatic
	fun clicked(client: ClientApi, event: MenuOptionClicked) {
		val option: String = ClientFeatures.plainText(event.option ?: return)
		if (option != "Examine" || event.itemId < 0) {
			return
		}
		pendingItem = event.itemId
		pendingQuantity = maxOf(1, slotQuantity(client, event))
		pendingAt = clock()
	}

	/** The quantity in the clicked component's slot (param1 the component, param0 the slot), 1 for a ground item. */
	private fun slotQuantity(client: ClientApi, event: MenuOptionClicked): Int {
		val component: Widget = client.widgetById(event.param1) ?: return 1
		val slot: Widget = if (event.param0 >= 0) component.child(event.param0) ?: component else component
		return if (slot.itemId() == event.itemId) slot.itemQuantity() else 1
	}

	/** RuneLite's onChatMessage: the examine text of the item clicked queues its price line. */
	@JvmStatic
	fun chat(client: ClientApi, event: ChatMessage) {
		if (event.type != ITEM_EXAMINE) {
			return
		}
		if (ClientFeatures.plainText(event.message ?: "").startsWith(NATIVE_PRICE_PREFIX)) {
			// A native server supplies the precise guide price even if this player has no HTTP feed.
			queued = null
			pendingItem = -1
			return
		}
		if (pendingItem < 0) {
			return
		}
		val itemId: Int = pendingItem
		pendingItem = -1
		if (clock() - pendingAt > WAIT_MILLIS) {
			return
		}
		queued = priceLine(client.itemName(itemId) ?: return, pendingQuantity, client.itemPrice(itemId), itemId)
		queuedAt = clock()
	}

	internal fun flush(client: ClientApi) {
		val line: String = queued ?: return
		if (clock() - queuedAt < NATIVE_PRICE_GRACE_MILLIS) {
			return
		}
		queued = null
		client.addChatLine(ITEM_EXAMINE, null, line, null)
	}

	/** An exchangeable item's guide price; no fabricated prices for other items. */
	@JvmStatic
	fun priceLine(name: String, quantity: Int, gePrice: Int, itemId: Int): String? {
		if (itemId == COINS || gePrice <= 0) {
			return null
		}
		val b: StringBuilder = StringBuilder("Price of ")
		if (quantity > 1) {
			b.append(HIGHLIGHT).append(formatNumber(quantity.toLong())).append("</col> x ")
		}
		b.append(HIGHLIGHT).append(name).append("</col>:")
		b.append(" GE average ").append(HIGHLIGHT).append(formatNumber(gePrice.toLong() * quantity)).append("</col>")
		if (quantity > 1) {
			b.append(" (").append(HIGHLIGHT).append(formatNumber(gePrice.toLong())).append("</col> ea)")
		}
		return b.toString()
	}

	/** RuneLite's QuantityFormatter.formatNumber: thousands parted by commas. */
	@JvmStatic
	fun formatNumber(value: Long): String {
		val digits: String = kotlin.math.abs(value).toString()
		val b: StringBuilder = StringBuilder()
		for (i in digits.indices) {
			if (i > 0 && (digits.length - i) % GROUP == 0) {
				b.append(',')
			}
			b.append(digits[i])
		}
		return (if (value < 0) "-" else "") + b
	}

	private const val GROUP: Int = 3
}
