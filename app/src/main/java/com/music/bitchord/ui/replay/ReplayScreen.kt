package com.music.bitchord.ui.replay

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.music.bitchord.R
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.model.ROW_ART_PX
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.data.stats.ArtistFacts
import com.music.bitchord.data.stats.ListeningStats
import com.music.bitchord.data.stats.ReplayPeriod
import com.music.bitchord.data.stats.ReplaySummary
import com.music.bitchord.ui.components.PAGE_GUTTER
import com.music.bitchord.ui.icons.BitChordIcons
import com.music.bitchord.ui.player.MeshGradientBackground
import com.music.bitchord.ui.player.rememberArtworkColors
import com.music.bitchord.ui.theme.AccentRed
import com.music.bitchord.ui.theme.SFProDisplay
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin
import java.time.LocalDate
import java.time.YearMonth

/** Whether the Replay page is being shown in dark mode (vs light). */
@Composable
private fun isDarkMode(): Boolean =
    MaterialTheme.colorScheme.background.luminance() < 0.5f

/**
 * The Replay page: four headline cards, four charts and a way to play or share
 * the lot.
 *
 * ## Two ways in to the same numbers
 *
 * The headline cards also live on the Library page, where each one opens this
 * page at its matching chart. They remain here as Replay's own visual summary;
 * the ranked lists below answer the follow-up questions those cards provoke.
 *
 * ## Why the page is washed in the top song's colours
 *
 * The mesh backdrop is the player's, and that is the point: this page is about
 * one particular year of listening, and running it in the colours of the record
 * that defined that year ties the two together without a line of copy saying so.
 * It also means two people's Replays do not look alike, which a fixed brand
 * gradient could never manage.
 */
@Composable
fun ReplayScreen(
    state: ReplayState,
    /** The signed-in account name embossed on the Replay cards. */
    holder: String,
    onPeriodChange: (ReplayPeriod) -> Unit,
    onOpenStory: (ReplayStoryPage) -> Unit,
    onPlaySong: (Song) -> Unit,
    /**
     * Opens the artist's page. The browse id is null for most rows — an artist
     * is counted by name, and the id only rides along when the track that
     * credited them carried one — so the caller has to be able to find the page
     * from the name alone. Same for the album below.
     */
    onOpenArtist: (String?, String) -> Unit,
    onOpenAlbum: (String?, String, String?, String?) -> Unit,
    onShare: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    landingPage: ReplayStoryPage = ReplayStoryPage.INTRO,
) {
    val context = LocalContext.current
    val summary = state.summary
    val leadArtwork = summary?.songs?.firstOrNull()?.song?.thumbnailUrl
    val palette = rememberArtworkColors(leadArtwork)
    val topSongs = stringResource(R.string.top_songs)
    val topArtists = stringResource(R.string.top_artists)
    val topAlbums = stringResource(R.string.top_albums)
    val topGenres = stringResource(R.string.top_genres)

    // The three Replay looks. The choice is a preference, not a result, so it
    // is kept across visits (and across process death) in plain preferences.
    var styleName by rememberSaveable {
        mutableStateOf(
            context.getSharedPreferences(REPLAY_PREFS, android.content.Context.MODE_PRIVATE)
                .getString(REPLAY_STYLE_KEY, ReplayStyle.WAVR.name) ?: ReplayStyle.WAVR.name,
        )
    }
    val style = ReplayStyle.entries.firstOrNull { it.name == styleName } ?: ReplayStyle.WAVR
    var storyOpen by rememberSaveable { mutableStateOf(false) }
    var reelOpen by rememberSaveable { mutableStateOf(false) }
    var monthlyOpen by rememberSaveable { mutableStateOf(false) }
    // Up to six highlight cards picked for the Apple-style reel, by id.
    var highlightPick by rememberSaveable { mutableStateOf("") }
    val onStyleChange: (ReplayStyle) -> Unit = { picked ->
        styleName = picked.name
        // Picking the Spotify look drops straight into the full-screen story;
        // the page underneath keeps the launch card for coming back to it.
        if (picked == ReplayStyle.SPOTIFY) storyOpen = true
        context.getSharedPreferences(REPLAY_PREFS, android.content.Context.MODE_PRIVATE)
            .edit().putString(REPLAY_STYLE_KEY, picked.name).apply()
    }

    // Library cards open this same page, but category cards should land on the
    // corresponding chart rather than making the user find it again. Wait for
    // a loaded summary because the loading/empty layouts do not contain these
    // keyed sections yet.
    //
    // Once only per opening, though. Back from an artist or album opened off
    // this page composes it again, and landing a second time threw away
    // wherever it had been scrolled to. Saveable, so it outlives that trip —
    // the page's state is kept while it is on the back stack.
    var landed by rememberSaveable(landingPage, state.period) { mutableStateOf(false) }
    LaunchedEffect(landingPage, state.period, summary == null) {
        if (landed) return@LaunchedEffect
        val target = when {
            landingPage == ReplayStoryPage.INTRO || landingPage == ReplayStoryPage.MINUTES -> 0
            summary == null || summary.isEmpty -> 0
            else -> replayChartIndex(summary, landingPage)
        }
        listState.scrollToItem(target)
        if (summary != null) landed = true
    }

    Box(modifier.fillMaxSize()) {
        if (style == ReplayStyle.WAVR) {
            MeshGradientBackground(palette = palette, trackKey = leadArtwork, animated = false)
        } else {
            // Apple look: clean paper. Spotify look: near-black stage.
            Box(
                Modifier.fillMaxSize().background(
                    if (style == ReplayStyle.APPLE) Color(0xFFF5F5F7) else Color(0xFF0A0A0A),
                ),
            )
        }
        // The mesh is built to sit behind a player, where the only thing over it
        // is a handful of large controls. A page of ranked lists needs a good
        // deal more separation than that, so most of it is put back under ink.
        val dark = when (style) {
            ReplayStyle.APPLE -> false
            ReplayStyle.SPOTIFY -> true
            ReplayStyle.WAVR -> true
        }
        if (style == ReplayStyle.WAVR) Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        if (dark) listOf(
                            Color.Black.copy(alpha = 0.55f),
                            Color.Black.copy(alpha = 0.82f),
                            Color.Black.copy(alpha = 0.94f),
                        ) else listOf(
                            Color.White.copy(alpha = 0.25f),
                            Color.White.copy(alpha = 0.65f),
                            Color.White.copy(alpha = 0.82f),
                        ),
                    ),
                ),
        )

        val textColor = if (dark) Color.White else Color.Black
        val textVariant = if (dark) Color.White.copy(alpha = 0.55f) else Color.Black.copy(alpha = 0.55f)

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
        ) {
            item("heading") { Heading(state, onPeriodChange, dark, style, onStyleChange) }

            when {
                state.loading && summary == null -> item("loading") {
                    Box(Modifier.fillMaxWidth().padding(64.dp), Alignment.Center) {
                        CircularProgressIndicator(color = textColor.copy(alpha = 0.6f))
                    }
                }
                summary == null || summary.isEmpty -> item("empty") { EmptyReplay(state.period, dark) }
                style == ReplayStyle.APPLE -> appleReplay(
                    summary, holder, onPlaySong, onOpenArtist, onOpenAlbum, onShare,
                    highlightPick = highlightPick,
                    onHighlightPick = { highlightPick = it },
                    onOpenReel = { reelOpen = true },
                    onOpenMonthly = { monthlyOpen = true },
                )
                style == ReplayStyle.SPOTIFY -> spotifyReplay(
                    summary, holder, onPlaySong, onOpenArtist, onShare,
                    onOpenStory = { storyOpen = true },
                )
                else -> wavrReplay(
                    state = state,
                    summary = summary,
                    holder = holder,
                    onOpenStory = onOpenStory,
                    onPlaySong = onPlaySong,
                    onOpenArtist = onOpenArtist,
                    onOpenAlbum = onOpenAlbum,
                    onShare = onShare,
                )
            }
        }

        if (monthlyOpen && style == ReplayStyle.APPLE && summary != null && !summary.isEmpty) {
            AppleMonthlyScreen(summary = summary, onClose = { monthlyOpen = false })
        }
        if (reelOpen && style == ReplayStyle.APPLE && summary != null && !summary.isEmpty) {
            AppleHighlightReel(
                summary = summary,
                holder = holder,
                picks = highlightPick.split(",").filter { it.isNotBlank() },
                onShare = onShare,
                onClose = { reelOpen = false },
            )
        }
        if (storyOpen && style == ReplayStyle.SPOTIFY && summary != null && !summary.isEmpty) {
            WrappedStory(
                summary = summary,
                holder = holder,
                onPlaySong = onPlaySong,
                onOpenArtist = onOpenArtist,
                onShare = onShare,
                onClose = { storyOpen = false },
            )
        }
    }
}

// ── Heading ─────────────────────────────────────────────────────────────────

@Composable
private fun Heading(
    state: ReplayState,
    onPeriodChange: (ReplayPeriod) -> Unit,
    dark: Boolean,
    style: ReplayStyle,
    onStyleChange: (ReplayStyle) -> Unit,
) {
    val context = LocalContext.current
    val textColor = if (dark) Color.White else Color.Black
    Column(Modifier.padding(horizontal = PAGE_GUTTER + 4.dp)) {
        Spacer(Modifier.height(48.dp))
        Text(
            text = stringResource(R.string.replay),
            style = MaterialTheme.typography.displayLarge,
            fontWeight = FontWeight.W800,
            color = textColor,
        )
        Text(
            text = state.summary?.localizedLabel(context) ?: state.period.localizedChip(context),
            style = MaterialTheme.typography.titleMedium,
            color = textColor.copy(alpha = 0.6f),
        )
        Spacer(Modifier.height(14.dp))
        StylePicker(style, onStyleChange, dark)
        Spacer(Modifier.height(10.dp))
        PeriodPicker(state.period, onPeriodChange, dark)
        Spacer(Modifier.height(18.dp))
    }
}

/**
 * The four stretches a Replay can cover.
 *
 * Weeks and months rather than a date range, because that is the granularity the
 * listening is actually kept at — see [com.music.bitchord.data.stats.ListeningStats].
 * A "last 30 days" chip would have to be answered from monthly totals, which
 * would make it a lie for the first thirty days of every month.
 */
@Composable
private fun PeriodPicker(selected: ReplayPeriod, onSelect: (ReplayPeriod) -> Unit, dark: Boolean) {
    val context = LocalContext.current
    val textColor = if (dark) Color.White else Color.Black
    // Four equal shares of the full width, each held to one line. Sized to
    // their labels instead, the chips ran past the edge on a narrow phone and
    // the last was squeezed into whatever was left, one letter to a line.
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(textColor.copy(alpha = 0.10f))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        ReplayPeriod.entries.forEach { period ->
            val active = period == selected
            val background by animateColorAsState(
                if (active) textColor.copy(alpha = 0.92f) else Color.Transparent,
                tween(160),
                label = "periodChip",
            )
            Text(
                text = period.localizedTab(context),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.W700,
                color = if (active) if (dark) Color.Black else Color.White else textColor.copy(alpha = 0.75f),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(background)
                    .clickable { onSelect(period) }
                    .padding(horizontal = 6.dp, vertical = 8.dp),
            )
        }
    }
}

// ── The cards ───────────────────────────────────────────────────────────────

/**
 * The wallet of cards, wherever it is drawn.
 *
 * It lives on the Library page rather than here — see [ReplayScreen]'s note on
 * where each half of Replay belongs — but it is defined alongside the page it
 * summarises, because the two have to keep saying the same thing.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ReplayCardRow(
    cards: List<ReplayHeroCard>,
    holder: String,
    memberSince: String?,
    onCardClick: (ReplayStoryPage) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = PAGE_GUTTER + 4.dp),
) {
    val rowState = rememberLazyListState()
    LazyRow(
        modifier = modifier,
        state = rowState,
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        flingBehavior = rememberSnapFlingBehavior(lazyListState = rowState),
    ) {
        items(cards, key = { it.label }) { card ->
            ReplayCreditCard(
                label = card.label,
                value = card.value,
                detail = card.detail,
                artworkUrl = card.artworkUrl,
                holder = holder,
                memberSince = memberSince,
                onClick = { onCardClick(card.page) },
                modifier = Modifier.width(300.dp),
            )
        }
    }
}

/**
 * Lazy-list index of a chart title after the heading, card row and Replay action.
 * Each preceding chart contributes its title, visible rows and trailing gap.
 */
private fun replayChartIndex(summary: ReplaySummary, page: ReplayStoryPage): Int {
    val songs = summary.songRows(CHART_LENGTH)
    val artists = summary.artistRows(CHART_LENGTH)
    fun span(rows: List<ReplayRow>): Int = if (rows.isEmpty()) 0 else rows.size + 2

    return when (page) {
        ReplayStoryPage.SONGS -> 3
        ReplayStoryPage.ARTISTS -> 3 + span(songs)
        ReplayStoryPage.ALBUMS -> 3 + span(songs) + span(artists)
        else -> 0
    }
}

/**
 * The two things this page can do, drawn the same way.
 *
 * They sit at either end of it and are the same kind of act — open the Replay,
 * send the Replay — so they have no business looking unalike. The share button
 * used to be a filled red slab, which on a page with no destructive control on
 * it was the loudest thing there and read like one.
 */
