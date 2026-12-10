package com.music.wavr.desktop.storage

import com.music.bitchord.playback.smart.CrossmixLength
import com.music.bitchord.playback.smart.CrossmixStyle
import com.music.bitchord.ui.player.AutoMixArtworkPreferences
import java.io.File
import java.util.Properties
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Desktop listener choices added with the Echo feature set: the Monochrome
 * lossless source switch, Smart Crossmix style/length/DJ stunts, and the
 * art / mini-player art transition switches (both ON by default, matching
 * the phone). Persisted beside the other desktop data, same properties-file
 * pattern as [PlayerEnginePreference].
 *
 * Honest scope: desktop playback substitution for lossless sources and a
 * dual-deck crossfade engine do not exist yet (Tidal/Qobuz are verify-only
 * here too), so on desktop these switches persist the listener's choice and
 * drive the shared player UI's art gates; the audio paths land with those
 * engines. The phone honours all of them today.
 */
object DesktopEchoPreferences {
    private val file: File
        get() = File(DesktopPaths.dataDir, "echo-preferences.properties")

    private val props = Properties().apply {
        if (file.isFile) runCatching { file.inputStream().use(::load) }
    }

    private val _monochromeEnabled = MutableStateFlow(props.getProperty("monochrome") == "true")
    val monochromeEnabled: StateFlow<Boolean> = _monochromeEnabled.asStateFlow()

    private val _crossmixStyle = MutableStateFlow(
        runCatching { CrossmixStyle.valueOf(props.getProperty("crossmix_style") ?: "") }
            .getOrDefault(CrossmixStyle.AUTO),
    )
    val crossmixStyle: StateFlow<CrossmixStyle> = _crossmixStyle.asStateFlow()

    private val _crossmixLength = MutableStateFlow(
        runCatching { CrossmixLength.valueOf(props.getProperty("crossmix_length") ?: "") }
            .getOrDefault(CrossmixLength.MEDIUM),
    )
    val crossmixLength: StateFlow<CrossmixLength> = _crossmixLength.asStateFlow()

    private val _crossmixStunts = MutableStateFlow(props.getProperty("crossmix_stunts") != "false")
    val crossmixStunts: StateFlow<Boolean> = _crossmixStunts.asStateFlow()

    private val _artwork = MutableStateFlow(
        AutoMixArtworkPreferences(
            artTransition = props.getProperty("art_transition") != "false",
            miniPlayerTransition = props.getProperty("mini_art_transition") != "false",
        ),
    )
    val artwork: StateFlow<AutoMixArtworkPreferences> = _artwork.asStateFlow()

    // Full-screen (full-bleed) album art, ON by default as it was originally.
    private val _fullBleedArtwork = MutableStateFlow(props.getProperty("full_bleed_artwork") != "false")
    val fullBleedArtwork: StateFlow<Boolean> = _fullBleedArtwork.asStateFlow()

    // Animated (5-second looping artwork) vs Simple (still sleeve).
    // Was hardcoded ON in DesktopPlayerHost with no way to choose.
    private val _animatedArtwork = MutableStateFlow(props.getProperty("animated_artwork") != "false")
    val animatedArtwork: StateFlow<Boolean> = _animatedArtwork.asStateFlow()

    fun setAnimatedArtwork(value: Boolean) {
        _animatedArtwork.value = value
        save("animated_artwork", value.toString())
    }

    fun setFullBleedArtwork(value: Boolean) {
        _fullBleedArtwork.value = value
        save("full_bleed_artwork", value.toString())
    }

    fun setMonochromeEnabled(value: Boolean) {
        _monochromeEnabled.value = value
        save("monochrome", value.toString())
    }

    fun setCrossmixStyle(value: CrossmixStyle) {
        _crossmixStyle.value = value
        save("crossmix_style", value.name)
    }

    fun setCrossmixLength(value: CrossmixLength) {
        _crossmixLength.value = value
        save("crossmix_length", value.name)
    }

    fun setCrossmixStunts(value: Boolean) {
        _crossmixStunts.value = value
        save("crossmix_stunts", value.toString())
    }

    fun setArtTransition(value: Boolean) {
        _artwork.value = _artwork.value.copy(artTransition = value)
        save("art_transition", value.toString())
    }

    fun setMiniPlayerTransition(value: Boolean) {
        _artwork.value = _artwork.value.copy(miniPlayerTransition = value)
        save("mini_art_transition", value.toString())
    }

    private fun save(key: String, value: String) {
        props.setProperty(key, value)
        runCatching {
            file.parentFile?.mkdirs()
            file.outputStream().use { props.store(it, "wavr desktop echo preferences") }
        }
    }
}
