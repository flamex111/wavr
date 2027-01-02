package com.music.wavr.ui.screens

import com.music.wavr.ui.player.DotArtworkImage

import com.music.wavr.ui.components.trackArtSize
import com.music.wavr.ui.components.rememberTabletLayout
import android.os.Build
import com.music.wavr.R

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import com.music.wavr.ui.components.wavrGlass
import com.music.wavr.ui.components.CustomCovers
import com.music.wavr.data.spotify.SpotifyLibrary
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import com.music.wavr.ui.components.liquidGlassRim
import com.music.wavr.ui.components.continuous
import com.music.wavr.ui.components.FadingText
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import com.music.wavr.data.model.LibraryState
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.compose.AsyncImagePainter
import coil3.request.ImageRequest
import coil3.request.transformations
import androidx.compose.runtime.mutableIntStateOf
import kotlinx.coroutines.delay
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import com.music.wavr.data.LocalGroups
import com.music.wavr.data.OfflinePlaylists
import com.music.wavr.data.matchesSearch
import com.music.wavr.data.sortedForLibrary
import com.music.wavr.data.useTrackTags
import com.music.wavr.ui.components.CoverPlaceholder
import com.music.wavr.data.canvas.AppleArtistArt
import com.music.wavr.data.DebugLog as Log
import com.music.wavr.data.canvas.AppleArtistArtRepository
import com.music.wavr.data.canvas.appleCatalogue
import com.music.wavr.data.canvas.ArtistSignature
import com.music.wavr.data.canvas.ArtistSignatureRepository
import com.music.wavr.data.canvas.SignatureInkTransformation
import com.music.wavr.data.canvas.keyColors
import com.music.wavr.data.canvas.CanvasArtwork
import com.music.wavr.data.canvas.CanvasSource
import com.music.wavr.data.canvas.CanvasRepository
import com.music.wavr.data.model.BrowseType
import com.music.wavr.data.model.DetailPage
import com.music.wavr.data.model.CARD_ART_PX
import com.music.wavr.data.model.HEADER_ART_PX
import com.music.wavr.data.model.ROW_ART_PX
import com.music.wavr.data.model.HomeShelf
import com.music.wavr.data.model.ShelfItem
import com.music.wavr.data.settings.SongSort
import com.music.wavr.data.model.Song
import com.music.wavr.data.model.SubscriptionState
import com.music.wavr.data.model.UiState
import com.music.wavr.data.model.artworkAt
import com.music.wavr.data.model.durationMillis
import com.music.wavr.data.model.playingRowMatcher
import com.music.wavr.data.settings.AppSettings
import com.music.wavr.ui.components.DownloadedBadge
import com.music.wavr.ui.components.ExplicitSongTitle
import com.music.wavr.ui.components.LIBRARY_GRID_SPACING
import com.music.wavr.ui.components.MessageState
import com.music.wavr.ui.components.PAGE_GUTTER
import com.music.wavr.ui.components.pageContent
import com.music.wavr.ui.components.NUMBERED_ROW_DIVIDER_INSET
import com.music.wavr.ui.components.RowMoreButton
import com.music.wavr.ui.components.ROW_DIVIDER_INSET
import com.music.wavr.ui.components.SHELF_CARD_WIDTH
import com.music.wavr.ui.components.SongRow
import com.music.wavr.ui.components.SearchPlayingBars
import com.music.wavr.ui.components.libraryGrid
import com.music.wavr.ui.components.lightweightLiquidGlass
import com.music.wavr.ui.components.thumbnailBorder
import com.music.wavr.ui.components.detailSkeleton
import com.music.wavr.ui.components.topBarContentPadding
import com.music.wavr.ui.haptics.Haptic
import com.music.wavr.ui.haptics.rememberHaptics
import com.music.wavr.ui.icons.WavrIcons
import com.music.wavr.ui.graphics.FADE_CURVE_STOPS
import com.music.wavr.ui.graphics.smootherStep
import com.music.wavr.ui.player.CanvasArtworkPlayer
import com.music.wavr.ui.theme.ArtworkPalette
import com.music.wavr.ui.theme.rememberArtworkPalette
import kotlin.math.roundToInt
import java.util.Locale

private const val ARTIST_ROW_MAX_ITEMS = 5

/** The artist photo, very slightly taller than it is wide. */
private const val ARTIST_PHOTO_RATIO = 0.80f

/** The framed sleeve on a release page, as a fraction of the page width. */
private const val SLEEVE_FRACTION = 0.76f

/** ...and of its height, so a landscape window still shows the title under it. */
private const val SLEEVE_MAX_HEIGHT = 0.5f

/**
 * The widest the framed sleeve is ever drawn, however wide the page.
 *
 * The fraction above is a phone measurement: 76% of a tablet is a sleeve
 * with nothing left to say, pushing the title and tracks off the foot of
 * the page. 420dp clears what the widest phone asks for (76% of 448dp is
 * 340dp), so every phone keeps the size the fraction gives it and only a
 * tablet or a wide window is held back.
 */
private val SLEEVE_MAX_WIDTH = 420.dp

private val SLEEVE_SHAPE = RoundedCornerShape(26.dp)
private val SLEEVE_SHADOW = 18.dp

/**
 * The tallest a full-bleed sleeve may be, as a fraction of the page's height.
 * A square the page's width that would stand taller than this — a landscape
 * window, a wide tablet — keeps the framed sleeve, so the title is never
 * pushed off the bottom of the screen.
 */
private const val FULL_BLEED_MAX_HEIGHT = 0.62f

/** How much of a full-bleed sleeve's foot dissolves into the page — the player's banner's share. */
private const val FULL_BLEED_FADE_FRACTION = 0.42f

/** How far the title rides up into that dissolve, where the sleeve has all but gone. */
private val FULL_BLEED_TITLE_OVERLAP = 44.dp

/** Shuffle and Add to Library either side of the release page's Play pill. */
private val RELEASE_SIDE_BUTTON = 50.dp
private val RELEASE_ACTION_GAP = 14.dp

/** Past this the Play pill stops growing, so a tablet doesn't get a bar. */
private val RELEASE_ACTIONS_MAX_WIDTH = 420.dp
private val PILL_SHAPE = RoundedCornerShape(50)

/**
 * Where the search field sits once it is open — directly under the header,
 * which is item zero. The one place that has to know, so that opening the
 * search can carry the page up to it.
 */
private const val SEARCH_ITEM_INDEX = 1

/** The inset the header text and the action pills share. */
private val HEADER_GUTTER = PAGE_GUTTER + 8.dp

/** Extra breathing room for the editorial copy on album and artist pages. */
private val ABOUT_GUTTER = PAGE_GUTTER + 6.dp

/** The artist bio and everything below it: the page edge every page shares. */
private val ARTIST_CONTENT_GUTTER = PAGE_GUTTER

/**
 * How far past the foot of the artist photo the name is allowed to hang.
 *
 * Sat flush to the bottom of the picture it lands wherever the picture happens
 * to be busy, and on a photo with anything going on down there the name reads
 * as part of it rather than as a caption to it. Dropped clear, it sits on the
 * blurred colour instead, which has nothing in it to compete.
 */
private val HEADER_DROP = 44.dp

/** How far the artist name/logo and everything under it sit above the usual [HEADER_DROP]. */
private val ARTIST_HEADER_LIFT = 64.dp

/** The artist action row: a large Play flanked by two smaller glass circles. */
private val ARTIST_PLAY_BUTTON = 70.dp

/** A larger share of a smaller circle than the release headers' 0.44. */
private const val ARTIST_PLAY_ICON_SCALE = 0.56f
private val ARTIST_SIDE_BUTTON = 52.dp
private val ARTIST_ACTION_GAP = 14.dp

/** The title logo's widest share of the page, and tallest share of the photo. */
private const val ARTIST_LOGO_WIDTH = 0.72f

/** The signature closing the About section. */
private val ABOUT_LOGO_HEIGHT = 56.dp

/** A signature is drawn at this share of a title logo's size. */
private const val SIGNATURE_SCALE = 0.7f
private const val ARTIST_LOGO_MAX_HEIGHT = 0.30f

private const val LOGO_RETRIES = 2
private const val LOGO_RETRY_DELAY_MS = 800L

/** Vector signatures decode at this width so small files stay crisp laid out large. */
private const val SVG_DECODE_WIDTH = 1600

private val CREDIT_SEPARATOR = Regex(""",\s|\s&\s|\s(?:x|and|feat\.?|ft\.?|with)\s""", RegexOption.IGNORE_CASE)

/** Whether this reads as several artists credited together rather than one name. */
private fun String.looksLikeCredit() = CREDIT_SEPARATOR.containsMatchIn(this)

/**
 * Album / artist / playlist page. Rendered inside the main content area
 * rather than as a sheet, so the tab bar and mini player stay visible.
 *
 * The page paints itself in the artwork's own colours — one solid tint behind
 * everything, secondary text in a lighter shade of the same hue, and an accent
 * taken off the sleeve for whatever is playing. See [rememberArtworkPalette]
 * for how those are derived and kept legible.
 *
 * A release is one layer: the list, sleeve and all, on a flat colour. An
 * artist page adds [PageBackground] under it — the photograph, dissolving into
 * the tint — since that picture runs edge to edge up under the bar. Nothing in
 * either is re-blurred while the page scrolls.
 */
