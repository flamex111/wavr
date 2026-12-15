package com.music.bitchord.playback

import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.model.VersionTimeMap
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * How the playing item's clock relates to the catalogue recording its lyrics
 * are timed against.
 *
 * Converting an audio track to its music video keeps the catalogue lyrics
 * (they are the synced ones; a fresh lookup against the video often finds
 * none, or finds lines timed to some other cut), but the video's clock is
 * not the catalogue clock: an intro, a skit, or an edited bridge shifts the
 * singing by exactly the offset the version swap aligned on. Reading lyric
 * lines off the raw video position therefore runs them ahead by the intro.
 * This carries that same alignment — the official time map when YouTube
 * paired the versions, otherwise the measured offset — to every lyric
 * surface, so the line shown is the line being sung.
 *
 * [offsetMs] is target minus source: the singing moment that sits at
 * catalogue time `t` sits at `t + offsetMs` in the video. It is null while
 * a measurement is still running after a fast swap; the service fills it in
 * when the measurement lands, and the surfaces pick the correction up from
 * the flow without any further swap.
 */
data class LyricTiming(
    /** The item now playing (the video after a convert). */
    val videoId: String,
    /** The catalogue recording the lyric lines are timed against. */
    val sourceId: String,
    val offsetMs: Long? = null,
    /**
     * Duration-diff estimate used only until a real measurement
     * lands (Tu Chahiye: measurement pending/rejected left
     * transformDelta=0 and lyrics a whole intro out). Lyric-clock
     * only: never used to seek audio, never cached as measured,
     * and a measured offset always replaces it.
     */
    val provisionalOffsetMs: Long? = null,
    /** Official source→target map, when the pair came from YouTube. */
    val forwardMap: VersionTimeMap? = null,
) {
    private val inverseMap: VersionTimeMap? by lazy { forwardMap?.inverted() }

    /** Catalogue-clock position for a raw position in the playing item. */
    fun lyricPositionMs(positionMs: Long): Long =
        inverseMap?.map(positionMs)
            ?: (offsetMs ?: provisionalOffsetMs)?.let { (positionMs - it).coerceAtLeast(0L) }
            ?: positionMs

    /** Playing-item position for a catalogue-clock lyric time (seek-to-line). */
    fun seekPositionMs(lyricMs: Long): Long =
        forwardMap?.map(lyricMs)
            ?: (offsetMs ?: provisionalOffsetMs)?.let { (lyricMs + it).coerceAtLeast(0L) }
            ?: lyricMs
}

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

    /**
     * The current item's lyric-clock transform after a version convert, or
     * null when the playing item is the catalogue recording itself (or was
     * started directly, so its lyrics are timed against its own clock).
     * Published by the playback service at the swap and corrected in place
     * when a late alignment measurement lands.
     */
    val timing = MutableStateFlow<LyricTiming?>(null)
}
