package com.music.wavr.ui.screens


import com.music.wavr.ui.player.DotHeading
import com.music.wavr.ui.player.rememberDotMatrixTheme

import com.music.wavr.ui.player.DotArtworkImage

import com.music.wavr.ui.components.trackArtSize
import com.music.wavr.ui.components.rememberTabletLayout
import com.music.wavr.ui.components.contextClick
import com.music.wavr.sharedui.resources.*
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import com.music.wavr.ui.components.longPressMenuClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import com.music.wavr.ui.components.ShelfRow
import com.music.wavr.ui.components.WavrIce
import com.music.wavr.ui.components.WavrIceBright
import com.music.wavr.ui.components.wavrGlass
import com.music.wavr.ui.components.wavrGlassPill
import com.music.wavr.ui.theme.rememberArtworkPalette
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cached
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material.icons.rounded.Storage
import com.music.wavr.ui.icons.WavrIcons
import com.music.wavr.data.model.CARD_ART_PX
import com.music.wavr.data.model.HomeShelf
import com.music.wavr.data.model.ROW_ART_PX
import com.music.wavr.data.model.ShelfItem
import com.music.wavr.data.model.ShelfLayout
import com.music.wavr.data.model.Song
import com.music.wavr.data.model.TopPick
import com.music.wavr.data.model.TopPickMood
import com.music.wavr.data.model.UiState
import java.util.Locale
import com.music.wavr.data.model.artworkAt
import com.music.wavr.ui.components.MessageState
import com.music.wavr.ui.components.PAGE_GUTTER
import com.music.wavr.ui.components.RowMoreButton
import com.music.wavr.ui.components.PullToRefresh
import com.music.wavr.ui.components.SHELF_CARD_WIDTH
import com.music.wavr.ui.components.VideoThumbnails
import com.music.wavr.ui.components.SearchPlayingBars
import com.music.wavr.ui.components.SignInBanner
import com.music.wavr.ui.components.feedMoreSkeleton
import com.music.wavr.ui.components.feedSkeleton
import com.music.wavr.ui.components.thumbnailBorder
import com.music.wavr.ui.components.trackColumnWidth
import com.music.wavr.ui.player.MeshGradientBackground
import com.music.wavr.ui.player.MeshPalette

/** How far the Listen now heading and feed sit above the shared top inset. */
// Build-time patch anchor: it rewrites the line below to 0.dp, so the
// exact old line lives in this comment and the real lift follows it.
// private val HOME_TITLE_LIFT = 28.dp
private val HOME_TITLE_LIFT = 20.dp

private const val RECENTS_TITLE = "Recents"
private const val RECENT_TRACKS_PER_COLUMN = 4