@Composable
fun DetailScreen(
    page: DetailPage,
    artistCards: List<ShelfItem> = emptyList(),
    retryPage: (() -> Unit)? = null,
    artistCursor: com.music.wavr.ui.MainViewModel.ArtistCursor? = null,
    onMoreArtist: (Boolean) -> Unit = {},
    albumSiblings: List<ShelfItem> = emptyList(),
    onAlbumSwipe: (ShelfItem) -> Unit = {},
    onChooseCachePhoto: () -> Unit = {},
    onResetCachePhoto: () -> Unit = {},
    currentSong: Song?,
    isPlaying: Boolean,
    onSongClick: (List<Song>, Int) -> Unit,
    onSongLongPress: (Song) -> Unit,
    onSongSwipe: (Song) -> Unit,
    onShuffle: (List<Song>) -> Unit,
    /** The Play button: the songs from the top, in order. */
    onPlay: (List<Song>) -> Unit,
    onSectionItemClick: (ShelfItem) -> Unit,
    onArtistClick: (String, String) -> Unit,
    onAddSuggested: (Song) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    activeShelf: HomeShelf? = null,
    onActiveShelfChange: (HomeShelf?) -> Unit = {},
    /**
     * Holding one of the album cards on an artist page — the same menu the
     * shelves on every other tab open, so a release can be queued from
     * wherever it is seen rather than only from its own page.
     */
    onSectionItemLongPress: ((ShelfItem) -> Unit)? = null,
    /**
     * Whether the filter box is open under the header. Owned by the caller
     * because the control that opens it sits in the top bar, beside the sort
     * and overflow buttons, not on this page.
     */
    searching: Boolean = false,
    onSearchingChange: (Boolean) -> Unit = {},
    /**
     * Saves this release to the account's library, or takes it out —
     * [DetailPage.library] says which way round. Null hides the control
     * entirely, which is the answer for a guest and for the pages YouTube never
     * offers to save; there is nothing to show a signed-out user here that
     * wouldn't just be refused.
     */
    onToggleLibrary: (() -> Unit)? = null,
    /** Downloads every track on this album; null hides the album header's download circle. */
    onDownloadRelease: ((List<Song>) -> Unit)? = null,
    /**
     * Subscribes to this artist's channel, or unsubscribes —
     * [DetailPage.subscription] says which way round. The artist page's answer
     * to [onToggleLibrary], and null in the same circumstances: a guest, or a
     * page whose header never offered the button.
     */
    onToggleSubscription: (() -> Unit)? = null,
    /** Library state of releases shown as cards on this page, by browse id. */
    releaseLibrary: Map<String, LibraryState> = emptyMap(),
    onLoadReleaseLibrary: ((String) -> Unit)? = null,
    /** Null where saving isn't offered — a guest. */
    onToggleReleaseLibrary: ((String) -> Unit)? = null,
    /**
     * How the track list is ordered — the release's own running order by
     * default, or alphabetical. Owned by the caller rather than this page
     * because the control for it lives in the top bar, alongside the account
     * photo, not in this header.
     */
    songSort: SongSort = SongSort.DEFAULT,
    /**
     * Set when this page is a device folder — Downloads, Local Music and the
     * like. The header is the same as any playlist's; under it, instead of one
     * running order, come the folder's Songs / Artists / Albums tabs. See
     * [LocalFolder].
     */
    folder: LocalFolder? = null,
    /**
     * Set while this playlist's songs are being rearranged: drawn in place of
     * the track list, over the same page colour, and handed the page's
     * [ArtworkPalette] so it reads as this page rather than a sheet over it.
     */
    reorder: (@Composable (ArtworkPalette) -> Unit)? = null,
    /** The playlist tools row's Sort pick, saved per page by the caller. */
    onSongSortChange: (SongSort) -> Unit = {},
    /** Name & details save; null where this playlist is not the listener's to rename. */
    onRenamePlaylist: ((String) -> Unit)? = null,
    /**
     * Edit's Done (and Select's Remove): the page's songs as they were and
     * as the edit left them. Null hides Edit — the playlist is not editable.
     */
    onCommitPlaylistEdit: ((original: List<Song>, edited: List<Song>) -> Unit)? = null,
) {
    val rawSongs = (page.songs as? UiState.Success)?.data.orEmpty()
    // A folder keeps its own sort — the one its top bar menu sets — rather
    // than the per-page one a release takes.
    val folderSort = folder?.sort
    val songs = remember(rawSongs, songSort, folderSort) {
        if (folderSort != null) rawSongs.sortedForLibrary(folderSort) else rawSongs.sortedForDetail(songSort)
    }
    // Playlist-shaped pages — a playlist, Liked Songs, Downloaded, Cached —
    // carry the tools row (Add / Edit / Sort / Select / Name & details) and
    // read as the same kind of page. Albums and artists do not.
    val isFileFolder = page.browseId == "local:downloads" ||
        page.browseId == CACHE_FOLDER_BROWSE_ID
    val playlistShaped = page.type == BrowseType.PLAYLIST || isFileFolder
    var editing by remember(page.browseId) { mutableStateOf(false) }
    var editedSongs by remember(page.browseId) { mutableStateOf<List<Song>>(emptyList()) }
    var undoStack by remember(page.browseId) { mutableStateOf<List<List<Song>>>(emptyList()) }
    var redoStack by remember(page.browseId) { mutableStateOf<List<List<Song>>>(emptyList()) }
    var selecting by remember(page.browseId) { mutableStateOf(false) }
    var selectedIds by remember(page.browseId) { mutableStateOf<Set<String>>(emptySet()) }
    var fileSort by remember(page.browseId) { mutableStateOf(FileSort.PAGE_ORDER) }
    var extensionFilter by remember(page.browseId) { mutableStateOf<String?>(null) }
    var showSort by remember(page.browseId) { mutableStateOf(false) }
    var showAdd by remember(page.browseId) { mutableStateOf(false) }
    var showNameDetails by remember(page.browseId) { mutableStateOf(false) }
    // A rename shows at once, before the page itself is retitled upstream.
    var titleOverride by remember(page.browseId) { mutableStateOf<String?>(null) }
    val fileExtensions = remember(rawSongs) {
        rawSongs.mapNotNull { it.fileExtension() }.distinct().sorted()
    }
    // What the list actually shows: the edit in progress, or the page's
    // songs narrowed/sorted the Downloaded/Cached way. Changes land here
    // the moment they are made, not on save.
    val displaySongs = remember(songs, editing, editedSongs, isFileFolder, fileSort, extensionFilter) {
        when {
            editing -> editedSongs
            isFileFolder -> songs
                .filter { extensionFilter == null || it.fileExtension() == extensionFilter }
                .sortedForFiles(fileSort)
            else -> songs
        }
    }
    fun pushEdit(next: List<Song>) {
        undoStack = undoStack + listOf(editedSongs)
        redoStack = emptyList()
        editedSongs = next
    }
    // The cover folds away as the page scrolls: it shrinks, tilts back and
    // fades over the first stretch of scroll instead of sliding off whole.
    val cacheFolder = page.browseId == CACHE_FOLDER_BROWSE_ID
    val likedFolder = isLikedCollection(page.browseId, page.thumbnailUrl)
    val customArt = CustomCovers.get(page.browseId)
    val foldDistance = with(LocalDensity.current) { 236.dp.toPx() }
    val reduceMotion by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val coverFold by remember(listState, foldDistance, reduceMotion) {
        derivedStateOf {
            if (reduceMotion) 0f else if (listState.firstVisibleItemIndex > 0) 1f
            else smootherStep((listState.firstVisibleItemScrollOffset / foldDistance).coerceIn(0f, 1f))
        }
    }
    // What a numbered row shows regardless of [songSort] — an album's track
    // numbers are the sleeve's own and must not relabel themselves to match
    // wherever a sort put the row. An album grouped off a device's files
    // numbers from its tags where they say, since a release with a track
    // missing must not renumber the rest.
    val originalTrackNumbers = remember(rawSongs) {
        val byTag = rawSongs.useTrackTags()
        rawSongs.withIndex().associate { (i, s) -> s.videoId to ((if (byTag) s.trackNumber else null) ?: (i + 1)) }
    }
    val isArtist = page.type == BrowseType.ARTIST
    var allArtistSongs by rememberSaveable(page.browseId) { mutableStateOf(false) }
    // Whether the top release card's album is already saved isn't on the shelf
    // item; it is read off the album once, as soon as the card is known.
    val topReleaseId = if (isArtist) page.sections.topRelease()?.browseId else null
    LaunchedEffect(topReleaseId) { topReleaseId?.let { onLoadReleaseLibrary?.invoke(it) } }
    // Apple Music's hero photo and title logo for this artist, found by name and
    // confirmed by a shared title in both catalogues — so it waits for the
    // page's songs. Null until (and unless) it arrives; the YouTube header
    // stands in meanwhile.
    var appleArt by remember(page.browseId) {
        mutableStateOf(if (isArtist) AppleArtistArtRepository.cached(page.browseId) else null)
    }
    val songsLoading = page.songs is UiState.Loading
    LaunchedEffect(page.browseId, page.title, songsLoading) {
        if (isArtist && !songsLoading) {
            appleArt = AppleArtistArtRepository.artFor(page.browseId, page.title) { page.appleCatalogue() } ?: appleArt
        }
    }
    // Secondary provider: handwritten signature from the user's own
    // artist-signature API. Drawn only when Apple has no title logo.
    val signatureEnabled by AppSettings.signatureApiEnabled.collectAsStateWithLifecycle()
    val signatureBaseUrl by AppSettings.signatureApiUrl.collectAsStateWithLifecycle()
    val signatureUpdates by ArtistSignatureRepository.updates.collectAsStateWithLifecycle()
    var signature by remember(page.browseId) { mutableStateOf<ArtistSignature?>(null) }
    // Opened from a track, the title is the whole credit ("A, B & C") until the
    // page loads and swaps in the one artist's name. Searching a credit finds
    // nobody, so a title that reads as several artists waits for that swap; any
    // other name starts the moment the page opens.
    val nameSettled = !page.title.looksLikeCredit() || page.songs !is UiState.Loading
    LaunchedEffect(page.browseId, page.title, nameSettled, signatureEnabled, signatureBaseUrl, signatureUpdates) {
        if (!isArtist || !nameSettled) return@LaunchedEffect
        val base = ArtistSignatureRepository.effectiveBaseUrl(signatureEnabled, signatureBaseUrl)
        if (base == null) {
            signature = null
            return@LaunchedEffect
        }
        // Bounded retries with backoff: a sleeping self-hosted API needs
        // ~30-60s to wake (Render free tier), and a single miss here would
        // otherwise stand until the page is reopened. Genuine misses aren't
        // cached, so retrying is cheap. Covers roughly a full wake cycle.
        val backoff = listOf(0L, 5_000L, 15_000L, 30_000L)
        for (wait in backoff) {
            if (wait > 0) delay(wait)
            signature = ArtistSignatureRepository.cached(page.title, base)
                ?: ArtistSignatureRepository.signatureFor(page.title, base)
                ?: signature
            if (signature != null) return@LaunchedEffect
        }
    }
    var portrait by remember(page.browseId) { mutableStateOf<String?>(null) }
    LaunchedEffect(page.browseId, isArtist, songsLoading, appleArt?.heroUrl, page.thumbnailUrl) {
        if (isArtist && !songsLoading && page.thumbnailUrl.isNullOrBlank() && appleArt?.heroUrl == null) {
            portrait = com.music.wavr.data.AppleArtistPhotos.photoFor(page.title) { page.appleCatalogue() }
        }
    }
    val artistArt = appleArt?.heroUrl ?: portrait ?: page.thumbnailUrl?.takeIf { it.isNotBlank() }
    var focusedArt by remember(page.browseId) { mutableStateOf<String?>(null) }
    val isAlbumPage = page.type == BrowseType.ALBUM
    val palette = rememberArtworkPalette(
        imageUrl = if (likedFolder) customArt ?: songs.firstOrNull()?.thumbnailUrl
            else focusedArt ?: customArt ?: artistArt ?: songs.firstOrNull()?.thumbnailUrl,
        keyColors = if (focusedArt == null && isArtist) appleArt?.keyColors() else null,
    )
    val pagePalette = palette

    // Narrowing the running order in place — the release equivalent of the
    // filter box on the Local Music tab, and the one thing a long track list
    // needs that scrolling can't give it. [searching] says whether it is open;
    // the text itself is the page's, and goes when the box does: a filter left
    // on an album that was closed and reopened would be a page that appears to
    // have lost most of its tracks.
    var query by rememberSaveable(page.browseId) { mutableStateOf("") }
    // Whether the field still owes the keyboard an appearance. Held here rather
    // than in the field, which is a row in a lazy list: scrolled out of sight it
    // is disposed, and a field that asks for focus every time it is composed
    // would throw the keyboard back up each time it scrolled into view.
    var focusSearch by remember(page.browseId) { mutableStateOf(false) }
    val closeSearch = { onSearchingChange(false) }
    // Back closes the search first — this handler is registered after the one
    // that pops the page, so it is the one that answers while it's enabled.
    BackHandler(enabled = searching) { closeSearch() }

    // Each surviving row still knows where it sat in the full running order, so
    // an album's track numbers stay the album's rather than becoming positions
    // in the filtered list.
    val matches = remember(displaySongs, query) { displaySongs.matching(query) }
    // What a tap plays: the filtered set of tracks currently standing in the
    // list. When no filter is active, matches contains the full running order
    // and plays the complete release/playlist from the tapped position.
    val queue = remember(matches) { matches.map { it.value } }
    val suggested = remember(page.suggestedSongs, query) {
        page.suggestedSongs.matching(query).map { it.value }
    }

    // A device folder's tab and Downloads selection. The selection answers
    // Back before the search does: it is registered after it, so it is asked
    // first while it is on.
    val folderState = folder?.state
    val folderGroups = if (folder != null && folderState != null) {
        rememberLocalFolderGroups(page.browseId, folder, folderState.tab, rawSongs, query)
    } else {
        emptyList()
    }
    BackHandler(enabled = folderState?.selecting == true) { folderState?.clear() }

    // What marks a row as already downloaded, tinted from the sleeve like the
    // rest of the page. Null on any page that is itself a reading of this
    // device — the Downloads folder, one downloaded playlist — where every row
    // qualifies and the badge would be decoration rather than information.
    val downloadedTint = pagePalette.accent.takeUnless { page.browseId.startsWith("local:") }

    // Animated cover art on the header, the same feature the player has.
    // Albums only: a playlist's artwork is a collage and an artist page's is a
    // photograph, and neither is something a label publishes a canvas for.
    val canvasEnabled by AppSettings.animatedCanvas.collectAsStateWithLifecycle()
    val fullBleedArtwork by AppSettings.fullBleedDetailArtwork.collectAsStateWithLifecycle()
    val prioritizeSpotifyCanvas by AppSettings.effectivePrioritizeSpotifyCanvas.collectAsStateWithLifecycle()
    val disableSpotifyCanvas by AppSettings.disableSpotifyCanvas.collectAsStateWithLifecycle()
    // The credit line the header shows is the artist as far as the catalogue
    // services are concerned. A browse card's subtitle sometimes omits it, in
    // which case the tracks themselves know who it is.
    val credit = songs.firstOrNull()?.artist?.takeIf { it.isNotBlank() }
        ?: page.headerLines(songs.size).first
    var canvas by remember(page.browseId) { mutableStateOf<CanvasArtwork?>(null) }
    LaunchedEffect(page.browseId, page.title, customArt, credit, canvasEnabled, prioritizeSpotifyCanvas, disableSpotifyCanvas) {
        // An artist's clip is set below, by the lookup that finds it.
        if (isArtist) return@LaunchedEffect
        if (!canvasEnabled || page.type != BrowseType.ALBUM) {
            canvas = null
            return@LaunchedEffect
        }
        // As on the player: the credit fills in once the tracks load, so this
        // can run twice. Keep a clip that is already playing if the second
        // pass comes back empty.
        if (disableSpotifyCanvas && canvas?.source == CanvasSource.SPOTIFY) canvas = null
        if (customArt != null || credit.isBlank()) {
            canvas = null
            return@LaunchedEffect
        }
        val lead = credit.substringBefore(",").trim()
        canvas = CanvasRepository.canvasForAlbum(page.title, lead) ?: canvas
        if (canvas == null) {
            kotlinx.coroutines.delay(4_200L)
            canvas = CanvasRepository.canvasForAlbum(page.title, lead)
        }
    }
    // An artist's clip comes with the same Apple lookup as its photograph.
    val artistVideo = appleArt?.videoUrl
    LaunchedEffect(artistVideo, canvasEnabled) {
        if (isArtist) canvas = artistVideo?.takeIf { canvasEnabled }?.let { CanvasArtwork(url = it) }
    }
    val visibleCanvas = canvas?.takeIf { !disableSpotifyCanvas || it.source != CanvasSource.SPOTIFY }

    // Opening the search carries the page up to it, so the field lands just
    // clear of the frosted bar with the tracks under it rather than at the foot
    // of a screen still filled with artwork. Done as an effect rather than in
    // the tap, so the row it scrolls to is already in the list by the time it
    // runs.
    val searchStop = with(LocalDensity.current) { topBarContentPadding().roundToPx() }
    LaunchedEffect(searching) {
        if (searching) {
            focusSearch = true
            listState.animateScrollToItem(if (playlistShaped) SEARCH_ITEM_INDEX + 1 else SEARCH_ITEM_INDEX, -searchStop)
        } else {
            query = ""
        }
    }

    if (showSort) {
        PlaylistSortDialog(
            current = songSort,
            fileSort = if (isFileFolder) fileSort else null,
            onPick = { onSongSortChange(it); showSort = false },
            onPickFile = { fileSort = it; showSort = false },
            onDismiss = { showSort = false },
        )
    }
    if (showAdd) {
        PlaylistAddDialog(
            suggested = page.suggestedSongs,
            alreadyIn = rawSongs.map { it.videoId }.toSet(),
            onAdd = onAddSuggested,
            onDismiss = { showAdd = false },
        )
    }
    if (showNameDetails) {
        PlaylistNameDetailsDialog(
            name = titleOverride ?: page.title,
            details = listOfNotNull(
                page.description?.takeIf { it.isNotBlank() },
                "${rawSongs.size} songs",
            ).joinToString("\n"),
            canRename = onRenamePlaylist != null,
            onSave = { name ->
                titleOverride = name
                onRenamePlaylist?.invoke(name)
                showNameDetails = false
            },
            onDismiss = { showNameDetails = false },
        )
    }

    AnimatedContent(
        targetState = activeShelf,
        transitionSpec = {
            fadeIn(animationSpec = tween(220)) togetherWith fadeOut(animationSpec = tween(180))
        },
        label = "artist_shelf_transition",
        modifier = modifier.fillMaxSize(),
    ) { targetShelf ->
        if (targetShelf == null) {
            // An artist's photograph dissolves into [ArtworkPalette.wash]; a
            // release's sleeve sits framed on one flat colour with nothing to
            // dissolve, so it takes the same [ArtworkPalette.background] the
            // bars at either end of the screen are already fading into.
            val pageColor = if (isArtist) palette.wash else pagePalette.background
            BoxWithConstraints(Modifier.fillMaxSize().background(pageColor)) {
                // Measured rather than read off the window. The player runs
                // full-screen at every window size, so this page's own width in
                // landscape is the *whole* window. Straight off that width, the ratio hands back
                // a picture taller than the window itself — the artwork and track list
                // end up scrolled out of sight beneath what reads as a blank page.
                // Capping against the window's own height is what keeps the ratio's
                // math honest once the width it's fed is no longer guaranteed to be
                // the narrow one it was written for.
                val artHeight = if (isArtist && artistArt == null && visibleCanvas == null) {
                    (maxWidth * .78f).coerceAtMost(maxHeight * .45f)
                } else (maxWidth / ARTIST_PHOTO_RATIO).coerceAtMost(maxHeight * .61f)
                val sleeveSize = (maxWidth * SLEEVE_FRACTION)
                    .coerceAtMost(maxHeight * SLEEVE_MAX_HEIGHT)
                    .coerceAtMost(SLEEVE_MAX_WIDTH)
                // An album's artwork always runs edge to edge off the top
                // (Joi layout); the aspect cap is for the framed pages.
                val fullBleedSleeve = page.type == BrowseType.ALBUM ||
                    ((fullBleedArtwork ||
                    (page.type == BrowseType.PLAYLIST && !page.browseId.startsWith("local:"))) &&
                    maxWidth <= maxHeight * FULL_BLEED_MAX_HEIGHT)
                // A folder's grid view: the same column count the Library's
                // "Show all" grids reach at this width.
                val gridColumns = libraryGrid(maxWidth - PAGE_GUTTER * 2, rememberTabletLayout()).columns

                // The artist photo is drawn behind the list rather than in it, so
                // both need to agree on its height without being able to ask each
                // other — see [artHeight]. A release has no such layer: its sleeve
                // is an ordinary item at the top of the list.
                if (isArtist) {
                    PageBackground(
                        page = page,
                        palette = palette,
                        canvas = visibleCanvas,
                        artHeight = artHeight,
                        listState = listState,
                        heroUrl = artistArt,
                        modifier = Modifier.matchParentSize(),
                    )
                }

                if (isAlbumPage || page.browseId == "local:all" || cacheFolder || likedFolder) {
                    // Rich album-colour wash seamlessly flowing off the sleeve's
                    // fade, echoed with a subtle radiant accent orb behind the controls.
                    Box(
                        Modifier
                            .matchParentSize()
                            .background(
                                Brush.verticalGradient(
                                    colorStops = arrayOf(
                                        0f to pagePalette.wash,
                                        0.38f to pagePalette.wash.copy(alpha = 0.78f),
                                        0.7f to pagePalette.background,
                                        1f to androidx.compose.ui.graphics.lerp(pagePalette.background, pagePalette.wash, .42f),
                                    ),
                                ),
                            ),
                    )
                    Box(
                        Modifier
                            .matchParentSize()
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        pagePalette.accent.copy(alpha = 0.14f),
                                        Color.Transparent,
                                    ),
                                    center = Offset(380f, 920f),
                                    radius = 860f,
                                ),
                            ),
                    )
                }

                if (reorder != null) {
                    reorder(palette)
                } else LazyColumn(
                    state = listState,
                    // The list — header, sleeve and tracks together — caps
                    // and centres on a wide screen; the page ground and the
                    // artist photo behind it stay edge to edge. A phone is
                    // narrower than the cap, so its page is unchanged.
                    modifier = Modifier.fillMaxSize().pageContent(),
                    // The artist photo runs edge-to-edge up under the glass bar;
                    // a release header clears the bar itself, see [ReleaseHeader].
                    contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + 88.dp), // clear the mini-player
                ) {
            item(key = "header") {
                if (isArtist) {
                    ArtistHeader(page = page, palette = palette, artHeight = artHeight, appleArt = appleArt, signature = signature)
                } else {
                    ReleaseHeader(
                        artistCards = artistCards,
                        page = when {
                            customArt != null -> page.copy(thumbnailUrl = customArt)
                            else -> page
                        },
                        albumSiblings = albumSiblings,
                        onAlbumSwipe = onAlbumSwipe,
                        onEditCache = { showNameDetails = true },
                        onChooseCachePhoto = onChooseCachePhoto,
                        onResetCachePhoto = onResetCachePhoto,
                        palette = pagePalette,
                        sleeveSize = sleeveSize,
                        foldFraction = coverFold,
                        titleOverride = titleOverride,
                        fullBleed = fullBleedSleeve,
                        canvas = visibleCanvas,
                        songs = displaySongs,
                        isLoading = songsLoading,
                        onPlay = { onPlay(displaySongs) },
                        onShuffle = { onShuffle(displaySongs) },
                        // A folder's credit says where its tracks live, not who made them.
                        onArtistClick = onArtistClick.takeIf { folder == null },
                        onToggleLibrary = onToggleLibrary,
                        onDownloadAll = folder?.onDownload?.let { download -> { download(songs) } }
                            ?: onDownloadRelease?.let { download -> { download(displaySongs) } },
                    )
                }
            }

            if (playlistShaped) {
                item(key = "playlist-tools") {
                    Column {
                        PlaylistToolsRow(
                            palette = palette,
                            canAdd = folder == null && !isArtist,
                            canEdit = folder == null && onCommitPlaylistEdit != null,
                            editing = editing,
                            selecting = selecting,
                            sortLabel = if (isFileFolder) {
                                fileSort.label
                            } else when (songSort) {
                                SongSort.DEFAULT -> "Playlist order"
                                SongSort.TITLE_ASC -> "Title A–Z"
                                SongSort.TITLE_DESC -> "Title Z–A"
                                SongSort.DATE_ADDED_ASC -> "Date added ↑"
                                SongSort.DATE_ADDED_DESC -> "Date added ↓"
                                SongSort.TRACK_NUMBER -> "Track number"
                            },
                            onAdd = { showAdd = true },
                            onEdit = {
                                if (!editing) {
                                    // Edit works on the whole list; a filter
                                    // would make row positions lie.
                                    query = ""
                                    onSearchingChange(false)
                                    editedSongs = rawSongs
                                    undoStack = emptyList()
                                    redoStack = emptyList()
                                    selecting = false
                                    selectedIds = emptySet()
                                    editing = true
                                }
                            },
                            onSort = { showSort = true },
                            onSelect = {
                                // A folder already has its selection (long-press,
                                // with its own bar); Select there selects the
                                // list as shown — filtered/sorted included.
                                if (folder != null) {
                                    folderState?.selectAll(displaySongs)
                                } else {
                                    selecting = !selecting
                                    if (!selecting) selectedIds = emptySet()
                                }
                            },
                            onNameDetails = { showNameDetails = true },
                        )
                        if (isFileFolder) {
                            ExtensionFilterRow(
                                extensions = fileExtensions,
                                selected = extensionFilter,
                                palette = palette,
                                onSelect = { extensionFilter = it },
                            )
                        }
                        if (editing) {
                            PlaylistEditBar(
                                palette = palette,
                                canUndo = undoStack.isNotEmpty(),
                                canRedo = redoStack.isNotEmpty(),
                                changed = editedSongs != rawSongs,
                                onUndo = {
                                    val previous = undoStack.lastOrNull()
                                    if (previous != null) {
                                        redoStack = redoStack + listOf(editedSongs)
                                        undoStack = undoStack.dropLast(1)
                                        editedSongs = previous
                                    }
                                },
                                onRedo = {
                                    val next = redoStack.lastOrNull()
                                    if (next != null) {
                                        undoStack = undoStack + listOf(editedSongs)
                                        redoStack = redoStack.dropLast(1)
                                        editedSongs = next
                                    }
                                },
                                onCancel = { editing = false },
                                onDone = {
                                    onCommitPlaylistEdit?.invoke(rawSongs, editedSongs)
                                    editing = false
                                },
                            )
                        }
                        if (selecting && folder == null) {
                            PlaylistSelectBar(
                                palette = palette,
                                count = selectedIds.size,
                                canRemove = onCommitPlaylistEdit != null,
                                onPlay = {
                                    val chosen = displaySongs.filter { it.videoId in selectedIds }
                                    if (chosen.isNotEmpty()) onSongClick(chosen, 0)
                                },
                                onRemove = {
                                    onCommitPlaylistEdit?.invoke(
                                        rawSongs,
                                        rawSongs.filterNot { it.videoId in selectedIds },
                                    )
                                    selectedIds = emptySet()
                                    selecting = false
                                },
                                onClear = {
                                    selectedIds = emptySet()
                                    selecting = false
                                },
                            )
                        }
                    }
                }
            }

            if (searching) {
                item(key = "search") {
                    DetailSearchField(
                        query = query,
                        onQueryChange = { query = it },
                        onClose = closeSearch,
                        autoFocus = focusSearch,
                        onFocused = { focusSearch = false },
                        palette = pagePalette,
                        type = page.type,
                    )
                }
            }

            val pageDescription = page.description
            // Album pages go straight from the action row to the numbered
            // tracks (Joi layout). The build-time rank-cards row belongs to
            // playlists, so it is shadowed off for albums only; artist and
            // playlist pages see exactly what they saw before.
            run {
                val outerIsArtist = isArtist
                val isArtist = outerIsArtist || isAlbumPage
            val description = page.description
            }

            if (isArtist) {
                item(key = "actions") {
                    ActionRow(
                        onPlay = { onPlay(songs) },
                        onShuffle = { onShuffle(songs) },
                        playEnabled = songs.isNotEmpty(),
                        subscription = page.subscription,
                        onToggleSubscription = onToggleSubscription,
                        bottomSpace = 22.dp,
                        playColor = appleArt?.keyColor?.let { Color(it) } ?: palette.accent,
                        accent = palette.accent,
                        onAccent = palette.wash,
                    )
                }
            }

            // The first release on the shelves below, pulled out as a card of its own.
            val topRelease = if (isArtist) page.sections.topRelease() else null
            if (topRelease != null) {
                item(key = "top-release") {
                    SectionHeading(
                        title = "Artist Pick",
                        palette = palette,
                        horizontalPadding = ARTIST_CONTENT_GUTTER,
                    )
                    TopReleaseCard(
                        item = topRelease,
                        palette = palette,
                        onClick = { onSectionItemClick(topRelease) },
                        onLongPress = onSectionItemLongPress?.let { { it(topRelease) } },
                        saved = topRelease.browseId?.let { releaseLibrary[it]?.saved },
                        onToggleSaved = onToggleReleaseLibrary?.let { toggle ->
                            topRelease.browseId?.let { id -> { toggle(id) } }
                        },
                    )
                }
            }

            // YouTube's own editorial blurb — an album or an artist only, per
            // [DetailPage.description]. A playlist never carries one, and the
            // section is skipped for it even on the rare response that does.
            //
            // On an artist page it closes the page, after the shelves, rather
            // than sitting between the action row and the songs.
            // The artist's counts close it, under the text, so a page whose blurb is
            // empty still gets the section for them.
            val hasStats = isArtist && page.subscriberCountText != null
            // The header holds Apple's logo here, so the ink goes at the foot of the page instead.
            val aboutSignature = if (isArtist && appleArt?.logoUrl != null) signature else null
            val showAbout = (!pageDescription.isNullOrBlank() &&
                (page.type == BrowseType.ALBUM || isArtist)) || hasStats || aboutSignature != null
            fun LazyListScope.aboutItem() {
                if (!showAbout) return
                item(key = "about") {
                    // Clear of the last shelf above it.
                    Box(Modifier.padding(top = if (isArtist) 28.dp else 0.dp)) {
                    AboutSection(
                        title = stringResource(
                            if (isArtist) R.string.about_artist else R.string.about_album,
                        ),
                        text = pageDescription?.takeIf { it.isNotBlank() },
                        palette = pagePalette,
                        horizontalPadding = if (isArtist) ARTIST_CONTENT_GUTTER else ABOUT_GUTTER,
                        stats = if (hasStats) {
                            {
                                ArtistStatsRow(
                                    subscriberCountText = page.subscriberCountText,
                                    monthlyListenerCount = null,
                                    palette = palette,
                                )
                            }
                        } else {
                            null
                        },
                        footer = aboutSignature?.let { sig ->
                            {
                                AboutSignature(
                                    signature = sig,
                                    name = page.title,
                                    palette = palette,
                                    horizontalPadding = ARTIST_CONTENT_GUTTER,
                                )
                            }
                        },
                    )
                    }
                }
            }
            if (!isArtist && !isAlbumPage) aboutItem()

            when (val state = page.songs) {
                is UiState.Loading -> detailSkeleton(isArtist)
                is UiState.Error -> item {
                    if (retryPage != null) SpotifyRetry(page.browseId, state.message, retryPage)
                    else MessageState(state.message)
                }
                is UiState.Success -> if (folder != null && folderState != null) {
                    localFolderItems(
                        folder = folder,
                        state = folderState,
                        songs = queue,
                        groups = folderGroups,
                        query = query,
                        columns = gridColumns,
                        palette = palette,
                        currentSong = currentSong,
                        isPlaying = isPlaying,
                        onSongClick = onSongClick,
                        onSongLongPress = onSongLongPress,
                        onSongSwipe = onSongSwipe,
                    )
                } else if (isArtist) {
                    val loaded = state.data
                    val popularPool = loaded.take(10)
                    val shown = if (allArtistSongs) popularPool else popularPool.take(5)
                    val isCurrentRow = playingRowMatcher(popularPool, currentSong)
                    item(key = "artistTracks") {
                        SectionHeading(
                            title = "Popular",
                            palette = palette,
                            horizontalPadding = ARTIST_CONTENT_GUTTER,
                        )
                    }
                    itemsIndexed(shown, key = { i, song -> "artistTrack_" + i + "_" + song.videoId }) { i, song ->
                        Box(Modifier.padding(horizontal = ARTIST_CONTENT_GUTTER)) {
                            CompactSongRow(
                                song = song, palette = palette, rank = i + 1,
                                onClick = { onSongClick(popularPool, i) },
                                onLongPress = { onSongLongPress(song) },
                                downloadedTint = downloadedTint, isCurrent = isCurrentRow(song),
                                isPlaying = isCurrentRow(song) && isPlaying,
                            )
                        }
                    }
                    if (popularPool.size > 5) item(key = "songPages") {
                        Column(Modifier.padding(horizontal = ARTIST_CONTENT_GUTTER, vertical = 10.dp)) {
                            Text(
                                text = if (allArtistSongs) "Show less" else "See more",
                                color = palette.onBackground,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .wavrGlass(CircleShape, palette.accent)
                                    .clickable { allArtistSongs = !allArtistSongs }
                                    .padding(horizontal = 18.dp, vertical = 10.dp),
                            )
                        }
                    }
                } else {
                    // Every row on an album carries the same sleeve, which is
                    // already the largest thing on the page — Apple Music
                    // numbers those rows instead, and so does this.
                    val numbered = page.type == BrowseType.ALBUM
                    val isCurrentRow = playingRowMatcher(matches.map { it.value }, currentSong)
                    if (matches.isEmpty() && state.data.isNotEmpty()) {
                        item(key = "no-matches") {
                            MessageState(stringResource(R.string.nothing_matches, query))
                        }
                    }
                    itemsIndexed(
                        items = matches,
                        key = { _, entry -> "${entry.index}_${entry.value.videoId}" },
                    ) { position, entry ->
                        val song = entry.value
                        if (editing || selecting) {
                            PlaylistEditRow(
                                song = song,
                                palette = palette,
                                selecting = selecting,
                                selected = song.videoId in selectedIds,
                                isFirst = position == 0,
                                isLast = position == matches.lastIndex,
                                onToggleSelect = {
                                    selectedIds = if (song.videoId in selectedIds) {
                                        selectedIds - song.videoId
                                    } else {
                                        selectedIds + song.videoId
                                    }
                                },
                                onMoveUp = {
                                    if (position > 0) {
                                        pushEdit(editedSongs.toMutableList().apply {
                                            val moved = removeAt(position)
                                            add(position - 1, moved)
                                        })
                                    }
                                },
                                onMoveDown = {
                                    if (position < editedSongs.lastIndex) {
                                        pushEdit(editedSongs.toMutableList().apply {
                                            val moved = removeAt(position)
                                            add(position + 1, moved)
                                        })
                                    }
                                },
                                onRemove = {
                                    pushEdit(editedSongs.filterNot { it === song })
                                },
                            )
                            return@itemsIndexed
                        }
                        val isCurrent = isCurrentRow(song)
                        SongRow(
                            song = if (numbered) {
                                song
                            } else {
                                song.copy(thumbnailUrl = song.thumbnailUrl ?: page.thumbnailUrl)
                            },
                            onClick = {
                                onSongClick(queue, position)
                            },
                            onLongPress = { onSongLongPress(song) },
                            onSwipeToQueue = { onSongSwipe(song) },
                            rowBackground = Color.Transparent,
                            // The track's place on the release, not its place in
                            // what the filter — or a sort — left standing.
                            trackNumber = originalTrackNumbers[song.videoId].takeIf { numbered },
                            subtitleColor = pagePalette.onBackgroundVariant,
                            downloadedTint = downloadedTint,
                            isCurrent = isCurrent,
                            isPlaying = isCurrent && isPlaying,
                            activeTint = pagePalette.accent,
                            searchPlayingStyle = !numbered,
                            albumStyle = numbered,
                            titleTint = if (numbered) {
                                if (isCurrent) pagePalette.accent else pagePalette.onBackground
                            } else null,
                        )
                        if (!numbered && position < matches.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(
                                    start = if (numbered) NUMBERED_ROW_DIVIDER_INSET else ROW_DIVIDER_INSET,
                                ),
                                thickness = 0.5.dp,
                                color = pagePalette.divider,
                            )
                        }
                    }
                }
            }

            // An album's About closes the page, under its tracks, so the
            // numbered list follows the action row directly.
            if (isAlbumPage) aboutItem()

            // Tracks YouTube offers to round the playlist out, never folded
            // into the list above — see [DetailPage.suggestedSongs].
            if (suggested.isNotEmpty()) {
                item(key = "suggested-heading") {
                    SectionHeading(stringResource(R.string.suggested), pagePalette)
                }
                val isSuggestedCurrent = playingRowMatcher(suggested, currentSong)
                itemsIndexed(
                    suggested,
                    key = { _, song -> "suggested-${song.videoId}" },
                ) { index, song ->
                    SuggestedSongRow(
                        song = song,
                        palette = pagePalette,
                        onClick = { onSongClick(suggested, index) },
                        onLongPress = { onSongLongPress(song) },
                        onAdd = { onAddSuggested(song) },
                        downloadedTint = downloadedTint,
                        isCurrent = isSuggestedCurrent(song),
                        isPlaying = isSuggestedCurrent(song) && isPlaying,
                    )
                    if (index < suggested.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = ROW_DIVIDER_INSET),
                            thickness = 0.5.dp,
                            color = pagePalette.divider,
                        )
                    }
                }
            }

            if (isArtist && artistCursor != null && artistCursor.moreReleases) item(key = "releasePages") {
                Column(Modifier.padding(horizontal = ARTIST_CONTENT_GUTTER, vertical = 10.dp)) {
                    Text(if (artistCursor.busy) "Loading releases…" else "Load all releases",
                        color = palette.onBackground, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.wavrGlass(CircleShape, palette.accent)
                            .clickable(enabled = !artistCursor.busy) { onMoreArtist(false) }
                            .padding(horizontal = 18.dp, vertical = 12.dp))
                    if (!allArtistSongs) artistCursor.issue?.let { Text(it, color = palette.onBackgroundVariant) }
                }
            }
            // Albums / Singles & EPs carousels (artist pages). Keyed by
            // position + title: titles alone can repeat between shelves,
            // and an unkeyed shelf kept the previous page's carousel
            // scroll state when the sections changed under it.
            itemsIndexed(
                page.sections,
                key = { index, shelf -> "section-$index-${shelf.title}" },
            ) { _, shelf ->
                val canShowAll = shelf.items.size > ARTIST_ROW_MAX_ITEMS
                val displayItems = remember(shelf.items) {
                    shelf.items
                }
                Column(Modifier.padding(top = 22.dp)) {
                    SectionHeading(
                        title = shelf.title,
                        palette = palette,
                        onShowAll = if (canShowAll) { { onActiveShelfChange(shelf) } } else null,
                        horizontalPadding = ARTIST_CONTENT_GUTTER,
                    )
                    val carouselState = rememberLazyListState()
                    LaunchedEffect(carouselState, displayItems) {
                        androidx.compose.runtime.snapshotFlow {
                            val info = carouselState.layoutInfo
                            val center = (info.viewportStartOffset + info.viewportEndOffset) / 2
                            if (!carouselState.isScrollInProgress) null else info.visibleItemsInfo
                                .minByOrNull { kotlin.math.abs(it.offset + it.size / 2 - center) }?.index
                        }.collect { i -> if (i != null) focusedArt = displayItems.getOrNull(i)?.thumbnailUrl }
                    }
                    LazyRow(
                        state = carouselState,
                        contentPadding = PaddingValues(horizontal = ARTIST_CONTENT_GUTTER),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        flingBehavior = rememberSnapFlingBehavior(lazyListState = carouselState),
                    ) {
                        itemsIndexed(
                            displayItems,
                            // Index-qualified: the same release can appear
                            // twice in one shelf, and a duplicate key is a
                            // crash, not a warning.
                            key = { index, item ->
                                "card-$index-${item.browseId ?: item.videoId ?: item.title}"
                            },
                        ) { _, item ->
                            SectionCard(
                                item = item,
                                palette = palette,
                                onClick = { onSectionItemClick(item) },
                                onLongPress = onSectionItemLongPress?.let { { it(item) } },
                                modifier = Modifier.width(if (item.isVideo) VIDEO_CARD_WIDTH else SHELF_CARD_WIDTH),
                            )
                        }
                    }
                }
            }
            if (isArtist) aboutItem()
        }

                if (folder != null && folderState != null && folderState.selecting) {
                    LocalFolderSelectionBar(
                        folder = folder,
                        state = folderState,
                        songs = songs,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = topBarContentPadding(), start = PAGE_GUTTER, end = PAGE_GUTTER),
                    )
                }

    }
} else {
    ArtistShelfGridPage(
        shelf = targetShelf,
        palette = palette,
        onItemClick = onSectionItemClick,
        onItemLongPress = onSectionItemLongPress,
        contentPadding = contentPadding,
    )
}
}
}

