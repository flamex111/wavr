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
}
