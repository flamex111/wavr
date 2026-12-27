package com.music.wavr.ui.player

import androidx.compose.ui.graphics.Color
import com.music.wavr.data.settings.AmbientColorMode
import com.music.wavr.data.settings.AmbientLightMode
import com.music.wavr.data.settings.LyricColorMode
import com.music.wavr.data.settings.LyricPosition
import com.music.wavr.data.settings.LyricStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AmbientAndLyricStyleTest {

    @Test
    fun classicRemainsFirstDefaultStyle() {
        assertEquals(LyricStyle.CLASSIC, LyricStyle.entries.first())
        assertTrue(LyricStyle.entries.size >= 8)
        assertTrue(LyricPosition.entries.contains(LyricPosition.CENTER))
        assertTrue(LyricColorMode.entries.contains(LyricColorMode.ALBUM))
        assertTrue(AmbientLightMode.entries.contains(AmbientLightMode.BEAT_SYNC))
        assertTrue(AmbientColorMode.entries.contains(AmbientColorMode.DUAL))
    }

    @Test
    fun ambientAudioFeedPublishesAndResets() {
        AmbientAudioFeed.reset()
        assertFalse(AmbientAudioFeed.isFresh())
        AmbientAudioFeed.publish(bass = 0.75f, energy = 0.42f, nowNanos = 1_000_000_000L)
        assertTrue(AmbientAudioFeed.isFresh(nowNanos = 1_100_000_000L))
        assertEquals(0.75f, AmbientAudioFeed.bassLevel(), 0.001f)
        assertEquals(0.42f, AmbientAudioFeed.energyLevel(), 0.001f)
        AmbientAudioFeed.publish(bass = 2.0f, energy = -1.0f, nowNanos = 1_200_000_000L)
        assertEquals(1.0f, AmbientAudioFeed.bassLevel(), 0.001f)
        assertEquals(0.0f, AmbientAudioFeed.energyLevel(), 0.001f)
        AmbientAudioFeed.reset()
        assertFalse(AmbientAudioFeed.isFresh(nowNanos = 1_200_000_000L))
    }

    @Test
    fun rhythmicFallbackPulseStaysBounded() {
        for (step in 0..40) {
            val value = rhythmicFallbackPulse(step * 0.13)
            assertTrue(value in 0f..1f, "Pulse out of range: $value")
        }
    }

    @Test
    fun resolveAmbientColorPairHonorsSingleAndDualModes() {
        val red = Color(0xFFE03040)
        val blue = Color(0xFF3060E0)
        val (singleA, singleB) = resolveAmbientColorPair(listOf(red, blue), AmbientColorMode.SINGLE)
        assertEquals(singleA, singleB)
        val (dualA, dualB) = resolveAmbientColorPair(listOf(red, blue), AmbientColorMode.DUAL)
        assertTrue(dualA != dualB)
        val (fallbackA, fallbackB) = resolveAmbientColorPair(emptyList(), AmbientColorMode.DUAL)
        assertTrue(fallbackA.alpha == 1f && fallbackB.alpha == 1f)
    }
}