/**
 * An album or playlist, laid out as Apple Music does: the sleeve framed in the
 * middle of the page, the title, credit and meta under it, then Shuffle, a
 * labelled Play pill and Add to Library across one row.
 *
 * One flat page colour behind all of it — the sleeve is a picture *on* the
 * page, not the page's top edge, so there is nothing to blend into and no
 * layer drawn behind the list. Search, sort and the overflow menu are the top
 * bar's, not this header's.
 */
@Composable
private fun ReleaseHeader(
    page: DetailPage,
    artistCards: List<ShelfItem>,
    albumSiblings: List<ShelfItem>,
    onAlbumSwipe: (ShelfItem) -> Unit,
    onEditCache: () -> Unit,
    onChooseCachePhoto: () -> Unit,
    onResetCachePhoto: () -> Unit,
    palette: ArtworkPalette,
    sleeveSize: Dp,
    /**
     * Runs the sleeve the page's width off the top of the screen, dissolving
     * into the page colour like the player's banner, in place of the framed
     * one. Everything under it is unchanged.
     */
    fullBleed: Boolean,
    canvas: CanvasArtwork?,
    songs: List<Song>,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onArtistClick: ((String, String) -> Unit)?,
    onToggleLibrary: (() -> Unit)?,
    /** The Cached songs folder's: saves every track on it to Downloads. Null hides it. */
    onDownloadAll: (() -> Unit)? = null,
    /** 0 at rest, 1 scrolled past: the cover folds away over that stretch. */
    foldFraction: Float = 0f,
    /** A rename not yet landed upstream, shown at once. */
    titleOverride: String? = null,
    isLoading: Boolean = false,
) {
    val (byline, meta) = page.headerLines(songs.size, songs.playtime())
    val credit = byline.ifBlank { if (page.type == BrowseType.ALBUM) songs.firstOrNull()?.artist.orEmpty() else "" }
    // Every row on a release carries the same credit — see [pageCredit] — so
    // the first one speaks for the whole page, the same source the rows'
    // own long-press "Open artist" already reads from.
    val artist = songs.firstOrNull()
    val isAlbum = page.type == BrowseType.ALBUM
    // Joi album pages sit a touch closer to the edge than playlist pages.
    val headerGutter = if (isAlbum) 20.dp else HEADER_GUTTER
    var artFailed by remember(page.thumbnailUrl) { mutableStateOf(false) }
    // A placeholder is a sleeve or it is nothing, as on the player: blown out
    // to the page's width it would only tint the top of the screen.
    val isCache = page.browseId == CACHE_FOLDER_BROWSE_ID
    val isLiked = isLikedCollection(page.browseId, page.thumbnailUrl) || page.browseId == "local:all"
    val isMultiArtist = remember(page.browseId, page.title, page.subtitle, page.type, songs, isLoading) {
        !isCache && !isLiked && isMultiArtistCollection(page, songs, isLoading)
    }
    val useFanHero = isCache || isLiked || isMultiArtist
    val bleed = !useFanHero && fullBleed && (isAlbum || (page.thumbnailUrl != null && !artFailed))
    val heroMode = when {
        useFanHero -> 0
        bleed -> 1
        else -> 2
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            // Clear of the floating bar, which only a full-bleed sleeve runs under.
            .padding(top = if (bleed) 0.dp else topBarContentPadding(), bottom = 18.dp),
        horizontalAlignment = Alignment.Start,
    ) {
        AnimatedContent(
            targetState = heroMode,
            transitionSpec = {
                fadeIn(tween(240)) togetherWith fadeOut(tween(160))
            },
            label = "releaseHeroMode",
        ) { mode ->
        if (mode == 0) {
            val fanCover = CustomCovers.get(page.browseId)
                ?: page.thumbnailUrl?.takeIf {
                    isMultiArtist &&
                        !page.title.startsWith("Mix ", ignoreCase = true) &&
                        !page.title.endsWith(" Radio", ignoreCase = true)
                }
            CacheFan(
                songs = songs,
                photo = fanCover,
                palette = palette,
                fold = foldFraction,
                liked = isLiked,
                choose = onChooseCachePhoto,
                local = page.browseId == "local:all",
                multiArtist = isMultiArtist,
            )
        } else if (mode == 1) {
            Box(
                Modifier
                    .graphicsLayer {
                        alpha = 1f - foldFraction * 0.7f
                        scaleX = 1f - foldFraction * 0.18f
                        scaleY = 1f - foldFraction * 0.3f
                        rotationX = foldFraction * 32f
                        transformOrigin = TransformOrigin(0.5f, 0f)
                    }
                    .fillMaxWidth()
                    // Laid out shorter than it draws, so the title rides up into
                    // the dissolve rather than starting under a band of page
                    // colour where the sleeve has already gone.
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        val height = (placeable.height - FULL_BLEED_TITLE_OVERLAP.roundToPx()).coerceAtLeast(0)
                        layout(placeable.width, height) { placeable.place(0, 0) }
                    }
                    .aspectRatio(1f),
            ) {
                SwipeSleeve(page.browseId, albumSiblings, onAlbumSwipe) {
                    var canvasCover by remember(canvas) { mutableStateOf(0f) }
                    AsyncImage(
                        model = page.thumbnailUrl.artworkAt(HEADER_ART_PX),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        onState = { artFailed = it is AsyncImagePainter.State.Error },
                        modifier = Modifier
                            .matchParentSize()
                            // The mask below erases part of what this layer drew,
                            // which it can only do in a buffer of its own.
                            .graphicsLayer {
                                compositingStrategy = CompositingStrategy.Offscreen
                                // Hand off to the clip so its dissolve reveals the
                                // page colour, not the still sleeve underneath.
                                alpha = 1f - canvasCover
                            }
                            .drawWithContent {
                                drawContent()
                                // The player banner's dissolve, along smootherstep so
                                // neither end of it shows as a line.
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        colorStops = Array(FADE_CURVE_STOPS + 1) { i ->
                                            val t = i / FADE_CURVE_STOPS.toFloat()
                                            t to Color.Black.copy(alpha = 1f - smootherStep(t))
                                        },
                                        startY = size.height * (1f - FULL_BLEED_FADE_FRACTION),
                                        endY = size.height,
                                    ),
                                    blendMode = BlendMode.DstIn,
                                )
                            }
                            .background(palette.elevated),
                    )
                    if (isAlbum && (page.thumbnailUrl == null || artFailed)) {
                        CoverPlaceholder(
                            icon = page.placeholderIcon(),
                            base = palette.elevated,
                            tint = palette.accent,
                            modifier = Modifier.matchParentSize(),
                        )
                    }
                    // Beside the still rather than inside its layer: a clip's
                    // TextureView takes no Compose mask, so it dissolves itself.
                    canvas?.let { clip ->
                        CanvasArtworkPlayer(
                            canvas = clip,
                            isPlaying = true,
                            bottomFade = FULL_BLEED_FADE_FRACTION,
                            onCoverChanged = { canvasCover = it },
                            modifier = Modifier.matchParentSize(),
                        )
                    }
                }
            }
        } else Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Box(
            Modifier
                .graphicsLayer {
                    alpha = 1f - foldFraction * 0.7f
                    scaleX = 1f - foldFraction * 0.22f
                    scaleY = 1f - foldFraction * 0.34f
                    rotationX = foldFraction * 38f
                    transformOrigin = TransformOrigin(0.5f, 0f)
                }
                .size(sleeveSize)
                .shadow(SLEEVE_SHADOW, SLEEVE_SHAPE)
                .background(palette.elevated)
                .thumbnailBorder(SLEEVE_SHAPE),
        ) {
            // The fan of covers behind the sleeve, as it was before the
            // redesign: the page's own track covers tilted out on both
            // sides, furthest first so nearer cards sit on top. They
            // overflow the sleeve box on purpose; the sleeve itself is
            // drawn over their centres below.
            val fanUrls = if (page.thumbnailUrl == null) songs.mapNotNull { it.thumbnailUrl }.distinct().take(6) else emptyList()
            for (k in (fanUrls.size - 1) downTo 0) {
                val level = k / 2 + 1
                val side = if (k % 2 == 0) -1f else 1f
                val cardSize = sleeveSize * (1f - 0.10f * level)
                AsyncImage(
                    model = fanUrls[k].artworkAt(720),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .offset(
                            x = sleeveSize * (0.15f * level) * side,
                            y = sleeveSize * (0.03f * level),
                        )
                        .size(cardSize)
                        .graphicsLayer {
                            rotationZ = side * (6f + 5f * level)
                            alpha = 0.55f
                        }
                        .clip(SLEEVE_SHAPE)
                        .background(palette.elevated),
                )
            }
            // A cover that isn't there, or wouldn't load — a device folder, a
            // playlist with nothing on it yet, files with no picture — gets a
            // placeholder sleeve rather than an empty square. Not shown while a
            // real one is still on its way, so a loading cover doesn't flash
            // a glyph first.
            if (page.thumbnailUrl == null || artFailed) {
                CoverPlaceholder(
                    icon = page.placeholderIcon(),
                    base = palette.elevated,
                    tint = palette.onBackgroundVariant,
                    modifier = Modifier.matchParentSize(),
                )
            }
            AsyncImage(
                model = page.thumbnailUrl.artworkAt(HEADER_ART_PX),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onState = { artFailed = it is AsyncImagePainter.State.Error },
                modifier = Modifier.matchParentSize(),
            )
            // Animated cover art, inside the same frame. Always running:
            // unlike the player's sleeve there is no transport here to follow,
            // and the page is only up while it's being read.
            canvas?.let { clip ->
                CanvasArtworkPlayer(
                    canvas = clip,
                    isPlaying = true,
                    modifier = Modifier.matchParentSize(),
                )
            }
        } }
        }

        Spacer(Modifier.height(if (bleed) 4.dp else 16.dp))
        if (useFanHero) {
            WavrBrushTitle(
                text = titleOverride ?: page.title,
                color = palette.onBackground,
                accent = palette.accent,
                fontSize = 32.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            )
            if (meta.isNotBlank()) Text(meta, color = palette.onBackgroundVariant,
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp))
            if (isCache) Row(Modifier.align(Alignment.CenterHorizontally).padding(top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val actions = listOf("Rename" to onEditCache, "Change photo" to onChooseCachePhoto) +
                    if (CustomCovers.get(page.browseId) != null) listOf("Reset" to onResetCachePhoto) else emptyList()
                actions.forEach { (label, action) ->
                    Text(label, color = palette.onBackground, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                        modifier = Modifier.wavrGlass(CircleShape, palette.accent).clickable(onClick = action)
                            .padding(horizontal = 13.dp, vertical = 11.dp))
                }
            }
        } else {
            // Album and playlist share the brush display voice; ink stays
            // white, accent only as the marker-stroke shadow under it.
            WavrBrushTitle(
                text = titleOverride ?: page.title,
                color = palette.onBackground,
                accent = palette.accent,
                fontSize = if (isAlbum) 42.sp else 38.sp,
                textAlign = TextAlign.Start,
                modifier = Modifier.padding(horizontal = headerGutter),
            )
            // A requested audio quality is not a property of an unplayed album.
            val kindLabel = if (isAlbum && page.statedKindLabel() == null) {
                when {
                    songs.isEmpty() -> "Album"
                    songs.size == 1 -> "Single"
                    songs.size <= 6 -> "EP"
                    else -> "Album"
                }
            } else {
                page.releaseKindLabel()
            }
            if (kindLabel != null) {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.padding(horizontal = headerGutter),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DetailGlassPill(kindLabel, palette, accent = isAlbum)
                }
            }
            if (credit.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                if (page.browseId.startsWith("local:")) {
                    Text(
                        text = credit,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = if (isAlbum) 17.sp else 19.sp,
                        ),
                        color = palette.onBackground,
                        textAlign = TextAlign.Start,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = headerGutter),
                    )
                } else {
                    // Use artwork we already have before looking up the album credit.
                    // Prefer a full credit match (e.g. a band whose name contains "&").
                    val lead = CREDIT_SEPARATOR.split(credit, limit = 2).first().trim()
                    val card = if (!isAlbum) null else artistCards.firstOrNull {
                        it.title.equals(credit.trim(), ignoreCase = true)
                    } ?: artistCards.firstOrNull { it.title.equals(lead, ignoreCase = true) }
                    val artistKey = artist?.artistId ?: card?.browseId
                    val artistName = card?.title ?: lead
                    var photo by remember(page.browseId, artistKey, artistName, card?.thumbnailUrl) {
                        mutableStateOf(card?.thumbnailUrl?.takeIf { it.isNotBlank() }
                            ?: artistKey?.let { AppleArtistArtRepository.cached(it)?.heroUrl })
                    }
                    var failed by remember(photo) { mutableStateOf(false) }
                    LaunchedEffect(isAlbum, artistName, page.browseId, page.songs is UiState.Success, failed) {
                        if (isAlbum && (photo == null || failed) && page.songs is UiState.Success) {
                            val titles = page.appleCatalogue() + page.title
                            val found = com.music.wavr.data.AppleArtistPhotos.photoFor(artistName) { titles }
                            if (found != null && found != photo) photo = found
                        }
                    }
                    Row(
                        modifier = Modifier
                            .padding(horizontal = headerGutter)
                            .clip(RoundedCornerShape(12.dp))
                            .let { m ->
                                val id = artistKey
                                if (!isAlbum || id == null || onArtistClick == null) {
                                    m
                                } else {
                                    m.clickable { onArtistClick(id, artistName) }
                                }
                            }
                            .padding(vertical = 2.dp, horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(if (isAlbum) 30.dp else 36.dp)
                                .clip(CircleShape)
                                .background(
                                    palette.accent.copy(alpha = 0.22f),
                                    CircleShape,
                                )
                                .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.Person, contentDescription = null,
                                tint = palette.onBackground,
                                modifier = Modifier.size(18.dp))
                            if (!failed && photo != null) {
                                AsyncImage(
                                    model = photo,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    onError = { failed = true },
                                    modifier = Modifier.matchParentSize(),
                                )
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = credit,
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = if (isAlbum) 17.sp else 19.sp,
                            ),
                            color = palette.onBackground,
                            textAlign = TextAlign.Start,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            // Use the release year and the number of tracks actually available.
            val shownMeta = if (isAlbum) {
                val year = page.subtitle.split("•", "·").map { it.trim() }
                    .lastOrNull { it.length == 4 && it.all(Char::isDigit) }
                listOfNotNull(
                    year,
                    songs.size.takeIf { it > 0 }?.let {
                        pluralStringResource(R.plurals.track_count_plural, it, it)
                    },
                ).joinToString(" · ")
            } else {
                meta
            }
            if (shownMeta.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = shownMeta,
                    style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 0.4.sp),
                    color = palette.onBackgroundVariant,
                    textAlign = TextAlign.Start,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = headerGutter),
                )
            }
        }

        if (songs.isNotEmpty()) {
            // Only where YouTube said the release can be saved and the caller
            // is willing to take the write — see [onToggleLibrary].
            val library = page.library?.takeIf { onToggleLibrary != null }
            Spacer(Modifier.height(18.dp))
            Row(
                modifier = Modifier.align(Alignment.CenterHorizontally)
                    .widthIn(max = if (isAlbum) 322.dp else RELEASE_ACTIONS_MAX_WIDTH)
                    .fillMaxWidth()
                    .padding(horizontal = headerGutter)
                    .then(if (isAlbum || isCache || isLiked) Modifier.clip(RoundedCornerShape(36.dp))
                        .background(Brush.linearGradient(listOf(
                            Color.White.copy(alpha = .26f), palette.accent.copy(alpha = .12f),
                            palette.elevated.copy(alpha = .38f))))
                        .border(1.dp, Brush.linearGradient(listOf(Color.White.copy(alpha = .72f),
                            palette.onBackground.copy(alpha = .06f), palette.accent.copy(alpha = .44f))), RoundedCornerShape(36.dp))
                        .padding(horizontal = 8.dp, vertical = 7.dp) else Modifier),
                horizontalArrangement = Arrangement.spacedBy(
                    if (isAlbum) 8.dp else RELEASE_ACTION_GAP,
                ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isAlbum) {
                    // Clean KICK BACK album action row: frosted Star + vibrant
                    // Check/Plus on the left (no grey switch), compact Download
                    // when available, and bare accent Shuffle + glowing PlayCircle
                    // on the right.
                    val saved = library?.saved == true
                    if (library != null) CircleIconButton(
                        icon = if (saved) WavrIcons.Check else WavrIcons.Plus,
                        contentDescription = if (saved) {
                            stringResource(R.string.remove_from_library)
                        } else {
                            stringResource(R.string.add_to_library)
                        },
                        onClick = { onToggleLibrary?.invoke() },
                        haptic = if (saved) Haptic.ToggleOff else Haptic.ToggleOn,
                        size = 46.dp,
                        enabled = library != null,
                        tint = if (saved) palette.background else palette.onBackground,
                        containerColor = if (saved) palette.accent else null,
                        borderColor = Color.White.copy(alpha = 0.48f),
                    )
                    if (onDownloadAll != null) {
                        CircleIconButton(
                            icon = Icons.Rounded.Download,
                            contentDescription = stringResource(R.string.download_all),
                            onClick = onDownloadAll,
                            size = 42.dp,
                            tint = palette.onBackground.copy(alpha = 0.92f),
                            borderColor = Color.White.copy(alpha = 0.32f),
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    val shuffleHaptics = rememberHaptics()
                    IconButton(
                        onClick = {
                            shuffleHaptics.play(Haptic.Resume)
                            onShuffle()
                        },
                        modifier = Modifier.size(44.dp).wavrGlass(CircleShape, palette.accent),
                    ) {
                        Icon(
                            imageVector = WavrIcons.Shuffle,
                            contentDescription = stringResource(R.string.shuffle),
                            tint = palette.onBackground,
                            modifier = Modifier.size(23.dp),
                        )
                    }
                    PlayCircle(
                        onClick = onPlay,
                        size = 52.dp,
                        iconScale = ARTIST_PLAY_ICON_SCALE,
                        containerColor = palette.accent,
                        iconColor = palette.background,
                    )
                    return@Row
                }
                if (!page.browseId.startsWith("local:")) {
                    // JoiTunes row: star (library) + download/check on the
                    // left, shuffle + big accent play on the right.
                    CircleIconButton(
                        icon = if (library?.saved == true) WavrIcons.StarFilled else WavrIcons.Star,
                        contentDescription = if (library?.saved == true) {
                            stringResource(R.string.remove_from_library)
                        } else {
                            stringResource(R.string.add_to_library)
                        },
                        onClick = { onToggleLibrary?.invoke() },
                        haptic = if (library?.saved == true) Haptic.ToggleOff else Haptic.ToggleOn,
                        size = RELEASE_SIDE_BUTTON,
                        enabled = library != null,
                    )
                    if (onDownloadAll != null) {
                        CircleIconButton(
                            icon = Icons.Rounded.Download,
                            contentDescription = stringResource(R.string.download_all),
                            onClick = onDownloadAll,
                            size = RELEASE_SIDE_BUTTON,
                        )
                    } else if (library?.saved == true) {
                        CircleIconButton(
                            icon = WavrIcons.Check,
                            contentDescription = stringResource(R.string.remove_from_library),
                            onClick = { onToggleLibrary?.invoke() },
                            haptic = Haptic.ToggleOff,
                            size = RELEASE_SIDE_BUTTON,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    CircleIconButton(
                        icon = WavrIcons.Shuffle,
                        contentDescription = stringResource(R.string.shuffle),
                        onClick = onShuffle,
                        haptic = Haptic.Resume,
                        size = RELEASE_SIDE_BUTTON,
                    )
                    PlayCircle(
                        onClick = onPlay,
                        size = ARTIST_PLAY_BUTTON,
                        iconScale = ARTIST_PLAY_ICON_SCALE,
                        containerColor = palette.accent,
                    )
                    return@Row
                }
                if (page.browseId.startsWith("local:")) {
                    // Already on this device — a folder, a download, a local
                    // playlist — so there is no library to add it to, and a
                    // greyed-out plus would only promise one. Apple Music's
                    // own pair for that case: Play and Shuffle, side by side.
                    ActionPill(
                        icon = WavrIcons.Play,
                        label = stringResource(R.string.play),
                        onClick = onPlay,
                        filled = true,
                        size = RELEASE_SIDE_BUTTON,
                        modifier = Modifier.weight(1f),
                    )
                    ActionPill(
                        icon = WavrIcons.Shuffle,
                        label = stringResource(R.string.shuffle),
                        onClick = onShuffle,
                        filled = false,
                        size = RELEASE_SIDE_BUTTON,
                        modifier = Modifier.weight(1f),
                    )
                    // The song cache's copies, saved to Downloads in one go —
                    // from disk, so it works offline. See [LocalFolder.onDownload].
                    onDownloadAll?.let {
                        CircleIconButton(
                            icon = Icons.Rounded.Download,
                            contentDescription = stringResource(R.string.download_all),
                            onClick = it,
                            size = RELEASE_SIDE_BUTTON,
                        )
                    }
                    return@Row
                }
                CircleIconButton(
                    icon = WavrIcons.Shuffle,
                    contentDescription = stringResource(R.string.shuffle),
                    onClick = onShuffle,
                    haptic = Haptic.Resume,
                    size = RELEASE_SIDE_BUTTON,
                )
                ActionPill(
                    icon = WavrIcons.Play,
                    label = stringResource(R.string.play),
                    onClick = onPlay,
                    filled = true,
                    size = RELEASE_SIDE_BUTTON,
                    modifier = Modifier.weight(1f),
                )
                if (library != null) {
                    CircleIconButton(
                        // A tick, not a filled-in plus: the pair reads as
                        // "not yet / done", which is what the state is.
                        icon = if (library.saved) WavrIcons.Check else WavrIcons.Plus,
                        contentDescription = if (library.saved) {
                            stringResource(R.string.remove_from_library)
                        } else {
                            stringResource(R.string.add_to_library)
                        },
                        onClick = { onToggleLibrary?.invoke() },
                        haptic = if (library.saved) Haptic.ToggleOff else Haptic.ToggleOn,
                        size = RELEASE_SIDE_BUTTON,
                    )
                } else {
                    // Shown but greyed out for a guest, rather than leaving a
                    // hole beside Play.
                    CircleIconButton(
                        icon = WavrIcons.Plus,
                        contentDescription = stringResource(R.string.add_to_library),
                        onClick = {},
                        size = RELEASE_SIDE_BUTTON,
                        enabled = false,
                    )
                }
            }
        }
    }
}

/**
 * The filter box, shown under the header while the top bar's search button is on.
 *
 * Live rather than submit-on-enter, and for the same reason the Local Music
 * one is (see `LocalSearchField`): the list it narrows is already in memory, so
 * there is nothing for a submit action to wait for.
 *
 * Glass rather than a filled field — it is one of the header's controls that
 * happens to be typed into, and it sits close enough to the circles that a
 * Material text field beside them would read as a different app's furniture.
 */
@Composable
private fun DetailSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onClose: () -> Unit,
    autoFocus: Boolean,
    onFocused: () -> Unit,
    palette: ArtworkPalette,
    type: BrowseType,
) {
    // Opened by a tap on a button, which is as clear a statement of intent as
    // the keyboard is going to get — so it comes up with the field rather than
    // making the tap land twice. Once only: see [autoFocus]'s owner.
    val focus = remember { FocusRequester() }
    LaunchedEffect(autoFocus) {
        if (autoFocus) {
            focus.requestFocus()
            onFocused()
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = HEADER_GUTTER)
            .padding(bottom = 10.dp)
            .height(46.dp)
            .clip(PILL_SHAPE)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.6f))
            .border(0.5.dp, Color.White.copy(alpha = 0.10f), PILL_SHAPE)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = WavrIcons.Search,
            contentDescription = null,
            tint = palette.onBackgroundVariant,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text(
                    text = stringResource(R.string.search_this_list),
                    style = MaterialTheme.typography.bodyLarge,
                    color = palette.onBackgroundVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.onBackground),
                cursorBrush = SolidColor(palette.accent),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus),
            )
        }
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                // Clearing and closing are the same gesture: an empty filter
                // showing an unfiltered list is a row of furniture with nothing
                // left to do.
                .clickable { if (query.isEmpty()) onClose() else onQueryChange("") },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = stringResource(
                    if (query.isEmpty()) R.string.close_search else R.string.clear_search,
                ),
                tint = palette.onBackgroundVariant,
                modifier = Modifier.size(17.dp),
            )
        }
    }
}

