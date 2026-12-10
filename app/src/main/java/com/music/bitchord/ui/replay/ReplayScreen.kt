package com.music.bitchord.ui.replay

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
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
import com.music.bitchord.data.model.ROW_ART_PX
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.data.stats.ArtistFacts
import com.music.bitchord.data.stats.ReplayPeriod
import com.music.bitchord.data.stats.ReplaySummary
import com.music.bitchord.ui.components.PAGE_GUTTER
import com.music.bitchord.ui.icons.BitChordIcons
import com.music.bitchord.ui.player.MeshGradientBackground
import com.music.bitchord.ui.player.rememberArtworkColors
import com.music.bitchord.ui.theme.AccentRed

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
    val onStyleChange: (ReplayStyle) -> Unit = { picked ->
        styleName = picked.name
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
            ReplayStyle.WAVR -> isDarkMode()
        }
        if (style == ReplayStyle.WAVR) Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        if (dark) listOf(
                            Color.Black.copy(alpha = 0.30f),
                            Color.Black.copy(alpha = 0.72f),
                            Color.Black.copy(alpha = 0.88f),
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
                )
                style == ReplayStyle.SPOTIFY -> spotifyReplay(
                    summary, holder, onPlaySong, onOpenArtist, onShare,
                )
                else -> {
                    item("wavr-hero") { WavrHero(summary, holder) }
                    item("cards") {
                        ReplayCardRow(
                            cards = summary.cards(context),
                            holder = holder,
                            memberSince = state.memberSince,
                            onCardClick = onOpenStory,
                        )
                    }
                    item("open") {
                        ReplayActionRow(BitChordIcons.Play, stringResource(R.string.play_your_replay), dark) {
                            onOpenStory(ReplayStoryPage.INTRO)
                        }
                    }

                    chart(
                        key = "songs",
                        title = topSongs,
                        rows = summary.songRows(CHART_LENGTH),
                        dark = dark,
                        onClick = { index ->
                            summary.songs.getOrNull(index)?.let { onPlaySong(it.song) }
                        },
                    )
                    chart(
                        key = "artists",
                        title = topArtists,
                        rows = summary.artistRows(CHART_LENGTH),
                        dark = dark,
                        circular = true,
                        onClick = { index ->
                            val artist = summary.artists.getOrNull(index) ?: return@chart
                            onOpenArtist(artist.browseId, artist.title)
                        },
                    )
                    chart(
                        key = "albums",
                        title = topAlbums,
                        rows = summary.albumRows(CHART_LENGTH),
                        dark = dark,
                        onClick = { index ->
                            val album = summary.albums.getOrNull(index) ?: return@chart
                            onOpenAlbum(album.browseId, album.title, album.subtitle, album.artworkUrl)
                        },
                    )
                    if (summary.genres.isNotEmpty()) {
                        chart(
                            key = "genres",
                            title = topGenres,
                            rows = summary.genreRows(CHART_LENGTH),
                            dark = dark,
                            onClick = {},
                        )
                    } else if (ArtistFacts.genresAvailable) {
                        item("genres-pending") {
                            Note(
                                text = stringResource(R.string.genres_pending),
                                dark = dark,
                                modifier = Modifier.padding(horizontal = PAGE_GUTTER + 4.dp),
                            )
                        }
                    }

                    item("habits") { Habits(summary, dark) }
                    item("share") {
                        ReplayActionRow(
                            Icons.Rounded.IosShare,
                            stringResource(R.string.share_my_replay),
                            dark,
                            onShare,
                        )
                    }
                }
            }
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
private val Obsidian = Color(0xFF09090B)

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

