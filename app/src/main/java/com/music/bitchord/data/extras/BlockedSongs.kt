package com.music.bitchord.data.extras

import android.content.Context
import android.content.SharedPreferences
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Muted/blocked songs (Songsta-style): a blocked song is skipped when a
 * queue is built around an explicit tap and never arrives through
 * AutoPlay/radio, but tapping it directly still plays it — the listener's
 * explicit choice always wins. Empty by default, so nothing changes until
 * a song is blocked from its menu.
 */
object BlockedSongs {
    private var prefs: SharedPreferences? = null
    private val _blocked = MutableStateFlow<Set<String>>(emptySet())
    val blocked: StateFlow<Set<String>> = _blocked.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        prefs = context.getSharedPreferences("wavr_blocked_songs", Context.MODE_PRIVATE)
        _blocked.value = prefs?.getStringSet(KEY, emptySet())?.toSet() ?: emptySet()
    }

    /** Stable identity: a device file by its URI, everything else by video id. */
    fun keyOf(song: Song): String = song.localUri?.takeIf { it.isNotBlank() } ?: song.videoId

    fun isBlocked(song: Song): Boolean = keyOf(song) in _blocked.value

    fun toggle(song: Song): Boolean {
        val key = keyOf(song)
        val nowBlocked = key !in _blocked.value
        _blocked.value = if (nowBlocked) _blocked.value + key else _blocked.value - key
        prefs?.edit()?.putStringSet(KEY, _blocked.value)?.apply()
        return nowBlocked
    }

    /**
     * [songs] without blocked entries, except the entry at [keepIndex] —
     * the one the listener just tapped. Returns the filtered list and the
     * kept entry's new index.
     */
    fun withoutBlocked(songs: List<Song>, keepIndex: Int): Pair<List<Song>, Int> {
        if (_blocked.value.isEmpty() || songs.isEmpty()) return songs to keepIndex
        val safeKeep = keepIndex.coerceIn(songs.indices)
        val kept = ArrayList<Song>(songs.size)
        var newIndex = 0
        songs.forEachIndexed { index, song ->
            if (index == safeKeep || !isBlocked(song)) {
                if (index == safeKeep) newIndex = kept.size
                kept += song
            }
        }
        return kept to newIndex
    }

    fun filterAutoplay(songs: List<Song>): List<Song> =
        if (_blocked.value.isEmpty()) songs else songs.filterNot { isBlocked(it) }

    private const val KEY = "blocked_keys"
}