internal fun List<Song>.sortedForDetail(sort: SongSort): List<Song> = when (sort) {
    SongSort.DEFAULT -> this
    // Untagged rows go after the tagged ones, in the order they already had,
    // rather than interleaving at the head; a page with no tags at all is
    // left exactly as it came.
    SongSort.TRACK_NUMBER -> if (none { it.trackNumber != null }) {
        this
    } else {
        withIndex()
            .sortedWith(
                compareBy<IndexedValue<Song>> { (_, song) -> song.trackNumber ?: Int.MAX_VALUE }
                    .thenBy { (position, _) -> position },
            )
            .map { it.value }
    }
    SongSort.TITLE_ASC -> sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
    SongSort.TITLE_DESC -> sortedWith(compareByDescending(String.CASE_INSENSITIVE_ORDER) { it.title })
    // A catalogue row carries no added date, so its place in the running
    // order stands in for one: a playlist is appended to as songs are added,
    // and reversed that puts the most recent addition on top. Rows that do
    // carry a MediaStore timestamp — device tracks, downloads — are dated
    // properly, with the position order left to break the ties.
    SongSort.DATE_ADDED_ASC -> withIndex()
        .sortedWith(
            compareBy<IndexedValue<Song>> { (_, song) ->
                song.localDateAddedSeconds ?: Long.MAX_VALUE
            }.thenBy { (position, _) -> position },
        )
        .map { it.value }
    SongSort.DATE_ADDED_DESC -> withIndex()
        .sortedWith(
            compareByDescending<IndexedValue<Song>> { (_, song) ->
                song.localDateAddedSeconds ?: Long.MIN_VALUE
            }.thenByDescending { (position, _) -> position },
        )
        .map { it.value }
}

