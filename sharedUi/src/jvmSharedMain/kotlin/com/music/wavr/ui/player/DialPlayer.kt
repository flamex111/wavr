package com.music.wavr.ui.player

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import coil3.compose.AsyncImage
import com.music.wavr.data.model.LikeStatus
import com.music.wavr.data.model.Song
import com.music.wavr.ui.icons.WavrIcons
import com.music.wavr.ui.theme.rememberArtworkPalette
import com.music.wavr.ui.studioPanel

@Composable
internal fun DialPlayer(
    song: Song, artworkUrl: String?, isPlaying: Boolean, isLoading: Boolean,
    likeStatus: LikeStatus, signedIn: Boolean, previousEnabled: Boolean, nextEnabled: Boolean,
    onToggleLike: () -> Unit, onOpenMenu: () -> Unit, onPrevious: () -> Unit,
    onPlayPause: () -> Unit, onNext: () -> Unit, onOpenLyrics: () -> Unit,
    onQueue: () -> Unit, onRepeat: () -> Unit, repeatMode: Int, onOutput: () -> Unit,
    onArtist: () -> Unit, onClose: (() -> Unit)?, onShuffle: () -> Unit, shuffle: Boolean,
    volume: @Composable () -> Unit, actions: @Composable () -> Unit,
    scrubber: @Composable () -> Unit, modifier: Modifier = Modifier,
) {
    val palette = rememberArtworkPalette(artworkUrl, dark = true)
    var volumeVisible by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    BoxWithConstraints(modifier.fillMaxSize()
        .background(Brush.verticalGradient(listOf(palette.wash, palette.background, Color(0xff090a0e))))
        .statusBarsPadding().navigationBarsPadding()) {
        AsyncImage(artworkUrl, null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize().blur(56.dp).alpha(.15f))
        val edge = if (maxWidth < 360.dp) 12.dp else 20.dp
        val wheel = (maxWidth - edge * 2 - 104.dp).coerceIn(148.dp, 212.dp)
        val sleeve = minOf(maxWidth * .78f, (maxHeight - wheel - 232.dp).coerceAtLeast(160.dp))
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = edge, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                if (onClose != null) DialKey(Icons.Rounded.KeyboardArrowDown, "Close", onClose)
                else Spacer(Modifier.size(48.dp))
                Text("Now Playing", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                DialKey(WavrIcons.Shuffle, "Shuffle", onShuffle, if (shuffle) palette.accent else Color.White)
            }
            Spacer(Modifier.height(10.dp))
            Box(Modifier.size(sleeve).clip(RoundedCornerShape(18.dp)).background(palette.elevated),
                contentAlignment = Alignment.Center) {
                Icon(WavrIcons.MusicNote, null, tint = palette.accent, modifier = Modifier.size(56.dp))
                AsyncImage(model = artworkUrl ?: song.thumbnailUrl, contentDescription = song.title,
                    contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth().studioPanel(21.dp).clickable(onClick = onArtist).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(model = song.thumbnailUrl ?: artworkUrl, contentDescription = null,
                    contentScale = ContentScale.Crop, modifier = Modifier.size(44.dp).clip(RoundedCornerShape(11.dp)))
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(song.artist, color = Color(0xffd1d3dc), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(song.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text("Artist  ›", Modifier.background(palette.accent, CircleShape).padding(horizontal = 12.dp, vertical = 7.dp),
                    color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            scrubber()
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                Column(verticalArrangement = Arrangement.spacedBy(wheel * .35f)) {
                    DialKey(Icons.Rounded.MoreHoriz, "Song options", onOpenMenu)
                    DialKey(if (repeatMode == 1) Icons.Rounded.RepeatOne else WavrIcons.Repeat, "Repeat", onRepeat,
                        if (repeatMode != 0) palette.accent else Color.White)
                }
                Box(Modifier.size(wheel).clip(CircleShape)
                    .background(Brush.radialGradient(listOf(Color(0xff313238), Color(0xff101115))))
                    .border(1.dp, Color(0x23ffffff), CircleShape), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        IconButton(onClick = onToggleLike, enabled = signedIn) {
                            Icon(if (likeStatus == LikeStatus.LIKE) WavrIcons.HeartFilled else WavrIcons.Heart,
                                "Like", tint = if (likeStatus == LikeStatus.LIKE) palette.accent else Color.White.copy(alpha = if (signedIn) 1f else .45f))
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = onPrevious, enabled = previousEnabled) {
                                Icon(Icons.Rounded.SkipPrevious,"Previous", tint = Color.White.copy(alpha = if (previousEnabled) 1f else .4f))
                            }
                            Box(Modifier.size((wheel - 100.dp).coerceIn(48.dp,70.dp)).clip(CircleShape)
                                .background(palette.accent).clickable(onClick = onPlayPause), contentAlignment = Alignment.Center) {
                                if (isLoading) CircularProgressIndicator(Modifier.size(26.dp), color = Color.Black)
                                else Icon(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    if (isPlaying) "Pause" else "Play", tint = Color.Black, modifier = Modifier.size(34.dp))
                            }
                            IconButton(onClick = onNext, enabled = nextEnabled) {
                                Icon(Icons.Rounded.SkipNext,"Next", tint = Color.White.copy(alpha = if (nextEnabled) 1f else .4f))
                            }
                        }
                        IconButton(onClick = { volumeVisible = !volumeVisible }) {
                            Icon(Icons.Rounded.VolumeUp, "Volume", tint = if (volumeVisible) palette.accent else Color.White)
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(wheel * .35f)) {
                    DialKey(WavrIcons.Queue, "Queue", onQueue)
                    DialKey(WavrIcons.LyricsQuote, "Lyrics", onOpenLyrics)
                }
            }
            if (volumeVisible) volume()
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = onOutput) { Text("Audio output", color = palette.accent) }
                TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Less" else "More controls", color = palette.accent) }
            }
            if (expanded) actions()
        }
    }
}

@Composable
private fun DialKey(icon: ImageVector, label: String, tap: () -> Unit, ink: Color = Color.White) {
    Box(Modifier.size(48.dp).studioPanel(24.dp).clickable(onClick = tap), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = ink, modifier = Modifier.size(23.dp))
    }
}
