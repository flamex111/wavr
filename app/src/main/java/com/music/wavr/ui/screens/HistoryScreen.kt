package com.music.wavr.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.music.wavr.data.model.Song
import com.music.wavr.data.stats.ListeningStats
import com.music.wavr.data.stats.ReplayPeriod
import com.music.wavr.data.stats.ReplaySummary
import com.music.wavr.ui.components.WavrIce
import com.music.wavr.ui.components.WavrIceBright
import com.music.wavr.ui.components.wavrGlass
import com.music.wavr.ui.components.wavrGlassPill
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Glassmorphic Listening History screen: ambient obsidian-ice / frosty light
 * backdrop, animated frosted stats pills, artwork-rich Top Artists & Top Tracks
 * cards, and smooth animated recent plays log.
 */
@Composable
fun HistoryScreen(
    listState: LazyListState,
    onSongClick: (List<Song>, Int) -> Unit,
    contentPadding: PaddingValues,
    currentSong: Song? = null,
    isPlaying: Boolean = false,
    modifier: Modifier = Modifier,
) {
    var refresh by remember { mutableIntStateOf(0) }
    var summary by remember { mutableStateOf<ReplaySummary?>(null) }
    var entries by remember { mutableStateOf<List<ListeningStats.RecentPlay>>(emptyList()) }
    var revealed by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { revealed = true }

    LaunchedEffect(refresh, currentSong?.videoId, isPlaying) {
        while (true) {
            val snapshot = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                ListeningStats.historyEntries() to runCatching { ListeningStats.summary(ReplayPeriod.ALL_TIME) }.getOrNull()
            }
            entries = snapshot.first
            summary = snapshot.second
            if (!isPlaying) break
            delay(30_000L)
        }
    }

    val songs = remember(entries) {
        entries.map {
            Song(
                videoId = it.videoId,
                title = it.title,
                artist = it.artist,
                thumbnailUrl = it.thumbnailUrl,
                durationText = it.durationText,
            )
        }
    }
    val totalPlays = summary?.totalPlays?.takeIf { it > 0 } ?: entries.size
    val totalMinutesText = summary?.let {
        when {
            it.totalMs <= 0L -> "0m"
            it.minutes <= 0L -> "<1m"
            it.minutes >= 60L -> "${it.minutes / 60L}h ${it.minutes % 60L}m"
            else -> "${it.minutes}m"
        }
    } ?: "0m"
    val isDark = MaterialTheme.colorScheme.background.red < 0.5f &&
        MaterialTheme.colorScheme.background.green < 0.5f &&
        MaterialTheme.colorScheme.background.blue < 0.5f

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    if (isDark) listOf(Color(0xFF1A3046), Color(0xFF151627), Color(0xFF0B2028))
                    else listOf(Color(0xFFD5EDFC), Color(0xFFE4DEFB), Color(0xFFC7EAE9), Color(0xFFF1F6FF)),
                )
            ),
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = contentPadding.calculateTopPadding(),
                bottom = contentPadding.calculateBottomPadding() + 88.dp,
            ),
        ) {
            item(key = "history:header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 16.dp, top = 8.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Listening history",
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.6).sp,
                        ),
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.weight(1f),
                    )
                    if (entries.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .wavrGlassPill(shape = CircleShape, accent = WavrIceBright)
                                .clickable {
                                    ListeningStats.clearRecent()
                                    refresh++
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "Clear",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                        }
                    }
                }
            }

            item(key = "history:stats") {
                AnimatedVisibility(
                    visible = revealed,
                    enter = fadeIn(tween(340)) + slideInVertically(tween(340)) { it / 4 },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        HistoryStatCard(
                            icon = Icons.Rounded.GraphicEq,
                            value = totalPlays.toString(),
                            label = if (totalPlays == 1) "Play logged" else "Plays logged",
                            modifier = Modifier.weight(1f),
                        )
                        HistoryStatCard(
                            icon = Icons.Rounded.Schedule,
                            value = totalMinutesText,
                            label = "Time listened",
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            val topArtists = summary?.artists.orEmpty().take(5)
            if (topArtists.isNotEmpty()) {
                item(key = "history:top-artists") {
                    AnimatedVisibility(
                        visible = revealed,
                        enter = fadeIn(tween(420, delayMillis = 60)) + slideInVertically(tween(420, delayMillis = 60)) { it / 5 },
                    ) {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                            SectionTitle("Top artists")
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .wavrGlass(RoundedCornerShape(24.dp))
                                    .padding(vertical = 6.dp),
                            ) {
                                topArtists.forEachIndexed { index, artist ->
                                    val matchingTracks = remember(entries, artist.title) {
                                        entries.filter { play ->
                                            play.artist.split(',', '&').any { it.trim().equals(artist.title, true) }
                                        }
                                    }
                                    var portrait by remember(artist.title) { mutableStateOf<String?>(null) }
                                    LaunchedEffect(artist.title, matchingTracks.size) {
                                        val titles = matchingTracks.map { it.title } +
                                            summary?.songs.orEmpty().map { it.song }.filter {
                                                it.artist.split(',', '&').any { name -> name.trim().equals(artist.title, true) }
                                            }.map { it.title }
                                        portrait = com.music.wavr.data.AppleArtistPhotos.photoFor(artist.title) { titles }
                                    }
                                    val artistThumb = portrait ?: artist.artworkUrl?.takeIf { it.isNotBlank() }
                                        ?: matchingTracks.firstNotNullOfOrNull { it.thumbnailUrl?.takeIf(String::isNotBlank) }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "${index + 1}",
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                                            color = if (index == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.width(24.dp),
                                        )
                                        Box(
                                            modifier = Modifier
                                                .size(44.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                                .border(0.8.dp, Color.White.copy(alpha = if (isDark) 0.28f else 0.7f), CircleShape),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                Icons.Rounded.Person,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(22.dp),
                                            )
                                            if (!artistThumb.isNullOrBlank()) {
                                                AsyncImage(
                                                    model = artistThumb,
                                                    contentDescription = artist.title,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize().clip(CircleShape),
                                                )
                                            }
                                        }
                                        Spacer(Modifier.width(12.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                text = artist.title,
                                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                                                color = MaterialTheme.colorScheme.onBackground,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = "${playCountLabel(artist.plays)} • ${formatMinutes(artist.ms)}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            val topTracks = summary?.songs.orEmpty().take(5)
            if (topTracks.isNotEmpty()) {
                item(key = "history:top-tracks") {
                    AnimatedVisibility(
                        visible = revealed,
                        enter = fadeIn(tween(460, delayMillis = 120)) + slideInVertically(tween(460, delayMillis = 120)) { it / 5 },
                    ) {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                            SectionTitle("Top tracks")
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .wavrGlass(RoundedCornerShape(24.dp))
                                    .padding(vertical = 6.dp),
                            ) {
                                topTracks.forEachIndexed { index, ranked ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                onSongClick(topTracks.map { it.song }, index)
                                            }
                                            .padding(horizontal = 14.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "${index + 1}",
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                                            color = if (index == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.width(24.dp),
                                        )
                                        AsyncImage(
                                            model = ranked.song.thumbnailUrl,
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .size(48.dp)
                                                .shadow(6.dp, RoundedCornerShape(12.dp), clip = false)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(MaterialTheme.colorScheme.surfaceVariant),
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                text = ranked.song.title,
                                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                                color = MaterialTheme.colorScheme.onBackground,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = "${ranked.song.artist} • ${playCountLabel(ranked.plays)} • ${formatMinutes(ranked.ms)}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item(key = "history:log-title") {
                Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp)) {
                    SectionTitle("Recent plays")
                }
            }

            if (entries.isEmpty()) {
                item(key = "history:empty") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .wavrGlass(RoundedCornerShape(22.dp))
                            .padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            Icons.Rounded.History,
                            contentDescription = null,
                            tint = WavrIce,
                            modifier = Modifier.size(26.dp),
                        )
                        Text(
                            text = "Nothing played yet. Songs you listen to will appear here with artwork and stats.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            items(
                count = entries.size,
                key = { "${entries[it].videoId}:${entries[it].playedAtMs}:$it" },
            ) { index ->
                val entry = entries[index]
                val active = currentSong?.videoId == entry.videoId && isPlaying
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .wavrGlass(RoundedCornerShape(18.dp), accent = if (active) WavrIceBright else null)
                        .clickable { onSongClick(songs, index) }
                        .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AsyncImage(
                        model = entry.thumbnailUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(54.dp)
                            .shadow(8.dp, RoundedCornerShape(13.dp), clip = false)
                            .clip(RoundedCornerShape(13.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = entry.title,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                            ),
                            color = if (active) WavrIceBright else MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${entry.artist} • ${formatPlayedAt(entry.playedAtMs)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = {
                        ListeningStats.removeRecent(entry.videoId, entry.playedAtMs)
                        refresh++
                    }) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Remove from history",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            item(key = "history:bottom") {
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun HistoryStatCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    value: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .wavrGlass(RoundedCornerShape(22.dp))
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.headlineSmall.copy(
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.5).sp,
            ),
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(18.dp)
                .clip(CircleShape)
                .background(WavrIce),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
            color = MaterialTheme.colorScheme.onBackground,
        )
    }
}

private fun playCountLabel(plays: Int): String = if (plays == 1) "1 play" else "$plays plays"

private fun formatMinutes(ms: Long): String =
    if (ms < 60_000L) "<1 min" else "${ms / 60_000L} min"

private fun formatPlayedAt(playedAtMs: Long): String {
    if (playedAtMs <= 0L) return ""
    return SimpleDateFormat("M/d/yy h:mm a", Locale.US).format(Date(playedAtMs))
}
