package com.music.bitchord.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.playback.PlaybackPosition

/**
 * [LyricsPanel] for a screen in another module — the Android TV app's — that
 * only holds a [PlaybackPosition]: builds the lyric playhead from it, so the
 * internal playhead type never has to leave this module.
 */
@Composable
fun SyncedLyricsPanel(
    lines: List<LyricLine>,
    trackKey: String,
    position: PlaybackPosition,
    looking: Boolean,
    isPlaying: Boolean,
    onSeekToLine: (Long) -> Unit,
    /** See [LyricsPanel]'s own: the sung line held mid-panel, not at its top. */
    centerFocus: Boolean = false,
    /** What the words are set in; unsung lines are this ink at reduced alpha. */
    ink: Color = Color.White,
    /**
     * Playing item's clock -> the catalogue clock the lines are timed
     * against, after a convert-to-video. Identity for a directly-started
     * track. [lyricTransformKey] changes when the transform does (a late
     * alignment measurement landing), so the lyric clock jumps with it.
     */
    lyricPositionTransform: (Long) -> Long = { it },
    lyricTransformKey: Any? = null,
    modifier: Modifier = Modifier,
) {
    CompositionLocalProvider(LocalLyricInk provides ink) {
    LyricsPanel(
        lines = lines,
        trackKey = trackKey,
        playhead = rememberLyricPlayhead(position, lyricPositionTransform, lyricTransformKey),
        looking = looking,
        isPlaying = isPlaying,
        onSeekToLine = onSeekToLine,
        controlsOpen = true,
        onRevealControls = {},
        onHideControls = {},
        centerFocus = centerFocus,
        modifier = modifier,
    )
    }
}