/**
 * The rows a typed query leaves standing, each still carrying its place in the
 * full list — see the track numbers on an album, which are the release's own
 * and not positions in whatever the filter left.
 */
internal fun List<Song>.matching(query: String): List<IndexedValue<Song>> {
    val all = withIndex().toList()
    if (query.isBlank()) return all
    return all.filter { (_, song) -> song.matchesSearch(query) }
}

/**
 * An artist: their name across the foot of the photo [PageBackground] is
 * drawing behind this.
 *
 * The photograph itself is not here — it is pinned behind the list while this
 * scrolls over it. What this item holds in its place is a spacer of exactly
 * the picture's height, which is what keeps the two in step: the list
 * reserves the room, the background fills it.
 */
@Composable
private fun ArtistHeader(
    page: DetailPage,
    palette: ArtworkPalette,
    artHeight: Dp,
    appleArt: AppleArtistArt?,
    signature: ArtistSignature?,
) {
    Box(Modifier.fillMaxWidth()) {
        Spacer(Modifier.fillMaxWidth().height(artHeight + HEADER_DROP - ARTIST_HEADER_LIFT))
        val logoUrl = appleArt?.logoUrl
        // Secondary provider: drawn only when Apple has no title logo.
        val signatureUrl = signature?.imageUrl.takeIf { logoUrl == null }
        val imageUrl = logoUrl ?: signatureUrl
        // Signature vectors are dark ink on transparency — over a dark artist
        // photo they vanish, so they are tinted white like the web UI's
        // inverted plate. Scanned photos (jpeg/png) keep their own pixels:
        // tinting an opaque light scan would flatten it into a white blob.
        val tint = if (logoUrl == null && signature?.format == "svg") {
            ColorFilter.tint(Color.White)
        } else {
            null
        }
        // Whether the logo has actually been drawn. Until it has — a first fetch
        // of an Apple logo is a few hundred KB the CDN may still be resizing — the
        // name stands in for it, so the header is never left with nothing in it.
        var logoShown by remember(imageUrl) { mutableStateOf(false) }
        if (imageUrl != null) {
            val context = LocalPlatformContext.current
            var attempt by remember(imageUrl) { mutableIntStateOf(0) }
            var failed by remember(imageUrl) { mutableStateOf(false) }
            val isSignatureSvg = logoUrl == null && signature?.format == "svg"
            // Scanned paper (jpeg/png) goes through the ink transformation
            // (white paper to transparency, strokes to white); vectors are
            // tinted at draw time instead.
            val isSignatureScan = logoUrl == null && signature != null && !isSignatureSvg
            val aspect = (if (logoUrl != null) appleArt?.logoAspect else signature?.aspect)
                ?.coerceIn(0.4f, 6f) ?: 1f
            // Remembered, and at the size the URL already names: nothing about the
            // load waits on layout to decide how big to decode, and a recomposition
            // can't hand Coil a new request that cancels the one in flight.
            // Vectors decode small (Charlie Puth's is 213px) and would upscale
            // ~3x into a blur, so SVGs render large; rasters keep ORIGINAL
            // since decoding past their pixels only spends memory.
            val request = remember(imageUrl, attempt) {
                ImageRequest.Builder(context).data(imageUrl).apply {
                    if (isSignatureSvg) {
                        size(SVG_DECODE_WIDTH, (SVG_DECODE_WIDTH / aspect).roundToInt())
                    } else {
                        size(coil3.size.Size.ORIGINAL)
                    }
                    if (isSignatureScan) transformations(SignatureInkTransformation)
                }.build()
            }
            // A dropped fetch gets two more tries before the name is left in place.
            LaunchedEffect(failed) {
                if (failed && attempt < LOGO_RETRIES) {
                    delay(LOGO_RETRY_DELAY_MS)
                    failed = false
                    attempt++
                }
            }
            // Apple's own title logo stands in for the name, laid over its photo.
            // Capped in height as well as width: a logo set on two or three
            // lines is nearly square, and by width alone it would swallow the
            // photograph it is meant to sit on. A signature is a panoramic ink
            // strip and reads best smaller than a title logo.
            val isSignature = logoUrl == null && signature != null
            val sizeFactor = if (isSignature) SIGNATURE_SCALE else 1f
            val maxLogoHeight = artHeight * ARTIST_LOGO_MAX_HEIGHT * sizeFactor
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = HEADER_GUTTER),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
            AsyncImage(
                model = request,
                contentDescription = page.title,
                contentScale = ContentScale.Fit,
                colorFilter = tint,
                onState = { state ->
                    when (state) {
                        is AsyncImagePainter.State.Success -> logoShown = true
                        is AsyncImagePainter.State.Error -> {
                            val cause = (state as? AsyncImagePainter.State.Error)
                                ?.result?.throwable?.let { "${it.javaClass.simpleName}: ${it.message}" }
                            Log.d("ArtistHeader", "image load failed: $imageUrl attempt $attempt cause=$cause")
                            failed = true
                        }
                        else -> Unit
                    }
                },
                modifier = Modifier
                    .padding(top = 14.dp, bottom = if (isSignature) 6.dp else 10.dp)
                    .layout { measurable, constraints ->
                        val widest = constraints.maxWidth * ARTIST_LOGO_WIDTH * sizeFactor
                        val height = minOf(widest / aspect, maxLogoHeight.toPx()).roundToInt()
                        val width = (height * aspect).roundToInt()
                        val placeable = measurable.measure(Constraints.fixed(width, height))
                        layout(width, height) { placeable.place(0, 0) }
                    },
            )
            if (isSignature && logoShown) {
                SignedByCaption(
                    name = page.title,
                    palette = palette,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
            if (logoShown) ArtistListenersLine(page = page, palette = palette)
            }
        }
        if (!logoShown) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(start = HEADER_GUTTER, end = HEADER_GUTTER, top = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                WavrArtistTitle(text = page.title, color = palette.onBackground)
                // Decorative stroke for the offline wordmark, never labelled as an autograph.
                androidx.compose.foundation.Canvas(Modifier.width(112.dp).height(12.dp)) {
                    val sweep = androidx.compose.ui.graphics.Path().apply {
                        moveTo(0f, size.height * .75f)
                        cubicTo(size.width * .31f, 0f, size.width * .92f, 0f, size.width, size.height * .44f)
                    }
                    drawPath(sweep, palette.onBackground.copy(alpha = .65f),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.2.dp.toPx()))
                }
                ArtistListenersLine(page = page, palette = palette)
            }
        }
    }
}


/**
 * Wavr's own display lettering, drawn in code (no bundled brush face exists
 * in the repo — fonts arrive from the legacy fetch at CI time).
 *
 * Album + playlist share one voice: heavy italic capitals with a hand-set
 * baseline — each letter sits a touch high or low on a fixed cycle, the
 * whole line leans a degree, and an accent shadow offsets like a marker
 * stroke under the ink. Artist pages keep a different voice entirely:
 * flowing cursive signature case with a gentler wave. Neither copies the
 * reference screenshots; both stay readable at two lines with ellipsis.
 */
private fun wavrHandSet(text: String, shifts: List<Float>) = buildAnnotatedString {
    append(text)
    text.forEachIndexed { i, ch ->
        if (!ch.isWhitespace()) {
            addStyle(
                SpanStyle(baselineShift = androidx.compose.ui.text.style.BaselineShift(shifts[i % shifts.size])),
                i, i + 1,
            )
        }
    }
}

