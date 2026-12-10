package com.music.wavr.desktop.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.Song
import com.music.bitchord.playback.PlaybackPosition
import com.music.bitchord.ui.player.NowPlayingScreen
import com.music.bitchord.ui.player.RepeatModes
import com.music.wavr.desktop.player.DesktopPlaybackState
import com.music.wavr.desktop.player.DesktopPlayerHost
import com.music.wavr.desktop.player.DesktopRepeatMode
import com.music.wavr.desktop.state.LyricsUiState
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource

/**
 * The Android app's own NowPlayingScreen from :sharedUi (artwork, scrubber, transport, queue and
 * the word-synced lyrics view with its transitions), hosted in the desktop window. Nothing in the
 * screen is redrawn here; only the transport callbacks are wired to the mpv engine state.
 */
@Composable
fun AndroidNowPlayingOverlay(
    playback: DesktopPlaybackState,
    playbackPosition: PlaybackPosition,
    lyrics: LyricsUiState,
    isLiked: Boolean,
    onClose: () -> Unit,
    onToggleLike: (Song) -> Unit,
    onTogglePlayPause: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onJumpTo: (Int) -> Unit = {},
    onRemoveFromQueue: (Int) -> Unit = {},
    onClearQueue: () -> Unit = {},
    autoplayEnabled: Boolean = false,
    onToggleAutoplay: () -> Unit = {},
    onOpenAlbum: (Song) -> Unit = {},
    onOpenArtist: (browseId: String?, name: String) -> Unit = { _, _ -> },
    onToggleVideoMode: () -> Unit = {},
    convertInProgress: Boolean = false,
    onConvertToVideo: () -> Unit = {},
    onConvertToAudio: () -> Unit = {},
    onMoveInQueue: (Int, Int) -> Unit = { _, _ -> },
    onListenTogether: () -> Unit = {},
    onSelectLyricsProvider: (com.music.bitchord.data.lyrics.LyricsSource) -> Unit = {},
    onQueueBulkAction: suspend (List<Song>, com.music.bitchord.ui.player.QueueBulkAction) -> Boolean = { _, _ -> false },
    onQueueRemoveEntries: suspend (List<com.music.bitchord.data.model.QueueEntryIdentity>) -> Unit = {},
    onSaveSongsAsPlaylist: (List<Song>) -> Unit = {},
    onQueueSongMenu: (Int, Song) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
) {
    val song = playback.currentTrack ?: return
    var trackMenuOpen by remember(song.videoId) { mutableStateOf(false) }
    val menuHazeState = remember { HazeState() }
    // Video mode is the picture, full-window landscape (DesktopVideoStage),
    // not the shared player's square sleeve: on a desktop-sized window the
    // shared screen is tablet-shaped and keeps the video letterboxed in the
    // artwork box until its fullscreen button is pressed. Converting (or the
    // Video pill) must land on the landscape picture immediately, like the
    // phone turned sideways. Audio mode keeps the shared player untouched.
    val videoStage = playback.videoMode && song.isVideo &&
        DesktopPlayerHost.musicVideoSupported
    Box(modifier.fillMaxSize().background(Color.Black)) {
        if (videoStage) {
            DesktopVideoStage(
                playback = playback,
                isLiked = isLiked,
                onToggleLike = onToggleLike,
                onTogglePlayPause = onTogglePlayPause,
                onPrev = onPrev,
                onNext = onNext,
                onSeek = onSeek,
                onToggleShuffle = onToggleShuffle,
                onCycleRepeat = onCycleRepeat,
            )
        } else BoxWithConstraints(Modifier.fillMaxSize().hazeSource(menuHazeState)) {
            NowPlayingScreen(
                song = song,
                isPlaying = playback.isPlaying,
                isLoading = playback.isBuffering,
                position = playbackPosition,
                durationMs = playback.durationMs,
                audioVersionSwitching = false,
                qualityUpgraded = false,
                queue = playback.queue,
                queueIndex = playback.queueIndex,
                hasPrevious = playback.queueIndex > 0,
                hasNext = playback.queueIndex < playback.queue.lastIndex,
                repeatMode = when (playback.repeatMode) {
                    DesktopRepeatMode.OFF -> RepeatModes.OFF
                    DesktopRepeatMode.ONE -> RepeatModes.ONE
                    else -> RepeatModes.ALL
                },
                shuffleEnabled = playback.shuffleEnabled,
                autoplayEnabled = autoplayEnabled,
                signedIn = false,
                accountName = null,
                likeStatus = if (isLiked) LikeStatus.LIKE else LikeStatus.INDIFFERENT,
                onToggleLike = { onToggleLike(song) },
                onPlayPause = onTogglePlayPause,
                onNext = onNext,
                onPrevious = onPrev,
                previousRestarts = { playback.positionMs > 3000 },
                currentPlaybackSong = { playback.currentTrack },
                onBlockedControl = {},
                onSeek = onSeek,
                onSeekFraction = { f -> onSeek((f * playback.durationMs).toLong()) },
                onToggleShuffle = onToggleShuffle,
                onCycleRepeat = onCycleRepeat,
                onToggleAutoplay = onToggleAutoplay,
                onJumpTo = onJumpTo,
                onRemoveFromQueue = onRemoveFromQueue,
                onMoveInQueue = onMoveInQueue,
                onClearQueue = onClearQueue,
                onQueueSongMenu = onQueueSongMenu,
                onQueueBulkAction = onQueueBulkAction,
                onQueueRemoveEntries = onQueueRemoveEntries,
                onQueueAddAllToPlaylist = onSaveSongsAsPlaylist,
                onOpenMenu = { trackMenuOpen = true },
                onOpenAlbum = { onOpenAlbum(song) },
                onOpenArtist = onOpenArtist,
                onOpenPlaybackSource = onClose,
                onListenTogether = onListenTogether,
                lyrics = lyrics.lines.takeIf { it.isNotEmpty() },
                lyricsSource = lyrics.source,
                lyricsProviderStates = lyrics.providerStates +
                    listOfNotNull(lyrics.source).associateWith {
                        com.music.bitchord.ui.LyricsProviderState.FOUND
                    },
                onSelectLyricsProvider = onSelectLyricsProvider,
                lyricsUnavailable = !lyrics.loading && lyrics.lines.isEmpty(),
                lyricsOffsetOpen = false,
                onDismissLyricsOffset = {},
                windowWidth = maxWidth,
                windowHeight = maxHeight,
            )
        }
        // Video / Audio choice, the Android player's own choice hosted on
        // desktop, plus convert between the cuts: an audio track offers
        // "Convert to video", a video track offers the picture toggle and
        // "Convert to audio" back. Only where libmpv exists to show it.
        if (DesktopPlayerHost.musicVideoSupported) {
            Column(
                Modifier.align(Alignment.TopStart).padding(16.dp),
            ) {
                if (song.isVideo) {
                    Row(
                        Modifier.height(36.dp)
                            .wavrGlassControl(RoundedCornerShape(50), active = playback.videoMode, darkOverlay = true)
                            .clickable(onClick = onToggleVideoMode)
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            if (playback.videoMode) Icons.Rounded.Movie else Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = if (playback.videoMode) Color(0xFFD8C3A5) else Color.White,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (playback.videoMode) "Video" else "Audio",
                            color = if (playback.videoMode) Color(0xFFD8C3A5) else Color.White,
                            fontSize = 13.sp,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                }
                Row(
                    Modifier.height(36.dp)
                        .wavrGlassControl(RoundedCornerShape(50), active = convertInProgress, darkOverlay = true)
                        .clickable(enabled = !convertInProgress) {
                            if (song.isVideo) onConvertToAudio() else onConvertToVideo()
                        }
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        if (song.isVideo) Icons.Rounded.MusicNote else Icons.Rounded.Movie,
                        contentDescription = null,
                        tint = if (convertInProgress) Color(0xFFD8C3A5) else Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = when {
                            convertInProgress && song.isVideo -> "Finding audio…"
                            convertInProgress -> "Finding video…"
                            song.isVideo -> "Convert to audio"
                            else -> "Convert to video"
                        },
                        color = if (convertInProgress) Color(0xFFD8C3A5) else Color.White,
                        fontSize = 13.sp,
                    )
                }
            }
        }
        // The ⋮ (MoreHoriz) in the shared player used to land on a no-op
        // onOpenMenu; it now opens the track-options panel over the artwork.
        AnimatedVisibility(
            visible = trackMenuOpen,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            NowPlayingTrackOptionsOverlay(
                song = song,
                onDismiss = { trackMenuOpen = false },
                hazeState = menuHazeState,
            )
        }
        Box(
            Modifier.align(Alignment.TopEnd).padding(16.dp).size(36.dp)
                .wavrGlassControl(CircleShape, darkOverlay = true).clickable(onClick = onClose),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Close", tint = Color.White) }
    }
}