@Composable
private fun ReplayActionRow(icon: ImageVector, label: String, dark: Boolean, onClick: () -> Unit) {
    val textColor = if (dark) Color.White else Color.Black
    Row(
        Modifier
            .padding(horizontal = PAGE_GUTTER + 4.dp, vertical = 18.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(textColor.copy(alpha = 0.12f))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = textColor,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            color = textColor,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = BitChordIcons.ChevronRight,
            contentDescription = null,
            tint = textColor.copy(alpha = 0.5f),
            modifier = Modifier.size(16.dp),
        )
    }
}

// ── Charts ──────────────────────────────────────────────────────────────────

private fun LazyListScope.chart(
    key: String,
    title: String,
    rows: List<ReplayRow>,
    dark: Boolean,
    onClick: (Int) -> Unit,
    circular: Boolean = false,
) {
    if (rows.isEmpty()) return
    item("$key-title") { SectionTitle(title, dark) }
    // The rank is in the key so two rows can never share one: a duplicate key
    // crashes the whole list, and the data behind these rows is years of files
    // written by older builds.
    items(rows, key = { "$key-${it.rank}-${it.key}" }) { row ->
        ReplayChartRow(row, circular, dark) { onClick(row.rank - 1) }
    }
    item("$key-gap") { Spacer(Modifier.height(20.dp)) }
}

@Composable
private fun SectionTitle(text: String, dark: Boolean) {
    val textColor = if (dark) Color.White else Color.Black
    Text(
        text = text,
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.W800,
        color = textColor,
        modifier = Modifier.padding(
            start = PAGE_GUTTER + 4.dp,
            end = PAGE_GUTTER + 4.dp,
            top = 8.dp,
            bottom = 10.dp,
        ),
    )
}

@Composable
private fun ReplayChartRow(row: ReplayRow, circular: Boolean, dark: Boolean, onClick: () -> Unit) {
    val textColor = if (dark) Color.White else Color.Black
    val textVariant = if (dark) Color.White.copy(alpha = 0.55f) else Color.Black.copy(alpha = 0.55f)
    val shape = if (circular) CircleShape else RoundedCornerShape(6.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = PAGE_GUTTER + 4.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RankBadge(row.rank, AccentRed)
        if (row.artworkUrl != null) {
            AsyncImage(
                model = row.artworkUrl.artworkAt(ROW_ART_PX),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(48.dp).clip(shape),
            )
        } else {
            InitialTile(row.title, 48.dp, shape)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = row.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.W600,
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = listOfNotNull(row.subtitle, formatListening(LocalContext.current, row.ms))
                    .joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = textVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (row.plays > 0) {
            Text(
                text = row.plays.toString(),
                style = MaterialTheme.typography.labelMedium,
                color = textColor.copy(alpha = 0.45f),
            )
        }
    }
}

// ── Tail ────────────────────────────────────────────────────────────────────

@Composable
private fun Habits(summary: ReplaySummary, dark: Boolean) {
    val context = LocalContext.current
    Column(Modifier.padding(horizontal = PAGE_GUTTER + 4.dp)) {
        SectionTitleInline(stringResource(R.string.listening_shape), dark)
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile(stringResource(R.string.songs), summary.distinctSongs.toString(), dark, Modifier.weight(1f))
            StatTile(stringResource(R.string.artists), summary.distinctArtists.toString(), dark, Modifier.weight(1f))
            StatTile(stringResource(R.string.albums), summary.distinctAlbums.toString(), dark, Modifier.weight(1f))
        }
        summary.peakHour?.let {
            Spacer(Modifier.height(10.dp))
            Note(stringResource(R.string.listen_most_around, formatHour(context, it)), dark)
        }
        summary.busiestDay?.let {
            Spacer(Modifier.height(6.dp))
            Note(
                stringResource(
                    R.string.biggest_day_note,
                    formatDay(context, it),
                    formatListening(context, summary.busiestDayMs),
                ),
                dark,
            )
        }
        if (summary.longestStreakDays > 1) {
            Spacer(Modifier.height(6.dp))
            Note(
                when {
                    summary.currentStreakDays > 1 ->
                        "${summary.currentStreakDays}-day listening streak · longest ${summary.longestStreakDays} days"
                    else -> "Longest listening streak · ${summary.longestStreakDays} days"
                },
                dark,
            )
        }
    }
}

@Composable
private fun SectionTitleInline(text: String, dark: Boolean) {
    val textColor = if (dark) Color.White else Color.Black
    Text(
        text = text,
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.W800,
        color = textColor,
        modifier = Modifier.padding(top = 8.dp, bottom = 10.dp),
    )
}

@Composable
private fun StatTile(label: String, value: String, dark: Boolean, modifier: Modifier = Modifier) {
    val textColor = if (dark) Color.White else Color.Black
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(textColor.copy(alpha = 0.09f))
            .padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.W800,
            color = textColor,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = textColor.copy(alpha = 0.55f),
            letterSpacing = 1.sp,
        )
    }
}

@Composable
private fun Note(text: String, dark: Boolean, modifier: Modifier = Modifier) {
    val textColor = if (dark) Color.White else Color.Black
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = textColor.copy(alpha = 0.6f),
        modifier = modifier,
    )
}

@Composable
private fun EmptyReplay(period: ReplayPeriod, dark: Boolean) {
    val emptyColor = if (dark) Color.White else Color.Black
    val emptyVariant = if (dark) Color.White.copy(alpha = 0.4f) else Color.Black.copy(alpha = 0.4f)
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 36.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = BitChordIcons.Clock,
            contentDescription = null,
            tint = emptyVariant,
            modifier = Modifier.size(44.dp),
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.not_enough_listening),
            style = MaterialTheme.typography.titleLarge,
            color = emptyColor,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = when (period) {
                ReplayPeriod.THIS_WEEK -> stringResource(R.string.not_enough_this_week)
                ReplayPeriod.THIS_MONTH -> stringResource(R.string.not_enough_this_month)
                else -> stringResource(R.string.replay_empty_description)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = emptyColor.copy(alpha = 0.6f),
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * How far down each chart the page goes.
 *
 * Five. Ten was the first guess and it made the page a scroll of forty rows
 * whose second half nobody has an opinion about — a top five is a result, and a
 * top ten is a list.
 */
private const val CHART_LENGTH = 5

// ── Replay styles ───────────────────────────────────────────────────────────
//
// Three looks for the same real numbers, picked at the top of the page:
// a clean card-and-milestone look in the spirit of Apple Music Replay, a
// bold story-card look in the spirit of Spotify Wrapped, and wavr's own
// Obsidian-and-champagne glass. Homage in layout and feel only — no logos,
// no trademarks, and every figure comes from [ReplaySummary].

enum class ReplayStyle(val label: String) {
    APPLE("Apple Music"),
    SPOTIFY("Spotify"),
    WAVR("wavr"),
}

private const val REPLAY_PREFS = "replay_style"
private const val REPLAY_STYLE_KEY = "style"

/** Champagne, from the desktop theme — wavr's accent in both apps. */
private val Champagne = Color(0xFFD8C3A5)
private val ChampagneBright = Color(0xFFF0E2C8)
private val ChampagneDeep = Color(0xFF9B7E52)
private val Obsidian = Color(0xFF09090B)

/** Hairline rim that catches light on the top edge of a glass surface. */
private fun Modifier.wavrGlassRim(radius: Int) = border(
    width = 1.dp,
    brush = Brush.linearGradient(
        listOf(
            Color.White.copy(alpha = 0.38f),
            Champagne.copy(alpha = 0.42f),
            Champagne.copy(alpha = 0.10f),
        ),
    ),
    shape = RoundedCornerShape(radius.dp),
)

/** Fine film grain so the obsidian never reads as a flat AI gradient. */
@Composable
private fun WavrGrain(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val step = 26f
        var row = 0
        var y = step / 2f
        while (y < size.height) {
            var x = if (row % 2 == 0) step / 2f else step
            while (x < size.width) {
                drawCircle(
                    color = Color.White.copy(alpha = 0.028f),
                    radius = 1.1f,
                    center = Offset(x, y),
                )
                x += step
            }
            y += step
            row++
        }
    }
}

/** wavr's own motif: a champagne waveform, bars breathing at uneven heights. */
@Composable
private fun WavrWaveform(modifier: Modifier = Modifier, bars: Int = 42) {
    Canvas(modifier) {
        val gap = size.width / bars
        for (i in 0 until bars) {
            val t = i.toFloat() / bars
            val h = (0.22f + 0.78f * kotlin.math.abs(kotlin.math.sin(t * 9.4f)) *
                (0.55f + 0.45f * kotlin.math.sin(t * 3.1f + 1.2f))) * size.height
            drawLine(
                color = Champagne.copy(alpha = 0.16f + 0.5f * (h / size.height)),
                start = Offset(gap * i + gap / 2f, (size.height - h) / 2f),
                end = Offset(gap * i + gap / 2f, (size.height + h) / 2f),
                strokeWidth = gap * 0.42f,
                cap = androidx.compose.ui.graphics.StrokeCap.Round,
            )
        }
    }
}

@Composable
private fun StylePicker(selected: ReplayStyle, onSelect: (ReplayStyle) -> Unit, dark: Boolean) {
    val textColor = if (dark) Color.White else Color.Black
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(999.dp))
            .background(textColor.copy(alpha = 0.10f))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        ReplayStyle.entries.forEach { style ->
            val active = style == selected
            val background by animateColorAsState(
                when {
                    !active -> Color.Transparent
                    style == ReplayStyle.WAVR -> Champagne
                    style == ReplayStyle.SPOTIFY -> Color(0xFF1DB954)
                    else -> Color(0xFFFA2C55)
                },
                tween(180),
                label = "styleChip",
            )
            Text(
                text = style.label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.W800,
                color = if (active) {
                    if (style == ReplayStyle.WAVR) Obsidian else Color.White
                } else {
                    textColor.copy(alpha = 0.75f)
                },
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(999.dp))
                    .background(background)
                    .clickable { onSelect(style) }
                    .padding(horizontal = 6.dp, vertical = 9.dp),
            )
        }
    }
}

/** Next minutes milestone and progress toward it, from the real total. */
private fun milestone(minutes: Long): Pair<Long, Float> {
    val steps = listOf(100L, 500L, 1_000L, 2_500L, 5_000L, 10_000L, 25_000L, 50_000L, 100_000L)
    val next = steps.firstOrNull { it > minutes } ?: (minutes / 50_000L + 1L) * 50_000L
    val previous = steps.lastOrNull { it <= minutes } ?: 0L
    val fraction = if (next > previous) {
        (minutes - previous).toFloat() / (next - previous).toFloat()
    } else {
        1f
    }
    return next to fraction.coerceIn(0f, 1f)
}

private fun shareOf(partMs: Long, totalMs: Long): Int =
    if (totalMs <= 0L) 0 else ((partMs * 100L) / totalMs).toInt().coerceIn(0, 100)

// ── wavr hero ───────────────────────────────────────────────────────────────

/**
 * The wavr look, and it has to be the best of the three: Obsidian black,
 * champagne gold, glass cards, the circular-rings motif and the serif
 * wordmark. Everything else on the page defers to it.
 */
