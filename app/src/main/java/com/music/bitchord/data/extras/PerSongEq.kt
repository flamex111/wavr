package com.music.bitchord.data.extras

import android.content.Context
import android.content.SharedPreferences
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.playback.EqualizerPreset
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * A saved equalizer *preset* per song (Looper-style; preset only, no
 * per-song band curve). When a song with a saved preset becomes current,
 * that preset is applied once; songs without one leave the equalizer
 * exactly as it is, so the default behaviour is unchanged.
 */
object PerSongEq {
    private var prefs: SharedPreferences? = null
    private val _saved = MutableStateFlow<Map<String, String>>(emptyMap())
    val saved: StateFlow<Map<String, String>> = _saved.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        prefs = context.getSharedPreferences("wavr_per_song_eq", Context.MODE_PRIVATE)
        _saved.value = prefs?.all?.mapNotNull { (k, v) -> (v as? String)?.let { k to it } }
            ?.toMap() ?: emptyMap()
    }

    fun presetFor(song: Song): EqualizerPreset? =
        _saved.value[BlockedSongs.keyOf(song)]
            ?.let { name -> EqualizerPreset.entries.firstOrNull { it.name == name } }
            ?.takeUnless { it == EqualizerPreset.CUSTOM }

    /** Saves [preset] for [song], or clears it when null/CUSTOM. Applies at once. */
    fun save(song: Song, preset: EqualizerPreset?) {
        val key = BlockedSongs.keyOf(song)
        if (preset == null || preset == EqualizerPreset.CUSTOM) {
            _saved.value = _saved.value - key
            prefs?.edit()?.remove(key)?.apply()
        } else {
            _saved.value = _saved.value + (key to preset.name)
            prefs?.edit()?.putString(key, preset.name)?.apply()
            AppSettings.setEqualizerPreset(preset)
        }
    }

    /** Called when the current track changes; no saved preset = no change. */
    fun applyFor(song: Song?) {
        val preset = song?.let { presetFor(it) } ?: return
        if (AppSettings.equalizerPreset.value != preset) {
            AppSettings.setEqualizerPreset(preset)
        }
    }
}