@Composable
private fun WavrBrushTitle(
    text: String,
    color: Color,
    accent: Color,
    fontSize: androidx.compose.ui.unit.TextUnit,
    textAlign: TextAlign,
    modifier: Modifier = Modifier,
) {
    Text(
        text = wavrHandSet(text.uppercase(), listOf(0f, 0.055f, -0.035f, 0.03f, -0.015f)),
        style = MaterialTheme.typography.headlineLarge.copy(
            fontSize = fontSize,
            lineHeight = fontSize * 1.04f,
            fontWeight = FontWeight.ExtraBold,
            fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
            letterSpacing = (-0.6).sp,
            shadow = androidx.compose.ui.graphics.Shadow(
                color = accent.copy(alpha = 0.55f),
                offset = Offset(2.5f, 3.5f),
                blurRadius = 0f,
            ),
        ),
        color = color,
        textAlign = textAlign,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.graphicsLayer { rotationZ = -1.1f },
    )
}

@Composable
private fun WavrArtistTitle(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Text(
        text = wavrHandSet(text, listOf(0f, 0.04f, 0.015f, -0.025f)),
        style = MaterialTheme.typography.displayLarge.copy(
            fontSize = if (text.length > 16) 46.sp else 60.sp,
            lineHeight = if (text.length > 16) 48.sp else 60.sp,
            fontFamily = androidx.compose.ui.text.font.FontFamily.Cursive,
            fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-0.8).sp,
            shadow = androidx.compose.ui.graphics.Shadow(
                color = color.copy(alpha = 0.35f),
                offset = Offset(0f, 4f),
                blurRadius = 10f,
            ),
        ),
        color = color,
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.graphicsLayer { rotationZ = 0.7f },
    )
}

/** "1.2M monthly listeners" centered under the artist's signature/name. */
@Composable
private fun ArtistListenersLine(page: DetailPage, palette: ArtworkPalette) {
    val listeners = page.monthlyListenerCount ?: return
    Text(
        text = stringResource(R.string.monthly_listeners, listeners.substringBefore(' ')),
        style = MaterialTheme.typography.bodyMedium.copy(
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.3.sp,
        ),
        color = palette.onBackground.copy(alpha = 0.88f),
        textAlign = TextAlign.Center,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 6.dp, bottom = 12.dp),
    )
}

/**
 * Everything on an artist page that is colour rather than words: the photo,
 * with its foot dissolved into the solid [ArtworkPalette.wash] the page is
 * painted in. A release page has no such layer — its sleeve is framed.
 *
 * A layer of its own so the list can be scrolled over it rather than carry it.
 * It follows the scroll instead of being scrolled: the list owns the gesture
 * and reserves the room, and the picture is offset to follow whatever the list
 * did with item zero. Read in a placement block, so a scroll moves it without
 * recomposing anything.
 *
 * The join used to be hidden by a live blur laid across it, re-run on every
 * frame of every scroll. A blurred copy of the sleeve does the same job here
 * drawn once: nothing about it changes as the page moves, so it is rasterised
 * on the first frame and only composited after that.
 */
@Composable
private fun PageBackground(
    page: DetailPage,
    palette: ArtworkPalette,
    canvas: CanvasArtwork?,
    artHeight: Dp,
    listState: LazyListState,
    heroUrl: String? = null,
    modifier: Modifier = Modifier,
) {
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    // Not under a canvas: a still blurred over the foot of a moving clip would
    // freeze the bottom of the video into the wrong picture.
    val softenFoot = canvas == null && !reduceDynamicBlur &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val art = heroUrl ?: page.thumbnailUrl.artworkAt(HEADER_ART_PX)
        ?: page.sections.asSequence().flatMap { it.items.asSequence() }
            .firstOrNull { !it.thumbnailUrl.isNullOrBlank() }?.thumbnailUrl
        ?: (page.songs as? UiState.Success)?.data?.firstOrNull()?.thumbnailUrl

    // A portrait dissolves into a fixed full-height light field. The brushes
    // are cached by size and colour, so scrolling only moves the portrait.
    val dark = palette.onBackground.red > .5f
    val night = if (dark) Color(0xFF070C1C) else Color(0xFFF8FAFF)
    val pool = if (dark) Color(0xFF174862) else Color(0xFFA0E2F2)
    val violet = if (dark) Color(0xFF4C327F) else Color(0xFFCCB5FC)
    val base = androidx.compose.ui.graphics.lerp(palette.wash, night, .69f)
    val tint = androidx.compose.ui.graphics.lerp(palette.accent, pool, .52f)
    Box(modifier.clipToBounds().drawWithCache {
        val w = size.width.coerceAtLeast(1f)
        val h = size.height.coerceAtLeast(1f)
        val background = Brush.linearGradient(listOf(night, base, night), Offset(0f,h*.33f),Offset(w,h*.89f))
        fun light(x: Float, y: Float, r: Float, color: Color, strength: Float) = Brush.radialGradient(
            listOf(color.copy(alpha = strength), color.copy(alpha = 0f)), Offset(w*x,h*y), w*r)
        val left = light(.03f,.47f,.94f,tint,if (dark) .49f else .54f)
        val right = light(1.05f,.78f,.97f,violet,.67f)
        val foot = light(.12f,1.06f,.78f,pool,.61f)
        onDrawBehind {
            drawRect(background)
            drawRect(left)
            drawRect(right)
            drawRect(foot)
        }
    }) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(artHeight)
                .offset { IntOffset(0, (listState.headerTop(artHeight.toPx()) * .81f).roundToInt()) }
                .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                .drawWithCache {
                    val fade = Brush.verticalGradient(0f to Color.Black, .54f to Color.Black, 1f to Color.Transparent)
                    onDrawWithContent { drawContent(); drawRect(fade, blendMode = BlendMode.DstIn) }
                },
        ) {
            DotArtworkImage(
                model = art,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .background(palette.elevated),
            )

            // Above the still art but below the scrim, so the scrim that
            // settles the header into the page still sits over it. Always
            // running: unlike the player's sleeve there is no transport here
            // to follow, and the page is only up while it's being read.
            canvas?.let { clip ->
                CanvasArtworkPlayer(
                    canvas = clip,
                    isPlaying = true,
                    modifier = Modifier.matchParentSize(),
                )
            }

            // The same sleeve, blurred and faded in over the lower half, so the
            // picture loses its detail before it loses its colour — a merge
            // rather than a fade to a flat tint. The same request as the sharp
            // copy, so it is a memory-cache hit and lands on the same frame.
            if (softenFoot) {
                DotArtworkImage(
                    model = art,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .matchParentSize()
                        // Offscreen so the mask cuts the blurred result rather
                        // than each draw beneath it.
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            drawRect(SOFT_FOOT_MASK, blendMode = BlendMode.DstIn)
                        }
                        // Rectangle keeps the edges clamped to the picture's own
                        // colour rather than fading to transparent at the foot.
                        .blur(SOFT_FOOT_BLUR, BlurredEdgeTreatment.Rectangle),
                )
            }

            // Ends on the page colour at full strength, so there is no edge
            // left where the artwork stops. Eased rather than run straight: a
            // gradient that changes slope at a stop shows a line at that stop,
            // however close the colours either side of it are.
            Box(
                Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            0.00f to Color.Black.copy(alpha = 0.22f),
                            0.14f to Color.Transparent,
                            0.48f to Color.Transparent,
                            0.70f to base.copy(alpha = .24f),
                            0.90f to base.copy(alpha = .77f),
                            1.00f to base,
                        ),
                    ),
            )
        }
    }
}

/**
 * Where the top of the artwork currently is.
 *
 * The list is the one being scrolled; the background only has to agree with it.
 * While the header is item zero and on screen, how far it has been scrolled off
 * the top is exactly the offset the picture behind it needs. Once it isn't,
 * there is nothing to agree with, and the picture parks two artwork-heights up
 * — far enough that no part of it comes back down.
 */
private fun LazyListState.headerTop(artHeightPx: Float): Float =
    if (firstVisibleItemIndex == 0) -firstVisibleItemScrollOffset.toFloat() else -artHeightPx * 2f

/** Where the blurred copy starts to show and where it has fully taken over. */
private val SOFT_FOOT_MASK = Brush.verticalGradient(
    0.66f to Color.Transparent,
    0.94f to Color.Black,
)

/**
 * Softens the lower third into the page wash while keeping the artist portrait sharp.
 */
private val SOFT_FOOT_BLUR = 32.dp

/**
 * Shuffle • Play • Star — the artist page's action row, as Apple Music lays
 * it out: a large Play circle with a small glass circle either side.
 *
 * The star is the page's existing subscribe toggle. Where the page offers none
 * (a guest) it stays, greyed out and untappable, so Play keeps the middle.
 */
@Composable
private fun ActionRow(
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    bottomSpace: Dp = 22.dp,
    /** False while the artist's songs have not landed; Follow still works. */
    playEnabled: Boolean = true,
    /** The artist header's subscribe state, or null where it isn't stated. */
    subscription: SubscriptionState? = null,
    onToggleSubscription: (() -> Unit)? = null,
    /** Artwork-derived fill for the Play circle. */
    playColor: Color? = null,
    accent: Color = Color.White,
    /** Content colour on [accent] — the page colour the accent is corrected against. */
    onAccent: Color = Color.Black,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = HEADER_GUTTER),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircleIconButton(
            icon = WavrIcons.Shuffle,
            contentDescription = stringResource(R.string.shuffle),
            onClick = onShuffle,
            haptic = Haptic.Resume,
            size = 48.dp,
            enabled = playEnabled,
            tint = accent,
            borderColor = accent.copy(alpha = 0.36f),
        )

        Box(Modifier.alpha(if (playEnabled) 1f else DISABLED_ACTION_ALPHA)) {
            val haptics = rememberHaptics()
            Row(
                modifier = Modifier.height(50.dp).clip(CircleShape)
                    .background(playColor ?: accent)
                    .border(1.dp, Color.White.copy(alpha = .34f), CircleShape)
                    .clickable(enabled = playEnabled) { haptics.play(Haptic.Resume); onPlay() }
                    .padding(horizontal = 28.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(WavrIcons.Play, null, tint = onAccent, modifier = Modifier.size(21.dp))
                Spacer(Modifier.width(7.dp))
                Text(stringResource(R.string.play), color = onAccent, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        if (onToggleSubscription != null) {
            val followHaptics = rememberHaptics()
            val following = subscription?.subscribed == true
            CircleIconButton(
                icon = if (following) Icons.Rounded.Check else Icons.Rounded.Add,
                contentDescription = if (following) "Following" else "Follow",
                onClick = {
                    followHaptics.play(if (following) Haptic.ToggleOff else Haptic.ToggleOn)
                    onToggleSubscription.invoke()
                },
                size = 48.dp,
                enabled = true,
                tint = if (following) onAccent else accent,
                containerColor = if (following) accent else null,
                borderColor = if (following) Color.White.copy(alpha = 0.45f) else accent.copy(alpha = 0.36f),
            )
        }
    }
    Spacer(Modifier.height(bottomSpace))
}

/**
 * A labelled pill in the release page's action row. [filled] is Play: white
 * with black content, so the primary action survives every palette, filling
 * whatever width the row leaves it. Otherwise it wears the light veil and glass
 * rim of the circles beside it — Shuffle, on a page with no Add to sit opposite.
 */
@Composable
private fun ActionPill(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    filled: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 50.dp,
) {
    // Resume rather than a flat tap: both start a queue, and the rising pair
    // says so.
    val haptics = rememberHaptics()
    val content = if (filled) Color.Black else MaterialTheme.colorScheme.onSurface
    Row(
        modifier = modifier
            .height(size)
            .clip(CircleShape)
            .then(
                if (filled) {
                    Modifier.background(Color.White)
                } else {
                    Modifier
                        .background(Color.White.copy(alpha = LIGHT_FILL_ALPHA), CircleShape)
                        .liquidGlassRim(CircleShape)
                        .border(1.dp, Color.White.copy(alpha = TOP_RELEASE_EDGE_ALPHA), CircleShape)
                },
            )
            .clickable {
                haptics.play(Haptic.Resume)
                onClick()
            }
            .padding(horizontal = 24.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = content,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            color = content,
            maxLines = 1,
        )
    }
}

/**
 * The artist page's Play: a filled circle with the triangle punched out of it,
 * so the page shows through, as Apple's does.
 */
@Composable
private fun PlayCircle(
    onClick: () -> Unit,
    size: Dp,
    iconScale: Float,
    containerColor: Color,
    /** Null punches the triangle out (artist page); a colour paints it solid. */
    iconColor: Color? = null,
) {
    val haptics = rememberHaptics()
    val description = stringResource(R.string.play)
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .border(
                1.dp,
                Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.56f),
                        containerColor.copy(alpha = 0.25f),
                    ),
                ),
                CircleShape,
            )
            .clickable {
                haptics.play(Haptic.Resume)
                onClick()
            }
            // Offscreen so the clear below cuts the circle drawn under it,
            // not whatever the page has behind.
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawCircle(containerColor)
                val box = this.size.minDimension * iconScale
                val unit = box / 24f
                val origin = Offset((this.size.width - box) / 2f, (this.size.height - box) / 2f)
                val triangle = androidx.compose.ui.graphics.Path().apply {
                    moveTo(origin.x + 6.8f * unit, origin.y + 4.8f * unit)
                    lineTo(origin.x + 19.2f * unit, origin.y + 12f * unit)
                    lineTo(origin.x + 6.8f * unit, origin.y + 19.2f * unit)
                    close()
                }
                if (iconColor != null) {
                    drawPath(triangle, iconColor)
                } else {
                    drawPath(triangle, Color.Black, blendMode = BlendMode.Clear)
                }
                // The same round-joined pen the icon is drawn with.
                drawPath(
                    triangle,
                    iconColor ?: Color.Black,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(
                        width = 2f * unit,
                        cap = androidx.compose.ui.graphics.StrokeCap.Round,
                        join = androidx.compose.ui.graphics.StrokeJoin.Round,
                    ),
                    blendMode = if (iconColor != null) BlendMode.SrcOver else BlendMode.Clear,
                )
            }
            .semantics { contentDescription = description },
    )
}

/**
 * Small circular icon-only button — Shuffle and its partner either side of
 * Play, on both the release and the artist page. A light veil with a hairline
 * edge, Apple's look for these, rather than the dark glass.
 */
@Composable
private fun CircleIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    haptic: Haptic = Haptic.Tap,
    size: Dp = 50.dp,
    /**
     * False greys the button out and stops it taking taps, for an action the
     * page offers but this user can't take — a guest's Add or Subscribe.
     * Dimmed rather than dropped, so the row keeps its shape.
     */
    enabled: Boolean = true,
    /** Icon tint; null keeps the theme's. The album row tints from the sleeve. */
    tint: Color? = null,
    borderColor: Color? = null,
    /** Solid fill override (e.g. saved checkmark on album page); null uses frosted glass. */
    containerColor: Color? = null,
) {
    val haptics = rememberHaptics()
    Box(
        modifier = Modifier
            .size(size)
            .alpha(if (enabled) 1f else DISABLED_ACTION_ALPHA)
            .clip(CircleShape)
            .then(
                if (containerColor != null) {
                    Modifier.background(containerColor, CircleShape)
                } else {
                    Modifier.background(
                        Brush.verticalGradient(
                            listOf(
                                Color.White.copy(alpha = 0.22f),
                                Color.White.copy(alpha = 0.08f),
                            ),
                        ),
                        CircleShape,
                    )
                },
            )
            // The glass rim the floating bars wear, with Liquid Glass on. Rim
            // only: over the page's flat tint a blurred fill would look the same.
            .liquidGlassRim(CircleShape)
            .border(
                1.dp,
                borderColor?.let { SolidColor(it) } ?: Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.46f),
                        Color.White.copy(alpha = 0.14f),
                    ),
                ),
                CircleShape,
            )
            .clickable(enabled = enabled) {
                haptics.play(haptic)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint ?: MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(size * 0.44f),
        )
    }
}

/** "1.2M subscribers" and "3.4M monthly listeners", off the artist header. */
@Composable
private fun ArtistStatsRow(
    subscriberCountText: String?,
    monthlyListenerCount: String?,
    palette: ArtworkPalette,
) {
    // Stacked and left-aligned with the text under it, since this now sits in
    // the About section rather than across the header.
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = ARTIST_CONTENT_GUTTER, end = ARTIST_CONTENT_GUTTER, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        horizontalAlignment = Alignment.Start,
    ) {
        // YouTube's own count text already reads "1.2M subscribers" in full,
        // so only the number is kept and the label re-said in the app's own
        // words — the one way to fit both stats on one line on a narrow
        // screen without either wrapping into two.
        subscriberCountText?.let {
            StatChip(
                icon = Icons.Rounded.Person,
                text = stringResource(R.string.subscribers, it.substringBefore(' ')),
                palette = palette,
            )
        }
        monthlyListenerCount?.let {
            StatChip(
                icon = Icons.Rounded.GraphicEq,
                text = stringResource(R.string.monthly_listeners, it.substringBefore(' ')),
                palette = palette,
            )
        }
    }
}