private fun List<ShelfItem>.playingItemMatcher(song: Song?): (ShelfItem) -> Boolean {
    song ?: return { false }
    // The card that was played, when the shelf holds it, and only that one —
    // see [com.music.wavr.data.model.playingRowMatcher], which rows use.
    if (any { it.videoId == song.videoId }) return { it.videoId == song.videoId }
    val byName = firstOrNull { it.videoId != null && it.title == song.title && it.subtitle == song.artist }
        ?: return { false }
    return { it == byName }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: UiState<List<HomeShelf>>,
    listState: LazyListState,
    /** The tapped item and the recommendation shelf it came from. */
    onItemClick: (ShelfItem, String) -> Unit,
    onRetry: () -> Unit,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    pullState: PullToRefreshState,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues,
    /** The page's heading, or null for none — the desktop's pages carry no heading. */
    title: String?,
    signedIn: Boolean = true,
    onSignIn: (() -> Unit)? = null,
    /**
     * Holding a card rather than tapping it. Every card on the feed answers,
     * whichever kind it is: the caller reads the item the same way it does for
     * a tap, so a track card opens the track menu and a card that points at a
     * collection opens the album / playlist one.
     */
    onItemLongPress: ((ShelfItem) -> Unit)? = null,
    // Explore doesn't page — only Home has a continuation worth following.
    onLoadMore: (() -> Unit)? = null,
    loadingMore: Boolean = false,
    recentlyPlayedLoading: Boolean = false,
    currentSong: Song? = null,
    isPlaying: Boolean = false,
    /**
     * The "Top Picks for You" row above Recents. Null while it has not been
     * built yet, empty when there is nothing to pick from. The row is only
     * drawn by a caller that can act on it, i.e. passes [onTopPickClick].
     */
    topPicks: List<TopPick>? = null,
    topPicksLoading: Boolean = false,
    /** The signed-in account's name, for the personal station's "Name's Station". */
    listenerName: String? = null,
    onTopPickClick: ((TopPick, String) -> Unit)? = null,
    onTopPickLongPress: ((TopPick) -> Unit)? = null,
    /** A Find Your Mood tile, and its name. The shelf is only drawn when this is set. */
    onMoodClick: ((TopPickMood, String) -> Unit)? = null,
    /** Find Your Mood's Show all: every mood and activity. */
    onMoodsShowAll: () -> Unit = {},
    /** Whether the Top Picks and mood artwork may animate — see [LocalArtworkMotion]. */
    artworkMotion: Boolean = true,
    /** The Replay year story's button beside the wordmark, or null for none. See [ReplayYearButton]. */
    replayYear: ReplayYearBadge? = null,
    /**
     * Kept for caller compatibility only. Home no longer wears seasonal
     * decoration — no cap, snow or festive chip — so this is never invoked.
     */
    onSantaCapTap: (() -> Unit)? = null,
    /** Kept for caller compatibility only; see [onSantaCapTap]. */
    holidayDecoration: Boolean = true,
    library: com.music.wavr.data.model.LibraryPage? = null,
) {
    val feed = (state as? UiState.Success)?.data.orEmpty()
    val layout = remember(feed, library) { homeLayout(feed, library) }
    var expanded by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var focusedCover by remember(feed) { mutableStateOf<String?>(null) }
    val ambientArtUrl = focusedCover ?: layout.quick.firstOrNull()?.item?.thumbnailUrl
        ?: layout.shelves.firstOrNull()?.items?.firstOrNull()?.thumbnailUrl
        ?: currentSong?.thumbnailUrl
    val ambientPalette = rememberArtworkPalette(ambientArtUrl, artPx = CARD_ART_PX)
    val light = MaterialTheme.colorScheme.background.red > 0.5f
    // Top Picks' pictures and motion wait for the feed — see LocalArtworkImages.
    val feedReady = state !is UiState.Loading
    CompositionLocalProvider(
        LocalArtworkMotion provides (artworkMotion && feedReady),
        LocalArtworkImages provides feedReady,
    ) {
    // The loops also hold still while the feed is being scrolled — see
    // LocalArtworkScrolling for why that is asked rather than provided.
    PausedWhileScrolling(listState) {

    Box(modifier.fillMaxSize()) {
    PullToRefresh(
        refreshing = refreshing,
        onRefresh = onRefresh,
        state = pullState,
        // Paint the page background here, not just at the app root:
        // iOS overscroll translates the list and reveals this layer —
        // unpainted, that revealed strip flashed as a white sheet on
        // Home scroll in the dark theme.
        modifier = modifier
            .fillMaxSize()
            .background(
                if (light) {
                    val mist = Color(0xFFF2F6FC)
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0f to androidx.compose.ui.graphics.lerp(mist, ambientPalette.accent, 0.24f),
                            0.36f to androidx.compose.ui.graphics.lerp(mist, ambientPalette.wash, 0.14f),
                            0.78f to androidx.compose.ui.graphics.lerp(mist, ambientPalette.accent, 0.08f),
                            1f to MaterialTheme.colorScheme.background,
                        ),
                    )
                } else {
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0f to ambientPalette.wash.copy(alpha = 0.90f),
                            0.32f to ambientPalette.background.copy(alpha = 0.92f),
                            0.82f to androidx.compose.ui.graphics.lerp(MaterialTheme.colorScheme.background, ambientPalette.background, .54f),
                            1f to MaterialTheme.colorScheme.background,
                        ),
                    )
                },
            ),
    ) {
        // Subtle dual ambient glow orbs so frosted glass cards visibly refract album colour.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            ambientPalette.accent.copy(alpha = if (light) .26f else .24f),
                            Color.Transparent,
                        ),
                        center = Offset(220f, 180f),
                        radius = 860f,
                    ),
                )
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            ambientPalette.accent.copy(alpha = if (light) .16f else .14f),
                            Color.Transparent,
                        ),
                        center = Offset(920f, 1180f),
                        radius = 880f,
                    ),
                ),
        )
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            // The heading sits higher than the other tabs' first row: pull the
            // whole feed up by [HOME_TITLE_LIFT] with it.
            // Bottom: the caller's inset already clears the mini-player and
            // the Liquid Glass bar; the extra room keeps the last shelf's
            // captions from ever sliding under that glass.
            contentPadding = PaddingValues(
                top = if (title != null) {
                    (contentPadding.calculateTopPadding() - HOME_TITLE_LIFT).coerceAtLeast(0.dp)
                } else {
                    contentPadding.calculateTopPadding()
                },
                bottom = contentPadding.calculateBottomPadding() + 88.dp,
            ),
        ) {
            if (title != null) {
                item(key = "home-title") { HomeTitle(title, replayYear) }
            }
            if (layout.quick.isNotEmpty()) {
                item(key = "quick-tracks") {
                    if (layout.quick.first().source == "Recently played") {
                        val pages = remember(layout.quick) { layout.quick.chunked(8) }
                        val pager = androidx.compose.foundation.pager.rememberPagerState { pages.size }
                        val first = layout.quick.first().item.videoId
                        LaunchedEffect(first) { pager.scrollToPage(0) }
                        Column(Modifier.fillMaxWidth()) {
                            SectionHeader("Recently played", if (pages.size > 1)
                                "Page " + (pager.currentPage + 1).coerceAtMost(pages.size) + " of " + pages.size else "")
                            androidx.compose.foundation.pager.HorizontalPager(
                                state = pager, modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Top,
                            ) { index ->
                                QuickTracks(pages[index], currentSong, onItemClick, onItemLongPress)
                            }
                        }
                    } else QuickTracks(layout.quick, currentSong, onItemClick, onItemLongPress)
                }
            }
            if (!signedIn && onSignIn != null) {
                item {
                    // Read in this item, so a scroll starting or ending
                    // recomposes the banner alone.
                    SignInBanner(
                        onSignIn = onSignIn,
                        modifier = Modifier.padding(bottom = 8.dp),
                        motion = LocalArtworkMotion.current && !listState.isScrollInProgress,
                    )
                }
            }
            if (onTopPickClick != null) {
                when {
                    !topPicks.isNullOrEmpty() -> item(key = "top-picks") {
                        TopPicksShelf(
                            picks = topPicks,
                            listenerName = listenerName,
                            onClick = onTopPickClick,
                            onLongPress = onTopPickLongPress,
                        )
                    }
                    topPicks == null && topPicksLoading -> topPicksSkeleton()
                }
            }
            if (layout.quick.isEmpty() && layout.shelves.isEmpty()) {
                when (state) {
                    is UiState.Loading -> feedSkeleton()
                    is UiState.Error -> item { MessageState(state.message,
                        actionLabel = stringResource(Res.string.retry), onAction = onRetry) }
                    is UiState.Success -> item { MessageState(stringResource(Res.string.home_empty),
                        actionLabel = stringResource(Res.string.retry), onAction = onRetry) }
                }
            } else {
                itemsIndexedShelves(
                    shelves = layout.shelves,
                    focusCover = { focusedCover = it },
                    expanded = expanded,
                    toggle = { key -> expanded = if (expanded == key) null else key },
                    onItemClick = onItemClick,
                    onItemLongPress = onItemLongPress,
                    currentSong = currentSong,
                    isPlaying = isPlaying,
                )
                if (loadingMore) feedMoreSkeleton()
            }
        }
    }
    }

    }
    }

    if (onLoadMore != null && state is UiState.Success) {
        val loadMore by rememberUpdatedState(onLoadMore)
        // Re-checked on every layout change, rather than on the rising edge of
        // "the tail is in view". A page that appends only a shelf or two leaves
        // the list still near its end, so an edge-triggered effect would never
        // fire a second time: the feed dead-ended at the bottom with no
        // skeleton and no request in flight to explain it. Restarting on
        // [loadingMore] re-checks the moment a page settles, so the next one is
        // asked for while the tail is still on screen to show it loading.
        LaunchedEffect(listState, loadingMore) {
            snapshotFlow {
                val layout = listState.layoutInfo
                (layout.visibleItemsInfo.lastOrNull()?.index ?: -1) to layout.totalItemsCount
            }.collect { (lastVisible, total) ->
                if (!loadingMore && total > 0 && lastVisible >= total - 3) loadMore()
            }
        }
    }
}

