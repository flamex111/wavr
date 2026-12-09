package com.music.bitchord.playback

import com.music.bitchord.data.lyrics.LyricLine
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * The playing track's lyrics as the service fetched them, published for the
 * lock-screen player so it needs no lookup of its own. Null while there are none.
 *
 * Ported from Laya (github.com/impin2rex/Laya, GPL-3.0), trimmed to what wavr has.
 */
object ServiceLyrics {
    val lines = MutableStateFlow<List<LyricLine>?>(null)

    /**
     * Lyrics already found, by video id, so a lock screen that is re-created
     * (it is noHistory, and every screen-off/on cycle builds it again) shows the
     * lines at once instead of clearing them and racing the providers again.
     * Only non-empty results are kept: a miss is retried on the next open.
     */
    val cache = java.util.concurrent.ConcurrentHashMap<String, List<LyricLine>>()
}
