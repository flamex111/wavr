package com.music.bitchord

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.Song
import com.music.bitchord.playback.PlaybackPosition
import com.music.bitchord.ui.player.NowPlayingScreen
import com.music.bitchord.ui.theme.BitChordTheme

/**
 * Debug-only: draws the app's own now-playing screen with fixed data, so the
 * lock screen can be put beside the player it is meant to match, from the same
 * build, without an account or a track playing. Started by the preview
 * workflow with adb; release builds do not ship it.
 */
class PlayerPreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            BitChordTheme {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val width = maxWidth
                    val height = maxHeight
                    val song = remember { PREVIEW_SONG }
                    // The same fixed playhead the lock-screen preview uses: the
                    // real one stays at zero, which would draw every line as
                    // still unsung.
                    val position = remember {
                        PlaybackPosition().apply {
                            seeks++
                            report(PREVIEW_POSITION_MS, isPlaying = true)
                        }
                    }
                    NowPlayingScreen(
                        song = song,
                        isPlaying = true,
                        isLoading = false,
                        position = position,
                        durationMs = PREVIEW_DURATION_MS,
                        audioVersionSwitching = false,
                        qualityUpgraded = false,
                        queue = remember { listOf(song) },
                        queueIndex = 0,
                        hasPrevious = true,
                        hasNext = true,
                        repeatMode = 0,
                        shuffleEnabled = false,
                        autoplayEnabled = true,
                        signedIn = true,
                        accountName = null,
                        likeStatus = LikeStatus.INDIFFERENT,
                        onToggleLike = {},
                        onPlayPause = {},
                        onNext = {},
                        onPrevious = {},
                        previousRestarts = { true },
                        currentPlaybackSong = { song },
                        onBlockedControl = {},
                        onSeek = {},
                        onSeekFraction = {},
                        onToggleShuffle = {},
                        onCycleRepeat = {},
                        onToggleAutoplay = {},
                        onJumpTo = {},
                        onRemoveFromQueue = {},
                        onMoveInQueue = { _, _ -> },
                        onClearQueue = {},
                        onOpenMenu = {},
                        onOpenAlbum = {},
                        onOpenArtist = { _, _ -> },
                        onOpenPlaybackSource = {},
                        onListenTogether = {},
                        lyrics = PREVIEW_LYRICS,
                        lyricsSource = null,
                        lyricsProviderStates = emptyMap(),
                        onSelectLyricsProvider = {},
                        lyricsUnavailable = false,
                        lyricsOffsetOpen = false,
                        onDismissLyricsOffset = {},
                        windowWidth = width,
                        windowHeight = height,
                    )
                }
            }
        }
    }
}

private val PREVIEW_SONG = Song(
    videoId = "INUM72303096",
    title = "GOOD LIFE GOOD THOUGHTS",
    artist = "Baggh-E SMG, Farmaan SMG, Big Kay SMG",
    thumbnailUrl = "https://lrc.red/s/INUM72303096.webp",
    albumName = "WHEN WE RIDE - EP",
)
private const val PREVIEW_POSITION_MS = 74_000L
private const val PREVIEW_DURATION_MS = 210_581L
private val PREVIEW_LYRICS = listOf(
    LyricLine(12_100, "Hanessy shbaab challe"),
    LyricLine(13_930, "Teri meri baat challe"),
    LyricLine(16_000, "Arsha te fogg udde"),
    LyricLine(17_330, "Dukkha di braat challe"),
    LyricLine(19_130, "Good life, good thoughts"),
    LyricLine(21_500, "Ni main chaldi ravaan"),
)
