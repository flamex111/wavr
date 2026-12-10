package com.music.wavr.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.bitchord.data.model.Song
import com.music.wavr.desktop.player.DesktopPlaybackState
import com.music.wavr.desktop.player.DesktopPlayerHost
import com.music.wavr.desktop.player.DesktopRepeatMode

/**
 * The desktop music-video stage: the picture is the whole window, landscape,
 * the way a video player (and the phone turned sideways) shows it — title
 * bottom-left, seek bar and transport overlaid at the bottom over a soft
 * Obsidian gradient, champagne accents from Krishna's theme.
 *
 * Why this exists instead of reusing the shared player's sleeve: on a desktop
 * window the shared Now Playing screen is "tablet-sized", so its video stays
 * in the square artwork sleeve (letterboxed) until a fullscreen button is
 * pressed. Converting to video on desktop must land on the picture itself,
 * immediately — so [AndroidNowPlayingOverlay] swaps this stage in whenever
 * video mode is on, and back to the shared player when it is off.
 *
 * The picture itself is still [DesktopPlayerHost.MusicVideo] (embedded
 * libmpv, muted, following the audio clock); the convert prefetch has usually
 * loaded it already, so the first frame is a seek away, not a resolve away.
 * Until that frame lands the stage is black with a spinner — never the still
 * thumbnail pretending to be the video.
 */
@Composable
fun DesktopVideoStage(
    playback: DesktopPlaybackState,
    isLiked: Boolean,
    onToggleLike: (Song) -> Unit,
    onTogglePlayPause: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val track = playback.currentTrack ?: return
    var rendered by remember(track.videoId) { mutableStateOf(false) }

    Box(modifier.fillMaxSize().background(Color.Black)) {
        // 16:9 landscape picture, as wide as the window allows and centred
        // in the black stage (letterboxed top/bottom on taller windows).
        Box(
            Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .aspectRatio(16f / 9f),
        ) {
            if (!rendered) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        color = Color(0xFFD8C3A5),
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(40.dp),
                    )
                }
            }
            DesktopPlayerHost.MusicVideo(
                videoId = track.videoId,
                fit = true,
                onRenderedChanged = { rendered = it },
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Obsidian scrim so the overlaid credits/transport stay readable
        // over bright frames, fading out before it touches the picture.
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(0.42f)
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.55f to Color(0x6609090B),
                        1f to Color(0xD909090B),
                    ),
                ),
        )

        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(start = 40.dp, end = 40.dp, bottom = 26.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFF6F3EC),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = listOfNotNull(track.artist, track.albumName)
                            .joinToString(" · ").ifBlank { "wavr" },
                        fontSize = 13.sp,
                        color = Color(0xFFD8C3A5),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = { onToggleLike(track) }) {
                    Icon(
                        imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = "Like",
                        tint = if (isLiked) Color(0xFFD8C3A5) else Color(0xFFF6F3EC),
                        modifier = Modifier.size(22.dp),
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            val duration = playback.durationMs.coerceAtLeast(1L)
            val progress = (playback.positionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
            WavrThinSlider(
                value = progress,
                onValueChange = { frac -> onSeek((frac * duration).toLong()) },
                activeColor = Color(0xFFD8C3A5),
                trackColor = Color(0x40FFFFFF),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatTimeMs(playback.positionMs), fontSize = 11.sp, color = Color(0xFFCFC8BA))
                Text(formatTimeMs(playback.durationMs), fontSize = 11.sp, color = Color(0xFFCFC8BA))
            }

            Spacer(Modifier.height(6.dp))

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onToggleShuffle) {
                    Icon(
                        imageVector = Icons.Rounded.Shuffle,
                        contentDescription = "Shuffle",
                        tint = if (playback.shuffleEnabled) Color(0xFFD8C3A5) else Color(0xFFA8A298),
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(onClick = onPrev) {
                    Icon(
                        Icons.Rounded.SkipPrevious,
                        contentDescription = "Previous",
                        tint = Color(0xFFF6F3EC),
                        modifier = Modifier.size(32.dp),
                    )
                }
                Box(
                    Modifier
                        .padding(horizontal = 10.dp)
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFD8C3A5))
                        .clickable(onClick = onTogglePlayPause),
                    contentAlignment = Alignment.Center,
                ) {
                    if (playback.isBuffering) {
                        CircularProgressIndicator(
                            color = Color(0xFF09090B),
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(24.dp),
                        )
                    } else {
                        Icon(
                            imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = "Play/Pause",
                            tint = Color(0xFF09090B),
                            modifier = Modifier.size(30.dp),
                        )
                    }
                }
                IconButton(onClick = onNext) {
                    Icon(
                        Icons.Rounded.SkipNext,
                        contentDescription = "Next",
                        tint = Color(0xFFF6F3EC),
                        modifier = Modifier.size(32.dp),
                    )
                }
                IconButton(onClick = onCycleRepeat) {
                    Icon(
                        imageVector = if (playback.repeatMode == DesktopRepeatMode.ONE) {
                            Icons.Rounded.RepeatOne
                        } else {
                            Icons.Rounded.Repeat
                        },
                        contentDescription = "Repeat",
                        tint = if (playback.repeatMode != DesktopRepeatMode.OFF) {
                            Color(0xFFD8C3A5)
                        } else {
                            Color(0xFFA8A298)
                        },
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}
