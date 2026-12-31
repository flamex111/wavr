package com.music.wavr.data.spotify

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * The last Spotify playlist list this device drew, kept across process
 * life (1.11.67) — the same first-paint shape as [HomeFeedStore].
 *
 * The Spotify screen used to start empty and wait on libraryV3; when
 * the launch burst had tripped Spotify's 429 gate that wait was the
 * whole 30-40s cooldown with a busy message over a blank list, even
 * though the same list had been on screen minutes earlier. Seeding
 * from here puts playlists up instantly and the refresh swaps in
 * place behind them.
 */
object SpotifyLibraryStore {

    private const val PREF = "wavr_spotify_library"
    private const val KEY = "playlists_json"
    private fun owner() = HomeFeedStore.scope(com.music.wavr.data.settings.AppSettings.spotifySpdcToken.value)

    fun load(context: Context): List<SpotifyPlaylist> {
        val raw = context.applicationContext
            .getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .takeIf { it.getString("owner", null) == owner() }?.getString(KEY, null) ?: return emptyList()
        return runCatching {
            val items = JSONArray(raw)
            (0 until items.length()).mapNotNull { i ->
                val item = items.optJSONObject(i) ?: return@mapNotNull null
                val id = item.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val name = item.optString("name").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                SpotifyPlaylist(
                    id = id,
                    name = name,
                    owner = item.optString("owner").takeIf { it.isNotBlank() },
                    imageUrl = item.optString("image").takeIf { it.isNotBlank() },
                )
            }
        }.getOrDefault(emptyList())
    }

    fun save(context: Context, playlists: List<SpotifyPlaylist>) {
        if (playlists.isEmpty()) return
        runCatching {
            val out = JSONArray()
            playlists.forEach { playlist ->
                out.put(JSONObject().apply {
                    put("id", playlist.id)
                    put("name", playlist.name)
                    put("owner", playlist.owner.orEmpty())
                    put("image", playlist.imageUrl.orEmpty())
                })
            }
            context.applicationContext
                .getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .edit().putString("owner", owner()).putString(KEY, out.toString()).apply()
        }
    }
}
