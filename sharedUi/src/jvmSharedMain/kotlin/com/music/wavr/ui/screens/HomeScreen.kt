package com.music.wavr.ui.screens

import coil3.compose.AsyncImage

import com.music.wavr.ui.player.DotHeading
import com.music.wavr.ui.player.rememberDotMatrixTheme

import com.music.wavr.ui.player.DotArtworkImage

import com.music.wavr.ui.components.trackArtSize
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import com.music.wavr.ui.components.ShelfRow
import com.music.wavr.ui.components.ShimmerBox
import com.music.wavr.ui.components.WavrIce
import com.music.wavr.ui.components.WavrIceBright
import com.music.wavr.ui.components.WavrIceDeep
import com.music.wavr.ui.components.wavrGlass
import com.music.wavr.ui.components.wavrGlassPill
import com.music.wavr.ui.theme.rememberArtworkPalette
import androidx.compose.foundation.Canvas
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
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
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.util.lerp
import kotlin.math.absoluteValue
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cached
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material.icons.rounded.Storage
import com.music.wavr.ui.icons.WavrIcons
import com.music.wavr.data.model.CARD_ART_PX
import com.music.wavr.data.model.HEADER_ART_PX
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
import com.music.wavr.ui.components.recentlyPlayedSkeleton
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
    /** A Home topic chip was tapped: play songs for that topic. Query text is passed. */
    onTopicChipTap: ((String) -> Unit)? = null,
) {
    // The immersive hero leads with real feed data: the first item of the
    // lead shelf (New releases first, as the feed itself is ordered), with
    // artwork to fill the frame. The shelf below still shows it in place —
    // the hero is a doorway into the same item, not a replacement shelf.
    val heroShelf = (state as? UiState.Success<List<HomeShelf>>)?.data
        ?.sortedBy { if (it.title.contains("new releases", ignoreCase = true)) 0 else 1 }
        ?.firstOrNull { shelf -> shelf.items.any { !it.thumbnailUrl.isNullOrBlank() } }
    val heroItems = remember(heroShelf) {
        heroShelf?.items
            ?.filter { !it.thumbnailUrl.isNullOrBlank() }
            ?.distinctBy { it.videoId ?: it.browseId ?: it.title }
            ?.take(6)
            .orEmpty()
    }
    var activeHeroIndex by remember { mutableStateOf(0) }
    val ambientArtUrl = heroItems.getOrNull(activeHeroIndex)?.thumbnailUrl
        ?: heroItems.firstOrNull()?.thumbnailUrl
        ?: currentSong?.thumbnailUrl
    val ambientPalette = rememberArtworkPalette(ambientArtUrl, artPx = CARD_ART_PX)
    // Music / Podcasts / Audiobooks open at once: the shelves are already
    // here, so a tap only narrows what is drawn — no fetch, no spinner,
    // and no Explore page coming back to hold them.
    var homeSection by remember { mutableStateOf("All") }
    var selectedTopic by remember { mutableStateOf<String?>(null) }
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
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0f to ambientPalette.wash.copy(alpha = 0.56f),
                        0.32f to ambientPalette.background.copy(alpha = 0.65f),
                        0.66f to MaterialTheme.colorScheme.background,
                        1f to MaterialTheme.colorScheme.background,
                    ),
                ),
            ),
    ) {
        // Subtle dual ambient glow orbs so frosted glass cards visibly refract tone.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            ambientPalette.accent.copy(alpha = 0.16f),
                            Color.Transparent,
                        ),
                        center = Offset(220f, 180f),
                        radius = 780f,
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
            // Immersive glass hero carousel (inspired by layered floating glass cards).
            if (homeSection == "All" || homeSection == "Music") {
                val shelf = heroShelf
                when {
                    shelf != null && heroItems.isNotEmpty() -> item(key = "home-hero") {
                        HomeHeroCarousel(
                            shelfTitle = shelf.title,
                            items = heroItems,
                            currentSong = currentSong,
                            isPlaying = isPlaying,
                            onActiveIndexChanged = { activeHeroIndex = it },
                            onItemClick = { clicked -> onItemClick(clicked, shelf.title) },
                            onItemLongPress = onItemLongPress,
                        )
                    }
                    state is UiState.Loading -> item(key = "home-hero-skeleton") {
                        ShimmerBox(
                            modifier = Modifier
                                .padding(horizontal = 32.dp)
                                .padding(top = 6.dp, bottom = 22.dp)
                                .fillMaxWidth()
                                .aspectRatio(HERO_ASPECT),
                            shape = RoundedCornerShape(32.dp),
                        )
                    }
                }
            }
            item(key = "home-sections") {
                val isDarkHome = MaterialTheme.colorScheme.background.red < 0.5f &&
                    MaterialTheme.colorScheme.background.green < 0.5f &&
                    MaterialTheme.colorScheme.background.blue < 0.5f
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = PAGE_GUTTER, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf("All", "Music", "Podcasts", "Audiobooks").forEach { section ->
                        val active = homeSection == section
                        val interaction = remember(section) { MutableInteractionSource() }
                        val pressed by interaction.collectIsPressedAsState()
                        val pressScale by animateFloatAsState(
                            if (pressed) 0.94f else 1f, tween(130), label = "section-press",
                        )
                        val chipTextColor = when {
                            active && isDarkHome -> Color(0xFF071019)
                            active -> Color.White
                            isDarkHome -> Color.White.copy(alpha = 0.92f)
                            else -> Color(0xFF13202E)
                        }
                        Text(
                            text = section,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                            ),
                            color = chipTextColor,
                            modifier = Modifier
                                .graphicsLayer { scaleX = pressScale; scaleY = pressScale }
                                .wavrGlassPill(
                                    shape = CircleShape,
                                    selected = active,
                                    accent = ambientPalette.accent,
                                )
                                .clickable(interactionSource = interaction, indication = null) {
                                    homeSection = section
                                }
                                .padding(horizontal = 18.dp, vertical = 10.dp),
                        )
                    }
                }
            }
            if (onTopicChipTap != null) {
                item(key = "home-topics") {
                    val isDarkHome = MaterialTheme.colorScheme.background.red < 0.5f &&
                        MaterialTheme.colorScheme.background.green < 0.5f &&
                        MaterialTheme.colorScheme.background.blue < 0.5f
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = PAGE_GUTTER, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val topics = listOf(
                            "Top 10 English" to "top 10 english songs 2026",
                            "Top 10 Hindi" to "top 10 hindi songs 2026",
                            "Trending Now" to "trending hits worldwide",
                            "Recommended" to "popular songs playlist",
                            "Hip-Hop" to "top hip hop rap hits",
                            "Bollywood" to "best bollywood songs",
                        )
                        topics.forEach { (label, query) ->
                            val selected = selectedTopic == label
                            val interaction = remember(label) { MutableInteractionSource() }
                            val pressed by interaction.collectIsPressedAsState()
                            val pressScale by animateFloatAsState(
                                if (pressed) 0.94f else 1f, tween(130), label = "topic-press",
                            )
                            val chipTextColor = when {
                                selected && isDarkHome -> Color(0xFF071019)
                                selected -> Color.White
                                isDarkHome -> Color.White.copy(alpha = 0.88f)
                                else -> Color(0xFF1A2A3B)
                            }
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                ),
                                color = chipTextColor,
                                modifier = Modifier
                                    .graphicsLayer { scaleX = pressScale; scaleY = pressScale }
                                    .wavrGlassPill(
                                        shape = CircleShape,
                                        selected = selected,
                                        accent = ambientPalette.accent,
                                    )
                                    .clickable(interactionSource = interaction, indication = null) {
                                        selectedTopic = label
                                        onTopicChipTap(query)
                                    }
                                    .padding(horizontal = 16.dp, vertical = 9.dp),
                            )
                        }
                    }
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
            if (onTopPickClick != null && homeSection != "Podcasts" && homeSection != "Audiobooks") {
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
            when (state) {
                is UiState.Loading -> {
                    if (recentlyPlayedLoading) {
                        recentlyPlayedSkeleton()
                    }
                    feedSkeleton()
                }
                is UiState.Error -> item {
                    MessageState(state.message, actionLabel = stringResource(Res.string.retry), onAction = onRetry)
                }
                is UiState.Success -> {
                    // Cast rather than rely on the branch smart cast: the
                    // release build rewrites this `when` to run over an injected
                    // demo feed, and `state` is then not the subject.
                    val shelves = (state as? UiState.Success<List<HomeShelf>>)?.data.orEmpty()
                    if (shelves.isEmpty()) {
                        // A feed that came back with nothing says so. The
                        // skeleton belongs to a request still in flight, not to
                        // one that has already ended.
                        item(key = "empty") {
                            MessageState(
                                stringResource(Res.string.home_empty),
                                actionLabel = stringResource(Res.string.retry),
                                onAction = onRetry,
                            )
                        }
                        return@LazyColumn
                    }
                    if (recentlyPlayedLoading) {
                        recentlyPlayedSkeleton()
                    }
                    // Home is arranged around New releases: that shelf leads,
                    // everything else keeps the order it arrived in. The
                    // section chips narrow the same shelves in place.
                    val sectionShelves = shelves.filter { shelf ->
                        val title = shelf.title.lowercase(Locale.ROOT)
                        when (homeSection) {
                            "Podcasts" -> "podcast" in title || "show" in title
                            "Audiobooks" -> "audiobook" in title || "book" in title
                            "Music" -> "podcast" !in title && "audiobook" !in title
                            else -> true
                        }
                    }.sortedBy { shelf ->
                        if (shelf.title.contains("new releases", ignoreCase = true)) 0 else 1
                    }
                    if (sectionShelves.isEmpty()) {
                        item(key = "home-section-empty") {
                            MessageState(
                                "Nothing here yet — Spotify has not sent " +
                                    "any $homeSection shelves for this account.",
                            )
                        }
                    }
                    itemsIndexedShelves(
                        shelves = sectionShelves,
                        onMoodClick = onMoodClick,
                        onMoodsShowAll = onMoodsShowAll,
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
    shelves: List<HomeShelf>,
    onItemClick: (ShelfItem, String) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
    currentSong: Song?,
    isPlaying: Boolean,
    onMoodClick: ((TopPickMood, String) -> Unit)? = null,
    onMoodsShowAll: () -> Unit = {},
) {
    shelves.forEachIndexed { index, shelf ->
        item(key = shelf.title + index) {
            val openItem: (ShelfItem) -> Unit = { item -> onItemClick(item, shelf.title) }
            // Listen again and Quick picks are lists on the web player, as
            // Recents is here: one pager for all three.
            if (shelf.layout == ShelfLayout.LIST ||
                (index == 0 && shelf.title.equals(RECENTS_TITLE, ignoreCase = true))
            ) {
                RecentShelf(
                    shelf = shelf,
                    onItemClick = openItem,
                    onItemLongPress = onItemLongPress,
                    currentSong = currentSong,
                    isPlaying = isPlaying,
                )
            } else {
                Shelf(
                    shelf = shelf,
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
    shelf: HomeShelf,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
    currentSong: Song?,
    isPlaying: Boolean,
) {
    Column(Modifier.padding(bottom = 34.dp)) {
        SectionHeader(title = shelf.title, subtitle = shelf.subtitle)
        val isCurrentItem = shelf.items.playingItemMatcher(currentSong)
        BoxWithConstraints {
            val columnWidth = trackColumnWidth(maxWidth)
            ShelfRow(
                contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                items(shelf.items.chunked(RECENT_TRACKS_PER_COLUMN)) { column ->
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
                color = if (isCurrent) WavrIceBright else MaterialTheme.colorScheme.onBackground,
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
internal fun WavrMark(modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(Res.drawable.wavr_mark_silver),
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = modifier,
    )
}

/** Width over height of the immersive hero carousel cards. */
private const val HERO_ASPECT = 0.88f

/**
 * Layered floating glass Hero Carousel inspired by the reference deck:
 * the focused card sits tall and crisp in the center with side cards peeking
 * cleanly on both edges, while each card wears a refractive frosted bottom
 * overlay carrying the title, subtitle, and inner translucent glass pills.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomeHeroCarousel(
    shelfTitle: String,
    items: List<ShelfItem>,
    currentSong: Song?,
    isPlaying: Boolean,
    onActiveIndexChanged: (Int) -> Unit,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
) {
    val pagerState = rememberPagerState(initialPage = 0) { items.size }
    LaunchedEffect(pagerState.currentPage) {
        onActiveIndexChanged(pagerState.currentPage)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(horizontal = if (items.size > 1) 48.dp else PAGE_GUTTER),
            pageSpacing = 12.dp,
            beyondViewportPageCount = 1,
            modifier = Modifier.fillMaxWidth(),
        ) { page ->
            val item = items[page]
            val pageOffset = (
                (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
            ).absoluteValue.coerceIn(0f, 1f)
            val cardScale = lerp(1f, 0.84f, pageOffset)
            val cardAlpha = lerp(1f, 0.88f, pageOffset)
            HomeHeroCard(
                shelfTitle = shelfTitle,
                item = item,
                isCurrent = currentSong != null &&
                    item.videoId != null && item.videoId == currentSong.videoId,
                isPlaying = isPlaying,
                focused = pageOffset < 0.35f,
                onClick = { onItemClick(item) },
                onLongPress = onItemLongPress?.let { { it(item) } },
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = cardScale
                        scaleY = cardScale
                        alpha = cardAlpha
                    },
            )
        }
        if (items.size > 1) {
            Spacer(Modifier.height(12.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(items.size) { idx ->
                    val selected = idx == pagerState.currentPage
                    Box(
                        modifier = Modifier
                            .height(4.dp)
                            .width(if (selected) 20.dp else 6.dp)
                            .clip(CircleShape)
                            .background(
                                if (selected) WavrIceBright else Color.White.copy(alpha = 0.28f),
                            ),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomeHeroCard(
    shelfTitle: String,
    item: ShelfItem,
    isCurrent: Boolean,
    isPlaying: Boolean,
    focused: Boolean,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val palette = rememberArtworkPalette(item.thumbnailUrl, artPx = HEADER_ART_PX)
    val shape = RoundedCornerShape(34.dp)
    val subtitle = localizeCardSubtitle(item.subtitle)
    Box(
        modifier = modifier
            .aspectRatio(0.84f)
            .heightIn(max = 420.dp)
            .shadow(
                elevation = if (focused) 28.dp else 10.dp,
                shape = shape,
                clip = false,
                ambientColor = palette.wash.copy(alpha = 0.50f),
                spotColor = palette.accent.copy(alpha = 0.45f),
            )
            .clip(shape)
            .background(palette.wash)
            .border(
                width = 0.9.dp,
                brush = Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = 0.48f),
                        palette.accent.copy(alpha = 0.26f),
                        Color.White.copy(alpha = 0.14f),
                    ),
                ),
                shape = shape,
            )
            .longPressMenuClickable(onClick = onClick, onLongClick = onLongPress)
            .contextClick(onLongPress),
    ) {
        // Sharp full-bleed cover art
        DotArtworkImage(
            model = item.thumbnailUrl.artworkAt(HEADER_ART_PX),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        // Soft blurred copy masked smoothly over the bottom half — exact match to reference card.
        DotArtworkImage(
            model = item.thumbnailUrl.artworkAt(HEADER_ART_PX),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(
                        brush = Brush.verticalGradient(
                            0.38f to Color.Transparent,
                            0.68f to Color.Black,
                            1f to Color.Black,
                        ),
                        blendMode = BlendMode.DstIn,
                    )
                }
                .blur(20.dp, BlurredEdgeTreatment.Rectangle),
        )
        // Subtle luminous dark-warm glass tint so white text pops crisply without any ugly box.
        Box(
            Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0f to Color.Black.copy(alpha = 0.08f),
                            0.44f to Color.Transparent,
                            0.74f to palette.background.copy(alpha = 0.36f),
                            1f to palette.background.copy(alpha = 0.68f),
                        ),
                    ),
                ),
        )
        // Floating text + 3 translucent liquid glass pills directly over the soft blurred photo.
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.4).sp,
                ),
                color = Color.White,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = Color.White.copy(alpha = 0.86f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 3.dp),
                )
            }
            Spacer(Modifier.height(14.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = if (item.videoId != null) "Single" else "Album",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White.copy(alpha = 0.96f),
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.White.copy(alpha = 0.24f), Color.White.copy(alpha = 0.10f)),
                            ),
                            CircleShape,
                        )
                        .border(
                            0.85.dp,
                            Brush.verticalGradient(
                                listOf(Color.White.copy(alpha = 0.62f), Color.White.copy(alpha = 0.16f)),
                            ),
                            CircleShape,
                        )
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                )
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.White.copy(alpha = 0.26f), Color.White.copy(alpha = 0.12f)),
                            ),
                            CircleShape,
                        )
                        .border(
                            0.85.dp,
                            Brush.verticalGradient(
                                listOf(Color.White.copy(alpha = 0.66f), Color.White.copy(alpha = 0.18f)),
                            ),
                            CircleShape,
                        )
                        .clickable(onClick = onClick)
                        .padding(horizontal = 15.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (isCurrent && isPlaying) {
                        SearchPlayingBars()
                    } else {
                        Icon(
                            imageVector = WavrIcons.Play,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (item.videoId != null) "Play" else "Open",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.White.copy(alpha = 0.24f), Color.White.copy(alpha = 0.10f)),
                            ),
                            CircleShape,
                        )
                        .border(
                            0.85.dp,
                            Brush.verticalGradient(
                                listOf(Color.White.copy(alpha = 0.62f), Color.White.copy(alpha = 0.16f)),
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
                        modifier = Modifier.size(16.dp),
                    )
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
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WavrMark(
                modifier = Modifier
                    .height(logoHeight * 2.15f)
                    .aspectRatio(1.48f),
            )
            if (replayYear != null) {
                Spacer(Modifier.width(12.dp))
                ReplayYearButton(replayYear, height = logoHeight * 0.90f)
            }
        }
        Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.Start) {
            Text(
                text = "Your sound. Your universe.",
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.5).sp,
                ),
                color = Color(0xFFF5FAFF),
            )
            Text(
                text = "FEEL EVERY FREQUENCY",
                style = MaterialTheme.typography.labelSmall.copy(
                    letterSpacing = 1.4.sp,
                ),
                color = WavrIceBright.copy(alpha = 0.68f),
                modifier = Modifier.padding(top = 2.dp, bottom = 6.dp),
            )
        }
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

/**
 * Shared by the home feed, Explore and Library so headings line up across tabs.
 *
 * [onShowAll] is only ever set on Library, whose rows stop at five cards
 * rather than running the shelf's whole length — see [LibraryGridShelf].
 * Home and Explore never pass it, so their heading is unchanged.
 */
@Composable
internal fun SectionHeader(title: String, subtitle: String = "", onShowAll: (() -> Unit)? = null) {
    val displayTitle = localizeShelfTitle(title)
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
                    Brush.verticalGradient(listOf(Color.White, WavrIce, WavrIceDeep)),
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
                text = stringResource(Res.string.show_all),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = WavrIceBright,
                modifier = Modifier
                    .wavrGlassPill(shape = CircleShape, accent = WavrIceBright)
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
) {
    Column(Modifier.padding(bottom = 34.dp)) {
        SectionHeader(shelf.title, shelf.subtitle)
        val isCurrentItem = shelf.items.playingItemMatcher(currentSong)
        ShelfRow(
            contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            leadingCard?.let { card -> item(key = "leading") { card() } }
            items(shelf.items) { item ->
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
            .shadow(
                elevation = if (isDarkTile) 12.dp else 8.dp,
                shape = RoundedCornerShape(26.dp),
                clip = false,
                ambientColor = Color.Black.copy(alpha = if (isDarkTile) 0.42f else 0.12f),
                spotColor = WavrIce.copy(alpha = 0.22f),
            )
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
        item.subtitle.contains("ep", ignoreCase = true) -> "EP"
        item.subtitle.contains("artist", ignoreCase = true) -> "Artist"
        else -> "Album"
    }
    // Layered rounded-squircle card matching the reference: crisp full-bleed
    // cover fading into a blurred bottom half, luminous specular rim, floating
    // centered white title & subtitle (no inner box), and glass pills.
    Box(
        modifier = modifier
            .aspectRatio(0.86f)
            .shadow(
                elevation = if (isCurrent) 20.dp else 14.dp,
                shape = shape,
                clip = false,
                ambientColor = Color.Black.copy(alpha = 0.48f),
                spotColor = if (isCurrent) WavrIceBright.copy(alpha = 0.42f) else Color.Black.copy(alpha = 0.40f),
            )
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
                                0.34f to Color.Transparent,
                                0.64f to Color.Black,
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
                        0.72f to Color.Black.copy(alpha = 0.38f),
                        1f to Color.Black.copy(alpha = 0.74f),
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