@Composable
private fun WavrHero(summary: ReplaySummary, holder: String) {
    val (next, fraction) = milestone(summary.minutes)
    val heroArt = summary.artists.firstOrNull()?.artworkUrl
        ?: summary.songs.firstOrNull()?.song?.thumbnailUrl
    Box(
        Modifier
            .padding(horizontal = PAGE_GUTTER + 4.dp)
            .fillMaxWidth()
            .shadow(28.dp, RoundedCornerShape(34.dp), clip = false)
            .clip(RoundedCornerShape(34.dp))
            .background(Obsidian)
            .wavrGlassRim(34),
    ) {
        // Real frosted glass: the year's own artwork, blurred hard behind
        // an obsidian scrim, so the card glows in the record's colours.
        if (heroArt != null) {
            AsyncImage(
                model = heroArt.artworkAt(ROW_ART_PX),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize().blur(64.dp),
            )
        }
        Box(
            Modifier.matchParentSize().background(
                Brush.verticalGradient(
                    listOf(
                        Obsidian.copy(alpha = 0.62f),
                        Obsidian.copy(alpha = 0.86f),
                        Obsidian.copy(alpha = 0.97f),
                    ),
                ),
            ),
        )
        // Champagne light pooling from the top-left, like stage light.
        Box(
            Modifier.matchParentSize().background(
                Brush.radialGradient(
                    listOf(Champagne.copy(alpha = 0.20f), Color.Transparent),
                    center = Offset(0f, 0f),
                    radius = 900f,
                ),
            ),
        )
        WavrGrain(Modifier.matchParentSize())
        // Concentric rings — the circular motif, echoing the bottom bar.
        Canvas(Modifier.size(250.dp).align(Alignment.TopEnd).rotate(12f)) {
            val stroke = Stroke(width = 2.5f)
            listOf(0.99f, 0.82f, 0.65f, 0.48f, 0.32f, 0.18f).forEachIndexed { index, scale ->
                drawCircle(
                    color = Champagne.copy(alpha = 0.55f - index * 0.08f),
                    radius = size.minDimension / 2f * scale,
                    center = Offset(size.width / 2f, size.height / 2f),
                    style = stroke,
                )
            }
            drawCircle(Champagne, radius = 6f, center = Offset(size.width / 2f, size.height / 2f))
        }
        Column(Modifier.padding(horizontal = 28.dp, vertical = 30.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "wavr",
                        fontFamily = FontFamily.Serif,
                        fontStyle = FontStyle.Italic,
                        fontSize = 40.sp,
                        lineHeight = 40.sp,
                        color = ChampagneBright,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = summary.label.uppercase() + "  ·  REPLAY",
                        fontFamily = SFProDisplay,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.W700,
                        letterSpacing = 4.sp,
                        color = Color.White.copy(alpha = 0.55f),
                    )
                }
                summary.artists.firstOrNull()?.let { artist ->
                    Box(
                        Modifier
                            .shadow(18.dp, CircleShape, clip = false)
                            .clip(CircleShape)
                            .border(1.dp, Champagne.copy(alpha = 0.65f), CircleShape)
                            .padding(3.dp),
                    ) {
                        StoryArtwork(artist.artworkUrl, artist.title, 56, circular = true, zoom = false)
                    }
                }
            }
            Spacer(Modifier.height(34.dp))
            Text(
                text = formatMinutes(summary.totalMs),
                fontFamily = SFProDisplay,
                fontSize = 88.sp,
                lineHeight = 84.sp,
                letterSpacing = (-2.5).sp,
                fontWeight = FontWeight.W800,
                color = Color.White,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "minutes listened  ·  " + grouped(summary.totalPlays.toLong()) + " plays",
                fontFamily = SFProDisplay,
                fontSize = 16.sp,
                fontWeight = FontWeight.W600,
                letterSpacing = 0.2.sp,
                color = Champagne,
            )
            Spacer(Modifier.height(22.dp))
            // Figures on their own sheet of glass, hairline dividers.
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.White.copy(alpha = 0.055f))
                    .wavrGlassRim(20)
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WavrFigure(summary.distinctSongs.toString(), "songs", Modifier.weight(1f))
                WavrDivider()
                WavrFigure(summary.distinctArtists.toString(), "artists", Modifier.weight(1f))
                WavrDivider()
                WavrFigure(summary.distinctAlbums.toString(), "albums", Modifier.weight(1f))
            }
            summary.artists.firstOrNull()?.let { artist ->
                Spacer(Modifier.height(20.dp))
                Text(
                    text = artist.title + " led the way — " +
                        shareOf(artist.ms, summary.totalMs) + "% of your listening.",
                    fontFamily = FontFamily.Serif,
                    fontStyle = FontStyle.Italic,
                    fontSize = 19.sp,
                    lineHeight = 25.sp,
                    color = Color.White.copy(alpha = 0.92f),
                )
            }
            summary.songs.firstOrNull()?.let { top ->
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Top song: " + top.song.title,
                    fontFamily = SFProDisplay,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.W500,
                    color = Color.White.copy(alpha = 0.66f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(24.dp))
            WavrWaveform(Modifier.fillMaxWidth().height(38.dp))
            Spacer(Modifier.height(20.dp))
            Box(
                Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(999.dp))
                    .background(Color.White.copy(alpha = 0.12f)),
            ) {
                Box(
                    Modifier.fillMaxWidth(fraction).height(5.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(ChampagneDeep, Champagne, ChampagneBright),
                            ),
                        ),
                )
            }
            Spacer(Modifier.height(9.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = grouped(next - summary.minutes) + " minutes to " + grouped(next),
                    fontFamily = SFProDisplay,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.W600,
                    letterSpacing = 0.4.sp,
                    color = Color.White.copy(alpha = 0.55f),
                    modifier = Modifier.weight(1f),
                )
                if (holder.isNotBlank()) {
                    Text(
                        text = holder.uppercase(),
                        fontFamily = SFProDisplay,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.W700,
                        letterSpacing = 3.sp,
                        color = Champagne.copy(alpha = 0.9f),
                    )
                }
            }
        }
    }
    Spacer(Modifier.height(16.dp))
}

@Composable
private fun WavrDivider() {
    Box(
        Modifier.width(1.dp).height(34.dp)
            .background(Color.White.copy(alpha = 0.14f)),
    )
}

@Composable
private fun WavrFigure(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            value,
            fontFamily = SFProDisplay,
            fontSize = 26.sp,
            letterSpacing = (-0.5).sp,
            fontWeight = FontWeight.W800,
            color = ChampagneBright,
        )
        Spacer(Modifier.height(3.dp))
        Text(
            label.uppercase(),
            fontFamily = SFProDisplay,
            fontSize = 10.sp,
            fontWeight = FontWeight.W700,
            letterSpacing = 2.5.sp,
            color = Color.White.copy(alpha = 0.5f),
        )
    }
}

/** One glass chart card: champagne ranks, artwork, real numbers. */
@Composable
private fun WavrGlassChart(
    title: String,
    rows: List<ReplayRow>,
    circular: Boolean,
    onClick: (Int) -> Unit,
) {
    if (rows.isEmpty()) return
    val context = LocalContext.current
    Box(
        Modifier
            .padding(horizontal = PAGE_GUTTER + 4.dp, vertical = 7.dp)
            .fillMaxWidth()
            .shadow(18.dp, RoundedCornerShape(28.dp), clip = false)
            .clip(RoundedCornerShape(28.dp))
            .background(
                Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = 0.075f),
                        Color.White.copy(alpha = 0.025f),
                        Champagne.copy(alpha = 0.045f),
                    ),
                ),
            )
            .wavrGlassRim(28)
            .padding(horizontal = 22.dp, vertical = 22.dp),
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    fontFamily = FontFamily.Serif,
                    fontStyle = FontStyle.Italic,
                    fontSize = 26.sp,
                    color = Champagne,
                    modifier = Modifier.weight(1f),
                )
                Canvas(Modifier.size(34.dp)) {
                    listOf(0.95f, 0.68f, 0.42f).forEachIndexed { index, scale ->
                        drawCircle(
                            color = Champagne.copy(alpha = 0.7f - index * 0.2f),
                            radius = size.minDimension / 2f * scale,
                            center = Offset(size.width / 2f, size.height / 2f),
                            style = Stroke(width = 2f),
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            rows.forEach { row ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onClick(row.rank - 1) }
                        .padding(vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        row.rank.toString(),
                        fontFamily = SFProDisplay,
                        fontSize = 20.sp,
                        letterSpacing = (-0.5).sp,
                        fontWeight = FontWeight.W800,
                        color = if (row.rank == 1) ChampagneBright else Champagne,
                        modifier = Modifier.width(30.dp),
                    )
                    val shape = if (circular) CircleShape else RoundedCornerShape(9.dp)
                    if (row.artworkUrl != null) {
                        AsyncImage(
                            model = row.artworkUrl.artworkAt(ROW_ART_PX),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(50.dp).clip(shape),
                        )
                    } else {
                        InitialTile(row.title, 50.dp, shape)
                    }
                    Spacer(Modifier.width(13.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            row.title,
                            fontFamily = SFProDisplay,
                            fontSize = 16.sp,
                            letterSpacing = (-0.2).sp,
                            fontWeight = FontWeight.W700,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            listOfNotNull(
                                row.subtitle,
                                formatListening(context, row.ms),
                            ).joinToString(" · "),
                            fontFamily = SFProDisplay,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.W500,
                            color = Color.White.copy(alpha = 0.55f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (row.plays > 0) {
                        Text(
                            row.plays.toString(),
                            style = MaterialTheme.typography.labelMedium,
                            color = Champagne.copy(alpha = 0.8f),
                        )
                    }
                }
            }
        }
    }
}

private fun LazyListScope.wavrReplay(
    state: ReplayState,
    summary: ReplaySummary,
    holder: String,
    onOpenStory: (ReplayStoryPage) -> Unit,
    onPlaySong: (Song) -> Unit,
    onOpenArtist: (String?, String) -> Unit,
    onOpenAlbum: (String?, String, String?, String?) -> Unit,
    onShare: () -> Unit,
) {
    item("wavr-hero") { WavrHero(summary, holder) }
    item("cards") {
        ReplayCardRow(
            cards = summary.cards(LocalContext.current),
            holder = holder,
            memberSince = state.memberSince,
            onCardClick = onOpenStory,
        )
    }
    item("open") {
        ReplayActionRow(BitChordIcons.Play, stringResource(R.string.play_your_replay), true) {
            onOpenStory(ReplayStoryPage.INTRO)
        }
    }
    item("wavr-songs") {
        WavrGlassChart(
            title = stringResource(R.string.top_songs),
            rows = summary.songRows(CHART_LENGTH),
            circular = false,
        ) { index -> summary.songs.getOrNull(index)?.let { onPlaySong(it.song) } }
    }
    item("wavr-artists") {
        WavrGlassChart(
            title = stringResource(R.string.top_artists),
            rows = summary.artistRows(CHART_LENGTH),
            circular = true,
        ) { index ->
            summary.artists.getOrNull(index)?.let { onOpenArtist(it.browseId, it.title) }
        }
    }
    item("wavr-albums") {
        WavrGlassChart(
            title = stringResource(R.string.top_albums),
            rows = summary.albumRows(CHART_LENGTH),
            circular = false,
        ) { index ->
            summary.albums.getOrNull(index)?.let {
                onOpenAlbum(it.browseId, it.title, it.subtitle, it.artworkUrl)
            }
        }
    }
    if (summary.genres.isNotEmpty()) {
        item("wavr-genres") {
            WavrGlassChart(
                title = stringResource(R.string.top_genres),
                rows = summary.genreRows(CHART_LENGTH),
                circular = false,
            ) {}
        }
    } else if (ArtistFacts.genresAvailable) {
        item("genres-pending") {
            Note(
                text = stringResource(R.string.genres_pending),
                dark = true,
                modifier = Modifier.padding(horizontal = PAGE_GUTTER + 4.dp),
            )
        }
    }
    item("habits") { Habits(summary, dark = true) }
    item("share") {
        Box(
            Modifier
                .padding(horizontal = PAGE_GUTTER + 4.dp, vertical = 18.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(999.dp))
                .background(Brush.horizontalGradient(listOf(Champagne, Color(0xFFF3E3C3))))
                .clickable(onClick = onShare)
                .padding(vertical = 16.dp),
            Alignment.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.IosShare,
                    contentDescription = null,
                    tint = Obsidian,
                    modifier = Modifier.size(19.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    stringResource(R.string.share_my_replay),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.W800,
                    color = Obsidian,
                )
            }
        }
    }
}

// ── Apple Music look ────────────────────────────────────────────────────────

private fun LazyListScope.appleReplay(
    summary: ReplaySummary,
    holder: String,
    onPlaySong: (Song) -> Unit,
    onOpenArtist: (String?, String) -> Unit,
    onOpenAlbum: (String?, String, String?, String?) -> Unit,
    onShare: () -> Unit,
    highlightPick: String,
    onHighlightPick: (String) -> Unit,
    onOpenReel: () -> Unit,
    onOpenMonthly: () -> Unit,
) {
    item("apple-reel") { AppleReelLaunch(summary, onOpenReel) }
    item("apple-minutes") { AppleMinutesCard(summary, holder) }
    item("apple-milestone") { AppleMilestoneCard(summary) }
    item("apple-medals") { AppleMedalsCard(summary) }
    summary.artists.firstOrNull()?.let { artist ->
        item("apple-artist") {
            AppleHeroCard(
                eyebrow = "TOP ARTIST",
                title = artist.title,
                detail = artist.plays.toString() + " plays",
                artworkUrl = artist.artworkUrl,
                circular = true,
            ) { onOpenArtist(artist.browseId, artist.title) }
        }
    }
    summary.songs.firstOrNull()?.let { top ->
        item("apple-song") {
            AppleHeroCard(
                eyebrow = "TOP SONG",
                title = top.song.title,
                detail = top.song.artist + "  ·  " + top.plays + " plays",
                artworkUrl = top.song.thumbnailUrl,
                circular = false,
            ) { onPlaySong(top.song) }
        }
    }
    summary.albums.firstOrNull()?.let { album ->
        item("apple-album") {
            AppleHeroCard(
                eyebrow = "TOP ALBUM",
                title = album.title,
                detail = listOfNotNull(album.subtitle, album.plays.toString() + " plays")
                    .joinToString("  ·  "),
                artworkUrl = album.artworkUrl,
                circular = false,
            ) { onOpenAlbum(album.browseId, album.title, album.subtitle, album.artworkUrl) }
        }
    }
    chart(
        key = "apple-songs",
        title = "Top Songs",
        rows = summary.songRows(CHART_LENGTH),
        dark = false,
        onClick = { index -> summary.songs.getOrNull(index)?.let { onPlaySong(it.song) } },
    )
    chart(
        key = "apple-artists",
        title = "Top Artists",
        rows = summary.artistRows(CHART_LENGTH),
        dark = false,
        circular = true,
        onClick = { index ->
            summary.artists.getOrNull(index)?.let { onOpenArtist(it.browseId, it.title) }
        },
    )
    chart(
        key = "apple-albums",
        title = "Top Albums",
        rows = summary.albumRows(CHART_LENGTH),
        dark = false,
        onClick = { index ->
            summary.albums.getOrNull(index)?.let {
                onOpenAlbum(it.browseId, it.title, it.subtitle, it.artworkUrl)
            }
        },
    )
    if (summary.genres.isNotEmpty()) {
        chart(
            key = "apple-genres",
            title = "Top Genres",
            rows = summary.genreRows(CHART_LENGTH),
            dark = false,
            onClick = {},
        )
    }
    item("apple-habits") { Habits(summary, dark = false) }
    item("apple-extras") { AppleExtras(summary, holder, onOpenMonthly) }
    item("apple-pick") {
        HighlightPicker(summary, highlightPick, onHighlightPick, onOpenReel, onShare)
    }
    item("apple-summary") { AppleSummaryCard(summary, holder) }
    item("apple-share") {
        ReplayActionRow(Icons.Rounded.IosShare, "Share Replay", dark = false, onShare)
    }
}

