package com.jagex.game.runetek5.plugin

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Price feeds must belong to the game being played, not to a different server. */
class ItemPriceSourceTest {
	@Test
	fun officialAndCustomDesktopGameHostsHaveTheirOwnEndpoint() {
		assertEquals(ItemPrices.DEFAULT_URL, ItemPrices.gameHostUrl("play.2011.rs"))
		assertEquals("http://192.168.0.9:8080/items/prices.json", ItemPrices.gameHostUrl("192.168.0.9"))
		assertEquals("http://example.net:8080/items/prices.json", ItemPrices.gameHostUrl("example.net"))
		assertEquals("http://[::1]:8080/items/prices.json", ItemPrices.gameHostUrl("[::1]"))
		assertNull(ItemPrices.gameHostUrl("example.net/other"))
		assertNull(ItemPrices.gameHostUrl(null))
	}

	@Test
	fun browserUsesTheHostingWebsite() {
		assertEquals("https://private.example.net/items/prices.json", ItemPrices.browserUrl("https://private.example.net"))
		assertEquals("http://localhost:8080/items/prices.json", ItemPrices.browserUrl("http://localhost:8080"))
		assertNull(ItemPrices.browserUrl("null"))
	}

	@Test
	fun legacyAndForeignCachesAreNotTrusted() {
		val correct = "http://private.example.net:8080/items/prices.json"
		val text = "{\"12183\":25,\"4151\":123456}"
		val document = ItemPrices.cacheDocument(correct, text)
		assertEquals<Map<Int, Int>?>(mapOf(12183 to 25, 4151 to 123456), ItemPrices.readCachedPrices(correct, document))
		assertNull(ItemPrices.readCachedPrices(ItemPrices.DEFAULT_URL, document))
		assertNull(ItemPrices.readCachedPrices(correct, text))
	}

	@Test
	fun explicitOverrideWinsAndTestsDoNotFetchWithoutIt() {
		val previousPrices = System.getProperty("client.prices")
		val previousTest = System.getProperty("client.test")
		try {
			System.setProperty("client.test", "unit")
			System.clearProperty("client.prices")
			assertNull(ItemPrices.url())
			System.setProperty("client.prices", "none")
			assertNull(ItemPrices.url())
			System.setProperty("client.prices", "https://own.example/items/prices.json")
			assertEquals("https://own.example/items/prices.json", ItemPrices.url())
		} finally {
			if (previousPrices == null) System.clearProperty("client.prices") else System.setProperty("client.prices", previousPrices)
			if (previousTest == null) System.clearProperty("client.test") else System.setProperty("client.test", previousTest)
		}
	}
}
