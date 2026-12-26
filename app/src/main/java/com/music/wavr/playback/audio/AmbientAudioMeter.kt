package com.music.wavr.playback.audio

import com.music.wavr.ui.player.AmbientAudioFeed
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * Read-only, zero-allocation PCM meter tapped at the end of [DspChain].
 *
 * Computes a simple single-pole low-pass (~140 Hz) bass RMS alongside overall
 * RMS energy and publishes them to [AmbientAudioFeed] using atomic float bits.
 * NEVER modifies [AudioBlock.samples], preserving byte-identical output for
 * bit-exact playback checks, and returns immediately when
 * [AmbientAudioFeed.meteringEnabled] is false.
 */
class AmbientAudioMeter {
    private var sampleRate = 48_000
    private var lowPassAlpha = 0.018f
    private var lowPassState = 0f

    fun configure(sampleRate: Int) {
        if (sampleRate <= 0) return
        this.sampleRate = sampleRate
        // First-order low-pass cutoff at ~140 Hz for kick/bass beat tracking.
        lowPassAlpha = (1.0 - exp(-2.0 * Math.PI * 140.0 / sampleRate)).toFloat().coerceIn(0.002f, 0.25f)
        lowPassState = 0f
    }

    fun observe(block: AudioBlock) {
        if (!AmbientAudioFeed.meteringEnabled) return
        val frames = block.frameCount
        val channels = block.channelCount
        if (frames <= 0 || channels <= 0) return

        val samples = block.samples
        val alpha = lowPassAlpha
        var lp = lowPassState
        var energySum = 0f
        var bassSum = 0f
        var count = 0

        // Stride by 2 frames on very large blocks to keep CPU usage tiny.
        val stride = if (frames > 2048) 2 else 1
        var frame = 0
        while (frame < frames) {
            val base = frame * channels
            val mono = if (channels >= 2) {
                0.5f * (samples[base] + samples[base + 1])
            } else {
                samples[base]
            }
            lp += alpha * (mono - lp)
            energySum += mono * mono
            bassSum += lp * lp
            count++
            frame += stride
        }
        lowPassState = lp

        if (count == 0) return
        val rmsEnergy = sqrt(energySum / count)
        val rmsBass = sqrt(bassSum / count)

        // Musical gain scaling so normal masters span roughly 0..1 cleanly.
        val normalizedEnergy = (rmsEnergy * 3.1f).coerceIn(0f, 1f)
        val normalizedBass = (rmsBass * 4.4f).coerceIn(0f, 1f)
        AmbientAudioFeed.publish(bass = normalizedBass, energy = normalizedEnergy)
    }

    fun reset() {
        lowPassState = 0f
        AmbientAudioFeed.reset()
    }
}