@Composable
private fun StatChip(icon: ImageVector, text: String, palette: ArtworkPalette) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .lightweightLiquidGlass(
                shape = CircleShape,
                fallbackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
            )
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = palette.onBackgroundVariant,
            modifier = Modifier.size(15.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = palette.onBackgroundVariant,
        )
    }
}

/**
 * YouTube's own editorial note for a release or an artist, collapsed to a
 * few lines with a tap to read the rest — the same "About" block Apple
 * Music and YouTube Music itself show under the header.
 *
 * Whether there's anything to expand is only knowable once the text has
 * been laid out at the collapsed line count, so the "More" toggle is held
 * back until that measurement says the clipped text actually lost
 * something — otherwise a two-line bio would show a toggle with nothing
 * behind it to reveal.
 */
/** "Signed by **Name**" — the artist's name in bold, whatever order the language puts it in. */
@Composable
private fun SignedByCaption(
    name: String,
    palette: ArtworkPalette,
    modifier: Modifier = Modifier,
    textAlign: TextAlign = TextAlign.Center,
) {
    val signed = stringResource(R.string.signed_by, name)
    val nameAt = signed.indexOf(name)
    Text(
        text = buildAnnotatedString {
            append(signed)
            if (nameAt >= 0) {
                addStyle(SpanStyle(fontWeight = FontWeight.Bold), nameAt, nameAt + name.length)
            }
        },
        style = MaterialTheme.typography.bodyMedium,
        color = palette.onBackground.copy(alpha = 0.8f),
        textAlign = textAlign,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/**
 * The handwritten signature with its signed-by line, closing the About section of an artist whose
 * header already carries Apple's title logo.
 */
@Composable
private fun AboutSignature(
    signature: ArtistSignature,
    name: String,
    palette: ArtworkPalette,
    horizontalPadding: Dp,
) {
    val context = LocalPlatformContext.current
    val isSvg = signature.format == "svg"
    val aspect = signature.aspect.coerceIn(0.4f, 6f)
    val request = remember(signature.imageUrl) {
        ImageRequest.Builder(context).data(signature.imageUrl).apply {
            if (isSvg) {
                size(SVG_DECODE_WIDTH, (SVG_DECODE_WIDTH / aspect).roundToInt())
            } else {
                size(coil3.size.Size.ORIGINAL)
                transformations(SignatureInkTransformation)
            }
        }.build()
    }
    var loaded by remember(signature.imageUrl) { mutableStateOf(false) }
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = horizontalPadding),
        horizontalAlignment = Alignment.Start,
    ) {
        AsyncImage(
            model = request,
            contentDescription = name,
            contentScale = ContentScale.Fit,
            colorFilter = if (isSvg) ColorFilter.tint(Color.White) else null,
            onState = { if (it is AsyncImagePainter.State.Success) loaded = true },
            modifier = Modifier
                .padding(top = 20.dp, bottom = 6.dp)
                .height(ABOUT_LOGO_HEIGHT)
                .aspectRatio(aspect),
        )
        if (loaded) SignedByCaption(name = name, palette = palette, textAlign = TextAlign.Start)
    }
}

@Composable
private fun AboutSection(
    title: String,
    text: String?,
    palette: ArtworkPalette,
    horizontalPadding: Dp = ABOUT_GUTTER,
    /** Drawn under the text. */
    stats: (@Composable () -> Unit)? = null,
    /** Drawn last, under the stats. */
    footer: (@Composable () -> Unit)? = null,
) {
    var expanded by remember(text) { mutableStateOf(false) }
    var clipped by remember(text) { mutableStateOf(false) }
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
            color = palette.onBackground,
            modifier = Modifier.padding(
                start = horizontalPadding,
                end = horizontalPadding,
                top = 2.dp,
                bottom = 6.dp,
            ),
        )
        if (text != null) Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = palette.onBackgroundVariant,
            maxLines = if (expanded) Int.MAX_VALUE else 2,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { result -> if (!expanded) clipped = result.hasVisualOverflow },
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize()
                .padding(horizontal = horizontalPadding)
                .let { m -> if (clipped || expanded) m.clickable { expanded = !expanded } else m },
        )
        if (clipped || expanded) {
            Text(
                text = stringResource(if (expanded) R.string.less else R.string.more),
                style = MaterialTheme.typography.labelLarge,
                color = palette.accent,
                modifier = Modifier
                    .padding(horizontal = horizontalPadding, vertical = 4.dp)
                    .clickable { expanded = !expanded },
            )
        }
        if (stats != null) {
            Spacer(Modifier.height(if (text != null) 12.dp else 4.dp))
            stats()
        }
        footer?.invoke()
    }
}

@Composable
private fun SectionHeading(
    title: String,
    palette: ArtworkPalette,
    onShowAll: (() -> Unit)? = null,
    horizontalPadding: Dp = PAGE_GUTTER,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = horizontalPadding,
                end = horizontalPadding,
                top = 10.dp,
                bottom = 8.dp,
            ),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall.copy(
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.4).sp,
            ),
            color = palette.onBackground,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (onShowAll != null) {
            Text(
                text = stringResource(R.string.show_all),
                style = MaterialTheme.typography.titleSmall,
                color = palette.accent,
                modifier = Modifier
                    .clickable(onClick = onShowAll)
                    .padding(start = 12.dp, top = 4.dp, bottom = 4.dp),
            )
        }
    }
}

/** Compact row used inside the artist song grid; no swipe, to keep the
 *  horizontal pager's gestures unambiguous. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CompactSongRow(
    song: Song,
    palette: ArtworkPalette,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    /** The Popular list's number; null draws no number. */
    rank: Int? = null,
    downloadedTint: Color? = null,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .longPressMenuClickable(onClick = onClick, onLongClick = onLongPress)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (rank != null) {
            Text(
                text = rank.toString(),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = if (isCurrent) palette.accent else palette.onBackgroundVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(28.dp),
            )
            Spacer(Modifier.width(4.dp))
        }
        Box(Modifier.trackArtSize(48.dp, song.isVideo)) {
            DotArtworkImage(
                model = song.artworkAt(ROW_ART_PX),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .clip(RoundedCornerShape(7.dp))
                    .thumbnailBorder(RoundedCornerShape(7.dp))
                    .background(palette.elevated),
            )
            if (isCurrent && isPlaying) SearchPlayingBars(Modifier.align(Alignment.Center))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            ExplicitSongTitle(
                song = song,
                style = MaterialTheme.typography.titleMedium,
                color = if (isCurrent) palette.accent else palette.onBackground,
            )
            Text(
                text = song.artist,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onBackgroundVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        song.durationText?.takeIf { it.isNotBlank() }?.let { duration ->
            Text(
                text = duration,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onBackgroundVariant,
                maxLines = 1,
                modifier = Modifier.padding(end = 4.dp),
            )
        }
        if (downloadedTint != null) {
            DownloadedBadge(song.videoId, downloadedTint)
        }
        RowMoreButton(onClick = onLongPress, tint = palette.onBackgroundVariant)
    }
}

/**
 * A row under "Suggested" — a track YouTube offers to round the playlist
 * out but that was never added. [onAdd] is the point of the row, so it gets
 * the trailing spot a track already on the playlist spends on "more"; the
 * long-press sheet is still one gesture away for anything else.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SuggestedSongRow(
    song: Song,
    palette: ArtworkPalette,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    onAdd: () -> Unit,
    downloadedTint: Color? = null,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .longPressMenuClickable(
                onClick = onClick,
                onLongClick = onLongPress,
                liftPadding = PaddingValues(horizontal = PAGE_GUTTER),
            )
            .padding(horizontal = PAGE_GUTTER, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.trackArtSize(52.dp, song.isVideo)) {
            DotArtworkImage(
                model = song.artworkAt(ROW_ART_PX),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .clip(RoundedCornerShape(8.dp))
                    .thumbnailBorder(RoundedCornerShape(8.dp))
                    .background(palette.elevated),
            )
            if (isCurrent && isPlaying) SearchPlayingBars(Modifier.align(Alignment.Center))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            ExplicitSongTitle(
                song = song,
                style = MaterialTheme.typography.titleMedium,
                color = if (isCurrent) palette.accent else palette.onBackground,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = song.artist,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onBackgroundVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (downloadedTint != null) {
            DownloadedBadge(song.videoId, downloadedTint)
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(palette.accent.copy(alpha = 0.16f))
                .clickable(onClick = onAdd),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.Add,
                contentDescription = stringResource(R.string.add_to_playlist),
                tint = palette.accent,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/**
 * The newest release on an artist's shelves — an album, or a single or EP that
 * came out after it. Playlists, videos and related artists share these shelves
 * and are skipped: only an `MPRE…` browse id is a release.
 *
 * Newest by the year in the card's subtitle, which is all a shelf item says
 * about when. Ties and releases with no year keep YouTube's own order, which
 * lists albums first.
 */
private fun List<HomeShelf>.topRelease(): ShelfItem? =
    asSequence()
        .flatMap { it.items.asSequence() }
        .filter { it.browseId?.startsWith("MPRE") == true }
        .withIndex()
        .maxWithOrNull(
            compareBy<IndexedValue<ShelfItem>> { it.value.releaseYear() ?: 0 }
                .thenByDescending { it.index },
        )?.value

private val RELEASE_YEAR = Regex("""\b(19|20)\d{2}\b""")

private fun ShelfItem.releaseYear(): Int? =
    RELEASE_YEAR.find(subtitle)?.value?.toIntOrNull()

/** "Recent Single" and "Recent EP" where the card says so, otherwise "Recent Album". */
@androidx.annotation.StringRes
private fun ShelfItem.recentLabel(): Int {
    val kind = subtitle.lowercase()
    return when {
        kind.contains("single") -> R.string.recent_single
        Regex("""\bep\b""").containsMatchIn(kind) -> R.string.recent_ep
        else -> R.string.recent_album
    }
}

/**
 * The artist page's top-release card: sleeve, what it is and when, and its
 * title, in a squircle panel the width of the page.
 *
 * Proportioned off Apple Music's: a 24pt continuous corner, a 96pt sleeve 12pt
 * in from the edge, the text 12pt after it, and a 32pt add button 19pt in
 * from the end. The panel and its button are a light veil with a light
 * hairline, as Apple's containers read slightly white against the page.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TopReleaseCard(
    item: ShelfItem,
    palette: ArtworkPalette,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)?,
    /** Whether the album is in the library; null while that is still being read. */
    saved: Boolean?,
    /** Null hides the button. */
    onToggleSaved: (() -> Unit)?,
) {
    val shape = remember { RoundedCornerShape(TOP_RELEASE_CORNER).continuous() }
    // Concentric with the panel: its corner less the inset the sleeve sits at.
    val coverShape = remember { RoundedCornerShape(TOP_RELEASE_CORNER - TOP_RELEASE_INSET).continuous() }
    val haptics = rememberHaptics()
    val hasButton = onToggleSaved != null && saved != null
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ARTIST_CONTENT_GUTTER)
            .padding(bottom = 22.dp)
            // A light veil rather than the dark glass: Apple's containers read
            // slightly white against the page, and a dark panel reads as a hole.
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.14f),
                        Color.White.copy(alpha = 0.05f),
                    ),
                ),
                shape,
            )
            .border(
                0.9.dp,
                Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = 0.42f),
                        palette.accent.copy(alpha = 0.24f),
                        Color.White.copy(alpha = 0.10f),
                    ),
                ),
                shape,
            )
            .longPressMenuClickable(onClick = onClick, onLongClick = onLongPress)
            .padding(
                start = TOP_RELEASE_INSET,
                top = TOP_RELEASE_INSET,
                bottom = TOP_RELEASE_INSET,
                end = if (hasButton) 19.dp else TOP_RELEASE_INSET,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DotArtworkImage(
            model = item.thumbnailUrl.artworkAt(CARD_ART_PX),
            contentDescription = null,
            modifier = Modifier
                .size(96.dp)
                .clip(coverShape)
                .border(1.dp, Color.White.copy(alpha = TOP_RELEASE_COVER_EDGE_ALPHA), coverShape)
                .background(palette.elevated),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            // The lines either side of the title in the player's secondary
            // treatment, the artist line's: the page's own colour, partly
            // transparent.
            val secondary = palette.onBackground.copy(alpha = TOP_RELEASE_SECONDARY_ALPHA)
            Text(
                text = item.subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // Faded out at the end of its last line, as the player's title is,
            // and set a little tighter than the scale for when it takes two.
            FadingText(
                text = item.title,
                style = MaterialTheme.typography.titleLarge.copy(
                    lineHeight = TOP_RELEASE_TITLE_LINE_HEIGHT,
                    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
                ),
                color = palette.onBackground,
                maxLines = 2,
            )
            Text(
                text = stringResource(item.recentLabel()),
                style = MaterialTheme.typography.bodyMedium,
                color = secondary,
                maxLines = 1,
            )
        }
        if (onToggleSaved != null && saved != null) {
            Spacer(Modifier.width(10.dp))
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = LIGHT_FILL_ALPHA), CircleShape)
                    .border(1.dp, Color.White.copy(alpha = TOP_RELEASE_EDGE_ALPHA), CircleShape)
                    .clickable {
                        haptics.play(if (saved) Haptic.ToggleOff else Haptic.ToggleOn)
                        onToggleSaved()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (saved) Icons.Rounded.Check else Icons.Rounded.Add,
                    contentDescription = stringResource(
                        if (saved) R.string.remove_from_library else R.string.add_to_library,
                    ),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(17.dp),
                )
            }
        }
    }
}

/** The top-release panel's continuous corner, and the inset its sleeve sits at. */
private val TOP_RELEASE_CORNER = 24.dp
private val TOP_RELEASE_INSET = 12.dp

/** The panel's secondary lines, at the player's artist line's strength. */
private const val TOP_RELEASE_SECONDARY_ALPHA = 0.55f

/** The panel's title on two lines: a little under titleLarge's natural 24sp. */
private val TOP_RELEASE_TITLE_LINE_HEIGHT = 22.sp

/** The white veil under Apple-style containers and their buttons. */
private const val LIGHT_FILL_ALPHA = 0.07f
/** A side button this user can't use — a guest's Add or Subscribe. */
private const val DISABLED_ACTION_ALPHA = 0.38f