/** Recents mirrors the artist page's top-tracks pager; other shelves use square cards. */
private fun androidx.compose.foundation.lazy.LazyListScope.itemsIndexedShelves(
    focusCover: (String) -> Unit,
    expanded: String?,
    toggle: (String) -> Unit,
    shelves: List<HomeShelf>,
    onItemClick: (ShelfItem, String) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
    currentSong: Song?,
    isPlaying: Boolean,
) {
    shelves.forEachIndexed { index, shelf ->
        val shelfKey = "shelf-$index-${shelf.title}"
        val openItem: (ShelfItem) -> Unit = { item -> onItemClick(item, shelf.title) }
        if (shelf.layout == ShelfLayout.LIST && expanded == shelfKey) {
            val playing = shelf.items.playingItemMatcher(currentSong)
            item(key = shelfKey) {
                SectionHeader(title = shelf.title, subtitle = shelf.subtitle,
                    expanded = true, onShowAll = { toggle(shelfKey) })
            }
            items(
                shelf.items,
                key = { entry -> entry.videoId ?: entry.browseId ?: entry.spotifyId ?: entry.title },
                contentType = { "home-list-row" },
            ) { entry ->
                Box(Modifier.fillMaxWidth().padding(horizontal = PAGE_GUTTER, vertical = 4.dp)) {
                    RecentTrackRow(item = entry, onClick = { openItem(entry) },
                        onLongPress = onItemLongPress?.let { { it(entry) } },
                        isCurrent = playing(entry), isPlaying = playing(entry) && isPlaying)
                }
            }
            item { Spacer(Modifier.height(22.dp)) }
        } else item(key = shelfKey) {
            if (shelf.layout == ShelfLayout.LIST ||
                (index == 0 && shelf.title.equals(RECENTS_TITLE, ignoreCase = true))
            ) {
                RecentShelf(
                    shelf = shelf,
                    onShowAll = if (shelf.layout == ShelfLayout.LIST && shelf.items.size > RECENT_TRACKS_PER_COLUMN)
                        ({ toggle(shelfKey) }) else null,
                    onItemClick = openItem,
                    onItemLongPress = onItemLongPress,
                    currentSong = currentSong,
                    isPlaying = isPlaying,
                )
            } else {
                Shelf(
                    shelf = shelf,
                    focusCover = focusCover,
                    onItemClick = openItem,
                    onItemLongPress = onItemLongPress,
                    currentSong = currentSong,
                    isPlaying = isPlaying,
                )
            }
        }
    }
}