@Composable
private fun WavrHero(summary: ReplaySummary, holder: String) {
    val (next, fraction) = milestone(summary.minutes)
    Box(
        Modifier
            .padding(horizontal = PAGE_GUTTER + 4.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(
                Brush.linearGradient(
                    listOf(Obsidian.copy(alpha = 0.88f), Color(0xFF1C1A17).copy(alpha = 0.82f)),
                ),
            )
            .border(1.dp, Champagne.copy(alpha = 0.45f), RoundedCornerShape(28.dp))
            .padding(22.dp),
    ) {
        // Concentric rings — the circular motif, echoing the bottom bar.
        Canvas(Modifier.size(150.dp).align(Alignment.TopEnd)) {
            val stroke = Stroke(width = 2f)
            listOf(0.98f, 0.74f, 0.50f, 0.27f).forEachIndexed { index, scale ->
                drawCircle(
                    color = Champagne.copy(alpha = 0.55f - index * 0.11f),
                    radius = size.minDimension / 2f * scale,
                    center = Offset(size.width / 2f, size.height / 2f),
                    style = stroke,
                )
            }
            drawCircle(Champagne, radius = 5f, center = Offset(size.width / 2f, size.height / 2f))
        }
        Column {
            Text(
                text = "wavr",
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 30.sp,
                color = Champagne,
            )
            Text(
                text = summary.label.uppercase() + "  ·  REPLAY",
                style = MaterialTheme.typography.labelMedium,
                letterSpacing = 3.sp,
                color = Color.White.copy(alpha = 0.55f),
            )
            Spacer(Modifier.height(18.dp))
            Text(
                text = formatMinutes(summary.totalMs),
                fontSize = 64.sp,
                lineHeight = 64.sp,
                fontWeight = FontWeight.W800,
                color = Color.White,
            )
            Text(
                text = stringResource(R.string.minutes_listened).lowercase() +
                    "  ·  " + grouped(summary.totalPlays.toLong()) + " plays",
                style = MaterialTheme.typography.bodyMedium,
                color = Champagne,
            )
            summary.artists.firstOrNull()?.let { artist ->
                Spacer(Modifier.height(14.dp))
                Text(
                    text = artist.title + " led the way — " +
                        shareOf(artist.ms, summary.totalMs) + "% of your listening.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color.White.copy(alpha = 0.85f),
                )
            }
            Spacer(Modifier.height(18.dp))
            Box(
                Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(999.dp))
                    .background(Color.White.copy(alpha = 0.14f)),
            ) {
                Box(
                    Modifier.fillMaxWidth(fraction).height(5.dp)
                        .clip(RoundedCornerShape(999.dp)).background(Champagne),
                )
            }
            Spacer(Modifier.height(7.dp))
            Text(
                text = grouped(next - summary.minutes) + " minutes to " + grouped(next),
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.55f),
            )
            if (holder.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = holder,
                    style = MaterialTheme.typography.labelMedium,
                    letterSpacing = 2.sp,
                    color = Champagne.copy(alpha = 0.8f),
                )
            }
        }
    }
    Spacer(Modifier.height(16.dp))
}

// ── Apple Music look ────────────────────────────────────────────────────────

private fun LazyListScope.appleReplay(
    summary: ReplaySummary,
    holder: String,
    onPlaySong: (Song) -> Unit,
    onOpenArtist: (String?, String) -> Unit,
    onOpenAlbum: (String?, String, String?, String?) -> Unit,
    onShare: () -> Unit,
) {
    item("apple-minutes") { AppleMinutesCard(summary, holder) }
    item("apple-milestone") { AppleMilestoneCard(summary) }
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
    val shape = if (circular) CircleShape else RoundedCornerShape(16.dp)
    Box(
        Modifier
            .padding(horizontal = PAGE_GUTTER + 4.dp, vertical = 6.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Color.White)
            .clickable(onClick = onClick)
            .padding(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (artworkUrl != null) {
                AsyncImage(
                    model = artworkUrl.artworkAt(ROW_ART_PX),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(76.dp).clip(shape),
                )
            } else {
                InitialTile(title, 76.dp, shape)
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    eyebrow,
                    style = MaterialTheme.typography.labelSmall,
                    letterSpacing = 2.sp,
                    fontWeight = FontWeight.W800,
                    color = Color(0xFFFA2C55),
                )
                Text(
                    title,
                    fontSize = 26.sp,
                    lineHeight = 30.sp,
                    fontWeight = FontWeight.W800,
                    color = Color.Black,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(detail, style = MaterialTheme.typography.bodyMedium,
                    color = Color.Black.copy(alpha = 0.55f), maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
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
) {
    item("spot-minutes") {
        WrappedCard(
            colors = listOf(Color(0xFF1DB954), Color(0xFF148A3C)),
            eyebrow = "YOUR " + summary.label.uppercase() + " IN MUSIC",
            headline = formatMinutes(summary.totalMs),
            headlineSize = 84,
            sub = "minutes listened. That's " + grouped(summary.hours) +
                " hours of your life, well spent.",
            ink = Color.Black,
        )
    }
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
    item("spot-personality") {
        val peak = summary.peakHour
        val persona = when (peak) {
            null -> "The Explorer"
            in 5..10 -> "The Early Riser"
            in 11..16 -> "The Daylight Devotee"
            in 17..22 -> "The Golden-Hour Listener"
            else -> "The Night Owl"
        }
        val genre = summary.genres.firstOrNull()?.title
        WrappedCard(
            colors = listOf(Color(0xFF2D46B9), Color(0xFF7B2FF7)),
            eyebrow = "YOUR LISTENING PERSONALITY",
            headline = persona,
            headlineSize = 44,
            sub = buildString {
                if (peak != null) append("You listen most around hour " + peak + ":00. ")
                if (genre != null) append("Your sound leans " + genre + ".")
                if (isEmpty()) append("Your story is just getting started.")
            },
            ink = Color.White,
        )
    }
    item("spot-top5") { WrappedTopFive(summary, holder) }
    item("spot-share") {
        ReplayActionRow(Icons.Rounded.IosShare, "Share your Wrapped", dark = true, onShare)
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
