/*
 * Dial player style: black premium presentation with a large square
 * cover, an artist/title card, and a big circular control dial
 * (like on top, transport in the middle), flanked by round side
 * buttons. Presentation only — every callback is the existing
 * player's, and the scrubber/actions slots are reused verbatim so
 * seek, queue, shuffle, repeat and output keep exact behaviour.
 * Portrait phones only; landscape/tablet/video/lyrics/queue fall
 * back to the existing player (see NowPlayingScreen).
 */
package com.music.wavr.ui.player

import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.music.wavr.data.model.LikeStatus
import com.music.wavr.data.model.Song
import com.music.wavr.ui.icons.WavrIcons

private val DialBg = Color(0xFF050607)
private val DialCard = Color(0xFF14171C).copy(alpha = 0.72f)
private val DialRing = Color(0xFF1B1F26).copy(alpha = 0.78f)
private val DialHairline = Color(0x33C9D6E2)
private val DialMuted = Color(0xFF9AA7B4)

@Composable
internal fun DialPlayer(
    song: Song,
    artworkUrl: String?,
    artMotion: Modifier,
    backdrop: @Composable () -> Unit,
    mixFrames: AutoMixCoverFrames?,
    video: (@Composable () -> Unit)?,
    canvas: com.music.wavr.data.canvas.CanvasArtwork?,
    openArtist: () -> Unit,
    isPlaying: Boolean,
    isLoading: Boolean,
    likeStatus: LikeStatus,
    signedIn: Boolean,
    previousEnabled: Boolean,
    nextEnabled: Boolean,
    onToggleLike: () -> Unit,
    onOpenMenu: () -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onOpenLyrics: () -> Unit,
    onOpenQueue: () -> Unit,
    onCycleRepeat: () -> Unit,
    onOpenLyricsProviders: (() -> Unit)? = null,
    onShareLyrics: (() -> Unit)? = null,
    panel: (@Composable () -> Unit)?,
    actions: @Composable () -> Unit,
    scrubber: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxSize()) {
    backdrop()
    Column(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x48101622), Color(0x89101925), Color(0xB009101A))))
            .statusBarsPadding().navigationBarsPadding()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(14.dp))
        Box(Modifier.fillMaxWidth()) {
            if (panel != null && onShareLyrics != null) {
                Box(
                    Modifier
                        .align(Alignment.CenterStart)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.16f))
                        .border(0.9.dp, DialHairline, CircleShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onShareLyrics,
                        )
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                ) {
                    Text(
                        "Share",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Text(
                "Now Playing",
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.Center),
            )
            if (panel != null && onOpenLyricsProviders != null) {
                Box(
                    Modifier
                        .align(Alignment.CenterEnd)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.16f))
                        .border(0.9.dp, DialHairline, CircleShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onOpenLyricsProviders,
                        )
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                ) {
                    Text(
                        "Source",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
        if (panel != null) Box(
            Modifier.fillMaxSize().clip(RoundedCornerShape(28.dp)).background(DialCard)
                .border(1.dp, DialHairline, RoundedCornerShape(28.dp)).padding(horizontal = 18.dp, vertical = 12.dp)
        ) { panel() } else if (video != null) Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(22.dp)).border(1.dp, DialHairline, RoundedCornerShape(22.dp))) {
            video()
        } else Box(Modifier.fillMaxWidth(0.92f).aspectRatio(1f).then(artMotion).clip(RoundedCornerShape(28.dp))
            .background(DialCard).border(1.dp, DialHairline, RoundedCornerShape(28.dp))) {
            var canvasCover by remember(canvas?.url) { androidx.compose.runtime.mutableFloatStateOf(0f) }
            AutoMixCover(mixFrames, Modifier.fillMaxSize(), blur = false, revealKey = artworkUrl) { art ->
                AsyncImage(
                    model = artworkUrl,
                    contentDescription = song.title,
                    contentScale = ContentScale.Crop,
                    modifier = art.graphicsLayer { alpha = 1f - canvasCover },
                )
            }
            if (canvas != null) {
                CanvasArtworkPlayer(
                    canvas = canvas,
                    isPlaying = isPlaying,
                    contentMode = CanvasContentMode.CROP,
                    onCoverChanged = { canvasCover = it },
                    modifier = Modifier.fillMaxSize(),
                    nowPlaying = false,
                )
            }
        }
        }
        Spacer(Modifier.height(18.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                .background(DialCard).border(1.dp, DialHairline, RoundedCornerShape(24.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(song.artist, color = DialMuted, fontSize = 13.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(song.title, color = Color.White, fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
            }
            Box(
                Modifier.clip(RoundedCornerShape(50)).background(Color(0xFFC9D6E2))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null, onClick = openArtist,
                    ).padding(horizontal = 14.dp, vertical = 6.dp),
            ) {
                Text("Artist", color = Color(0xFF0B0E12), fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold)
            }
        }
        Spacer(Modifier.height(10.dp))
        scrubber()
        Box(
            Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            PlaybackQualityLabel(song = song, isLoading = isLoading)
        }
        Spacer(Modifier.height(6.dp))
        // Dial cluster with round side buttons.
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                DialRoundButton(Icons.Rounded.MoreHoriz, "More", onOpenMenu)
                DialRoundButton(WavrIcons.Repeat, "Repeat", onCycleRepeat)
            }
            Box(
                Modifier.weight(1f, fill = false).size(204.dp).clip(CircleShape)
                    .background(Brush.radialGradient(listOf(Color(0xFF2A3644).copy(alpha = 0.85f), DialRing)))
                    .border(1.1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.14f))), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.fillMaxSize().padding(vertical = 22.dp)) {
                    Icon(
                        if (likeStatus == LikeStatus.LIKE) WavrIcons.HeartFilled else WavrIcons.Heart,
                        contentDescription = "Like",
                        tint = if (likeStatus == LikeStatus.LIKE) Color(0xFFC9D6E2) else Color.White,
                        modifier = Modifier.align(Alignment.TopCenter).size(26.dp).clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null, enabled = signedIn, onClick = onToggleLike,
                        ),
                    )
                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        DialTransport(Icons.Rounded.SkipPrevious, "Previous", previousEnabled, onPrevious)
                        Box(
                            Modifier.size(68.dp).clip(CircleShape).background(Color.White)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null, onClick = onPlayPause,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (isLoading) {
                                CircularProgressIndicator(color = Color.Black, modifier = Modifier.size(28.dp))
                            } else {
                                Icon(
                                    if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (isPlaying) "Pause" else "Play",
                                    tint = Color.Black, modifier = Modifier.size(36.dp),
                                )
                            }
                        }
                        DialTransport(Icons.Rounded.SkipNext, "Next", nextEnabled, onNext)
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                DialRoundButton(WavrIcons.Queue, "Queue", onOpenQueue)
                DialRoundButton(WavrIcons.LyricsQuote, "Lyrics", onOpenLyrics)
            }
        }
        Spacer(Modifier.height(10.dp))
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun DialRoundButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(56.dp).clip(CircleShape).background(DialCard)
            .border(1.dp, DialHairline, CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null, onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun DialTransport(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    Icon(
        icon, contentDescription = label,
        tint = if (enabled) Color.White else DialMuted,
        modifier = Modifier.size(34.dp).clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null, enabled = enabled, onClick = onClick,
        ),
    )
}