/** Brighter than the default 0.15 hairlines, as on Apple Music's own card. */
private const val TOP_RELEASE_EDGE_ALPHA = 0.10f
private const val TOP_RELEASE_COVER_EDGE_ALPHA = 0.215f

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SectionCard(
    item: ShelfItem,
    palette: ArtworkPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.width(SHELF_CARD_WIDTH),
    onLongPress: (() -> Unit)? = null,
) {
    // An artist's Videos shelf: widescreen, as on the web player.
    if (item.isVideo) {
        VideoShelfCard(
            item = item,
            onClick = onClick,
            onLongPress = onLongPress,
            modifier = modifier,
            titleColor = palette.onBackground,
            subtitleColor = palette.onBackgroundVariant,
            placeholderColor = palette.elevated,
        )
        return
    }
    val shape = remember { RoundedCornerShape(28.dp) }
    val kindLabel = when {
        item.subtitle.contains("single", ignoreCase = true) -> "Single"
        item.subtitle.contains("ep", ignoreCase = true) -> "EP"
        item.subtitle.contains("playlist", ignoreCase = true) -> "Playlist"
        else -> "Album"
    }
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val useBlur = !reduceDynamicBlur && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val customCover = com.music.wavr.ui.components.CustomCovers.overrides.value[item.browseId]
    val cardArt = customCover ?: item.thumbnailUrl.artworkAt(CARD_ART_PX)
    Box(
        modifier = modifier
            .aspectRatio(0.84f)
            .shadow(
                elevation = 16.dp,
                shape = shape,
                clip = false,
                ambientColor = palette.wash.copy(alpha = 0.55f),
                spotColor = palette.accent.copy(alpha = 0.45f),
            )
            .clip(shape)
            .background(palette.elevated)
            .border(
                1.dp,
                Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = 0.56f),
                        palette.accent.copy(alpha = 0.30f),
                        Color.White.copy(alpha = 0.14f),
                    ),
                ),
                shape,
            )
            .longPressMenuClickable(onClick = onClick, onLongClick = onLongPress),
    ) {
        if (cardArt.isNullOrBlank()) {
            Box(
                Modifier.fillMaxSize().background(
                    Brush.linearGradient(
                        listOf(palette.accent.copy(alpha = 0.24f), palette.elevated),
                    ),
                ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    WavrIcons.MusicNote,
                    contentDescription = null,
                    tint = palette.onBackgroundVariant.copy(alpha = 0.55f),
                    modifier = Modifier.size(40.dp),
                )
            }
        }
        DotArtworkImage(
            model = cardArt,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        if (useBlur) {
            DotArtworkImage(
                model = cardArt,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            brush = Brush.verticalGradient(
                                0.36f to Color.Transparent,
                                0.66f to Color.Black,
                                1f to Color.Black,
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                    }
                    .blur(18.dp, BlurredEdgeTreatment.Rectangle),
            )
        }
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.42f to Color.Transparent,
                        0.70f to palette.background.copy(alpha = 0.40f),
                        1f to palette.background.copy(alpha = 0.74f),
                    ),
                ),
        )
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
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.subtitle.isNotBlank()) {
                Text(
                    text = item.subtitle,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                    color = Color.White.copy(alpha = 0.80f),
                    textAlign = TextAlign.Center,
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
                    text = kindLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White.copy(alpha = 0.96f),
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

@Composable
private fun ArtistShelfGridPage(
    shelf: HomeShelf,
    palette: ArtworkPalette,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val gridState = rememberLazyGridState()
    BoxWithConstraints(modifier.fillMaxSize().background(palette.background)) {
        val grid = libraryGrid(maxWidth - PAGE_GUTTER * 2, rememberTabletLayout())
        LazyVerticalGrid(
            columns = GridCells.Fixed(grid.columns),
            state = gridState,
            contentPadding = PaddingValues(
                top = topBarContentPadding(),
                bottom = contentPadding.calculateBottomPadding() + 88.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(LIBRARY_GRID_SPACING),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = PAGE_GUTTER),
        ) {
            items(shelf.items, key = { it.browseId ?: it.videoId ?: it.title }) { item ->
                SectionCard(
                    item = item,
                    palette = palette,
                    onClick = { onItemClick(item) },
                    onLongPress = onItemLongPress?.let { { it(item) } },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** A small glass pill in the release header — Single, Album, Lossless. */
@Composable
private fun DetailGlassPill(label: String, palette: ArtworkPalette, accent: Boolean = false) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
        color = if (accent) palette.accent else palette.onBackground,
        maxLines = 1,
        modifier = Modifier
            .clip(CircleShape)
            .background(
                Brush.linearGradient(
                    if (accent) {
                        listOf(
                            palette.accent.copy(alpha = 0.24f),
                            palette.wash.copy(alpha = 0.24f),
                        )
                    } else {
                        listOf(
                            Color.White.copy(alpha = 0.18f),
                            Color.White.copy(alpha = 0.06f),
                        )
                    },
                ),
                CircleShape,
            )
            .liquidGlassRim(CircleShape)
            .border(
                0.9.dp,
                Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = 0.48f),
                        if (accent) palette.accent.copy(alpha = 0.56f) else Color.White.copy(alpha = TOP_RELEASE_EDGE_ALPHA),
                        Color.White.copy(alpha = 0.12f),
                    ),
                ),
                CircleShape,
            )
            .padding(horizontal = 14.dp, vertical = 7.dp),
    )
}

/** The release kind exactly as the subtitle states it, or null if it doesn't. */
private fun DetailPage.statedKindLabel(): String? =
    subtitle.split("•", "·").map { it.trim() }
        .firstOrNull { it.lowercase(Locale.ROOT) in KIND_WORDS }
        ?.capitalizeWords()

/**
 * What kind of release this is, as the subtitle states it ("Single • …"),
 * falling back to the page type. Null for a device folder, whose credit
 * already says where its tracks live.
 */
@Composable
private fun DetailPage.releaseKindLabel(): String? {
    if (browseId.startsWith("local:")) return null
    if (browseId.startsWith("spotify:show:")) return "Podcast"
    val stated = subtitle.split("•", "·").map { it.trim() }
        .firstOrNull { it.lowercase(Locale.ROOT) in KIND_WORDS }
    return (stated ?: type.localizedLabel())?.capitalizeWords()
}

/**
 * Splits the one subtitle a browse row hands over — "Album • Travis Scott •
 * 2023", or sometimes just "Travis Scott" — into the credit line and the
 * metadata line the header shows separately.
 *
 * Everything is optional, because every caller supplies a different amount of
 * it: the player knows an album's artist but not its year, search knows both,
 * and a home card frequently knows neither.
 */
@Composable
private fun DetailPage.headerLines(trackCount: Int, playtime: String? = null): Pair<String, String> {
    val parts = subtitle.split("•", "·").map { it.trim() }.filter { it.isNotEmpty() }
    val year = parts.lastOrNull { it.length == 4 && it.all(Char::isDigit) }
    val kind = parts.firstOrNull { it.lowercase(Locale.ROOT) in KIND_WORDS }
    val credit = parts.filter { it != year && it != kind }.joinToString(", ")
    // Title case, "Playlist · 2022 · 10 Tracks · 38 min" — except the
    // playtime, whose "min" and "1h 25m" are units, not words.
    // An artist grouped out of a device folder is a plain track list, not an
    // artist page, but it is still billed as the artist it is.
    // A device directory plays like a playlist, but it is billed as a folder.
    val localKind = when {
        LocalGroups.isArtist(browseId) -> stringResource(R.string.artist)
        LocalGroups.isDirectory(browseId) -> stringResource(R.string.folder)
        else -> null
    }
    // Kind is shown as a glass pill by the header, not repeated here; a
    // device folder gets no pill, so its kind stays on this line.
    val meta = listOfNotNull(
        localKind?.capitalizeWords(),
        year,
        trackCount.takeIf { it > 0 }?.let {
            pluralStringResource(R.plurals.track_count_plural, it, it).capitalizeWords()
        },
        playtime,
    ).joinToString(" · ")
    return credit to meta
}

/** The glyph on a release page's placeholder sleeve: what kind of thing has no cover. */
private fun DetailPage.placeholderIcon(): ImageVector = deviceFolderIcon(browseId) ?: when {
    LocalGroups.isArtist(browseId) -> Icons.Rounded.Person
    OfflinePlaylists.isLikedPage(browseId) -> Icons.Rounded.Favorite
    LocalGroups.isDirectory(browseId) -> Icons.Rounded.Folder
    type == BrowseType.ALBUM -> Icons.Rounded.Album
    type == BrowseType.PLAYLIST -> Icons.AutoMirrored.Rounded.QueueMusic
    else -> WavrIcons.MusicNote
}

/** "10 tracks" → "10 Tracks", "playlist" → "Playlist". */
private fun String.capitalizeWords(): String =
    split(' ').joinToString(" ") { word ->
        word.replaceFirstChar { it.titlecase(Locale.getDefault()) }
    }

/** Subtitle words that name what a page *is* rather than who made it. */
private val KIND_WORDS = setOf(
    "album", "single", "ep", "playlist", "artist", "podcast", "episode", "song", "video",
)

@Composable
private fun BrowseType.localizedLabel(): String? = when (this) {
        BrowseType.ALBUM -> stringResource(R.string.album)
        BrowseType.PLAYLIST -> stringResource(R.string.playlist)
        BrowseType.ARTIST -> stringResource(R.string.artist)
        BrowseType.OTHER -> null
    }

/**
 * How long the page plays for — "41 min", "1h 25m" — summed over the rows
 * on it, or null when none of them carry a duration. A playlist still filling
 * in counts up with it, so the figure is never ahead of the list it sits over.
 */
@Composable
private fun List<Song>.playtime(): String? {
    val minutes = sumOf { it.durationMillis() } / 60_000
    return when {
        minutes <= 0 -> null
        minutes < 60 -> stringResource(R.string.minutes_short, minutes.toInt())
        else -> stringResource(R.string.hours_minutes_short, (minutes / 60).toInt(), (minutes % 60).toInt())
    }
}

@Composable
private fun SpotifyRetry(id: String, reason: String, retry: () -> Unit) {
    val op = when {
        id.startsWith("spotify:album:") -> "getAlbum"
        id.startsWith("spotify:artist:") -> "queryArtistOverview"
        id.startsWith("spotify:playlist:") -> "fetchPlaylist"
        else -> "background"
    }
    var wait by remember(id, reason) { mutableStateOf(SpotifyLibrary.rateLimitRemainingMs(op)) }
    LaunchedEffect(id, reason) {
        val hadWait = wait > 0L
        while (wait > 0L) {
            kotlinx.coroutines.delay(1_000L)
            wait = SpotifyLibrary.rateLimitRemainingMs(op)
        }
        if (hadWait) retry()
    }
    if (wait > 0L) {
        val secs = ((wait + 999L) / 1000L).coerceAtLeast(1L)
        MessageState("Spotify is catching up — retrying in ${secs}s")
    } else {
        MessageState(reason, actionLabel = stringResource(R.string.retry), onAction = retry)
    }
}

private fun isLikedCollection(id: String, image: String?) =
    id == "spotify:playlist:liked" || OfflinePlaylists.isLikedPage(id) ||
        image?.contains("1-wavr-badge") == true

private fun isMultiArtistCollection(page: DetailPage, songs: List<Song>, isLoading: Boolean = false): Boolean {
    val looksMultiArtistByMeta = page.type == BrowseType.PLAYLIST && (
        page.title.endsWith(" Radio", ignoreCase = true) ||
            page.title.contains(" Radio", ignoreCase = true) ||
            page.title.startsWith("Mix ", ignoreCase = true) ||
            page.title.endsWith(" Mix", ignoreCase = true) ||
            page.title.contains("Daily Mix", ignoreCase = true) ||
            page.title.contains("Discover Weekly", ignoreCase = true) ||
            page.title.contains("Release Radar", ignoreCase = true) ||
            page.title.contains("Repeat Rewind", ignoreCase = true) ||
            page.title.contains("On Repeat", ignoreCase = true) ||
            page.title.contains("Made for", ignoreCase = true) ||
            page.title.contains("This Is ", ignoreCase = true) ||
            page.title.contains("Best of ", ignoreCase = true) ||
            page.browseId.startsWith("RD") ||
            (isLoading && page.browseId.startsWith("spotify:playlist:") &&
                page.subtitle.contains("Spotify", ignoreCase = true))
        )
    if (songs.size < 2) return looksMultiArtistByMeta
    val distinctCovers = songs.asSequence()
        .mapNotNull { it.thumbnailUrl?.takeIf(String::isNotBlank) }
        .distinct()
        .take(3)
        .count()
    if (distinctCovers < 2) return looksMultiArtistByMeta
    val distinctArtists = songs.asSequence()
        .flatMap { it.artist.split(',', '&', '·').asSequence() }
        .map { it.trim().lowercase() }
        .filter { it.isNotBlank() && it != "various artists" && it != "spotify" }
        .distinct()
        .take(5)
        .count()
    return distinctArtists >= 2 || looksMultiArtistByMeta
}

@Composable
private fun CacheFan(songs: List<Song>, photo: String?, palette: ArtworkPalette, fold: Float,
    liked: Boolean, choose: () -> Unit, local: Boolean = false, multiArtist: Boolean = false) {
    val covers = remember(songs) {
        songs.asSequence().mapNotNull { it.thumbnailUrl?.takeIf(String::isNotBlank) }.distinct().take(6).toList()
    }
    val reduce by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val spread = remember { androidx.compose.animation.core.Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(reduce) {
        if (reduce) spread.snapTo(1f) else spread.animateTo(1f, tween(620))
    }
    val dark = palette.onBackground.red > .5f
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val edge = (maxWidth * .40f).coerceAtMost(194.dp)
        val shape = RoundedCornerShape(16)
        Box(Modifier.fillMaxWidth().height(edge * 1.28f).graphicsLayer {
            alpha = 1f - .85f * fold
            translationY = size.height * fold * .18f
            scaleX = 1f - fold * .24f
            scaleY = scaleX
        }, contentAlignment = Alignment.Center) {
            val count = covers.size
            if (count == 0) {
                for (i in 1 downTo 0) {
                    val side = if (i % 2 == 0) -1f else 1f
                    Box(
                        Modifier.size(edge * 0.90f).graphicsLayer {
                            val t = spread.value * (1f - fold)
                            translationX = side * edge.toPx() * 0.30f * t
                            translationY = edge.toPx() * 0.06f * t
                            rotationZ = side * 14f * t
                        }.clip(shape)
                            .background(
                                if (dark) Color.White.copy(alpha = 0.08f)
                                else Color.White.copy(alpha = 0.56f),
                            )
                            .border(
                                0.8.dp,
                                if (dark) Color.White.copy(alpha = 0.18f)
                                else Color.White.copy(alpha = 0.82f),
                                shape,
                            ),
                    )
                }
            }
            for (i in count - 1 downTo 0) {
                val side = if (i % 2 == 0) -1f else 1f
                val depth = (i / 2 + 1).toFloat() / ((count + 1) / 2)
                AsyncImage(model = covers[i].artworkAt(360), contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.size(edge * (1f - depth * .12f)).graphicsLayer {
                        val t = spread.value * (1f - fold)
                        translationX = side * edge.toPx() * (.11f + .36f * depth) * t
                        translationY = edge.toPx() * (.03f + .105f * depth) * t
                        rotationZ = side * 23f * depth * t
                    }.clip(shape).background(palette.elevated)
                        .border(.8.dp, Color.White.copy(alpha = .35f), shape))
            }
            val base = if (dark) Color(0xCD111726) else Color(0xCEE9F3FF)
            Box(Modifier.size(edge).clip(shape).background(Brush.linearGradient(listOf(
                androidx.compose.ui.graphics.lerp(base, palette.accent, .28f),base,base)))
                .border(1.1.dp, Brush.linearGradient(listOf(Color(0xDEFFFFFF),Color(0x39FFFFFF),
                    palette.accent.copy(alpha = .48f),Color(0xBFFFFFFF))),shape)
                .then(if (liked || multiArtist) Modifier else Modifier.clickable(onClick = choose)),
                contentAlignment = Alignment.Center) {
                if (photo != null) AsyncImage(model = photo.artworkAt(640), contentDescription = "Collection cover",
                    contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
                Box(Modifier.matchParentSize().background(Brush.linearGradient(listOf(
                    Color(0x46FFFFFF), Color(0x0FFFFFFF), Color(0x071A2B44),Color(0x2671ACF4)))))
                if (photo == null) Icon(
                    if (local) Icons.Rounded.Folder else if (liked) Icons.Rounded.Favorite else Icons.AutoMirrored.Rounded.QueueMusic,
                    contentDescription = if (liked || multiArtist) null else "Change cache cover",
                    modifier = Modifier.size(edge * .39f),
                    tint = palette.onBackground.copy(alpha = .88f),
                )
                // Signature Wavr corner badge: black on light glass, crisp white/silver on dark glass/photo.
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(
                            if (photo != null || dark) Color.Black.copy(alpha = 0.42f)
                            else Color.White.copy(alpha = 0.72f),
                        )
                        .border(
                            0.6.dp,
                            if (photo != null || dark) Color.White.copy(alpha = 0.28f)
                            else Color.Black.copy(alpha = 0.14f),
                            RoundedCornerShape(9.dp),
                        )
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    androidx.compose.foundation.Image(
                        painter = androidx.compose.ui.res.painterResource(R.drawable.wavr_mark_silver_android),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(
                            if (photo != null || dark) Color.White else Color(0xFF0A0A0D),
                        ),
                        modifier = Modifier.size(width = 20.dp, height = 14.dp),
                    )
                }
            }
        }
    }
}

/** Only the current sleeve owns a video decoder. Adjacent pages are still previews. */
@Composable
private fun SwipeSleeve(
    current: String, albums: List<ShelfItem>, change: (ShelfItem) -> Unit,
    content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit,
) {
    val index = albums.indexOfFirst { it.browseId == current }
    if (index < 0 || albums.size < 2) {
        Box(Modifier.fillMaxSize(), content = content)
        return
    }
    androidx.compose.runtime.key(current, albums.map { it.browseId }) {
        val pager = androidx.compose.foundation.pager.rememberPagerState(initialPage = index) { albums.size }
        val onChange by androidx.compose.runtime.rememberUpdatedState(change)
        LaunchedEffect(pager) {
            androidx.compose.runtime.snapshotFlow { pager.settledPage }.collect { page ->
                if (page != index) albums.getOrNull(page)?.let(onChange)
            }
        }
        androidx.compose.foundation.pager.HorizontalPager(
            state = pager, modifier = Modifier.fillMaxSize(), key = { albums[it].browseId ?: it }
        ) { target ->
            if (target == index) Box(Modifier.fillMaxSize(), content = content)
            else {
                val next = albums[target]
                val model = CustomCovers.get(next.browseId) ?: next.thumbnailUrl
                AsyncImage(model = model.artworkAt(HEADER_ART_PX), contentDescription = next.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        compositingStrategy = CompositingStrategy.Offscreen
                    }.drawWithContent {
                        drawContent()
                        drawRect(brush = Brush.verticalGradient(
                            0f to Color.Black, .66f to Color.Black, 1f to Color.Transparent),
                            blendMode = BlendMode.DstIn)
                    })
            }
        }
    }
}
