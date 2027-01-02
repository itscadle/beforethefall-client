package com.jagex.game.runetek5.plugin

import com.jagex.game.runetek5.client.features.Examine
import com.jagex.game.runetek5.client.features.ClientFeatures
import com.jagex.game.runetek5.plugin.api.ClientApi
import com.jagex.game.runetek5.plugin.api.events.ChatMessage
import java.lang.reflect.Proxy
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Examine's exchange guide price and native server price deduplication. */
class ExamineTest {

	private fun plain(line: String?): String? = line?.let { ClientFeatures.plainText(it) }
	private var now: Long = 0L
	private val emitted = ArrayList<String>()
	private val client = Proxy.newProxyInstance(ClientApi::class.java.classLoader, arrayOf(ClientApi::class.java)) { _, method, args ->
		when (method.name) {
			"itemName" -> "Rune scimitar"
			"itemPrice" -> 15_000
			"itemHaPrice" -> error("Examine must not query the alchemy price")
			"addChatLine" -> { emitted.add(args[2] as String); null }
			else -> null
		}
	} as ClientApi

	@BeforeTest
	fun fresh() {
		Examine.stop()
		Examine.clock = { now }
	}

	@AfterTest
	fun tidy() {
		Examine.stop()
		Examine.clock = { lang.currentTimeMillis() }
	}

	@Test
	fun oneItem() {
		assertEquals("Price of Rune scimitar: GE average 15,000", plain(Examine.priceLine("Rune scimitar", 1, 15000, 1333)))
	}

	@Test
	fun aStackSaysEach() {
		assertEquals("Price of 1,000 x Feather: GE average 3,000 (3 ea)", plain(Examine.priceLine("Feather", 1000, 3, 314)))
	}

	@Test
	fun actualStackValueMayExceedMaxCash() {
		assertEquals("Price of 200,000,000 x Spirit shards: GE average 5,000,000,000 (25 ea)", plain(Examine.priceLine("Spirit shards", 200_000_000, 25, 12183)))
	}

	@Test
	fun coinsAndPricelessItemsGetNone() {
		assertNull(Examine.priceLine("Coins", 100, 1, Examine.COINS))
		assertNull(Examine.priceLine("Pot", 1, -1, 1931))
		assertNull(Examine.priceLine("Unexchangeable item", 1, 0, 200))
	}

	@Test
	fun nativePriceIsAuthoritativeAndNotDuplicated() {
		Examine.pendingItem = 1333
		Examine.pendingQuantity = 1
		Examine.pendingAt = now
		Examine.chat(client, ChatMessage(Examine.ITEM_EXAMINE, null, "A vicious sword.", null))
		Examine.flush(client)
		assertEquals(0, emitted.size, "wait for the server")
		now = 200
		Examine.chat(client, ChatMessage(Examine.ITEM_EXAMINE, null, "<col=ffff00>GE guide price: 17,000 GP", null))
		now = 1000
		Examine.flush(client)
		assertNull(Examine.queued)
		assertEquals(0, emitted.size)
	}

	@Test
	fun optionalClientPriceStillWorksWithOlderServers() {
		Examine.pendingItem = 1333
		Examine.pendingQuantity = 2
		Examine.pendingAt = now
		Examine.chat(client, ChatMessage(Examine.ITEM_EXAMINE, null, "A vicious sword.", null))
		now = 1000
		Examine.flush(client)
		assertEquals(listOf("Price of 2 x Rune scimitar: GE average 30,000 (15,000 ea)"), emitted.map { plain(it) })
	}

	@Test
	fun thousandsAreParted() {
		assertEquals("2,147,483,647", Examine.formatNumber(Int.MAX_VALUE.toLong()))
		assertEquals("999", Examine.formatNumber(999))
		assertEquals("-1,000", Examine.formatNumber(-1000))
	}
}
