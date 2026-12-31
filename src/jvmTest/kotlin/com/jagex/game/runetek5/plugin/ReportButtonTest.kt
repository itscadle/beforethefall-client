package com.jagex.game.runetek5.plugin

import com.jagex.game.runetek5.client.features.ReportButton
import com.jagex.game.runetek5.plugin.api.ClientApi
import com.jagex.game.runetek5.plugin.api.GameState
import com.jagex.game.runetek5.plugin.api.PluginContext
import com.jagex.game.runetek5.plugin.api.Widget
import com.jagex.game.runetek5.plugin.api.events.EventBus
import com.jagex.game.runetek5.plugin.api.events.EventListener
import com.jagex.game.runetek5.plugin.api.events.EventType
import com.jagex.game.runetek5.plugin.api.events.Events
import com.jagex.game.runetek5.plugin.api.events.SettingChanged
import java.lang.reflect.Proxy
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** Not part of the original client: Report Button's formats (ReportButton). */
class ReportButtonTest {

	@AfterTest
	fun tidy() {
		ReportButton.twentyFourHour = false
	}

	@Test
	fun twelveHourTimeIsRuneLitesMediumStyle() {
		assertEquals("3:04:05 PM", ReportButton.format(15, 4, 5))
		assertEquals("12:00:00 AM", ReportButton.format(0, 0, 0))
		assertEquals("12:30:00 PM", ReportButton.format(12, 30, 0))
	}

	@Test
	fun twentyFourHourTimeIsPadded() {
		ReportButton.twentyFourHour = true
		assertEquals("09:04:05", ReportButton.format(9, 4, 5))
	}

	@Test
	fun theLoginTimerAndIdleTimeCount() {
		assertEquals("01:02:03", ReportButton.duration(3723L))
		assertEquals("02:05", ReportButton.idle(125L))
	}

	@Test
	fun theDateIsMonthDayYearInUtcHere() {
		// 2026-10-22 12:00 UTC: the local zone may move the day, never the format
		val date: String = ReportButton.date(1792670400000L)
		assertEquals(true, Regex("[A-Z][a-z]{2}\\. [0-9]{2}, 2026").matches(date))
	}

	@Test
	fun freshSettingsLeaveTheOriginalReportAbuseLabelAndDefaultUnchecked() {
		inTempHome {
			val fixture = Fixture(PluginConfigImpl(ReportButton.DESCRIPTOR.id))
			ReportButton.start(fixture.context)
			try {
				val toggle = fixture.schema.entries.single { it.key == "enabled" }
				assertEquals(0, toggle.defaultInt)
				assertFalse(ReportButton.enabled)
				ReportButton.tick(fixture.client)
				assertEquals(ReportButton.REPORT_ABUSE, fixture.buttonText)
			} finally {
				ReportButton.stop()
			}
		}
	}

	@Test
	fun anExplicitPreferenceIsHonouredAndTurningOffRestoresTheLabel() {
		inTempHome {
			val config = PluginConfigImpl(ReportButton.DESCRIPTOR.id)
			config.setBoolean("enabled", true)
			assertTrue(config.save())
			val fixture = Fixture(PluginConfigImpl(ReportButton.DESCRIPTOR.id))
			ReportButton.start(fixture.context)
			try {
				assertTrue(ReportButton.enabled)
				ReportButton.tick(fixture.client)
				assertNotEquals(ReportButton.REPORT_ABUSE, fixture.buttonText)
				fixture.config.setBoolean("enabled", false)
				assertTrue(fixture.config.save())
				fixture.settingListener!!.on(SettingChanged(ReportButton.DESCRIPTOR.id, "enabled"))
				assertFalse(ReportButton.enabled)
				assertEquals(ReportButton.REPORT_ABUSE, fixture.buttonText)
				ReportButton.tick(fixture.client)
				assertEquals(ReportButton.REPORT_ABUSE, fixture.buttonText)
			} finally {
				ReportButton.stop()
			}
			ReportButton.readSettings(PluginConfigImpl(ReportButton.DESCRIPTOR.id))
			assertFalse(ReportButton.enabled)
		}
	}

	private fun inTempHome(block: () -> Unit) {
		val home = Files.createTempDirectory("634-report-button").toFile()
		val previous = PluginPaths.homeOverride
		PluginPaths.homeOverride = home.path
		try {
			block()
		} finally {
			PluginPaths.homeOverride = previous
			home.deleteRecursively()
		}
	}

	private class Fixture(val config: PluginConfigImpl) {
		val schema = PluginSchemaImpl()
		var buttonText: String? = ReportButton.REPORT_ABUSE
		var settingListener: EventListener<SettingChanged>? = null

		private val widget = Proxy.newProxyInstance(Widget::class.java.classLoader, arrayOf(Widget::class.java)) { _, method, args ->
			when (method.name) {
				"text" -> buttonText
				"setText" -> {
					buttonText = args!![0] as String?
					null
				}
				else -> error("Unexpected widget call: ${method.name}")
			}
		} as Widget

		val client = Proxy.newProxyInstance(ClientApi::class.java.classLoader, arrayOf(ClientApi::class.java)) { _, method, args ->
			when (method.name) {
				"gameState" -> GameState.LOGGED_IN
				"clientCycle", "mouseX", "mouseY" -> 0
				"widget" -> {
					assertEquals(ReportButton.INTERFACE, args!![0])
					assertEquals(ReportButton.TEXT, args[1])
					widget
				}
				else -> error("Unexpected client call: ${method.name}")
			}
		} as ClientApi

		private val bus = object : EventBus {
			@Suppress("UNCHECKED_CAST")
			override fun <E> subscribe(type: EventType<E>, listener: EventListener<E>) {
				if (type.id == Events.SETTING_CHANGED.id) {
					settingListener = listener as EventListener<SettingChanged>
				}
			}

			override fun <E> unsubscribe(type: EventType<E>, listener: EventListener<E>) = Unit
		}

		val context = Proxy.newProxyInstance(PluginContext::class.java.classLoader, arrayOf(PluginContext::class.java)) { _, method, _ ->
			when (method.name) {
				"settings" -> schema
				"config" -> config
				"client" -> client
				"events" -> bus
				"registerCommand" -> true
				else -> error("Unexpected context call: ${method.name}")
			}
		} as PluginContext
	}

}
