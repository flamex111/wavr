package com.music.wavr.data.extras

import android.content.Context
import android.content.SharedPreferences
import com.music.wavr.data.model.Song
import com.music.wavr.data.model.spotifyTrackId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Never Play: a blocked song is skipped when a queue is built around an
 * explicit tap and never arrives through AutoPlay/radio, but tapping it
 * directly still plays it — the listener's explicit choice always wins.
 * Empty by default, so nothing changes until a song is blocked from its
 * menu ("Never play this song") or managed in Extensions.
 *
 * Identity is a set of keys, not one: the same recording arrives as an
 * unresolved Spotify row (`sp:<id>`), a resolved row (video id plus
 * [Song.spotifyId]) and sometimes its official-video twin, and a block
 * placed on one shape must hold on the others.
 */
object BlockedSongs {
    private var prefs: SharedPreferences? = null
    private val _blocked = MutableStateFlow<Set<String>>(emptySet())
    val blocked: StateFlow<Set<String>> = _blocked.asStateFlow()

    /** Title/artist per blocked key, for the Extensions list. Key -> (title, artist). */
    private val _blockedMeta = MutableStateFlow<Map<String, Pair<String, String>>>(emptyMap())
    val blockedMeta: StateFlow<Map<String, Pair<String, String>>> = _blockedMeta.asStateFlow()

    /**
     * The Never Play master switch (Extensions). On by default so blocks
     * placed before the switch existed keep working; off keeps the list
     * but skips nothing. Pushed in by AppSettings, which owns the pref.
     */
    @Volatile
    var enabled: Boolean = true
        private set

    fun setEnabled(value: Boolean) {
        enabled = value
    }

    fun init(context: Context) {
        if (prefs != null) return
        prefs = context.getSharedPreferences("wavr_blocked_songs", Context.MODE_PRIVATE)
        _blocked.value = prefs?.getStringSet(KEY, emptySet())?.toSet() ?: emptySet()
        _blockedMeta.value = prefs?.getStringSet(KEY_META, emptySet()).orEmpty()
            .mapNotNull { entry ->
                val parts = entry.split('\t')
                if (parts.size >= 3) parts[0] to (parts[1] to parts[2]) else null
            }
            .toMap()
    }

    /** Stable identity: a device file by its URI, everything else by video id. */
    fun keyOf(song: Song): String = song.localUri?.takeIf { it.isNotBlank() } ?: song.videoId

    /** Every identity this row can arrive under. See the class note. */
    fun keysOf(song: Song): Set<String> = buildSet {
        song.localUri?.takeIf { it.isNotBlank() }?.let(::add)
        if (song.videoId.isNotBlank()) add(song.videoId)
        song.spotifyTrackId?.takeIf { it.isNotBlank() }?.let { add("sp:$it") }
        song.pictureVideoId?.takeIf { it.isNotBlank() }?.let(::add)
    }

    fun isBlocked(song: Song): Boolean =
        enabled && keysOf(song).any { it in _blocked.value }

    /** Whether this song is on the list, whatever the master switch says. */
    fun isListed(song: Song): Boolean = keysOf(song).any { it in _blocked.value }

    fun toggle(song: Song): Boolean {
        val keys = keysOf(song)
        val nowBlocked = keys.none { it in _blocked.value }
        if (nowBlocked) {
            _blocked.value = _blocked.value + keys
            val meta = song.title.replace('\t', ' ') to song.artist.replace('\t', ' ')
            _blockedMeta.value = _blockedMeta.value + keys.associateWith { meta }
        } else {
            _blocked.value = _blocked.value - keys
            _blockedMeta.value = _blockedMeta.value - keys
        }
        persist()
        return nowBlocked
    }

    fun unblockAll() {
        if (_blocked.value.isEmpty()) return
        _blocked.value = emptySet()
        _blockedMeta.value = emptyMap()
        persist()
    }

    /**
     * One row per blocked song for the Extensions list: stored keys that
     * share a title/artist (the identity set of one song) collapse to one
     * row, and removing it removes every key behind it.
     */
    fun listedSongs(): List<ListedSong> {
        val byLabel = LinkedHashMap<Pair<String, String>, MutableList<String>>()
        for (key in _blocked.value) {
            val label = _blockedMeta.value[key] ?: (key to "")
            byLabel.getOrPut(label) { mutableListOf() } += key
        }
        return byLabel.entries
            .map { (label, keys) -> ListedSong(label.first, label.second, keys) }
            .sortedBy { it.title.lowercase() }
    }

    data class ListedSong(val title: String, val artist: String, val keys: List<String>)

    fun unblockListed(song: ListedSong) {
        _blocked.value = _blocked.value - song.keys.toSet()
        _blockedMeta.value = _blockedMeta.value - song.keys.toSet()
        persist()
    }

    private fun persist() {
        prefs?.edit()
            ?.putStringSet(KEY, _blocked.value)
            ?.putStringSet(
                KEY_META,
                _blockedMeta.value.entries
                    .map { (key, meta) -> "$key\t${meta.first}\t${meta.second}" }
                    .toSet(),
            )
            ?.apply()
    }

    /**
     * [songs] without blocked entries, except the entry at [keepIndex] —
     * the one the listener just tapped. Returns the filtered list and the
     * kept entry's new index.
     */
    fun withoutBlocked(songs: List<Song>, keepIndex: Int): Pair<List<Song>, Int> {
        if (!enabled || _blocked.value.isEmpty() || songs.isEmpty()) return songs to keepIndex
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
        if (!enabled || _blocked.value.isEmpty()) songs else songs.filterNot { isBlocked(it) }

    private const val KEY = "blocked_keys"
    private const val KEY_META = "blocked_meta"
}