@Composable
private fun AppleCard(content: @Composable () -> Unit) {
    Box(
        Modifier
            .padding(horizontal = PAGE_GUTTER + 4.dp, vertical = 6.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Color.White)
            .padding(22.dp),
    ) { content() }
}

@Composable
private fun AppleMinutesCard(summary: ReplaySummary, holder: String) {
    AppleCard {
        Column {
            Text(
                text = "REPLAY  ·  " + summary.label.uppercase(),
                style = MaterialTheme.typography.labelMedium,
                letterSpacing = 2.sp,
                color = Color(0xFFFA2C55),
                fontWeight = FontWeight.W800,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = formatMinutes(summary.totalMs),
                fontSize = 72.sp,
                lineHeight = 72.sp,
                fontWeight = FontWeight.W800,
                color = Color.Black,
            )
            Text(
                text = "minutes listened",
                style = MaterialTheme.typography.titleLarge,
                color = Color.Black.copy(alpha = 0.55f),
            )
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                AppleFigure(grouped(summary.totalPlays.toLong()), "plays")
                AppleFigure(summary.distinctSongs.toString(), "songs")
                AppleFigure(summary.distinctArtists.toString(), "artists")
            }
            if (holder.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Text(holder, color = Color.Black.copy(alpha = 0.45f),
                    style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun AppleFigure(value: String, label: String) {
    Column {
        Text(value, fontSize = 24.sp, fontWeight = FontWeight.W800, color = Color.Black)
        Text(label, style = MaterialTheme.typography.bodyMedium,
            color = Color.Black.copy(alpha = 0.5f))
    }
}

@Composable
private fun AppleMilestoneCard(summary: ReplaySummary) {
    val (next, fraction) = milestone(summary.minutes)
    Box(
        Modifier
            .padding(horizontal = PAGE_GUTTER + 4.dp, vertical = 6.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFFFA2C55), Color(0xFFFC5C7D), Color(0xFFFF8A5C)),
                ),
            )
            .padding(22.dp),
    ) {
        Column {
            Text(
                "MILESTONE",
                style = MaterialTheme.typography.labelMedium,
                letterSpacing = 2.sp,
                fontWeight = FontWeight.W800,
                color = Color.White.copy(alpha = 0.85f),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = grouped(summary.minutes) + " minutes",
                fontSize = 34.sp,
                fontWeight = FontWeight.W800,
                color = Color.White,
            )
            Text(
                text = grouped(next - summary.minutes) + " to go until " + grouped(next),
                style = MaterialTheme.typography.bodyLarge,
                color = Color.White.copy(alpha = 0.9f),
            )
            val reached = listOf(100L, 500L, 1_000L, 2_500L, 5_000L, 10_000L, 25_000L, 50_000L)
                .filter { it <= summary.minutes }
            if (reached.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = reached.joinToString("   ") { "\u2713 " + grouped(it) },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.W800,
                    color = Color.White,
                )
                Text(
                    text = "minutes milestones reached",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.85f),
                )
            }
            Spacer(Modifier.height(14.dp))
            Box(
                Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(999.dp))
                    .background(Color.White.copy(alpha = 0.35f)),
            ) {
                Box(
                    Modifier.fillMaxWidth(fraction).height(6.dp)
                        .clip(RoundedCornerShape(999.dp)).background(Color.White),
                )
            }
        }
    }
}

