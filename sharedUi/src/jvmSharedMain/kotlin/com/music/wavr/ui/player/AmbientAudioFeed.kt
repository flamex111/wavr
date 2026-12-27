package com.music.wavr.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import com.music.wavr.data.settings.AmbientLightMode
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

/**
 * Lock-free bridge between the in-app audio DSP chain and the ambient lighting
 * UI. The audio thread writes packed IEEE-754 float bits with zero allocation
 * and zero locking; the UI samples only while visible and playing.
 *
 * When no PCM tap is feeding samples (for example, Cast, USB bit-perfect
 * bypass, or desktop preview), [rememberAmbientPulse] falls back seamlessly to
 * a soft organic pulse so the lighting always feels alive while playing.
 */
object AmbientAudioFeed {
    private val bassBits = AtomicInteger(0f.toRawBits())
    private val energyBits = AtomicInteger(0f.toRawBits())
    private val lastSampleNanos = AtomicLong(0L)

    /** Toggle checked by the read-only audio tap so idle users pay zero cost. */
    @Volatile
    var meteringEnabled: Boolean = false

    fun publish(bass: Float, energy: Float, nowNanos: Long = System.nanoTime()) {
        bassBits.set(bass.coerceIn(0f, 1f).toRawBits())
        energyBits.set(energy.coerceIn(0f, 1f).toRawBits())
        lastSampleNanos.set(nowNanos)
    }

    fun bassLevel(): Float = Float.fromBits(bassBits.get()).coerceIn(0f, 1f)

    fun energyLevel(): Float = Float.fromBits(energyBits.get()).coerceIn(0f, 1f)

    fun isFresh(nowNanos: Long = System.nanoTime()): Boolean {
        val last = lastSampleNanos.get()
        return last > 0L && (nowNanos - last) < FRESH_WINDOW_NANOS
    }

    fun reset() {
        bassBits.set(0f.toRawBits())
        energyBits.set(0f.toRawBits())
        lastSampleNanos.set(0L)
    }

    private const val FRESH_WINDOW_NANOS = 450_000_000L
}

/**
 * Pure helper computing a smooth rhythmic fallback pulse in `0..1` from elapsed
 * seconds when real-time PCM samples are unavailable.
 */
internal fun rhythmicFallbackPulse(elapsedSeconds: Double, bpm: Double = 112.0): Float {
    val beatPhase = (elapsedSeconds * bpm / 60.0) % 1.0
    val kick = (1.0 - beatPhase).pow(3.6)
    val swell = 0.5 + 0.5 * sin(elapsedSeconds * 2.0 * PI * 0.22)
    return (0.18 + 0.62 * kick + 0.20 * swell).coerceIn(0.0, 1.0).toFloat()
}

/**
 * Drives a smoothed `0..1` pulse value at display frame rate only while the
 * ambient lighting layer is enabled and visible.
 */
@Composable
fun rememberAmbientPulse(
    enabled: Boolean,
    isPlaying: Boolean,
    mode: AmbientLightMode,
    reduceMotion: Boolean,
): State<Float> {
    val pulse = remember { mutableFloatStateOf(0.28f) }

    LaunchedEffect(enabled, isPlaying, mode, reduceMotion) {
        if (!enabled) {
            AmbientAudioFeed.meteringEnabled = false
            pulse.floatValue = 0f
            return@LaunchedEffect
        }
        AmbientAudioFeed.meteringEnabled = mode == AmbientLightMode.BEAT_SYNC && !reduceMotion && isPlaying
        if (reduceMotion || mode == AmbientLightMode.STATIC || !isPlaying) {
            pulse.floatValue = if (isPlaying) 0.42f else 0.18f
            return@LaunchedEffect
        }

        val startNanos = System.nanoTime()
        var smoothed = pulse.floatValue
        var lastNanos = startNanos
        try {
            while (true) {
                val frameNanos = withFrameNanos { it }
                val dt = ((frameNanos - lastNanos).coerceIn(1_000_000L, 100_000_000L)) / 1_000_000_000f
                lastNanos = frameNanos
                val elapsedSec = (frameNanos - startNanos) / 1_000_000_000.0

                val target = when (mode) {
                    AmbientLightMode.BEAT_SYNC -> {
                        if (AmbientAudioFeed.isFresh(frameNanos)) {
                            val raw = AmbientAudioFeed.bassLevel() * 0.72f + AmbientAudioFeed.energyLevel() * 0.28f
                            (0.12f + raw * 1.15f).coerceIn(0.12f, 1f)
                        } else {
                            rhythmicFallbackPulse(elapsedSec)
                        }
                    }
                    AmbientLightMode.BREATHING -> {
                        (0.30 + 0.42 * (0.5 + 0.5 * sin(elapsedSec * 2.0 * PI * 0.18))).toFloat()
                    }
                    AmbientLightMode.STATIC -> 0.42f
                }

                // Fast attack so beats snap clearly; gentle release so light glides.
                val speed = if (target > smoothed) 18f else 4.2f
                val k = (1f - kotlin.math.exp(-speed * dt)).coerceIn(0f, 1f)
                smoothed += (target - smoothed) * k
                pulse.floatValue = smoothed
            }
        } finally {
            AmbientAudioFeed.meteringEnabled = false
        }
    }

    return pulse
}
