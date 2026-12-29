package com.jagex.game.runetek5

import com.jagex.game.runetek5.cache.node.impl.VariableRateSoundPacket
import com.jagex.game.runetek5.sound.Sound
import com.jagex.game.runetek5.sound.SoundType
import com.jagex.game.runetek5.sound.jagtheora.AreaSoundStream
import com.jagex.game.runetek5.sound.jagtheora.PcmStreamMixer
import com.jagex.game.runetek5.sound.player.area.AmbientSound
import com.jagex.game.runetek5.sound.player.area.AreaSoundPlayer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class VoiceResetTest {

    @Test
    fun stopsActiveAndQueuedSpeechWithoutChangingEffects() {
        val originalCache = AreaSoundPlayer.AREA_SOUND_CACHE
        val originalSize = AreaSoundPlayer.AREA_SOUND_CACHE_SIZE
        val originalMixer = AmbientSound.gameSounds
        val mixer = PcmStreamMixer()
        try {
            AreaSoundPlayer.AREA_SOUND_CACHE = arrayOfNulls(50)
            AreaSoundPlayer.AREA_SOUND_CACHE_SIZE = 0
            AmbientSound.gameSounds = mixer

            fun sound(type: Int, id: Int) = Sound(type.toByte(), id, 1, 0, 255, 0, 256, null)
            fun add(sound: Sound) {
                AreaSoundPlayer.AREA_SOUND_CACHE[AreaSoundPlayer.AREA_SOUND_CACHE_SIZE++] = sound
            }
            fun stream() = AreaSoundStream(VariableRateSoundPacket(22050, ByteArray(32), 0, 32), 256, 64, 8192)

            val activeVoice = sound(SoundType.VORBIS_VOICE_OVER, 1)
            val voiceStream = stream()
            activeVoice.aClass2_Sub8_Sub5_1 = voiceStream
            mixer.addSubStream(voiceStream)
            val effect = sound(SoundType.SYNTH, 2)
            val effectStream = stream()
            effect.aClass2_Sub8_Sub5_1 = effectStream
            mixer.addSubStream(effectStream)
            val queuedVoice = sound(SoundType.VORBIS_VOICE_OVER, 3)
            val queuedEffect = sound(SoundType.VORBIS, 4)
            add(activeVoice)
            add(effect)
            add(queuedVoice)
            add(queuedEffect)

            SoundManager.resetSounds()
            assertFalse(voiceStream.isLinked())
            assertTrue(effectStream.isLinked())
            assertEquals(2, AreaSoundPlayer.AREA_SOUND_CACHE_SIZE)
            assertSame(effect, AreaSoundPlayer.AREA_SOUND_CACHE[0])
            assertSame(queuedEffect, AreaSoundPlayer.AREA_SOUND_CACHE[1])
            assertNull(AreaSoundPlayer.AREA_SOUND_CACHE[2])
            assertNull(AreaSoundPlayer.AREA_SOUND_CACHE[3])

            // Rapid continue presses must not accumulate stale queue entries.
            repeat(100) {
                add(sound(SoundType.VORBIS_VOICE_OVER, 100 + it))
                SoundManager.resetSounds()
                assertEquals(2, AreaSoundPlayer.AREA_SOUND_CACHE_SIZE)
                assertNull(AreaSoundPlayer.AREA_SOUND_CACHE[2])
            }
            assertTrue(effectStream.isLinked())
        } finally {
            AreaSoundPlayer.AREA_SOUND_CACHE = originalCache
            AreaSoundPlayer.AREA_SOUND_CACHE_SIZE = originalSize
            AmbientSound.gameSounds = originalMixer
        }
    }
}
