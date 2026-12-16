package com.music.wavr.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.bitchord.playback.PlaybackPosition
import com.music.bitchord.ui.player.SyncedLyricsPanel
import com.music.wavr.desktop.player.DesktopPlaybackState
import com.music.wavr.desktop.services.DesktopMissing
import com.music.wavr.desktop.state.LyricsUiState
import com.music.wavr.desktop.theme.WavrThemeTokens

/**
 * Right-side synced-lyrics panel that slides in over the browsing UI, the
 * desktop counterpart of following lyrics without leaving the page you are
 * on. Same shell language as [QueueDrawer] (surface, divider hairline,
 * 20dp padding) and the same word-synced renderer as the full-window
 * Now Playing overlay ([SyncedLyricsPanel] from :sharedUi), fed by the
 * lyrics [com.music.wavr.desktop.state.WavrAppState] already loads on
 * every track start — so the panel is correct the moment it opens and
 * follows track changes on its own. Clicking a line seeks to it.
 */
@Composable
fun LyricsSidePanel(
    playback: DesktopPlaybackState,
    playbackPosition: PlaybackPosition,
    lyrics: LyricsUiState,
    onClose: () -> Unit,
    onSeekToLine: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = WavrThemeTokens.colors
    val track = playback.currentTrack
    Column(
        modifier = modifier
            .width(360.dp)
            .fillMaxHeight()
            .background(colors.surface)
            .border(1.dp, colors.divider)
            .padding(20.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    Icons.Rounded.Lyrics,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    "Lyrics",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Karaoke: centre-cut vocal reduction in mpv, so the
                // synced words on screen are the ones to sing over.
                val karaokeOn = playback.karaokeEnabled
                Box(
                    modifier = Modifier
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .background(
                            if (karaokeOn) colors.accentMuted
                            else androidx.compose.ui.graphics.Color.Transparent,
                        )
                        .border(
                            1.dp,
                            if (karaokeOn) colors.accent else colors.divider,
                            androidx.compose.foundation.shape.CircleShape,
                        )
                        .clickable { TrackMenuHost.app?.player?.toggleKaraoke() }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = "Karaoke",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (karaokeOn) colors.accent else colors.textSecondary,
                    )
                }
                Spacer(Modifier.width(6.dp))
                // Share the current lyrics as a card image; only once lines
                // for this exact track are loaded, so the card never carries
                // the previous track's words.
                val canShareLyrics = track != null &&
                    lyrics.lines.isNotEmpty() &&
                    lyrics.trackId == track.videoId &&
                    TrackMenuHost.app != null
                IconButton(
                    onClick = {
                        val app = TrackMenuHost.app
                        if (app != null && track != null) {
                            DesktopMissing.exportLyricsCard(app, track, lyrics.lines)
                        }
                    },
                    enabled = canShareLyrics,
                    modifier = Modifier.size(30.dp),
                ) {
                    Icon(
                        Icons.Rounded.Share,
                        contentDescription = "Share lyrics card",
                        tint = if (canShareLyrics) colors.textSecondary else colors.textTertiary,
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(onClick = onClose, modifier = Modifier.size(30.dp)) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "Close lyrics",
                        tint = colors.textSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        if (track != null) {
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WavrArtwork(
                    url = track.thumbnailUrl,
                    title = track.title,
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
                    modifier = Modifier.size(40.dp),
                    sizePx = 120,
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = track.artist,
                        fontSize = 11.sp,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            lyrics.source?.let { src ->
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Lyrics · ${src.label}",
                    fontSize = 11.sp,
                    color = colors.textTertiary,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Translation / romanization language can be changed in Settings.",
                fontSize = 11.sp,
                color = colors.textTertiary,
            )
        }

        Spacer(Modifier.height(14.dp))

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            when {
                track == null -> {
                    Text(
                        "Play any song to follow synced lyrics.",
                        fontSize = 13.sp,
                        color = colors.textTertiary,
                    )
                }
                lyrics.loading || lyrics.trackId != track.videoId -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(color = colors.accent, strokeWidth = 2.5.dp)
                        Text(
                            "Searching synced lyrics…",
                            fontSize = 12.sp,
                            color = colors.textSecondary,
                        )
                    }
                }
                lyrics.lines.isNotEmpty() -> {
                    SyncedLyricsPanel(
                        lines = lyrics.lines,
                        trackKey = track.videoId,
                        position = playbackPosition,
                        looking = false,
                        isPlaying = playback.isPlaying,
                        onSeekToLine = onSeekToLine,
                        centerFocus = true,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                else -> {
                    Text(
                        text = lyrics.error ?: "No synced lyrics found for this track.",
                        fontSize = 13.sp,
                        color = colors.textTertiary,
                    )
                }
            }
        }
    }
}
