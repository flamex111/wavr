package com.music.wavr.ui.components

import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf

/**
 * In-memory reactive mirror of custom cover photo paths saved on disk for
 * Library cards (playlists / albums / Liked Songs). Android persists the URI/file
 * path into SharedPreferences on launch and updates this map immediately on
 * pick or reset so every ShelfCard updates without waiting for a reload.
 */
object CustomCovers {
    private val _overrides = mutableStateOf<Map<String, String>>(emptyMap())
    val overrides: State<Map<String, String>> = _overrides

    fun replaceAll(map: Map<String, String>) {
        _overrides.value = map
    }

    fun set(key: String, path: String?) {
        val current = _overrides.value.toMutableMap()
        if (path.isNullOrBlank()) current.remove(key) else current[key] = path
        _overrides.value = current
    }

    fun get(key: String?): String? = key?.let { _overrides.value[it] }
}