/** The same four-rows-per-page treatment used by an artist's Top songs. */
@Composable
private fun RecentShelf(
    onShowAll: (() -> Unit)?,
    shelf: HomeShelf,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
    currentSong: Song?,
    isPlaying: Boolean,
) {
    Column(Modifier.padding(bottom = 34.dp)) {
        SectionHeader(title = shelf.title, subtitle = shelf.subtitle, onShowAll = onShowAll)
        val isCurrentItem = shelf.items.playingItemMatcher(currentSong)
        BoxWithConstraints {
            val columnWidth = trackColumnWidth(maxWidth)
            ShelfRow(
                contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                items(
                    shelf.items.chunked(RECENT_TRACKS_PER_COLUMN),
                    key = { column -> column.firstOrNull()?.let { it.videoId ?: it.browseId ?: it.title } ?: "empty" },
                    contentType = { "home-recent-column" },
                ) { column ->
                    Column(
                        Modifier.width(columnWidth),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        column.forEach { item ->
                            RecentTrackRow(
                                item = item,
                                onClick = { onItemClick(item) },
                                onLongPress = onItemLongPress?.let { { it(item) } },
                                isCurrent = isCurrentItem(item),
                                isPlaying = isCurrentItem(item) && isPlaying,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentTrackRow(
    item: ShelfItem,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)?,
    isCurrent: Boolean,
    isPlaying: Boolean,
) {
    CompactTrackRow(
        title = item.title,
        subtitle = item.subtitle,
        thumbnailUrl = item.thumbnailUrl,
        onClick = onClick,
        onLongPress = onLongPress,
        isCurrent = isCurrent,
        isPlaying = isPlaying,
        isVideo = item.isVideo,
    )
}

/**
 * One row of Recents' four-to-a-column pager. Public so the desktop artist page
 * can list its top songs the same way.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CompactTrackRow(
    title: String,
    subtitle: String,
    thumbnailUrl: String?,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)?,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    /** A music video: its thumbnail at 16:9 rather than squared off. */
    isVideo: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .wavrGlass(
                shape = RoundedCornerShape(20.dp),
                accent = if (isCurrent) WavrIceBright else null,
            )
            .longPressMenuClickable(onClick = onClick, onLongClick = onLongPress)
            .contextClick(onLongPress)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.trackArtSize(60.dp, isVideo)) {
            DotArtworkImage(
                model = thumbnailUrl.artworkAt(ROW_ART_PX),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .clip(RoundedCornerShape(14.dp))
                    .thumbnailBorder(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
            if (isCurrent && isPlaying) SearchPlayingBars(Modifier.align(Alignment.Center))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onLongPress != null) {
            RowMoreButton(onClick = onLongPress)
        }
    }
}

/**
 * Wavr's exact metallic beveled silver W logo mark extracted from the brand
 * asset. Shared by Home, Top Picks and Mixes so the brand stays razor-sharp
 * everywhere.
 */
@Composable
internal fun WavrMark(
    modifier: Modifier = Modifier,
    tint: Color? = null,
) {
    val resolvedTint = tint ?: if (MaterialTheme.colorScheme.background.red > 0.5f) {
        Color(0xFF0A0A0D)
    } else {
        null
    }
    Image(
        painter = painterResource(Res.drawable.wavr_mark_silver),
        contentDescription = null,
        contentScale = ContentScale.Fit,
        colorFilter = resolvedTint?.let { androidx.compose.ui.graphics.ColorFilter.tint(it) },
        modifier = modifier,
    )
}

/** The grid and the full lists share the same tap / long-press dispatch. */
@Composable
private fun QuickTracks(
    tracks: List<HomeTrack>,
    currentSong: Song?,
    onItemClick: (ShelfItem, String) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
) {
    val playing = tracks.map { it.item }.playingItemMatcher(currentSong)
    val colors = MaterialTheme.colorScheme
    val light = colors.background.red > .5f
    // Two across is a phone measurement: at a tablet's width each tile would
    // stretch to twice the size its artwork and two lines of text were drawn
    // for, and a page of eight would stand four rows tall for no reason. The
    // breakpoints keep a tile near its phone width — three across from
    // 600dp, four from 840dp — and every phone, widest included, stays at
    // the two it has always had.
    BoxWithConstraints(Modifier.fillMaxWidth()) {
    val tablet = rememberTabletLayout()
    val columns = when {
        !tablet || maxWidth < 600.dp -> 2
        maxWidth >= 840.dp -> 4
        else -> 3
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = PAGE_GUTTER).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)) {
        tracks.chunked(columns).forEach { rowTracks ->
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                rowTracks.forEach { (item, source) ->
                    val selected = playing(item)
                    val shape = RoundedCornerShape(18.dp)
                    val ink = if (selected) colors.primary else colors.onBackground
                    val frost = if (light) Color.White else colors.onBackground
                    val hold = onItemLongPress?.let { callback -> { callback(item) } }
                    Row(
                        Modifier.weight(1f).clip(shape)
                            .background(Brush.linearGradient(listOf(
                                frost.copy(alpha = if (light) .84f else .16f),
                                (if (selected) colors.primary else frost).copy(
                                    alpha = if (selected) .21f else if (light) .46f else .055f),
                            )))
                            .border(.8.dp, Brush.linearGradient(listOf(
                                if (selected) ink else Color.White.copy(alpha = if (light) .96f else .33f),
                                colors.onBackground.copy(alpha = .05f),
                            )), shape)
                            .longPressMenuClickable(onClick = { onItemClick(item, source) }, onLongClick = hold)
                            .contextClick(hold).padding(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        DotArtworkImage(
                            model = item.thumbnailUrl.artworkAt(ROW_ART_PX),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(46.dp).clip(RoundedCornerShape(13.dp))
                                .background(colors.surfaceVariant),
                        )
                        Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                            Text(item.title, style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold, color = ink, maxLines = 1,
                                overflow = TextOverflow.Ellipsis)
                            Text(item.subtitle.substringBefore(" · "), style = MaterialTheme.typography.bodySmall,
                                color = colors.onBackground.copy(alpha = .72f), maxLines = 1,
                                overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                // A short last row keeps the tiles the width of the full
                // rows above it, rather than stretching to fill the page.
                repeat(columns - rowTracks.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
    }
}

/**
 * Home's heading: ONLY the exact metallic beveled silver W logo mark centered
 * cleanly beside the Replay pill — no old cursive wordmark.
 */
@Composable
private fun HomeTitle(
    title: String,
    replayYear: ReplayYearBadge? = null,
    modifier: Modifier = Modifier,
) {
    val style = MaterialTheme.typography.displayLarge
    val logoHeight = with(androidx.compose.ui.platform.LocalDensity.current) {
        (style.fontSize * LOGO_TO_FONT).toDp()
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = PAGE_GUTTER, end = PAGE_GUTTER, top = 4.dp, bottom = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        WavrMark(Modifier.height(logoHeight * 2.35f).aspectRatio(1.48f))
        if (replayYear != null) {
            Spacer(Modifier.height(4.dp))
            ReplayYearButton(replayYear, height = logoHeight * .86f)
        }
        Spacer(Modifier.height(10.dp))
        if (rememberDotMatrixTheme()) {
            DotHeading("Music", modifier = Modifier.padding(bottom = 6.dp))
        }
    }
}

/*
 * Build-time patch anchors (v1.3d patch 2): exact old lines live in this
 * comment for that patch step to rewrite instead of the code above.
                    .height(logoHeight)
                    .aspectRatio(LOGO_ASPECT),
                Spacer(Modifier.width(14.dp))
                ReplayYearButton(replayYear, height = logoHeight * 0.68f)
 * The home-chip step likewise rewrites the old title column line:
Column(modifier = modifier.padding(horizontal = PAGE_GUTTER, vertical = 8.dp)) {
        // The wordmark, and
 */
/** ic_logo's viewport, 58 x 12.4. The v1.2b build patch rewrites the
 * old arcs aspect below and the old Res.drawable.ic_logo reference;
 * keep both anchors so the patch still matches (comment only). */
// private const val LOGO_ASPECT = 730f / 484f
private const val LOGO_ASPECT = 58f / 12.4f

/** The wordmark height against the heading font size, as before. */
private const val LOGO_TO_FONT = 0.45f

/** Shared by Home, Explore and Library. Long lists can be unfolded in place. */
@Composable
internal fun SectionHeader(title: String, subtitle: String = "", onShowAll: (() -> Unit)? = null, expanded: Boolean = false) {
    val displayTitle = if (title == "Recently played") title else localizeShelfTitle(title)
    val displaySubtitle = localizeShelfSubtitle(subtitle)
    Row(
        modifier = Modifier
            .padding(horizontal = PAGE_GUTTER, vertical = 16.dp)
            .fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Editorial ice tick: every shelf heading opens with the same
        // frequency mark, no gold, no seasonal trim.
        Box(
            Modifier
                .width(4.dp)
                .height(30.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(
                    Brush.verticalGradient(listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primary.copy(alpha = .24f))),
                ),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = displayTitle,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (displaySubtitle.isNotBlank()) {
                Text(
                    text = displaySubtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        if (onShowAll != null) {
            Text(
                text = if (expanded) stringResource(Res.string.show_less) else stringResource(Res.string.show_all),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .wavrGlassPill(shape = CircleShape, accent = MaterialTheme.colorScheme.primary)
                    .clickable(onClick = onShowAll)
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            )
        }
    }
}
@Composable
internal fun localizeShelfTitle(title: String): String {
    val trimmed = title.trim()
    return when {
        trimmed.equals("Recents", ignoreCase = true) ||
            trimmed.equals("Recently played", ignoreCase = true) ||
            trimmed.equals("Gần đây", ignoreCase = true) ||
            trimmed.equals("最近", ignoreCase = true) ->
            stringResource(Res.string.shelf_recents)
        trimmed.equals("Playlists", ignoreCase = true) ||
            trimmed.equals("Danh sách phát", ignoreCase = true) ||
            trimmed.equals("再生リスト", ignoreCase = true) ->
            stringResource(Res.string.playlists)
        trimmed.equals("Albums", ignoreCase = true) ||
            trimmed.equals("Album", ignoreCase = true) ||
            trimmed.equals("アルバム", ignoreCase = true) ->
            stringResource(Res.string.albums)
        trimmed.equals("Artists", ignoreCase = true) ||
            trimmed.equals("Nghệ sĩ", ignoreCase = true) ||
            trimmed.equals("アーティスト", ignoreCase = true) ->
            stringResource(Res.string.artists)
        trimmed.equals("Subscriptions", ignoreCase = true) ||
            trimmed.equals("Đã đăng ký", ignoreCase = true) ||
            trimmed.equals("登録チャンネル", ignoreCase = true) ->
            stringResource(Res.string.subscriptions)
        trimmed.equals("Trending community playlists", ignoreCase = true) ||
            trimmed.equals("Danh sách phát cộng đồng thịnh hành", ignoreCase = true) ||
            trimmed.equals("Danh sách phát thịnh hành trong cộng đồng người dùng", ignoreCase = true) ||
            trimmed.equals("急上昇のコミュニティ再生リスト", ignoreCase = true) ->
            stringResource(Res.string.shelf_trending_community_playlists)
        trimmed.equals("Featured playlists for you", ignoreCase = true) ||
            trimmed.equals("Danh sách phát đề xuất cho bạn", ignoreCase = true) ||
            trimmed.equals("Danh sách phát nổi bật dành cho bạn", ignoreCase = true) ||
            trimmed.equals("おすすめの再生リスト", ignoreCase = true) ->
            stringResource(Res.string.shelf_featured_playlists_for_you)
        trimmed.equals("Quick picks", ignoreCase = true) ||
            trimmed.equals("Lựa chọn nhanh", ignoreCase = true) ||
            trimmed.equals("Chọn nhanh đài phát", ignoreCase = true) ||
            trimmed.equals("クイック ミックス", ignoreCase = true) ->
            stringResource(Res.string.shelf_quick_picks)
        trimmed.equals("Listen again", ignoreCase = true) ||
            trimmed.equals("Nghe lại", ignoreCase = true) ||
            trimmed.equals("もう一度聴く", ignoreCase = true) ->
            stringResource(Res.string.shelf_listen_again)
        trimmed.equals("Mixed for you", ignoreCase = true) ||
            trimmed.equals("Dành riêng cho bạn", ignoreCase = true) ||
            trimmed.equals("ミックス", ignoreCase = true) ->
            stringResource(Res.string.shelf_mixed_for_you)
        trimmed.startsWith("Similar to", ignoreCase = true) -> {
            val rest = trimmed.substring(10).trim()
            stringResource(Res.string.shelf_similar_to, rest)
        }
        trimmed.startsWith("Tương tự như", ignoreCase = true) -> {
            val rest = trimmed.substring(12).trim()
            stringResource(Res.string.shelf_similar_to, rest)
        }
        trimmed.equals("Forgotten favorites", ignoreCase = true) ||
            trimmed.equals("Giai điệu quen thuộc", ignoreCase = true) ||
            trimmed.equals("よく聴いたお気に入りの曲", ignoreCase = true) ->
            stringResource(Res.string.shelf_forgotten_favorites)
        trimmed.equals("Recommended music videos", ignoreCase = true) ||
            trimmed.equals("Video âm nhạc đề xuất", ignoreCase = true) ||
            trimmed.equals("おすすめのミュージック ビデオ", ignoreCase = true) ->
            stringResource(Res.string.shelf_recommended_music_videos)
        trimmed.equals("From your library", ignoreCase = true) ||
            trimmed.equals("Từ thư viện của bạn", ignoreCase = true) ||
            trimmed.equals("ライブラリから", ignoreCase = true) ->
            stringResource(Res.string.shelf_from_your_library)
        trimmed.equals("Charts", ignoreCase = true) ||
            trimmed.equals("Bảng xếp hạng", ignoreCase = true) ||
            trimmed.equals("チャート", ignoreCase = true) ->
            stringResource(Res.string.shelf_charts)
        trimmed.equals("New releases", ignoreCase = true) ||
            trimmed.equals("Bản phát hành mới", ignoreCase = true) ||
            trimmed.equals("最新リリース", ignoreCase = true) ->
            stringResource(Res.string.shelf_new_releases)
        trimmed.equals("Top music videos", ignoreCase = true) ||
            trimmed.equals("Video âm nhạc hàng đầu", ignoreCase = true) ||
            trimmed.equals("人気のミュージック ビデオ", ignoreCase = true) ->
            stringResource(Res.string.shelf_top_music_videos)
        trimmed.equals("For you", ignoreCase = true) ||
            trimmed.equals("Dành cho bạn", ignoreCase = true) ||
            trimmed.equals("あなたへのおすすめ", ignoreCase = true) ->
            stringResource(Res.string.shelf_for_you)
        trimmed.equals("Hits today", ignoreCase = true) ||
            trimmed.equals("Today's Hits", ignoreCase = true) ||
            trimmed.equals("Bản hit hôm nay", ignoreCase = true) ||
            trimmed.equals("今日のヒット曲", ignoreCase = true) ->
            stringResource(Res.string.shelf_hits_today)
        trimmed.equals("Artists on the rise", ignoreCase = true) ||
            trimmed.equals("Nghệ sĩ đang lên", ignoreCase = true) ->
            stringResource(Res.string.shelf_artists_on_the_rise)
        trimmed.equals("Concerts", ignoreCase = true) ||
            trimmed.equals("Buổi hòa nhạc", ignoreCase = true) ||
            trimmed.equals("コンサート", ignoreCase = true) ->
            stringResource(Res.string.shelf_concerts)
        trimmed.startsWith("Shorts", ignoreCase = true) ||
            trimmed.equals("Shorts nổi bật", ignoreCase = true) ||
            trimmed.equals("ショート", ignoreCase = true) ->
            stringResource(Res.string.shelf_shorts)
        trimmed.equals("Trending", ignoreCase = true) ||
            trimmed.equals("Thịnh hành", ignoreCase = true) ||
            trimmed.equals("急上昇", ignoreCase = true) ->
            stringResource(Res.string.shelf_trending)
        else -> title
    }
}
@Composable
internal fun localizeShelfSubtitle(subtitle: String): String {
    if (subtitle.contains("YouTube Music", true) || subtitle.contains("YouTube Video", true))
        return subtitle.replace(Regex("(?i)youtube (music|video)s?"), "").trim(' ', '·', '•', '-', '|')

    val trimmed = subtitle.trim()
    return when {
        trimmed.equals("TOP TUNES RIGHT NOW", ignoreCase = true) ||
            trimmed.equals("Top tunes right now", ignoreCase = true) ||
            trimmed.equals("Giai điệu hàng đầu hiện nay", ignoreCase = true) ||
            trimmed.equals("注目の曲", ignoreCase = true) ->
            stringResource(Res.string.shelf_top_tunes_right_now)
        trimmed.equals("From the community", ignoreCase = true) ||
            trimmed.equals("Từ cộng đồng", ignoreCase = true) ||
            trimmed.equals("コミュニティより", ignoreCase = true) ->
            stringResource(Res.string.shelf_from_the_community)
        trimmed.equals("YouTube Charts", ignoreCase = true) ||
            trimmed.equals("Bảng xếp hạng YouTube", ignoreCase = true) ||
            trimmed.equals("YouTube チャート", ignoreCase = true) ->
            stringResource(Res.string.shelf_youtube_charts)
        else -> subtitle
    }
}

@Composable
internal fun localizeCardSubtitle(subtitle: String): String {
    if (subtitle.contains("YouTube Music", true) || subtitle.contains("YouTube Video", true))
        return subtitle.replace(Regex("(?i)youtube (music|video)s?"), "").trim(' ', '·', '•', '-', '|')

    if (subtitle.isBlank()) return subtitle
    val delimiter = " • "
    val parts = subtitle.split(delimiter)
    val songLabel = stringResource(Res.string.shelf_song_item)
    val singleLabel = stringResource(Res.string.shelf_single)
    val chartLabel = stringResource(Res.string.shelf_chart)
    val playlistLabel = stringResource(Res.string.playlist)
    val localizedParts = parts.map { part ->
        val trimmed = part.trim()
        val lower = trimmed.lowercase(Locale.ROOT)
        when {
            trimmed.equals("Song", ignoreCase = true) || trimmed.equals("Titre", ignoreCase = true) ||
                trimmed.equals("Bài hát", ignoreCase = true) || trimmed.equals("曲", ignoreCase = true) -> songLabel
            trimmed.equals("Single", ignoreCase = true) || trimmed.equals("Đĩa đơn", ignoreCase = true) ||
                trimmed.equals("シングル", ignoreCase = true) -> singleLabel
            trimmed.equals("Chart", ignoreCase = true) || trimmed.equals("Bảng xếp hạng", ignoreCase = true) ||
                trimmed.equals("チャート", ignoreCase = true) -> chartLabel
            trimmed.equals("Playlist", ignoreCase = true) || trimmed.equals("Danh sách phát", ignoreCase = true) ||
                trimmed.equals("再生リスト", ignoreCase = true) -> playlistLabel
            lower.endsWith(" views") || lower.endsWith(" view") || lower.endsWith(" lượt xem") ||
                lower.endsWith(" 回視聴") || lower.endsWith("回視聴") -> {
                val count = trimmed.substringBeforeLast(' ', "").trim()
                if (count.any { it.isDigit() }) stringResource(Res.string.card_views_format, count) else part
            }
            lower.endsWith(" plays") || lower.endsWith(" play") || lower.endsWith(" lượt phát") ||
                lower.endsWith(" 回再生") || lower.endsWith("回再生") -> {
                val count = trimmed.substringBeforeLast(' ', "").trim()
                if (count.any { it.isDigit() }) stringResource(Res.string.card_plays_format, count) else part
            }
            lower.endsWith(" songs") || lower.endsWith(" song") || lower.endsWith(" bài hát") ||
                lower.endsWith(" 曲") || lower.endsWith("曲") -> {
                val count = trimmed.substringBeforeLast(' ', "").trim()
                if (count.any { it.isDigit() }) stringResource(Res.string.card_songs_format, count) else part
            }
            else -> part
        }
    }
    return localizedParts.joinToString(delimiter)
}

/**
 * [leadingCard] rides at the head of the row, ahead of the content — the
 * Library tab's "New playlist" tile, which belongs among the playlists rather
 * than in a bar somewhere above them. [onItemLongPress] opens the album /
 * playlist menu, and is null only where a card points at something with no
 * track list behind it to act on.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Shelf(
    shelf: HomeShelf,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)? = null,
    leadingCard: (@Composable () -> Unit)? = null,
    currentSong: Song? = null,
    isPlaying: Boolean = false,
    focusCover: ((String) -> Unit)? = null,
) {
    val row = androidx.compose.foundation.lazy.rememberLazyListState()
    val onFocus by rememberUpdatedState(focusCover)
    if (focusCover != null) LaunchedEffect(row, shelf.items) {
        snapshotFlow {
            if (!row.isScrollInProgress) null else {
                val info = row.layoutInfo
                val middle = (info.viewportEndOffset + info.viewportStartOffset) / 2
                info.visibleItemsInfo.minByOrNull {
                    kotlin.math.abs(it.offset + it.size / 2 - middle)
                }?.index
            }
        }.collect { index ->
            index?.let { shelf.items.getOrNull(it)?.thumbnailUrl }?.let { onFocus?.invoke(it) }
        }
    }
    Column(Modifier.padding(bottom = 22.dp)) {
        SectionHeader(shelf.title, shelf.subtitle)
        val isCurrentItem = shelf.items.playingItemMatcher(currentSong)
        ShelfRow(
            state = row,
            contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            leadingCard?.let { card -> item(key = "leading") { card() } }
            items(
                shelf.items,
                key = { item -> item.videoId ?: item.browseId ?: item.spotifyId ?: item.title },
                contentType = { item -> if (item.isVideo) "home-video-card" else "home-card" },
            ) { item ->
                if (shelf.layout == ShelfLayout.VIDEO) {
                    VideoShelfCard(
                        item = item,
                        onClick = { onItemClick(item) },
                        onLongPress = onItemLongPress?.let { { it(item) } },
                        isCurrent = isCurrentItem(item),
                        isPlaying = isCurrentItem(item) && isPlaying,
                    )
                } else {
                    ShelfCard(
                        item = item,
                        onClick = { onItemClick(item) },
                        onLongPress = onItemLongPress?.let { { it(item) } },
                        isCurrent = isCurrentItem(item),
                        isPlaying = isCurrentItem(item) && isPlaying,
                    )
                }
            }
        }
    }
}

/**
 * A music video, as the web player lays one out: the thumbnail at its own
 * 16:9 rather than cropped into a square, the title and credit under it. About
 * as tall as the square cards, so a video shelf sits in the feed's rhythm.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoShelfCard(
    item: ShelfItem,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)? = null,
    modifier: Modifier = Modifier.width(VIDEO_CARD_WIDTH),
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    titleColor: Color = MaterialTheme.colorScheme.onBackground,
    subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    placeholderColor: Color = MaterialTheme.colorScheme.surfaceVariant,
) {
    Column(
        modifier = modifier
            .longPressMenuClickable(onClick = onClick, onLongClick = onLongPress)
            .contextClick(onLongPress),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(VIDEO_ASPECT)
                .clip(RoundedCornerShape(20.dp))
                .border(
                    1.dp,
                    if (isCurrent) WavrIce.copy(alpha = 0.65f) else WavrIce.copy(alpha = 0.18f),
                    RoundedCornerShape(20.dp),
                )
                .background(placeholderColor),
        ) {
            val videoThumb = item.thumbnailUrl?.takeIf { it.isNotBlank() }
                ?: item.videoId?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }
            DotArtworkImage(
                model = videoThumb,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            // A cinematic foot: the still darkens towards its caption.
            Box(
                Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            0.55f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.28f),
                        ),
                    ),
            )
            if (isCurrent && isPlaying) SearchPlayingBars(Modifier.align(Alignment.Center))
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = item.title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = titleColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = localizeCardSubtitle(item.subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = subtitleColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A music video's frame, or a square one when the listener asked for that — see [VideoThumbnails]. */
val VIDEO_ASPECT: Float get() = if (VideoThumbnails.square) 1f else 16f / 9f

/** Wide enough that a 16:9 card stands about as tall as a square [SHELF_CARD_WIDTH] one. */
val VIDEO_CARD_WIDTH: Dp get() = if (VideoThumbnails.square) SHELF_CARD_WIDTH else 276.dp

/**
 * A card that isn't a thing yet — the dashed "New playlist" tile at the head
 * of the Library's playlist row, sized to sit in line with the covers beside
 * it rather than as a button bolted above them.
 */
@Composable
internal fun NewShelfCard(
    icon: ImageVector,
    label: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.width(SHELF_CARD_WIDTH),
    /** A full-colour mark drawn in place of [icon], for a card that stands for a brand. */
    logo: DrawableResource? = null,
) {
    // Same full-tile shape as ShelfCard, caption inside, so a row mixing
    // this tile with covers stands one height.
    val isDarkTile = MaterialTheme.colorScheme.background.red < 0.5f &&
        MaterialTheme.colorScheme.background.green < 0.5f &&
        MaterialTheme.colorScheme.background.blue < 0.5f
    Box(
        modifier = modifier
            .aspectRatio(0.86f)
            .clip(RoundedCornerShape(26.dp))
            .background(
                if (isDarkTile) {
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.18f),
                            Color(0xFF141E2A).copy(alpha = 0.78f),
                        ),
                    )
                } else {
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.92f),
                            Color(0xFFE4ECF4).copy(alpha = 0.88f),
                        ),
                    )
                },
            )
            .border(
                0.95.dp,
                Brush.linearGradient(
                    if (isDarkTile) {
                        listOf(
                            Color.White.copy(alpha = 0.50f),
                            WavrIce.copy(alpha = 0.26f),
                            Color.White.copy(alpha = 0.10f),
                        )
                    } else {
                        listOf(
                            Color.White,
                            Color(0xFF8CA2B8).copy(alpha = 0.28f),
                        )
                    },
                ),
                RoundedCornerShape(26.dp),
            )
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = 52.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (logo != null) {
                Icon(
                    painter = painterResource(logo),
                    contentDescription = null,
                    tint = if (isDarkTile) Color.White else Color(0xFF13202E),
                    modifier = Modifier.size(48.dp),
                )
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isDarkTile) WavrIceBright else Color(0xFF1D4E6B),
                    modifier = Modifier.size(40.dp),
                )
            }
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = if (isDarkTile) Color.White else Color(0xFF13202E),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isDarkTile) Color.White.copy(alpha = 0.72f) else Color(0xFF4A6076),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

/**
 * A device-folder card: mesh gradient in the folder's colours with its glyph
 * on top. One composable for local music, WebDAV and SMB rather than three
 * copies of the same box.
 */
@Composable
private fun ServiceCard(colors: List<Color>, trackKey: String, icon: ImageVector) {
    val palette = remember { MeshPalette(colors) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(20.dp)),
        contentAlignment = Alignment.Center,
    ) {
        MeshGradientBackground(
            palette = palette,
            trackKey = trackKey,
            continuous = true,
            blurRadius = 24.dp,
        )
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(40.dp),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ShelfCard(
    item: ShelfItem,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)? = null,
    modifier: Modifier = Modifier.width(SHELF_CARD_WIDTH),
    /** Set on a Library playlist card that's in [AppSettings.pinnedPlaylists][com.music.wavr.data.settings.AppSettings.pinnedPlaylists]. */
    isPinned: Boolean = false,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
) {
    // Clean card: artwork alone in its frame, caption in plain text
    // under it. Playlist covers already print their own title, so a
    // caption floated over the foot doubled every word (Krishna,
    // 2026-12-30: overlapping text on Charts cards).
    val isLocalTile = item.browseId in setOf(
        "local:downloads",
        "local:all",
        "local:cache",
        "local:webdav",
        "local:smb",
    )
    if (isLocalTile) {
        Column(
            modifier = modifier
                .longPressMenuClickable(onClick = onClick, onLongClick = onLongPress)
                .contextClick(onLongPress),
        ) {
            when (item.browseId) {
                "local:downloads" -> {
                    val palette = remember { MeshPalette(listOf(Color(0xFF1E3C72), Color(0xFF2A5298))) }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(24.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        MeshGradientBackground(
                            palette = palette,
                            trackKey = "local:downloads",
                            continuous = true,
                            blurRadius = 24.dp,
                        )
                        Icon(
                            imageVector = WavrIcons.Download,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(40.dp),
                        )
                    }
                }
                "local:all" -> ServiceCard(
                    colors = listOf(Color(0xFF134E5E), Color(0xFF71B280)),
                    trackKey = "local:all",
                    icon = Icons.Rounded.LibraryMusic,
                )
                "local:cache" -> ServiceCard(
                    colors = listOf(Color(0xFF42275A), Color(0xFF734B6D)),
                    trackKey = "local:cache",
                    icon = Icons.Rounded.Cached,
                )
                "local:webdav" -> ServiceCard(
                    colors = listOf(Color(0xFF3A1C71), Color(0xFFD76D77)),
                    trackKey = "local:webdav",
                    icon = Icons.Rounded.Folder,
                )
                else -> ServiceCard(
                    colors = listOf(Color(0xFF0F2027), Color(0xFF2C5364)),
                    trackKey = "local:smb",
                    icon = Icons.Rounded.Storage,
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 2.dp, end = 2.dp, top = 10.dp),
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val displaySubtitle = localizeCardSubtitle(item.subtitle)
                if (displaySubtitle.isNotBlank()) {
                    Text(
                        text = displaySubtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        return
    }

    val customCover = com.music.wavr.ui.components.CustomCovers.overrides.value[item.browseId]
    val isLikedCard = item.title.equals("Liked Songs", ignoreCase = true) ||
        item.title.equals("Liked Music", ignoreCase = true) ||
        item.browseId?.contains("liked", ignoreCase = true) == true ||
        item.browseId == "FEmusic_liked_videos"
    val effectiveArtwork = customCover ?: item.thumbnailUrl?.takeUnless { isLikedCard && it.contains("1-wavr-badge") }?.artworkAt(CARD_ART_PX)
    val shape = remember { RoundedCornerShape(26.dp) }
    val displaySubtitle = localizeCardSubtitle(item.subtitle)
    val kindPill = when {
        isLikedCard -> "Playlist"
        item.videoId != null -> "Single"
        item.browseId?.startsWith("VL") == true || item.browseId?.contains("playlist", ignoreCase = true) == true -> "Playlist"
        item.subtitle.contains("playlist", ignoreCase = true) -> "Playlist"
        item.subtitle.contains("single", ignoreCase = true) -> "Single"
        item.subtitle.split(" ", "·").any { it.equals("EP", true) } -> "EP"
        item.subtitle.contains("artist", ignoreCase = true) -> "Artist"
        else -> "Album"
    }
    // Layered rounded-squircle card matching the reference: crisp full-bleed
    // cover fading into a blurred bottom half, luminous specular rim, floating
    // centered white title & subtitle (no inner box), and glass pills.
    Box(
        modifier = modifier
            .aspectRatio(0.86f)
            .clip(shape)
            .background(
                if (isLikedCard && customCover == null) {
                    Brush.linearGradient(
                        listOf(Color(0xFF28415C), Color(0xFF142131), Color(0xFF0A121C)),
                    )
                } else {
                    Brush.verticalGradient(
                        listOf(
                            MaterialTheme.colorScheme.surfaceVariant,
                            MaterialTheme.colorScheme.surfaceVariant,
                        ),
                    )
                },
            )
            .border(
                width = if (isCurrent) 1.25.dp else 1.dp,
                brush = Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = if (isCurrent) 0.72f else 0.52f),
                        WavrIce.copy(alpha = if (isCurrent) 0.40f else 0.22f),
                        Color.White.copy(alpha = 0.12f),
                    ),
                ),
                shape = shape,
            )
            .longPressMenuClickable(onClick = onClick, onLongClick = onLongPress)
            .contextClick(onLongPress),
    ) {
        if (isLikedCard && customCover == null) {
            // Clean frosted ice-glass Liked Songs tile with new silver W mark (no black circle / old cursive).
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(WavrIceBright.copy(alpha = 0.22f), Color.Transparent),
                            radius = 380f,
                        ),
                    ),
            )
            WavrMark(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(bottom = 52.dp)
                    .size(width = 78.dp, height = 52.dp),
            )
        } else {
            DotArtworkImage(
                model = effectiveArtwork,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            DotArtworkImage(
                model = effectiveArtwork,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            brush = Brush.verticalGradient(
                                0.42f to Color.Transparent,
                                0.82f to Color.Black,
                                1f to Color.Black,
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                    }
                    .blur(20.dp, BlurredEdgeTreatment.Rectangle),
            )
        }
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.White.copy(alpha = 0.08f),
                        0.20f to Color.Transparent,
                        0.44f to Color.Transparent,
                        0.72f to Color(0xFF080E1B).copy(alpha = .46f),
                        1f to Color(0xFF080E1B).copy(alpha = .74f),
                    ),
                ),
        )
        if (isPinned) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.36f))
                    .border(0.75.dp, Color.White.copy(alpha = 0.42f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = WavrIcons.Pin,
                    contentDescription = stringResource(Res.string.pinned),
                    tint = WavrIceBright,
                    modifier = Modifier.size(13.dp),
                )
            }
        }
        if (isCurrent && isPlaying) {
            SearchPlayingBars(Modifier.align(Alignment.Center).padding(bottom = 44.dp))
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.2).sp,
                ),
                color = Color.White,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (displaySubtitle.isNotBlank()) {
                Text(
                    text = displaySubtitle,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                    color = Color.White.copy(alpha = 0.80f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 1.dp),
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = kindPill,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White.copy(alpha = 0.95f),
                    maxLines = 1,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.White.copy(alpha = 0.24f), Color.White.copy(alpha = 0.10f)),
                            ),
                            CircleShape,
                        )
                        .border(
                            0.75.dp,
                            Brush.verticalGradient(
                                listOf(Color.White.copy(alpha = 0.56f), Color.White.copy(alpha = 0.14f)),
                            ),
                            CircleShape,
                        )
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                )
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.White.copy(alpha = 0.24f), Color.White.copy(alpha = 0.10f)),
                            ),
                            CircleShape,
                        )
                        .border(
                            0.75.dp,
                            Brush.verticalGradient(
                                listOf(Color.White.copy(alpha = 0.56f), Color.White.copy(alpha = 0.14f)),
                            ),
                            CircleShape,
                        )
                        .clickable(onClick = { onLongPress?.invoke() ?: onClick() }),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NorthEast,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
        }
    }
}
