package com.music.wavr.ui.screens

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.music.wavr.data.model.Song
import com.music.wavr.data.stats.ListeningStats
import com.music.wavr.data.stats.ReplayPeriod
import com.music.wavr.data.stats.ReplaySummary
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Listening history, the Spotishit way: Stats, Top artists, Top tracks and
 * the History log itself, all from what this phone actually played
 * ([ListeningStats]). No account, no sign-in, no network - the old page
 * asked the account's history endpoint and showed a sign-in error to
 * anyone signed out, which is why this menu read as missing.
 *
 * Tapping a history row plays it with the rest of the history behind it.
 * The x on a row removes that one play; Clear all empties the log. The
 * stats buckets are untouched by both.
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

    // Reload while the page is open: minutes commit every sample, and
    // a page that only read once looked like the counter never moved
    // while a song was playing in front of it.
    LaunchedEffect(refresh) {
        while (true) {
            entries = ListeningStats.historyEntries()
            summary = runCatching { ListeningStats.summary(ReplayPeriod.ALL_TIME) }.getOrNull()
            delay(5_000L)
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

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        item(key = "history:header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Listening history",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                if (entries.isNotEmpty()) {
                    TextButton(onClick = {
                        ListeningStats.clearRecent()
                        refresh++
                    }) {
                        Text("Clear all")
                    }
                }
            }
        }

        item(key = "history:stats") {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                SectionTitle("Stats")
                Text(
                    text = "$totalPlays plays logged",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                summary?.let {
                    Text(
                        text = when {
                            it.totalMs <= 0L -> "0 minutes listened"
                            it.minutes <= 0L -> "Under a minute listened so far"
                            else -> "${it.minutes} minutes listened"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        val topArtists = summary?.artists.orEmpty().take(5)
        if (topArtists.isNotEmpty()) {
            item(key = "history:top-artists") {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                    SectionTitle("Top artists")
                    topArtists.forEachIndexed { index, artist ->
                        Text(
                            text = "${index + 1}. ${artist.title} — ${artist.plays} plays • ${formatMinutes(artist.ms)}",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(vertical = 3.dp),
                        )
                    }
                }
            }
        }

        val topTracks = summary?.songs.orEmpty().take(5)
        if (topTracks.isNotEmpty()) {
            item(key = "history:top-tracks") {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                    SectionTitle("Top tracks")
                    topTracks.forEachIndexed { index, ranked ->
                        Text(
                            text = "${index + 1}. ${ranked.song.title} — ${ranked.song.artist} — ${ranked.plays} plays • ${formatMinutes(ranked.ms)}",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(vertical = 3.dp),
                        )
                    }
                }
            }
        }

        item(key = "history:log-title") {
            Box(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                SectionTitle("History")
            }
        }

        if (entries.isEmpty()) {
            item(key = "history:empty") {
                Text(
                    text = "Nothing played yet. Songs you play will show up here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
            }
        }

        items(
            count = entries.size,
            key = { "${entries[it].videoId}:${entries[it].playedAtMs}:$it" },
        ) { index ->
            val entry = entries[index]
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSongClick(songs, index) }
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AsyncImage(
                    model = entry.thumbnailUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(8.dp)),
                )
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = entry.title,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = if (currentSong?.videoId == entry.videoId && isPlaying) {
                            FontWeight.Bold
                        } else {
                            FontWeight.SemiBold
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${entry.artist} • ${formatPlayedAt(entry.playedAtMs)}",
                        style = MaterialTheme.typography.bodyMedium,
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
                    )
                }
            }
        }

        item(key = "history:bottom") {
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(bottom = 8.dp),
    )
}

private fun formatMinutes(ms: Long): String =
    if (ms < 60_000L) "<1 min" else "${ms / 60_000L} min"

private fun formatPlayedAt(playedAtMs: Long): String {
    if (playedAtMs <= 0L) return ""
    return SimpleDateFormat("M/d/yy h:mm a", Locale.US).format(Date(playedAtMs))
}