@Composable
private fun AppleHeroCard(
    eyebrow: String,
    title: String,
    detail: String,
    artworkUrl: String?,
    circular: Boolean,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .padding(horizontal = PAGE_GUTTER + 4.dp, vertical = 6.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Color.White)
            .clickable(onClick = onClick)
            .padding(20.dp),
    ) {
        Column {
            Text(
                eyebrow,
                style = MaterialTheme.typography.labelSmall,
                letterSpacing = 2.sp,
                fontWeight = FontWeight.W800,
                color = Color(0xFFFA2C55),
            )
            Spacer(Modifier.height(14.dp))
            if (circular) {
                Box(Modifier.fillMaxWidth(), Alignment.Center) {
                    if (artworkUrl != null) {
                        AsyncImage(
                            model = artworkUrl.artworkAt(ROW_ART_PX),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(168.dp).clip(CircleShape),
                        )
                    } else {
                        InitialTile(title, 168.dp, CircleShape)
                    }
                }
            } else if (artworkUrl != null) {
                AsyncImage(
                    model = artworkUrl.artworkAt(ROW_ART_PX),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().height(220.dp)
                        .clip(RoundedCornerShape(16.dp)),
                )
            } else {
                Box(Modifier.fillMaxWidth(), Alignment.Center) {
                    InitialTile(title, 168.dp, RoundedCornerShape(16.dp))
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(
                title,
                fontSize = 30.sp,
                lineHeight = 34.sp,
                fontWeight = FontWeight.W800,
                color = Color.Black,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = if (circular) TextAlign.Center else TextAlign.Start,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                detail,
                style = MaterialTheme.typography.bodyLarge,
                color = Color.Black.copy(alpha = 0.55f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = if (circular) TextAlign.Center else TextAlign.Start,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** Clean white summary card: the shareable face of the Apple look. */
@Composable
private fun AppleSummaryCard(summary: ReplaySummary, holder: String) {
    AppleCard {
        Column {
            Text(
                "REPLAY  ·  " + summary.label.uppercase(),
                style = MaterialTheme.typography.labelMedium,
                letterSpacing = 2.sp,
                fontWeight = FontWeight.W800,
                color = Color(0xFFFA2C55),
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                AppleFigure(formatMinutes(summary.totalMs), "minutes")
                AppleFigure(grouped(summary.totalPlays.toLong()), "plays")
                AppleFigure(summary.distinctArtists.toString(), "artists")
            }
            summary.artists.firstOrNull()?.let {
                Spacer(Modifier.height(14.dp))
                Text("Top Artist", fontWeight = FontWeight.W800, color = Color.Black)
                Text(it.title, color = Color.Black.copy(alpha = 0.6f),
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            summary.songs.firstOrNull()?.let {
                Spacer(Modifier.height(8.dp))
                Text("Top Song", fontWeight = FontWeight.W800, color = Color.Black)
                Text(it.song.title + " — " + it.song.artist,
                    color = Color.Black.copy(alpha = 0.6f),
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            summary.genres.firstOrNull()?.let {
                Spacer(Modifier.height(8.dp))
                Text("Top Genre", fontWeight = FontWeight.W800, color = Color.Black)
                Text(it.title, color = Color.Black.copy(alpha = 0.6f),
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (holder.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Text(holder, color = Color.Black.copy(alpha = 0.45f),
                    style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

// ── Spotify look ────────────────────────────────────────────────────────────

private fun LazyListScope.spotifyReplay(
    summary: ReplaySummary,
    holder: String,
    onPlaySong: (Song) -> Unit,
    onOpenArtist: (String?, String) -> Unit,
    onShare: () -> Unit,
    onOpenStory: () -> Unit,
) {
    item("spot-launch") {
        Box(
            Modifier
                .padding(horizontal = PAGE_GUTTER + 4.dp, vertical = 7.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF3B1163), Color(0xFF0E5A2E))))
                .clickable(onClick = onOpenStory),
        ) {
            RippleWaves(0, Modifier.matchParentSize())
            Column(Modifier.padding(24.dp)) {
                Text(
                    "YOUR " + summary.label.uppercase() + " IN MUSIC",
                    style = MaterialTheme.typography.labelMedium,
                    letterSpacing = 2.sp,
                    fontWeight = FontWeight.W900,
                    color = Color(0xFF7CFFB2),
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    "Buckle up" + if (holder.isNotBlank()) ", " + holder.substringBefore(" ") else "",
                    fontSize = 40.sp,
                    lineHeight = 44.sp,
                    fontWeight = FontWeight.W900,
                    color = Color.White,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    formatMinutes(summary.totalMs) + " minutes. One story. Tap to play it.",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.W700,
                    color = Color.White.copy(alpha = 0.9f),
                )
                Spacer(Modifier.height(18.dp))
                Box(
                    Modifier.clip(RoundedCornerShape(999.dp)).background(Color(0xFF1DB954))
                        .padding(horizontal = 22.dp, vertical = 12.dp),
                ) {
                    Text(
                        "Play your story",
                        fontWeight = FontWeight.W900,
                        color = Color.Black,
                        fontSize = 17.sp,
                    )
                }
            }
        }
    }
    item("spot-top5") { WrappedTopFive(summary, holder) }
    summary.songs.firstOrNull()?.let { top ->
        item("spot-song") {
            WrappedCard(
                colors = listOf(Color(0xFFFF5DA2), Color(0xFFB388FF)),
                eyebrow = "YOUR TOP SONG",
                headline = top.song.title,
                headlineSize = 44,
                sub = top.song.artist + "  ·  played " + top.plays + " times  ·  " +
                    shareOf(top.ms, summary.totalMs) + "% of all your listening",
                artworkUrl = top.song.thumbnailUrl,
                ink = Color.Black,
            ) { onPlaySong(top.song) }
        }
    }
    summary.artists.firstOrNull()?.let { artist ->
        item("spot-artist") {
            WrappedCard(
                colors = listOf(Color(0xFFFFD02F), Color(0xFFFF8A00)),
                eyebrow = "YOUR TOP ARTIST",
                headline = artist.title,
                headlineSize = 48,
                sub = artist.plays.toString() + " plays  ·  " +
                    shareOf(artist.ms, summary.totalMs) + "% of your minutes",
                artworkUrl = artist.artworkUrl,
                circularArt = true,
                ink = Color.Black,
            ) { onOpenArtist(artist.browseId, artist.title) }
        }
    }
    item("spot-share") {
        ReplayActionRow(Icons.Rounded.IosShare, "Share your story", dark = true, onShare)
    }
}

@Composable
private fun WrappedCard(
    colors: List<Color>,
    eyebrow: String,
    headline: String,
    headlineSize: Int,
    sub: String,
    artworkUrl: String? = null,
    circularArt: Boolean = false,
    ink: Color,
    onClick: (() -> Unit)? = null,
) {
    var modifier = Modifier
        .padding(horizontal = PAGE_GUTTER + 4.dp, vertical = 7.dp)
        .fillMaxWidth()
        .clip(RoundedCornerShape(20.dp))
        .background(Brush.linearGradient(colors))
    if (onClick != null) modifier = modifier.clickable(onClick = onClick)
    Box(modifier.padding(24.dp)) {
        Column {
            Text(
                eyebrow,
                style = MaterialTheme.typography.labelMedium,
                letterSpacing = 2.sp,
                fontWeight = FontWeight.W900,
                color = ink.copy(alpha = 0.75f),
            )
            Spacer(Modifier.height(16.dp))
            if (artworkUrl != null) {
                AsyncImage(
                    model = artworkUrl.artworkAt(ROW_ART_PX),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(120.dp)
                        .clip(if (circularArt) CircleShape else RoundedCornerShape(12.dp)),
                )
                Spacer(Modifier.height(16.dp))
            }
            Text(
                headline,
                fontSize = headlineSize.sp,
                lineHeight = (headlineSize + 4).sp,
                fontWeight = FontWeight.W900,
                color = ink,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                sub,
                fontSize = 18.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.W700,
                color = ink.copy(alpha = 0.85f),
            )
        }
    }
}

@Composable
private fun WrappedTopFive(summary: ReplaySummary, holder: String) {
    Box(
        Modifier
            .padding(horizontal = PAGE_GUTTER + 4.dp, vertical = 7.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0xFFF2F2F2))
            .padding(24.dp),
    ) {
        Column {
            Text(
                "YOUR TOP 5",
                style = MaterialTheme.typography.labelMedium,
                letterSpacing = 2.sp,
                fontWeight = FontWeight.W900,
                color = Color.Black.copy(alpha = 0.6f),
            )
            Spacer(Modifier.height(14.dp))
            Row {
                Column(Modifier.weight(1f)) {
                    Text("Top Songs", fontWeight = FontWeight.W900, color = Color.Black)
                    Spacer(Modifier.height(8.dp))
                    summary.songs.take(5).forEachIndexed { index, entry ->
                        Text(
                            (index + 1).toString() + ". " + entry.song.title,
                            color = Color.Black,
                            fontWeight = FontWeight.W600,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(vertical = 3.dp),
                        )
                    }
                }
                Spacer(Modifier.width(18.dp))
                Column(Modifier.weight(1f)) {
                    Text("Top Artists", fontWeight = FontWeight.W900, color = Color.Black)
                    Spacer(Modifier.height(8.dp))
                    summary.artists.take(5).forEachIndexed { index, entry ->
                        Text(
                            (index + 1).toString() + ". " + entry.title,
                            color = Color.Black,
                            fontWeight = FontWeight.W600,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(vertical = 3.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(
                formatMinutes(summary.totalMs) + " minutes  ·  " +
                    grouped(summary.totalPlays.toLong()) + " plays" +
                    if (holder.isNotBlank()) "  ·  " + holder else "",
                fontWeight = FontWeight.W800,
                color = Color.Black.copy(alpha = 0.65f),
            )
        }
    }
}

// ── Story shell (shared by the Spotify-style story and the Apple reel) ──────

/** Animated psychedelic ripple waves: morphing filled bands, purple/green/pink. */
@Composable
private fun RippleWaves(seed: Int, modifier: Modifier = Modifier) {
    // Reduced motion: the waves hold still (same drawing, frozen phase).
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val transition = rememberInfiniteTransition(label = "ripple")
    val phase by transition.animateFloat(
        initialValue = 0f, targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(9_000, easing = LinearEasing), RepeatMode.Restart),
        label = "phase",
    )
    val drift by transition.animateFloat(
        initialValue = -1f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(7_000, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "drift",
    )
    Canvas(modifier) {
        val stillPhase = if (reduceAnimation) 0f else phase
        val stillDrift = if (reduceAnimation) 0f else drift
        val cx = size.width * (0.30f + 0.10f * (seed % 5)) + stillDrift * size.width * 0.06f
        val cy = size.height * (0.32f + 0.09f * (seed % 4)) + kotlin.math.cos(stillPhase) * size.height * 0.03f
        val hues = listOf(
            Color(0xFF7B2FF7), Color(0xFF1DB954), Color(0xFFFF5DA2),
            Color(0xFF00C2A8), Color(0xFFB388FF), Color(0xFFFFD02F), Color(0xFFFA2C55),
        )
        // filled morphing bands, outermost first
        for (ring in 17 downTo 0) {
            val pulse = 1f + 0.05f * sin(stillPhase * 2f + ring * 0.55f)
            val base = (ring + 1) * size.minDimension * 0.082f * pulse
            val path = Path()
            val steps = 96
            for (i in 0..steps) {
                val angle = i.toFloat() / steps * 2f * PI.toFloat()
                val wobble = sin(angle * 3f + stillPhase + seed + ring * 0.7f) * size.minDimension * 0.034f +
                    sin(angle * 5f - stillPhase * 1.4f + ring) * size.minDimension * 0.016f
                val r = base + wobble
                val x = cx + kotlin.math.cos(angle) * r
                val y = cy + kotlin.math.sin(angle) * r * 1.28f
                if (i == 0) path.moveTo(x.toFloat(), y.toFloat()) else path.lineTo(x.toFloat(), y.toFloat())
            }
            path.close()
            val hue = hues[(ring + seed + (stillPhase / (PI / 3)).toInt()) % hues.size]
            drawPath(path, hue.copy(alpha = 0.30f))
            drawPath(path, hue.copy(alpha = 0.55f), style = Stroke(width = size.minDimension * 0.012f))
        }
    }
}

/** Rotating starburst sticker, Spotify-story style. */
@Composable
private fun Sticker(text: String, color: Color, modifier: Modifier = Modifier) {
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val transition = rememberInfiniteTransition(label = "sticker")
    val rot by transition.animateFloat(
        -10f, 10f,
        infiniteRepeatable(tween(2_600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "stickerRot",
    )
    val pop by transition.animateFloat(
        0.94f, 1.06f,
        infiniteRepeatable(tween(1_300, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "stickerPop",
    )
    Box(modifier.graphicsLayer(rotationZ = if (reduceAnimation) 0f else rot, scaleX = if (reduceAnimation) 1f else pop, scaleY = if (reduceAnimation) 1f else pop), Alignment.Center) {
        Canvas(Modifier.size(118.dp)) {
            val path = Path(); val spikes = 14
            for (i in 0 until spikes * 2) {
                val angle = i.toFloat() / (spikes * 2) * 2f * PI.toFloat()
                val r = size.minDimension / 2f * if (i % 2 == 0) 1f else 0.78f
                val x = center.x + kotlin.math.cos(angle) * r
                val y = center.y + kotlin.math.sin(angle) * r
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close(); drawPath(path, color)
        }
        Text(text, fontWeight = FontWeight.W900, fontSize = 17.sp, color = Color.Black,
            textAlign = TextAlign.Center, modifier = Modifier.width(86.dp))
    }
}

/** Staggered entrance: fade + rise + scale when page becomes active. */
@Composable
private fun Reveal(active: Boolean, delayMs: Int = 0, content: @Composable () -> Unit) {
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val anim = remember { Animatable(0f) }
    LaunchedEffect(active, reduceAnimation) {
        if (active && reduceAnimation) anim.snapTo(1f)
        else if (active) { anim.snapTo(0f); delay(delayMs.toLong())
            anim.animateTo(1f, tween(620, easing = CubicBezierEasing(0.2f, 0.9f, 0.25f, 1f))) }
        else anim.snapTo(0f)
    }
    Box(Modifier.graphicsLayer(alpha = anim.value, translationY = (1f - anim.value) * 56f,
        scaleX = 0.92f + 0.08f * anim.value, scaleY = 0.92f + 0.08f * anim.value)) { content() }
}

/**
 * Full-screen story player: swipe or tap left/right, segmented progress,
 * auto-advance (duration 0 = stay), hold to pause, close cross, system back.
 * Mirrors the gesture/auto-advance handling proven in ReplayStories.
 */
@Composable
private fun StoryShell(
    pageCount: Int,
    durationFor: (Int) -> Long,
    darkChrome: Boolean,
    onClose: () -> Unit,
    pageContent: @Composable (Int, Boolean) -> Unit,
) {
    BackHandler { onClose() }
    val pagerState = rememberPagerState(pageCount = { pageCount })
    val scope = rememberCoroutineScope()
    var held by remember { mutableStateOf(false) }
    val progress = remember { Animatable(0f) }
    val current = pagerState.settledPage

    fun goTo(target: Int, animate: Boolean) {
        val next = target.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
        scope.launch {
            progress.snapTo(0f)
            if (animate) pagerState.animateScrollToPage(next, animationSpec = tween(520, easing = FastOutSlowInEasing)) else pagerState.scrollToPage(next)
        }
    }
    fun step(forward: Boolean) {
        val page = pagerState.settledPage
        if (forward && page >= pageCount - 1) {
            onClose()
            return
        }
        goTo(page + if (forward) 1 else -1, animate = true)
    }

    LaunchedEffect(current) { progress.snapTo(0f) }
    LaunchedEffect(current, held) {
        if (held) return@LaunchedEffect
        val duration = durationFor(current)
        if (duration <= 0L) {
            progress.snapTo(1f)
            return@LaunchedEffect
        }
        val remaining = ((1f - progress.value) * duration).toInt().coerceAtLeast(0)
        progress.animateTo(1f, tween(remaining, easing = LinearEasing))
        if (current < pageCount - 1) goTo(current + 1, animate = true)
    }

    val chrome = if (darkChrome) Color.White else Color.Black
    Box(
        Modifier
            .fillMaxSize()
            .background(if (darkChrome) Color.Black else Color(0xFFF5F5F7))
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        held = true
                        tryAwaitRelease()
                        held = false
                    },
                    onLongPress = {},
                    onTap = { offset -> step(offset.x >= size.width * 0.32f) },
                )
            },
    ) {
        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { index ->
            val offset = ((pagerState.currentPage - index) + pagerState.currentPageOffsetFraction)
            Box(Modifier.fillMaxSize().graphicsLayer(
                alpha = 1f - kotlin.math.abs(offset).coerceIn(0f, 1f) * 0.55f,
                scaleX = 1f - kotlin.math.abs(offset).coerceIn(0f, 1f) * 0.10f,
                scaleY = 1f - kotlin.math.abs(offset).coerceIn(0f, 1f) * 0.10f,
                rotationZ = offset * 2.2f,
            )) { pageContent(index, index == current) }
        }
        Column(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                for (i in 0 until pageCount) {
                    val fraction = when {
                        i < current -> 1f
                        i == current -> progress.value
                        else -> 0f
                    }
                    Box(
                        Modifier
                            .weight(1f)
                            .height(3.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(chrome.copy(alpha = 0.30f)),
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                                .height(3.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(chrome),
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "wavr",
                    fontFamily = FontFamily.Serif,
                    fontStyle = FontStyle.Italic,
                    fontWeight = FontWeight.W800,
                    fontSize = 20.sp,
                    color = chrome,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Close",
                    tint = chrome,
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable { onClose() }
                        .padding(4.dp),
                )
            }
        }
    }
}

/** Number that counts up to [target] when its page becomes active. */
@Composable
private fun CountUp(target: Long, active: Boolean, fontSize: Int, color: Color) {
    val anim = remember(target) { Animatable(0f) }
    LaunchedEffect(active, target) {
        if (active) {
            anim.snapTo(0f)
            anim.animateTo(target.toFloat(), tween(1_900, easing = CubicBezierEasing(0.12f, 0.8f, 0.18f, 1f)))
        }
    }
    val pop = 1f + 0.10f * sin((anim.value / target.coerceAtLeast(1).toFloat()).coerceIn(0f,1f) * PI.toFloat())
    Text(
        modifier = Modifier.graphicsLayer(scaleX = pop, scaleY = pop),
        text = grouped(anim.value.toLong()),
        fontSize = fontSize.sp,
        lineHeight = (fontSize + 4).sp,
        fontWeight = FontWeight.W900,
        color = color,
    )
}

@Composable
private fun StoryArtwork(url: String?, title: String, sizeDp: Int, circular: Boolean, zoom: Boolean) {
    val scale by animateFloatAsState(
        targetValue = if (zoom) 1.20f else 1f,
        animationSpec = tween(3_200, easing = FastOutSlowInEasing),
        label = "artZoom",
    )
    val shape = if (circular) CircleShape else RoundedCornerShape(18.dp)
    Box(
        Modifier
            .size(sizeDp.dp)
            .graphicsLayer(scaleX = scale, scaleY = scale, rotationZ = (scale - 1f) * 14f)
            .clip(shape),
    ) {
        if (url != null) {
            AsyncImage(
                model = url.artworkAt(ROW_ART_PX),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            InitialTile(title, sizeDp.dp, shape)
        }
    }
}

// ── Spotify-style story flow ────────────────────────────────────────────────
//
// Same-to-same feel as the reference video, wavr wordmark only. Every figure
// is real; a screen whose data does not exist is skipped, never invented.
// There is no release-year data in ListeningStats, so there is deliberately
// no "listening age" screen — faking one would be worse than omitting it.

private enum class WrappedPage {
    INTRO, MINUTES, GENRES, STATUS, COUNTDOWN, TOP_SONGS, CARDS, TOP_ARTIST, SUMMARY, SHARE
}

@Composable
private fun WrappedStory(
    summary: ReplaySummary,
    holder: String,
    onPlaySong: (Song) -> Unit,
    onOpenArtist: (String?, String) -> Unit,
    onShare: () -> Unit,
    onClose: () -> Unit,
) {
    val pages = remember(summary) {
        buildList {
            add(WrappedPage.INTRO)
            add(WrappedPage.MINUTES)
            if (summary.genres.size >= 2 || summary.artists.size >= 3) add(WrappedPage.GENRES)
            if (summary.artists.isNotEmpty()) add(WrappedPage.STATUS)
            if (summary.songs.size >= 2) add(WrappedPage.COUNTDOWN)
            if (summary.songs.isNotEmpty()) add(WrappedPage.TOP_SONGS)
            if (summary.artists.size >= 2) add(WrappedPage.CARDS)
            if (summary.artists.isNotEmpty()) add(WrappedPage.TOP_ARTIST)
            add(WrappedPage.SUMMARY)
            add(WrappedPage.SHARE)
        }
    }
    StoryShell(
        pageCount = pages.size,
        durationFor = { index ->
            when (pages[index]) {
                WrappedPage.COUNTDOWN -> 6_500L
                WrappedPage.CARDS, WrappedPage.SHARE -> 0L
                else -> 5_500L
            }
        },
        darkChrome = true,
        onClose = onClose,
    ) { index, active ->
        WrappedPageContent(
            page = pages[index],
            seed = index,
            active = active,
            summary = summary,
            holder = holder,
            onPlaySong = onPlaySong,
            onOpenArtist = onOpenArtist,
            onShare = onShare,
            onClose = onClose,
        )
    }
}

private val WrappedGradients = listOf(
    listOf(Color(0xFF2A0A4A), Color(0xFF0E5A2E)),
    listOf(Color(0xFF0E5A2E), Color(0xFF5B1B9E)),
    listOf(Color(0xFF3B1163), Color(0xFF8F1245)),
    listOf(Color(0xFF8F1245), Color(0xFF0E5A2E)),
    listOf(Color(0xFF4A0A2A), Color(0xFF2A0A4A)),
    listOf(Color(0xFF0A3B2E), Color(0xFF3B1163)),
)

@Composable
private fun WrappedPageContent(
    page: WrappedPage,
    seed: Int,
    active: Boolean,
    summary: ReplaySummary,
    holder: String,
    onPlaySong: (Song) -> Unit,
    onOpenArtist: (String?, String) -> Unit,
    onShare: () -> Unit,
    onClose: () -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.linearGradient(WrappedGradients[seed % WrappedGradients.size])),
    ) {
        RippleWaves(seed, Modifier.matchParentSize())
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 28.dp)
                .padding(top = 96.dp, bottom = 36.dp),
        ) {
            when (page) {
                WrappedPage.INTRO -> {
                    Spacer(Modifier.weight(1f))
                    Text(
                        "YOUR " + summary.label.uppercase() + " IN MUSIC",
                        letterSpacing = 3.sp,
                        fontWeight = FontWeight.W900,
                        color = Color(0xFF7CFFB2),
                        fontSize = 15.sp,
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "Buckle up" +
                            if (holder.isNotBlank()) ",\n" + holder.substringBefore(" ") else "",
                        fontSize = 56.sp,
                        lineHeight = 60.sp,
                        fontWeight = FontWeight.W900,
                        color = Color.White,
                    )
                    Spacer(Modifier.height(10.dp))
                    Sticker("LET'S\nGO!", Color(0xFFFFD02F))
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Your year in music is ready. Tap to begin.",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.W700,
                        color = Color.White.copy(alpha = 0.9f),
                    )
                    summary.since?.let {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "Listening since " + it,
                            fontSize = 16.sp,
                            color = Color.White.copy(alpha = 0.7f),
                        )
                    }
                    Spacer(Modifier.weight(1.4f))
                }
                WrappedPage.MINUTES -> {
                    Spacer(Modifier.weight(1f))
                    Text(
                        "You listened for",
                        fontSize = 26.sp,
                        fontWeight = FontWeight.W800,
                        color = Color.White.copy(alpha = 0.9f),
                    )
                    Reveal(active, 120) { CountUp(summary.minutes, active, 92, Color(0xFF7CFFB2)) }
                    Text(
                        "minutes",
                        fontSize = 34.sp,
                        fontWeight = FontWeight.W900,
                        color = Color.White,
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "That's " + grouped(summary.hours) + " hours, " +
                            grouped(summary.totalPlays.toLong()) + " plays, " +
                            summary.distinctSongs + " songs and " +
                            summary.distinctArtists + " artists.",
                        fontSize = 19.sp,
                        lineHeight = 26.sp,
                        fontWeight = FontWeight.W700,
                        color = Color.White.copy(alpha = 0.9f),
                    )
                    Spacer(Modifier.weight(1.4f))
                }
                WrappedPage.GENRES -> {
                    Spacer(Modifier.weight(1f))
                    if (summary.genres.size >= 2) {
                        Text(
                            "You jumped between",
                            fontSize = 26.sp,
                            fontWeight = FontWeight.W800,
                            color = Color.White.copy(alpha = 0.9f),
                        )
                        CountUp(summary.genres.size.toLong(), active, 92, Color(0xFFFF8FC7))
                        Text(
                            "genres",
                            fontSize = 34.sp,
                            fontWeight = FontWeight.W900,
                            color = Color.White,
                        )
                        Spacer(Modifier.height(22.dp))
                        summary.genres.take(5).forEachIndexed { i, genre ->
                            Text(
                                (i + 1).toString() + ".  " + genre.title + "   " +
                                    shareOf(genre.ms, summary.totalMs) + "%",
                                fontSize = 21.sp,
                                fontWeight = FontWeight.W800,
                                color = Color.White,
                                modifier = Modifier.padding(vertical = 4.dp),
                            )
                        }
                    } else {
                        Text(
                            "You jumped between",
                            fontSize = 26.sp,
                            fontWeight = FontWeight.W800,
                            color = Color.White.copy(alpha = 0.9f),
                        )
                        CountUp(summary.distinctArtists.toLong(), active, 92, Color(0xFFFF8FC7))
                        Text(
                            "artists",
                            fontSize = 34.sp,
                            fontWeight = FontWeight.W900,
                            color = Color.White,
                        )
                        Spacer(Modifier.height(22.dp))
                        summary.artists.take(5).forEachIndexed { i, artist ->
                            Text(
                                (i + 1).toString() + ".  " + artist.title,
                                fontSize = 21.sp,
                                fontWeight = FontWeight.W800,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(vertical = 4.dp),
                            )
                        }
                    }
                    Spacer(Modifier.weight(1.4f))
                }
                WrappedPage.STATUS -> {
                    val top = summary.artists.first()
                    val share = shareOf(top.ms, summary.totalMs)
                    val status = when {
                        share >= 35 -> "Married"
                        share >= 20 -> "Loyal"
                        share >= 10 -> "Crushing"
                        else -> "Playing the field"
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        "YOUR SOUND STATUS",
                        letterSpacing = 3.sp,
                        fontWeight = FontWeight.W900,
                        color = Color(0xFFFFD02F),
                        fontSize = 15.sp,
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        status,
                        fontSize = 58.sp,
                        lineHeight = 62.sp,
                        fontWeight = FontWeight.W900,
                        color = Color.White,
                    )
                    Spacer(Modifier.height(18.dp))
                    StoryArtwork(top.artworkUrl, top.title, 150, circular = true, zoom = active)
                    Spacer(Modifier.height(18.dp))
                    Text(
                        top.title + " took " + share + "% of all your minutes. " +
                            when (status) {
                                "Married" -> "That's not listening, that's a commitment."
                                "Loyal" -> "You know what you like."
                                "Crushing" -> "A clear favourite, room for others."
                                else -> "No single artist owns your ears."
                            },
                        fontSize = 20.sp,
                        lineHeight = 27.sp,
                        fontWeight = FontWeight.W700,
                        color = Color.White.copy(alpha = 0.92f),
                    )
                    Spacer(Modifier.weight(1.4f))
                }
                WrappedPage.COUNTDOWN -> CountdownPage(summary, active)
                WrappedPage.TOP_SONGS -> {
                    Text(
                        "Your top songs",
                        fontSize = 40.sp,
                        fontWeight = FontWeight.W900,
                        color = Color.White,
                    )
                    Spacer(Modifier.height(22.dp))
                    summary.songs.take(5).forEachIndexed { i, entry ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onPlaySong(entry.song) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                (i + 1).toString(),
                                fontSize = 26.sp,
                                fontWeight = FontWeight.W900,
                                color = Color(0xFF7CFFB2),
                                modifier = Modifier.width(36.dp),
                            )
                            StoryArtwork(
                                entry.song.thumbnailUrl, entry.song.title,
                                58, circular = false, zoom = false,
                            )
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    entry.song.title,
                                    fontSize = 19.sp,
                                    fontWeight = FontWeight.W800,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    entry.song.artist + "  ·  " + entry.plays + " plays",
                                    fontSize = 15.sp,
                                    color = Color.White.copy(alpha = 0.75f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        "Tap a song to play it",
                        color = Color.White.copy(alpha = 0.7f),
                        fontWeight = FontWeight.W700,
                    )
                }
                WrappedPage.CARDS -> {
                    Text(
                        "Your top artists",
                        fontSize = 40.sp,
                        fontWeight = FontWeight.W900,
                        color = Color.White,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Swipe the pack. Tap a card to flip it.",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.W700,
                        color = Color.White.copy(alpha = 0.85f),
                    )
                    Spacer(Modifier.height(26.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp),
                    ) {
                        items(summary.artists.take(5), key = { it.title }) { artist ->
                            TradingCard(
                                rank = summary.artists.indexOf(artist) + 1,
                                title = artist.title,
                                artworkUrl = artist.artworkUrl,
                                plays = artist.plays,
                                minutes = artist.ms / 60_000,
                                share = shareOf(artist.ms, summary.totalMs),
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                }
                WrappedPage.TOP_ARTIST -> {
                    val top = summary.artists.first()
                    Spacer(Modifier.weight(1f))
                    Text(
                        "YOUR TOP ARTIST",
                        letterSpacing = 3.sp,
                        fontWeight = FontWeight.W900,
                        color = Color(0xFFFFD02F),
                        fontSize = 15.sp,
                    )
                    Spacer(Modifier.height(20.dp))
                    Box(Modifier.fillMaxWidth(), Alignment.Center) {
                        StoryArtwork(top.artworkUrl, top.title, 230, circular = true, zoom = active)
                    }
                    Spacer(Modifier.height(24.dp))
                    Text(
                        top.title,
                        fontSize = 48.sp,
                        lineHeight = 52.sp,
                        fontWeight = FontWeight.W900,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        top.plays.toString() + " plays  ·  " +
                            formatMinutes(top.ms) + " minutes  ·  " +
                            shareOf(top.ms, summary.totalMs) + "% of your listening",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.W700,
                        color = Color.White.copy(alpha = 0.9f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(20.dp))
                    Box(Modifier.fillMaxWidth(), Alignment.Center) {
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color.White)
                                .clickable { onOpenArtist(top.browseId, top.title) }
                                .padding(horizontal = 22.dp, vertical = 12.dp),
                        ) {
                            Text("Open artist", fontWeight = FontWeight.W900, color = Color.Black)
                        }
                    }
                    Spacer(Modifier.weight(1.2f))
                }
                WrappedPage.SUMMARY -> {
                    Text(
                        summary.label + " in music",
                        fontSize = 38.sp,
                        fontWeight = FontWeight.W900,
                        color = Color.White,
                    )
                    Spacer(Modifier.height(20.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .background(Color(0xFFF2F2F2))
                            .padding(22.dp),
                    ) {
                        Column {
                            Row {
                                Column(Modifier.weight(1f)) {
                                    Text("Top Artists", fontWeight = FontWeight.W900, color = Color.Black)
                                    Spacer(Modifier.height(8.dp))
                                    summary.artists.take(5).forEachIndexed { i, artist ->
                                        Text(
                                            (i + 1).toString() + ". " + artist.title,
                                            color = Color.Black,
                                            fontWeight = FontWeight.W600,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(vertical = 3.dp),
                                        )
                                    }
                                }
                                Spacer(Modifier.width(18.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("Top Songs", fontWeight = FontWeight.W900, color = Color.Black)
                                    Spacer(Modifier.height(8.dp))
                                    summary.songs.take(5).forEachIndexed { i, entry ->
                                        Text(
                                            (i + 1).toString() + ". " + entry.song.title,
                                            color = Color.Black,
                                            fontWeight = FontWeight.W600,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(vertical = 3.dp),
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(16.dp))
                            Text(
                                formatMinutes(summary.totalMs) + " minutes" +
                                    (summary.genres.firstOrNull()?.let { "  ·  " + it.title } ?: "") +
                                    if (holder.isNotBlank()) "  ·  " + holder else "",
                                fontWeight = FontWeight.W800,
                                color = Color.Black.copy(alpha = 0.65f),
                            )
                            Text(
                                "wavr",
                                fontFamily = FontFamily.Serif,
                                fontStyle = FontStyle.Italic,
                                fontWeight = FontWeight.W800,
                                color = Color.Black,
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                }
                WrappedPage.SHARE -> {
                    Spacer(Modifier.weight(1f))
                    Text(
                        "Share this story",
                        fontSize = 46.sp,
                        lineHeight = 50.sp,
                        fontWeight = FontWeight.W900,
                        color = Color.White,
                    )
                    Spacer(Modifier.height(14.dp))
                    Text(
                        formatMinutes(summary.totalMs) + " minutes. " +
                            (summary.artists.firstOrNull()?.title?.let { it + " on top. " } ?: "") +
                            "Let them know.",
                        fontSize = 20.sp,
                        lineHeight = 27.sp,
                        fontWeight = FontWeight.W700,
                        color = Color.White.copy(alpha = 0.9f),
                    )
                    Spacer(Modifier.height(28.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0xFF1DB954))
                            .clickable { onShare() }
                            .padding(vertical = 16.dp),
                        Alignment.Center,
                    ) {
                        Text(
                            "Share",
                            fontSize = 19.sp,
                            fontWeight = FontWeight.W900,
                            color = Color.Black,
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.White.copy(alpha = 0.16f))
                            .clickable { onClose() }
                            .padding(vertical = 16.dp),
                        Alignment.Center,
                    ) {
                        Text(
                            "Done",
                            fontSize = 19.sp,
                            fontWeight = FontWeight.W900,
                            color = Color.White,
                        )
                    }
                    Spacer(Modifier.weight(1.4f))
                }
            }
        }
    }
}

/** #5 → #1 countdown inside one story page, artwork zooming as it lands. */
@Composable
private fun ColumnScope.CountdownPage(summary: ReplaySummary, active: Boolean) {
    val top = summary.songs.take(5)
    var step by remember(summary) { mutableStateOf(0) }
    LaunchedEffect(active, summary) {
        if (!active) return@LaunchedEffect
        step = 0
        while (step < top.lastIndex) {
            delay(1_150)
            step++
        }
    }
    val index = top.lastIndex - step.coerceAtMost(top.lastIndex)
    val entry = top[index]
    Spacer(Modifier.weight(1f))
    Text(
        "YOUR TOP SONG IS…",
        letterSpacing = 3.sp,
        fontWeight = FontWeight.W900,
        color = Color(0xFF7CFFB2),
        fontSize = 15.sp,
    )
    Spacer(Modifier.height(18.dp))
    Text(
        "#" + (index + 1),
        fontSize = 84.sp,
        lineHeight = 88.sp,
        fontWeight = FontWeight.W900,
        color = Color.White,
    )
    Spacer(Modifier.height(18.dp))
    Box(Modifier.fillMaxWidth(), Alignment.Center) {
        StoryArtwork(entry.song.thumbnailUrl, entry.song.title, 220, circular = false, zoom = active)
    }
    Spacer(Modifier.height(22.dp))
    Text(
        entry.song.title,
        fontSize = 34.sp,
        lineHeight = 38.sp,
        fontWeight = FontWeight.W900,
        color = Color.White,
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth(),
    )
    Text(
        entry.song.artist + "  ·  " + entry.plays + " plays",
        fontSize = 18.sp,
        fontWeight = FontWeight.W700,
        color = Color.White.copy(alpha = 0.85f),
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.weight(1.3f))
}

/** Trading-card-pack artist card: tap to flip for the numbers. */
@Composable
private fun TradingCard(
    rank: Int,
    title: String,
    artworkUrl: String?,
    plays: Int,
    minutes: Long,
    share: Int,
) {
    var flipped by remember(title) { mutableStateOf(false) }
    val rotation by animateFloatAsState(
        targetValue = if (flipped) 180f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "cardFlip",
    )
    val palettes = listOf(
        listOf(Color(0xFFFFD02F), Color(0xFFFF8A00)),
        listOf(Color(0xFFFF5DA2), Color(0xFFB388FF)),
        listOf(Color(0xFF1DB954), Color(0xFF148A3C)),
        listOf(Color(0xFF4FC3F7), Color(0xFF2D46B9)),
        listOf(Color(0xFFFF8A5C), Color(0xFFFA2C55)),
    )
    Box(
        Modifier
            .width(238.dp)
            .height(340.dp)
            .graphicsLayer(rotationY = rotation, cameraDistance = 14f * 3f)
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.linearGradient(palettes[(rank - 1) % palettes.size]))
            .clickable { flipped = !flipped }
            .padding(20.dp),
    ) {
        if (rotation <= 90f) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "#" + rank,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.W900,
                        color = Color.Black,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "wavr",
                        fontFamily = FontFamily.Serif,
                        fontStyle = FontStyle.Italic,
                        fontWeight = FontWeight.W800,
                        color = Color.Black.copy(alpha = 0.7f),
                    )
                }
                Spacer(Modifier.height(16.dp))
                Box(Modifier.fillMaxWidth(), Alignment.Center) {
                    StoryArtwork(artworkUrl, title, 150, circular = true, zoom = false)
                }
                Spacer(Modifier.height(18.dp))
                Text(
                    title,
                    fontSize = 27.sp,
                    lineHeight = 31.sp,
                    fontWeight = FontWeight.W900,
                    color = Color.Black,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "Tap to flip",
                    fontWeight = FontWeight.W800,
                    color = Color.Black.copy(alpha = 0.6f),
                )
            }
        } else {
            Column(Modifier.graphicsLayer(rotationY = 180f)) {
                Text(
                    title,
                    fontSize = 25.sp,
                    lineHeight = 29.sp,
                    fontWeight = FontWeight.W900,
                    color = Color.Black,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(20.dp))
                Text(plays.toString() + " plays", fontSize = 21.sp,
                    fontWeight = FontWeight.W800, color = Color.Black)
                Spacer(Modifier.height(8.dp))
                Text(grouped(minutes) + " minutes", fontSize = 21.sp,
                    fontWeight = FontWeight.W800, color = Color.Black)
                Spacer(Modifier.height(8.dp))
                Text(share.toString() + "% of your listening", fontSize = 21.sp,
                    fontWeight = FontWeight.W800, color = Color.Black)
                Spacer(Modifier.weight(1f))
                Text(
                    "Tap to flip back",
                    fontWeight = FontWeight.W800,
                    color = Color.Black.copy(alpha = 0.6f),
                )
            }
        }
    }
}

// ── Apple-style Replay: highlight reel, medals, dashboard ───────────────────
//
// Clean white Replay look, no logo/trademark. Sections whose data does not
// exist (prior year, monthly artists, genres) are omitted, never faked.
// Card share/save goes through the existing share sheet (image); a video
// export is not feasible from here, so none is promised.

private val HighlightIds = listOf(
    "minutes" to "Minutes",
    "artist" to "Top Artist",
    "song" to "Top Song",
    "album" to "Top Album",
    "milestone" to "Milestone",
    "genre" to "Top Genre",
    "busiest" to "Biggest Day",
    "peak" to "Peak Hour",
)

private fun availableHighlights(summary: ReplaySummary): List<Pair<String, String>> =
    HighlightIds.filter { (id, _) ->
        when (id) {
            "artist" -> summary.artists.isNotEmpty()
            "song" -> summary.songs.isNotEmpty()
            "album" -> summary.albums.isNotEmpty()
            "genre" -> summary.genres.isNotEmpty()
            "busiest" -> summary.busiestDay != null
            "peak" -> summary.peakHour != null
            else -> true
        }
    }

@Composable
private fun AppleReelLaunch(summary: ReplaySummary, onOpenReel: () -> Unit) {
    Box(
        Modifier
            .padding(horizontal = PAGE_GUTTER + 4.dp, vertical = 6.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFFFA2C55), Color(0xFFFC5C7D), Color(0xFFFF8A5C)),
                ),
            )
            .clickable(onClick = onOpenReel)
            .padding(22.dp),
    ) {
        Column {
            Text(
                "HIGHLIGHT REEL",
                style = MaterialTheme.typography.labelMedium,
                letterSpacing = 2.sp,
                fontWeight = FontWeight.W800,
                color = Color.White.copy(alpha = 0.85f),
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "Your " + summary.label + " highlights",
                fontSize = 32.sp,
                lineHeight = 36.sp,
                fontWeight = FontWeight.W800,
                color = Color.White,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "Tap through the moments that made it. Pick up to six cards below.",
                style = MaterialTheme.typography.bodyLarge,
                color = Color.White.copy(alpha = 0.92f),
            )
            Spacer(Modifier.height(16.dp))
            Box(
                Modifier.clip(RoundedCornerShape(999.dp)).background(Color.White)
                    .padding(horizontal = 20.dp, vertical = 11.dp),
            ) {
                Text("Play highlight reel", fontWeight = FontWeight.W800, color = Color(0xFFFA2C55))
            }
        }
    }
}

/** Bronze/silver/gold medals for minutes, songs and artists. */
@Composable
private fun AppleMedalsCard(summary: ReplaySummary) {
    AppleCard {
        Column {
            Text(
                "MILESTONES",
                style = MaterialTheme.typography.labelMedium,
                letterSpacing = 2.sp,
                fontWeight = FontWeight.W800,
                color = Color(0xFFFA2C55),
            )
            Spacer(Modifier.height(14.dp))
            MedalRow("Minutes", summary.minutes, listOf(500L, 5_000L, 25_000L))
            MedalRow("Songs", summary.distinctSongs.toLong(), listOf(50L, 250L, 1_000L))
            MedalRow("Artists", summary.distinctArtists.toLong(), listOf(25L, 100L, 400L))
        }
    }
}

@Composable
private fun MedalRow(label: String, value: Long, thresholds: List<Long>) {
    val medalColors = listOf(Color(0xFFCD7F32), Color(0xFFC0C0C0), Color(0xFFFFC400))
    val medalNames = listOf("Bronze", "Silver", "Gold")
    val earned = thresholds.count { value >= it }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, fontWeight = FontWeight.W800, color = Color.Black, fontSize = 17.sp)
            Text(
                grouped(value) + "  ·  " +
                    if (earned >= 3) "Gold reached"
                    else grouped(thresholds[earned] - value) + " to " + medalNames[earned],
                color = Color.Black.copy(alpha = 0.55f),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        thresholds.forEachIndexed { i, _ ->
            Box(
                Modifier
                    .padding(start = 8.dp)
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(
                        if (i < earned) medalColors[i] else Color.Black.copy(alpha = 0.08f),
                    ),
                Alignment.Center,
            ) {
                Text(
                    if (i < earned) "★" else "☆",
                    color = if (i < earned) Color.White else Color.Black.copy(alpha = 0.35f),
                    fontSize = 16.sp,
                )
            }
        }
    }
}

/**
 * Top artist per month, year-over-year and the all-time dashboard, loaded
 * from ListeningStats. Anything with no data behind it is left out.
 */
@Composable
private fun AppleExtras(summary: ReplaySummary, holder: String, onOpenMonthly: () -> Unit) {
    val year = remember { LocalDate.now().year }
    var monthArtists by remember { mutableStateOf<List<Pair<YearMonth, String>>>(emptyList()) }
    var priorMinutes by remember { mutableStateOf<Long?>(null) }
    var thisYearMinutes by remember { mutableStateOf<Long?>(null) }
    var allTime by remember { mutableStateOf<ReplaySummary?>(null) }
    LaunchedEffect(year) {
        monthArtists = runCatching {
            ListeningStats.monthTopArtists(year).map { it.first to it.second.title }
        }.getOrDefault(emptyList())
        thisYearMinutes = runCatching {
            ListeningStats.year(year).summary.minutes
        }.getOrNull()
        priorMinutes = runCatching {
            ListeningStats.year(year - 1).summary.minutes.takeIf { it > 0 }
        }.getOrNull()
        allTime = runCatching { ListeningStats.summary(ReplayPeriod.ALL_TIME) }.getOrNull()
    }

    if (monthArtists.size >= 2) {
        AppleCard {
            Column {
                Text(
                    "TOP ARTIST EACH MONTH",
                    style = MaterialTheme.typography.labelMedium,
                    letterSpacing = 2.sp,
                    fontWeight = FontWeight.W800,
                    color = Color(0xFFFA2C55),
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    "Tap to open the full screen",
                    color = Color.Black.copy(alpha = 0.45f),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.clickable(onClick = onOpenMonthly).padding(bottom = 8.dp),
                )
                monthArtists.forEach { (month, artist) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                        Text(
                            month.month.name.lowercase().replaceFirstChar { it.uppercase() },
                            color = Color.Black.copy(alpha = 0.55f),
                            modifier = Modifier.width(110.dp),
                        )
                        Text(
                            artist,
                            fontWeight = FontWeight.W700,
                            color = Color.Black,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }

    val prior = priorMinutes
    val currentYear = thisYearMinutes
    if (prior != null && currentYear != null && prior > 0) {
        val delta = ((currentYear - prior) * 100 / prior).toInt()
        AppleCard {
            Column {
                Text(
                    "YEAR OVER YEAR",
                    style = MaterialTheme.typography.labelMedium,
                    letterSpacing = 2.sp,
                    fontWeight = FontWeight.W800,
                    color = Color(0xFFFA2C55),
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    grouped(currentYear) + " minutes in " + year,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.W800,
                    color = Color.Black,
                )
                Text(
                    grouped(prior) + " in " + (year - 1) + "  ·  " +
                        if (delta >= 0) "+" + delta + "%" else delta.toString() + "%",
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color.Black.copy(alpha = 0.6f),
                )
            }
        }
    }

    allTime?.takeIf { !it.isEmpty }?.let { total ->
        AppleCard {
            Column {
                Text(
                    "ALL TIME" + (total.since?.let { "  ·  SINCE " + it } ?: ""),
                    style = MaterialTheme.typography.labelMedium,
                    letterSpacing = 2.sp,
                    fontWeight = FontWeight.W800,
                    color = Color(0xFFFA2C55),
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                    AppleFigure(formatMinutes(total.totalMs), "minutes")
                    AppleFigure(grouped(total.totalPlays.toLong()), "plays")
                    AppleFigure(total.distinctSongs.toString(), "songs")
                }
                total.artists.firstOrNull()?.let {
                    Spacer(Modifier.height(12.dp))
                    Text("Top Artist  ·  " + it.title, fontWeight = FontWeight.W700,
                        color = Color.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                total.songs.firstOrNull()?.let {
                    Text("Top Song  ·  " + it.song.title, fontWeight = FontWeight.W700,
                        color = Color.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                total.albums.firstOrNull()?.let {
                    Text("Top Album  ·  " + it.title, fontWeight = FontWeight.W700,
                        color = Color.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (holder.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(holder, color = Color.Black.copy(alpha = 0.45f),
                        style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

/** Pick up to six highlight cards for the reel / sharing. */
@Composable
private fun HighlightPicker(
    summary: ReplaySummary,
    pick: String,
    onPick: (String) -> Unit,
    onOpenReel: () -> Unit,
    onShare: () -> Unit,
) {
    val available = availableHighlights(summary)
    val selected = pick.split(",").filter { id -> available.any { it.first == id } }
        .ifEmpty { available.take(6).map { it.first } }
    AppleCard {
        Column {
            Text(
                "PICK YOUR HIGHLIGHTS",
                style = MaterialTheme.typography.labelMedium,
                letterSpacing = 2.sp,
                fontWeight = FontWeight.W800,
                color = Color(0xFFFA2C55),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "Up to six cards for your reel. " + selected.size + " of 6 picked.",
                color = Color.Black.copy(alpha = 0.6f),
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(14.dp))
            available.chunked(2).forEach { rowItems ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    rowItems.forEach { (id, label) ->
                        val active = id in selected
                        Box(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (active) Color(0xFFFA2C55)
                                    else Color.Black.copy(alpha = 0.06f),
                                )
                                .clickable {
                                    val next = when {
                                        active -> selected - id
                                        selected.size >= 6 -> selected
                                        else -> selected + id
                                    }
                                    if (next.isNotEmpty()) onPick(next.joinToString(","))
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                        ) {
                            Text(
                                (if (active) "✓ " else "") + label,
                                fontWeight = FontWeight.W800,
                                color = if (active) Color.White else Color.Black,
                                maxLines = 1,
                            )
                        }
                    }
                    if (rowItems.size == 1) Spacer(Modifier.weight(1f))
                }
                Spacer(Modifier.height(10.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.Black)
                        .clickable(onClick = onOpenReel)
                        .padding(vertical = 13.dp),
                    Alignment.Center,
                ) {
                    Text("Play reel", fontWeight = FontWeight.W800, color = Color.White)
                }
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.Black.copy(alpha = 0.06f))
                        .clickable(onClick = onShare)
                        .padding(vertical = 13.dp),
                    Alignment.Center,
                ) {
                    Text("Share cards", fontWeight = FontWeight.W800, color = Color.Black)
                }
            }
        }
    }
}

/** White tap-through highlight reel; artist visuals woven into each card. */
@Composable
private fun AppleHighlightReel(
    summary: ReplaySummary,
    holder: String,
    picks: List<String>,
    onShare: () -> Unit,
    onClose: () -> Unit,
) {
    val available = availableHighlights(summary).map { it.first }
    val pages = remember(summary, picks) {
        picks.filter { it in available }.ifEmpty { available.take(6) }
    }
    StoryShell(
        pageCount = pages.size,
        durationFor = { 5_500L },
        darkChrome = false,
        onClose = onClose,
    ) { index, active ->
        AppleReelCard(pages[index], summary, holder, active, onShare)
    }
}

@Composable
private fun AppleReelCard(
    id: String,
    summary: ReplaySummary,
    holder: String,
    active: Boolean,
    onShare: () -> Unit,
) {
    val context = LocalContext.current
    Box(Modifier.fillMaxSize().background(Color(0xFFF5F5F7))) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(top = 96.dp, bottom = 32.dp),
        ) {
            Text(
                "REPLAY  ·  " + summary.label.uppercase(),
                style = MaterialTheme.typography.labelMedium,
                letterSpacing = 2.sp,
                fontWeight = FontWeight.W800,
                color = Color(0xFFFA2C55),
            )
            Spacer(Modifier.height(18.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(28.dp))
                    .background(Color.White)
                    .padding(26.dp),
            ) {
                Column {
                    when (id) {
                        "minutes" -> {
                            summary.artists.firstOrNull()?.let {
                                StoryArtwork(it.artworkUrl, it.title, 92, circular = true, zoom = active)
                                Spacer(Modifier.height(20.dp))
                            }
                            CountUp(summary.minutes, active, 76, Color.Black)
                            Text("minutes listened", fontSize = 26.sp,
                                fontWeight = FontWeight.W800,
                                color = Color.Black.copy(alpha = 0.55f))
                            Spacer(Modifier.height(14.dp))
                            Text(
                                grouped(summary.totalPlays.toLong()) + " plays  ·  " +
                                    summary.distinctSongs + " songs  ·  " +
                                    summary.distinctArtists + " artists",
                                style = MaterialTheme.typography.bodyLarge,
                                color = Color.Black.copy(alpha = 0.7f),
                            )
                        }
                        "artist" -> summary.artists.firstOrNull()?.let { artist ->
                            Text("TOP ARTIST", letterSpacing = 2.sp,
                                fontWeight = FontWeight.W800, color = Color(0xFFFA2C55))
                            Spacer(Modifier.height(18.dp))
                            Box(Modifier.fillMaxWidth(), Alignment.Center) {
                                StoryArtwork(artist.artworkUrl, artist.title, 190,
                                    circular = true, zoom = active)
                            }
                            Spacer(Modifier.height(20.dp))
                            Text(artist.title, fontSize = 38.sp, lineHeight = 42.sp,
                                fontWeight = FontWeight.W800, color = Color.Black,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth())
                            Text(
                                artist.plays.toString() + " plays  ·  " +
                                    formatMinutes(artist.ms) + " minutes",
                                style = MaterialTheme.typography.bodyLarge,
                                color = Color.Black.copy(alpha = 0.6f),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        "song" -> summary.songs.firstOrNull()?.let { top ->
                            Text("TOP SONG", letterSpacing = 2.sp,
                                fontWeight = FontWeight.W800, color = Color(0xFFFA2C55))
                            Spacer(Modifier.height(18.dp))
                            if (top.song.thumbnailUrl != null) {
                                AsyncImage(
                                    model = top.song.thumbnailUrl.artworkAt(ROW_ART_PX),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxWidth().height(230.dp)
                                        .clip(RoundedCornerShape(18.dp)),
                                )
                            }
                            Spacer(Modifier.height(20.dp))
                            Text(top.song.title, fontSize = 34.sp, lineHeight = 38.sp,
                                fontWeight = FontWeight.W800, color = Color.Black,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(
                                top.song.artist + "  ·  " + top.plays + " plays",
                                style = MaterialTheme.typography.bodyLarge,
                                color = Color.Black.copy(alpha = 0.6f),
                            )
                        }
                        "album" -> summary.albums.firstOrNull()?.let { album ->
                            Text("TOP ALBUM", letterSpacing = 2.sp,
                                fontWeight = FontWeight.W800, color = Color(0xFFFA2C55))
                            Spacer(Modifier.height(18.dp))
                            if (album.artworkUrl != null) {
                                AsyncImage(
                                    model = album.artworkUrl.artworkAt(ROW_ART_PX),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxWidth().height(230.dp)
                                        .clip(RoundedCornerShape(18.dp)),
                                )
                            }
                            Spacer(Modifier.height(20.dp))
                            Text(album.title, fontSize = 34.sp, lineHeight = 38.sp,
                                fontWeight = FontWeight.W800, color = Color.Black,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOfNotNull(album.subtitle, album.plays.toString() + " plays")
                                    .joinToString("  ·  "),
                                style = MaterialTheme.typography.bodyLarge,
                                color = Color.Black.copy(alpha = 0.6f),
                            )
                        }
                        "milestone" -> {
                            val (next, _) = milestone(summary.minutes)
                            Text("MILESTONE", letterSpacing = 2.sp,
                                fontWeight = FontWeight.W800, color = Color(0xFFFA2C55))
                            Spacer(Modifier.height(18.dp))
                            CountUp(summary.minutes, active, 64, Color.Black)
                            Text("minutes and counting", fontSize = 24.sp,
                                fontWeight = FontWeight.W800,
                                color = Color.Black.copy(alpha = 0.55f))
                            Spacer(Modifier.height(16.dp))
                            Text(
                                grouped(next - summary.minutes) + " to go until " + grouped(next),
                                style = MaterialTheme.typography.bodyLarge,
                                color = Color.Black.copy(alpha = 0.7f),
                            )
                        }
                        "genre" -> summary.genres.firstOrNull()?.let { genre ->
                            Text("TOP GENRE", letterSpacing = 2.sp,
                                fontWeight = FontWeight.W800, color = Color(0xFFFA2C55))
                            Spacer(Modifier.height(20.dp))
                            Text(genre.title, fontSize = 46.sp, lineHeight = 50.sp,
                                fontWeight = FontWeight.W800, color = Color.Black)
                            Spacer(Modifier.height(14.dp))
                            Text(
                                shareOf(genre.ms, summary.totalMs).toString() +
                                    "% of your listening",
                                style = MaterialTheme.typography.bodyLarge,
                                color = Color.Black.copy(alpha = 0.6f),
                            )
                            Spacer(Modifier.height(18.dp))
                            summary.genres.take(5).forEachIndexed { i, entry ->
                                Text(
                                    (i + 1).toString() + ".  " + entry.title,
                                    fontSize = 19.sp, fontWeight = FontWeight.W700,
                                    color = Color.Black,
                                    modifier = Modifier.padding(vertical = 3.dp),
                                )
                            }
                        }
                        "busiest" -> summary.busiestDay?.let { day ->
                            Text("BIGGEST DAY", letterSpacing = 2.sp,
                                fontWeight = FontWeight.W800, color = Color(0xFFFA2C55))
                            Spacer(Modifier.height(20.dp))
                            Text(formatDay(context, day), fontSize = 44.sp,
                                lineHeight = 48.sp, fontWeight = FontWeight.W800,
                                color = Color.Black)
                            Spacer(Modifier.height(14.dp))
                            Text(
                                formatMinutes(summary.busiestDayMs) + " minutes in one day",
                                style = MaterialTheme.typography.bodyLarge,
                                color = Color.Black.copy(alpha = 0.6f),
                            )
                        }
                        "peak" -> summary.peakHour?.let { hour ->
                            Text("PEAK HOUR", letterSpacing = 2.sp,
                                fontWeight = FontWeight.W800, color = Color(0xFFFA2C55))
                            Spacer(Modifier.height(20.dp))
                            Text(formatHour(context, hour), fontSize = 52.sp,
                                lineHeight = 56.sp, fontWeight = FontWeight.W800,
                                color = Color.Black)
                            Spacer(Modifier.height(14.dp))
                            Text(
                                "When your listening peaks",
                                style = MaterialTheme.typography.bodyLarge,
                                color = Color.Black.copy(alpha = 0.6f),
                            )
                        }
                        else -> Text("Replay", fontSize = 40.sp,
                            fontWeight = FontWeight.W800, color = Color.Black)
                    }
                    Spacer(Modifier.weight(1f))
                    if (holder.isNotBlank()) {
                        Text(holder, color = Color.Black.copy(alpha = 0.45f),
                            style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xFFFA2C55))
                    .clickable(onClick = onShare)
                    .padding(vertical = 15.dp),
                Alignment.Center,
            ) {
                Text("Share this card", fontSize = 18.sp,
                    fontWeight = FontWeight.W800, color = Color.White)
            }
        }
    }
}

/**
 * Apple-style monthly screen, mirroring Krishna's Replay'26 screenshot:
 * full-screen artist photo hero, "Replay'26" header with close cross,
 * "Top Artist by Month", photo gradient melting into a solid colour derived
 * from the artwork, month rows with round artist photos, and story dots
 * down the side. wavr wordmark; real monthly data only.
 */
@Composable
private fun AppleMonthlyScreen(summary: ReplaySummary, onClose: () -> Unit) {
    BackHandler { onClose() }
    val year = remember { LocalDate.now().year }
    var months by remember {
        mutableStateOf<List<Pair<YearMonth, com.music.bitchord.data.stats.RankedEntry>>>(emptyList())
    }
    LaunchedEffect(year) {
        months = runCatching { ListeningStats.monthTopArtists(year) }.getOrDefault(emptyList())
    }
    val hero = months.lastOrNull()?.second ?: summary.artists.firstOrNull()
    val palette = rememberArtworkColors(hero?.artworkUrl)
    val solid = palette.colors.firstOrNull() ?: Color(0xFF4A2C1A)
    val ink = if (solid.luminance() < 0.45f) Color.White else Color.Black

    Box(Modifier.fillMaxSize().background(solid)) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            Box(Modifier.fillMaxWidth().height(430.dp)) {
                if (hero?.artworkUrl != null) {
                    AsyncImage(
                        model = hero.artworkUrl.artworkAt(ROW_ART_PX),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Black.copy(alpha = 0.35f),
                                    Color.Transparent,
                                    solid.copy(alpha = 0.55f),
                                    solid,
                                ),
                            ),
                        ),
                )
                Column(
                    Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .padding(horizontal = 22.dp, vertical = 14.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Replay'" + (year % 100).toString().padStart(2, '0'),
                                fontSize = 30.sp,
                                fontWeight = FontWeight.W800,
                                color = Color.White,
                            )
                            Text(
                                "wavr",
                                fontFamily = FontFamily.Serif,
                                fontStyle = FontStyle.Italic,
                                fontSize = 17.sp,
                                color = Color.White.copy(alpha = 0.85f),
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = Color.White,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.35f))
                                .clickable { onClose() }
                                .padding(8.dp),
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        "Top Artist by Month",
                        fontSize = 38.sp,
                        lineHeight = 42.sp,
                        fontWeight = FontWeight.W800,
                        color = ink,
                    )
                    hero?.let {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            it.title,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.W700,
                            color = ink.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 22.dp)
                    .padding(top = 10.dp, bottom = 36.dp),
            ) {
                if (months.isEmpty()) {
                    Text(
                        "Monthly artists will appear here as listening builds up.",
                        color = ink.copy(alpha = 0.8f),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
                months.forEach { (month, artist) ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.width(86.dp)) {
                            Text(
                                month.month.name.take(3).lowercase()
                                    .replaceFirstChar { it.uppercase() },
                                fontSize = 17.sp,
                                fontWeight = FontWeight.W700,
                                color = ink.copy(alpha = 0.75f),
                            )
                            Text(
                                month.year.toString(),
                                fontSize = 13.sp,
                                color = ink.copy(alpha = 0.55f),
                            )
                        }
                        StoryArtwork(
                            artist.artworkUrl, artist.title,
                            56, circular = true, zoom = false,
                        )
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                artist.title,
                                fontSize = 21.sp,
                                fontWeight = FontWeight.W800,
                                color = ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                artist.plays.toString() + " plays  ·  " +
                                    formatMinutes(artist.ms) + " minutes",
                                fontSize = 14.sp,
                                color = ink.copy(alpha = 0.65f),
                            )
                        }
                    }
                }
            }
        }
        // Story progress dots down the side edge.
        if (months.isNotEmpty()) {
            Column(
                Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                months.forEachIndexed { index, _ ->
                    Box(
                        Modifier
                            .size(if (index == months.lastIndex) 9.dp else 6.dp)
                            .clip(CircleShape)
                            .background(
                                ink.copy(alpha = if (index == months.lastIndex) 1f else 0.4f),
                            ),
                    )
                }
            }
        }
    }
}
