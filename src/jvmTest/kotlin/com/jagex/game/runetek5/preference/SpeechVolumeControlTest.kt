package com.jagex.game.runetek5.preference

import kotlin.test.Test
import kotlin.test.assertEquals

class SpeechVolumeControlTest {

	@Test
	fun stockEffectSliderRestoresMutedSpeechAndFollowsMute() {
		val effects = VolumeOption(74, null)
		val speech = VolumeOption(0, null)
		val ambient = VolumeOption(54, null)
		val music = VolumeOption(115, null)

		setEffectsAndSpeechVolume(effects, speech, 74)
		assertEquals(74, effects.getValue())
		assertEquals(74, speech.getValue())
		setEffectsAndSpeechVolume(effects, speech, 0)
		assertEquals(0, effects.getValue())
		assertEquals(0, speech.getValue())
		setEffectsAndSpeechVolume(effects, speech, 127)
		assertEquals(127, effects.getValue())
		assertEquals(127, speech.getValue())
		assertEquals(54, ambient.getValue())
		assertEquals(115, music.getValue())
	}

	@Test
	fun nativeEffectVolumeRangeRemainsBounded() {
		val effects = VolumeOption(0, null)
		val speech = VolumeOption(0, null)
		setEffectsAndSpeechVolume(effects, speech, -1)
		assertEquals(0, effects.getValue())
		assertEquals(0, speech.getValue())
		setEffectsAndSpeechVolume(effects, speech, 255)
		assertEquals(127, effects.getValue())
		assertEquals(127, speech.getValue())
	}
}

