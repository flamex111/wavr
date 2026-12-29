package com.music.wavr.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.wavr.R
import com.music.wavr.data.canvas.AppleArtistArt
import com.music.wavr.data.model.CARD_ART_PX
import com.music.wavr.data.model.DetailPage
import com.music.wavr.data.model.ROW_ART_PX
import com.music.wavr.data.model.ShelfItem
import com.music.wavr.data.model.Song
import com.music.wavr.data.model.artworkAt
import com.music.wavr.data.model.playingRowMatcher
import com.music.wavr.ui.components.DownloadedBadge
import com.music.wavr.ui.components.ExplicitSongTitle
import com.music.wavr.ui.components.SearchPlayingBars
import com.music.wavr.ui.components.longPressMenuClickable
import com.music.wavr.ui.icons.WavrIcons
import com.music.wavr.ui.player.DotArtworkImage
import com.music.wavr.ui.theme.ArtworkPalette

private val Edge = 16.dp
private const val VISIBLE_RANKS = 5

/** The artwork, list and floating controls all meet the same dark tone. */
internal fun ArtworkPalette.forArtist(art: AppleArtistArt?): ArtworkPalette {
    val base = art?.let { Color(it.background) } ?: wash
    val page = when {
        base.luminance() < 0.035f -> base
        else -> lerp(Color.Black, base, 0.21f / maxOf(base.red, base.green, base.blue))
    }
    val key = art?.keyColor?.let { Color(it) } ?: accent
    val action = if (key.luminance() < 0.21f) lerp(key, Color.White, 0.36f) else key
    return copy(
        wash = page,
        background = page,
        elevated = lerp(page, Color.White, 0.11f),
        accent = action,
        onBackground = Color.White,
        onBackgroundVariant = Color.White.copy(alpha = 0.71f),
        divider = Color.White.copy(alpha = 0.085f),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ArtistInfoSheet(page: DetailPage, count: Int, palette: ArtworkPalette, shuffle: () -> Unit, close: () -> Unit) {
    ModalBottomSheet(onDismissRequest = close, containerColor = palette.elevated, contentColor = Color.White) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(page.title, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            listOfNotNull(page.monthlyListenerCount, page.subscriberCountText,
                pluralStringResource(R.plurals.song_count_plural, count, count))
                .filter { it.isNotBlank() }.forEach {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = palette.onBackgroundVariant)
                }
            OutlinedButton(onClick = { close(); shuffle() }) {
                Icon(WavrIcons.Shuffle, null, tint = palette.accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.shuffle), color = Color.White)
            }
            page.description?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ArtistPickCard(
    pick: ShelfItem,
    message: String?,
    palette: ArtworkPalette,
    onClick: () -> Unit,
    onHold: (() -> Unit)?,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Edge).padding(bottom = 12.dp)
            .clip(RoundedCornerShape(16.dp)).background(palette.elevated)
            .longPressMenuClickable(onClick = onClick, onLongClick = onHold).padding(11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DotArtworkImage(
            model = pick.thumbnailUrl.artworkAt(CARD_ART_PX),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(94.dp).clip(RoundedCornerShape(8.dp))
                .background(palette.wash),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(R.string.artist_pick), color = palette.onBackgroundVariant,
                fontSize = 12.sp, lineHeight = 15.sp)
            Text(pick.title, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis,
                fontSize = 16.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)
            if (pick.subtitle.isNotBlank()) {
                Text(pick.subtitle.replaceFirstChar { it.uppercase() }, color = palette.onBackgroundVariant,
                    fontSize = 13.sp, lineHeight = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (!message.isNullOrBlank()) {
                Text(stringResource(R.string.artist_pick_note, message), color = Color.White,
                    fontSize = 14.sp, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

internal data class ArtistRanking(
    val queue: List<Song>,
    val likedCount: Int,
    val filtered: Boolean,
)

internal fun rankArtistSongs(
    songs: List<Song>,
    popularCount: Int?,
    likedOnly: Boolean,
    liked: (Song) -> Boolean,
): ArtistRanking {
    val likedSongs = songs.filter(liked)
    val filtered = likedOnly && likedSongs.isNotEmpty()
    // Match the queue to the visible filter, retaining the remaining ranked songs
    // after the initial five. Album deep cuts never acquire a made-up ranking.
    val queue = if (filtered) likedSongs else songs.take(popularCount ?: 20)
    return ArtistRanking(queue, likedSongs.size, filtered)
}

internal fun LazyListScope.artistPopular(
    page: DetailPage,
    songs: List<Song>,
    current: Song?,
    playing: Boolean,
    liked: (Song) -> Boolean,
    likedOnly: Boolean,
    expanded: Boolean,
    changeFilter: () -> Unit,
    toggleExpanded: () -> Unit,
    palette: ArtworkPalette,
    onSong: (List<Song>, Int) -> Unit,
    onHold: (Song) -> Unit,
) {
    val ranking = rankArtistSongs(songs, page.highlights.popularCount, likedOnly, liked)
    val queue = ranking.queue
    if (queue.isEmpty()) return
    val isCurrent = playingRowMatcher(queue, current)
    item(key = "artist-popular") {
        Row(Modifier.fillMaxWidth().padding(horizontal = Edge).heightIn(min = 46.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(if (ranking.filtered) R.string.auto_liked else R.string.artist_popular),
                fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White,
                letterSpacing = (-0.5).sp, modifier = Modifier.weight(1f),
            )
            if (ranking.likedCount > 0) {
                val label = if (ranking.filtered) stringResource(R.string.artist_clear_filter)
                    else stringResource(R.string.artist_like_filter, ranking.likedCount)
                Box(Modifier.heightIn(min = 44.dp).clip(CircleShape)
                    .semantics { contentDescription = label }.clickable(onClick = changeFilter),
                    contentAlignment = Alignment.Center) {
                    Row(Modifier.clip(CircleShape).background(palette.elevated)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Icon(WavrIcons.HeartFilled, null, tint = palette.accent, modifier = Modifier.size(14.dp))
                        Text(ranking.likedCount.toString(), color = Color.White, fontSize = 13.sp,
                            lineHeight = 16.sp, fontWeight = FontWeight.SemiBold)
                        Icon(if (ranking.filtered) Icons.Rounded.Close else WavrIcons.ChevronRight,
                            null, tint = palette.onBackgroundVariant, modifier = Modifier.size(12.dp))
                    }
                }
            }
        }
    }
    val rows = if (expanded) queue else queue.take(VISIBLE_RANKS)
    itemsIndexed(rows, key = { index, song -> "rank-$index-${song.spotifyId ?: song.videoId}" }) { index, song ->
        val count = page.highlights.playCounts[song.spotifyId ?: song.videoId]
            ?: page.highlights.playCounts[song.videoId]
        RankedSongRow(
            song = song, rank = index + 1, count = count, palette = palette,
            isCurrent = isCurrent(song), playing = playing, liked = liked(song),
            onClick = { onSong(queue, index) }, onHold = { onHold(song) },
        )
    }
    if (queue.size > VISIBLE_RANKS) {
        item(key = "artist-expand") {
            Box(Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
                TextButton(onClick = toggleExpanded) {
                    Text(stringResource(if (expanded) R.string.artist_show_less else R.string.artist_show_more),
                        color = palette.onBackgroundVariant, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RankedSongRow(
    song: Song,
    rank: Int,
    count: String?,
    palette: ArtworkPalette,
    isCurrent: Boolean,
    playing: Boolean,
    liked: Boolean,
    onClick: () -> Unit,
    onHold: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().longPressMenuClickable(onClick = onClick, onLongClick = onHold)) {
        Row(
            Modifier.fillMaxWidth().padding(start = Edge, end = 6.dp)
                .heightIn(min = 56.dp).padding(vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(26.dp), contentAlignment = Alignment.Center) {
                if (isCurrent && playing) SearchPlayingBars(Modifier.size(16.dp))
                else Text(rank.toString(), fontSize = 14.sp, maxLines = 1, color = palette.onBackgroundVariant)
            }
            DotArtworkImage(
                model = song.artworkAt(ROW_ART_PX),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(42.dp).clip(RoundedCornerShape(6.dp)).background(palette.elevated),
            )
            Column(Modifier.weight(1f).padding(horizontal = 11.dp)) {
                ExplicitSongTitle(
                    song = song,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium),
                    color = if (isCurrent) palette.accent else Color.White,
                )
                Text(count ?: song.durationText?.takeIf { it.isNotBlank() } ?: song.artist,
                    color = palette.onBackgroundVariant, fontSize = 12.sp, lineHeight = 17.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            DownloadedBadge(song.videoId, palette.accent)
            if (liked) {
                Icon(WavrIcons.Check, stringResource(R.string.auto_liked),
                    tint = palette.wash, modifier = Modifier.size(15.dp).background(palette.accent, CircleShape)
                        .padding(2.dp))
            }
            IconButton(onClick = onHold, modifier = Modifier.size(44.dp)) {
                Icon(Icons.Rounded.MoreHoriz, stringResource(R.string.more),
                    modifier = Modifier.size(21.dp), tint = palette.onBackgroundVariant)
            }
        }
        HorizontalDivider(modifier = Modifier.padding(start = 94.dp, end = Edge),
            thickness = 0.5.dp, color = palette.divider)
    }
}
