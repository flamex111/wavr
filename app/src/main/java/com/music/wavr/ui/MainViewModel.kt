package com.music.wavr.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.music.wavr.R
import com.music.wavr.auth.AuthStore
import com.music.wavr.auth.SignedIn
import com.music.wavr.auth.GoogleAccountSession
import com.music.wavr.auth.YouTubeProfile
import com.music.wavr.auth.profileId
import com.music.wavr.auth.sessionId
import com.music.wavr.auth.adjacentProfile
import com.music.wavr.data.AppUpdateChecker
import com.music.wavr.data.LocalMediaRepository
import com.music.wavr.data.LikeState
import com.music.wavr.data.TrackLog
import com.music.wavr.data.YtMusicRepository
import com.music.wavr.data.TopPicks
import com.music.wavr.data.AppleArtistPhotos
import com.music.wavr.data.model.ArtistRef
import com.music.wavr.data.model.TopPick
import com.music.wavr.data.stats.ListeningStats
import com.music.wavr.data.stats.ReplayPeriod
import android.util.Log
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlin.coroutines.cancellation.CancellationException
import com.music.wavr.data.model.SPOTIFY_MISSING_PREFIX
import com.music.wavr.data.model.SPOTIFY_PENDING_PREFIX
import com.music.wavr.data.model.isMatchPending
import com.music.wavr.data.model.isUnresolvedSpotify
import com.music.wavr.data.model.spotifyTrackId
import com.music.wavr.data.spotify.SPOTIFY_ALBUM_PREFIX
import com.music.wavr.data.spotify.SPOTIFY_ARTIST_PREFIX
import com.music.wavr.data.spotify.SPOTIFY_CATEGORY_PREFIX
import com.music.wavr.data.spotify.SPOTIFY_PAGE_PREFIX
import com.music.wavr.data.spotify.SPOTIFY_SHOW_PREFIX
import com.music.wavr.data.spotify.HomeFeedStore
import com.music.wavr.data.spotify.SpotifyAccount
import com.music.wavr.data.spotify.SpotifyCatalog
import com.music.wavr.data.spotify.SpotifyImporter
import com.music.wavr.data.spotify.SpotifyLibrary
import com.music.wavr.data.spotify.SpotifyProfile
import com.music.wavr.data.spotify.SpotifyTrack
import com.music.wavr.data.spotify.SpotifyAlbum as ArtistRelease
import com.music.wavr.data.lyrics.EmbeddedLyrics
import com.music.wavr.data.lyrics.LyricLine
import com.music.wavr.data.lyrics.LyricsRepository
import com.music.wavr.data.lyrics.LyricsSource
import com.music.wavr.data.lyrics.artistForLyricsSearch
import com.music.wavr.data.lyrics.forLyricsSearch
import com.music.wavr.data.settings.AppSettings
import com.music.wavr.ui.navigation.AppNavigator
import com.music.wavr.data.innertube.Innertube
import com.music.wavr.data.innertube.PlaybackTracker
import com.music.wavr.data.innertube.StreamResolver
import com.music.wavr.auth.CapturedSession
import com.music.wavr.auth.WebSessionMode
import com.music.wavr.auth.BrowserSession
import com.music.wavr.data.model.Account
import com.music.wavr.data.model.AccountChannel
import com.music.wavr.data.model.BrowseItem
import com.music.wavr.data.model.BrowseType
import com.music.wavr.data.model.DetailPage
import com.music.wavr.data.model.HomeShelf
import com.music.wavr.data.model.withoutRepeatsOf
import com.music.wavr.data.model.LibraryPage
import com.music.wavr.data.model.LibraryState
import com.music.wavr.data.model.LikeStatus
import com.music.wavr.data.model.MoodGenre
import com.music.wavr.data.model.MoodGenreSection
import com.music.wavr.data.model.PlaylistPrivacy
import com.music.wavr.data.model.SearchFilter
import com.music.wavr.data.model.SearchResult
import com.music.wavr.data.model.ShelfItem
import com.music.wavr.data.model.KeyedMix
import com.music.wavr.data.model.Song
import com.music.wavr.data.model.SongMenu
import com.music.wavr.data.model.SubscriptionState
import com.music.wavr.data.model.UiState
import com.music.wavr.data.model.UserPlaylist
import com.music.wavr.data.model.SearchHistoryEntity
import com.music.wavr.data.model.EntityType
import com.music.wavr.data.settings.SearchHistory
import com.music.wavr.download.Downloads
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import com.music.wavr.data.sources.AddonSource
import com.music.wavr.data.sources.SourceKind
import com.music.wavr.data.sources.SourceRegistry
import com.music.wavr.data.sources.SourceResolver
import com.music.wavr.data.sources.TrackMatcher
import com.music.wavr.playback.AudioCache
import com.music.wavr.playback.BoundedContextRequests
import com.music.wavr.playback.DirectSourceGate
import com.music.wavr.playback.contextEntryKey
import com.music.wavr.playback.StreamChoice
import com.music.wavr.playback.ServiceLyrics
import com.music.wavr.ui.screens.CACHE_FOLDER_BROWSE_ID
import com.music.wavr.data.LocalGroup
import com.music.wavr.data.LocalGroups
import com.music.wavr.data.OfflinePlaylists
import com.music.wavr.data.matchesSearch
import java.util.Collections
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/** What the Search tab searches: Spotify, the Local Music folder, or addons. */
enum class SearchSource { SPOTIFY, LIBRARY, ADDONS }

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val authStore = AuthStore(app)

    // Process-wide, so the playback service offers Like on the same tracks.
    private val _signedIn = SignedIn.state(app)
    val signedIn: StateFlow<Boolean> = _signedIn.asStateFlow()

    /**
     * Spotify is the primary catalogue (1.11.44): connected + primary means
     * Home/Search/Library read from Spotify and YouTube Music's catalogue
     * is gated off those tabs. Not connected (or primary off) falls back to
     * the old YouTube Music catalogue so the app is never dead.
     */
    private fun spotifyPrimary(): Boolean =
        AppSettings.spotifySpdcToken.value.isNotBlank()

    /** videoId -> Spotify track id, for rows matched this session. */
    private val spotifyIdByVideoId = ConcurrentHashMap<String, String>()

    private fun registerSpotifyId(song: Song) {
        song.spotifyId?.let { spotifyIdByVideoId[song.videoId] = it }
        knownSongs[song.videoId] = song
    }

    /** Rows seen this session, so a like can splice the song into Liked Songs at once. */
    private val knownSongs = ConcurrentHashMap<String, Song>()

    /**
     * Songs liked this session, newest first. A Liked Songs fetch that was
     * already in flight when the heart was tapped returns a list without
     * the song; merging these back on top (see [fetchSpotifyLibrary] and
     * the Liked Songs page) stops that stale answer erasing the like.
     */
    @Volatile
    private var sessionLikedSongs: List<Song> = emptyList()

    private fun isSameTrack(song: Song, videoId: String, spotifyId: String?): Boolean =
        song.videoId == videoId ||
            (spotifyId != null && (song.spotifyId == spotifyId ||
                song.videoId == SPOTIFY_PENDING_PREFIX + spotifyId))

    private fun isSameTrack(a: Song, b: Song): Boolean =
        isSameTrack(a, b.videoId, b.spotifyId) || isSameTrack(b, a.videoId, a.spotifyId)

    /** The row for [videoId] from anywhere on screen, if it is anywhere. */
    private fun findKnownSong(videoId: String, spotifyId: String?): Song? {
        knownSongs[videoId]?.let { return it }
        val library = (_library.value as? UiState.Success)?.data
        val pools = buildList {
            library?.let { add(it.likedSongs); add(it.librarySongs) }
            _detailStack.value.forEach { page ->
                (page.songs as? UiState.Success)?.data?.let(::add)
            }
            ((_results.value as? UiState.Success)?.data.orEmpty() + _typeaheadResults.value)
                .mapNotNull {
                    when (it) {
                        is SearchResult.Track -> it.song
                        is SearchResult.TopTrack -> it.song
                        else -> null
                    }
                }
                .takeIf { it.isNotEmpty() }?.let(::add)
            (_history.value as? UiState.Success)?.data?.let(::add)
            (_librarySongs.value as? UiState.Success)?.data?.let(::add)
        }
        return pools.firstNotNullOfOrNull { pool ->
            pool.firstOrNull { isSameTrack(it, videoId, spotifyId) }
        }
    }

    /**
     * Puts a just-liked song at the top of Liked Songs immediately — the
     * Library list and the Liked Songs page if it is open — the Spotishit
     * way. Waiting for the next fetch read as the like not having worked:
     * the heart filled, but the playlist did not have the song.
     */
    private fun spliceIntoLikedLists(song: Song?) {
        song ?: return
        registerSpotifyId(song)
        sessionLikedSongs = listOf(song) +
            sessionLikedSongs.filterNot { isSameTrack(it, song) }
        val library = (_library.value as? UiState.Success)?.data
        if (library != null) {
            _library.value = UiState.Success(
                library.copy(
                    likedSongs = (listOf(song) +
                        library.likedSongs.filterNot { isSameTrack(it, song) }).take(100),
                ),
            )
        }
        _detailStack.value = _detailStack.value.map { page ->
            val songs = (page.songs as? UiState.Success)?.data
            val likedPage = page.browseId == SPOTIFY_PAGE_PREFIX + SpotifyLibrary.LIKED_ID ||
                page.browseId == YtMusicRepository.LIKED_MUSIC
            if (!likedPage || songs == null) {
                page
            } else {
                page.copy(
                    songs = UiState.Success(
                        listOf(song) + songs.filterNot { isSameTrack(it, song) },
                    ),
                )
            }
        }
    }

    /** Session likes merged on top of a fetched Liked Songs list. */
    private fun withSessionLikes(fetched: List<Song>): List<Song> =
        sessionLikedSongs + fetched.filterNot { row ->
            sessionLikedSongs.any { isSameTrack(it, row) }
        }

    private fun spotifyIdOf(videoId: String): String? =
        spotifyIdByVideoId[videoId]
            ?: videoId.removePrefix(SPOTIFY_PENDING_PREFIX).takeIf {
                videoId.startsWith(SPOTIFY_PENDING_PREFIX)
            }

    private val _home = MutableStateFlow<UiState<List<HomeShelf>>>(UiState.Loading)
    val home: StateFlow<UiState<List<HomeShelf>>> = _home.map { state ->
        if (state !is UiState.Success) state else {
            val clean = state.data.mapNotNull { shelf ->
                val items = shelf.items.filterNot {
                    it.browseId == SPOTIFY_PAGE_PREFIX + SpotifyLibrary.LIKED_ID ||
                        (it.title.equals("Liked Songs", true) && it.videoId.isNullOrBlank())
                }
                if (items.isEmpty()) null else shelf.copy(items = items)
            }.sortedBy { if (it.title.equals("Recently played", true)) 0 else 1 }
            if (clean.isEmpty()) UiState.Error(if (AppSettings.spotifySpdcToken.value.isBlank())
                text(R.string.spotify_sign_in) else "Home will refresh when Spotify is available. Your library is still accessible.")
            else UiState.Success(clean)
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, UiState.Loading)

    /**
     * Token for the next page of Home shelves; null once there's nothing
     * more. Declared here rather than by [loadMoreHome] because [init] calls
     * [loadHome] synchronously up to its first suspension point — a property
     * declared after [init] would still be null when that runs.
     */
    private var homeContinuation: String? = null

    /** Titles already on screen, so a later page can't repeat a shelf. */
    private val homeSeenTitles = mutableSetOf<String>()

    private val _homeLoadingMore = MutableStateFlow(false)

    /**
     * Requests still filling out the first Play page. The core feed and each
     * supplement browse run in parallel and publish as they land, so the list
     * goes Success while several shelves are still on the wire — counted here
     * so the feed can say more is coming instead of just ending mid-load.
     */
    private val _homePendingShelves = MutableStateFlow(0)

    /** True whenever shelves are still due at the end of the feed, from either source. */
    val homeLoadingMore: StateFlow<Boolean> =
        combine(_homeLoadingMore, _homePendingShelves) { paging, pending -> paging || pending > 0 }
            .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _homeRecentlyPlayedLoading = MutableStateFlow(false)
    val homeRecentlyPlayedLoading: StateFlow<Boolean> = _homeRecentlyPlayedLoading.asStateFlow()
    private val homeLoadGeneration = AtomicLong(0L)

    /**
     * Home's "Top Picks for You" row: null until built, empty if there was
     * nothing to build it from. Declared ahead of [init] for the same reason
     * as [homeContinuation] — [loadHome] reaches it synchronously.
     */
    private val _topPicks = MutableStateFlow<List<TopPick>?>(null)
    val topPicks: StateFlow<List<TopPick>?> = _topPicks.asStateFlow()
    private val _topPicksLoading = MutableStateFlow(false)
    val topPicksLoading: StateFlow<Boolean> = _topPicksLoading.asStateFlow()
    private var topPicksJob: Job? = null

    private val _explore = MutableStateFlow<UiState<List<MoodGenreSection>>>(UiState.Loading)
    val explore: StateFlow<UiState<List<MoodGenreSection>>> = _explore.asStateFlow()

    /** The signed-in "Mixed for you" cards: My Mixes, Supermix, the mood mixes. */
    private val _mixes = MutableStateFlow<UiState<List<KeyedMix>>>(UiState.Loading)
    val mixes: StateFlow<UiState<List<KeyedMix>>> = _mixes.asStateFlow()

    private val _selectedMoodGenre = MutableStateFlow<MoodGenre?>(null)
    val selectedMoodGenre: StateFlow<MoodGenre?> = _selectedMoodGenre.asStateFlow()

    private val _moodGenreShelves = MutableStateFlow<UiState<List<HomeShelf>>>(UiState.Loading)
    val moodGenreShelves: StateFlow<UiState<List<HomeShelf>>> = _moodGenreShelves.asStateFlow()

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _results = MutableStateFlow<UiState<List<SearchResult>>?>(null)
    val results: StateFlow<UiState<List<SearchResult>>?> = _results.asStateFlow()

    /** The mixed YouTube Music result page is the fast, useful default. */
    private val _filter = MutableStateFlow(SearchFilter.ALL)
    val filter: StateFlow<SearchFilter> = _filter.asStateFlow()

    private val _searchLoadingMore = MutableStateFlow(false)
    val searchLoadingMore: StateFlow<Boolean> = _searchLoadingMore.asStateFlow()

    /** Increments once per first-page request so the UI can reset its list. */
    private val _searchScrollReset = MutableStateFlow(0)
    val searchScrollReset: StateFlow<Int> = _searchScrollReset.asStateFlow()

    /** True while a committed search is in flight — gates suggestion/media callbacks. */
    private var searchSubmitted = false

    /**
     * What the search page offers while a query is being typed, led by the
     * query itself.
     *
     * Non-empty *is* the signal that the field is mid-edit, so the screen
     * needs no second flag: these rows are shown in place of the results
     * whenever there are any, and cleared the moment a search is actually run
     * — see [submitSearch], [searchFor].
     *
     * Element 0 is always the raw text as typed. It's put there by the
     * keystroke itself rather than taken from the response, so the row the
     * thumb is already heading for is correct before the network answers, and
     * stays correct if it never does — YouTube's list never contains the
     * half-typed text, only completions of it.
     */
    private val _suggestions = MutableStateFlow<List<String>>(emptyList())
    val suggestions: StateFlow<List<String>> = _suggestions.asStateFlow()

    /**
     * Live media results shown alongside typeahead suggestions. Populated by a
     * lightweight search that runs in parallel with text completions; the UI
     * renders these as playable track cards and browse items below the text
     * suggestion rows. Cleared when the user commits to a search or empties
     * the field.
     */
    private val _typeaheadResults = MutableStateFlow<List<SearchResult>>(emptyList())
    val typeaheadResults: StateFlow<List<SearchResult>> = _typeaheadResults.asStateFlow()

    /** Where the Search tab looks — see [setSearchSource]. */
    private val _searchSource = MutableStateFlow(SearchSource.SPOTIFY)
    val searchSource: StateFlow<SearchSource> = _searchSource.asStateFlow()

    /**
     * The Addons source's answer for the submitted query: every enabled addon
     * searched at once and their rows interleaved. Null until something has
     * been submitted. These songs carry source track keys, so a tap plays the
     * addon's own stream with no YouTube lookup in between.
     */
    private val _addonResults = MutableStateFlow<UiState<List<Song>>?>(null)
    val addonResults: StateFlow<UiState<List<Song>>?> = _addonResults.asStateFlow()
    private var addonSearchJob: Job? = null

    /** The words typed into the Addons search before, newest first. */
    val addonSearchHistory: StateFlow<List<String>> = SearchHistory.addonRecent

    fun removeAddonSearch(query: String) = SearchHistory.removeAddonQuery(query)

    fun clearAddonSearchHistory() = SearchHistory.clearAddonQueries()

    /** Every track in the Local Music folder, read when the Library source is picked. */
    private val _librarySongs = MutableStateFlow<UiState<List<Song>>>(UiState.Loading)

    /**
     * The Library source's answer for the current query: the Local Music
     * folder narrowed by the same match its own filter box uses, so the two
     * places never disagree about what is on the device. Null while the field
     * is empty — there is nothing asked yet.
     */
    val libraryResults: StateFlow<UiState<List<Song>>?> = combine(_librarySongs, _query) { state, query ->
        val term = query.trim()
        when {
            term.isEmpty() -> null
            state is UiState.Success -> UiState.Success(state.data.filter { it.matchesSearch(term) })
            else -> state
        }
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    // The search pipeline's own state. Declared here, above [init], because
    // that is where the collector is started from and a property declared
    // below it would still be null when it runs. See [startSearchPipeline].

    /**
     * Buffered so an emission is never lost to a collector that happens to be
     * mid-search, and [BufferOverflow.DROP_OLDEST] because when two arrive
     * together the later one is the one meant.
     */
    private val searchRequests = MutableSharedFlow<SearchRequest>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    /**
     * The same arrangement as [searchRequests], for the typeahead — where the
     * drop policy earns its keep rather than just being safe: this one really
     * does take a keystroke each, and a fast typist's backlog should collapse
     * to the prefix they ended on instead of being worked through a letter at
     * a time.
     */
    private val suggestRequests = MutableSharedFlow<String>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    private val newestRequestId = AtomicLong(0L)

    /**
     * Results of recent searches, so a query searched before is answered
     * without asking again. That covers the two ways a query is repeated most:
     * a filter tab, which re-runs the same text against a different tab and
     * then usually goes back, and a term tapped out of the recent searches.
     *
     * Its other half is [prefixMatch], which is what the typeahead makes worth
     * keeping: picking "coldplay yellow" off a list is normally preceded by
     * having searched "coldplay", and those results are close enough to leave
     * up for the moment the narrower one takes rather than blanking the page
     * to a spinner.
     */
    private data class SearchCacheEntry(
        val rows: List<SearchResult>,
        val continuation: String?,
    )

    private data class SearchSession(
        val key: String,
        val requestId: Long,
        val filter: SearchFilter,
        val continuation: String?,
    )

    private val searchCache = LruCache<String, SearchCacheEntry>(SEARCH_CACHE_ENTRIES)
    private var searchSession: SearchSession? = null

    /** Synced lyrics for whatever is playing; null while unknown or absent. */
    private val _lyrics = MutableStateFlow<List<LyricLine>?>(null)
    val lyrics: StateFlow<List<LyricLine>?> = _lyrics.asStateFlow()

    /** Which of the four databases [lyrics] came from, for the panel's credit. */
    private val _lyricsSource = MutableStateFlow<LyricsSource?>(null)
    val lyricsSource: StateFlow<LyricsSource?> = _lyricsSource.asStateFlow()

    /**
     * Whether the lookup for the current track has finished. [lyrics] alone
     * can't tell "still looking" apart from "looked, found nothing" — both
     * are null — and the player needs that distinction to show "Lyrics not
     * available" only once it actually means that.
     */
    private val _lyricsChecked = MutableStateFlow(false)
    val lyricsChecked: StateFlow<Boolean> = _lyricsChecked.asStateFlow()

    private var lyricsJob: Job? = null
    private val manualLyricsJobs = mutableMapOf<LyricsSource, Job>()

    private val _lyricsProviderStates = MutableStateFlow(
        LyricsSource.entries.associateWith { LyricsProviderState.NOT_FETCHED },
    )
    val lyricsProviderStates: StateFlow<Map<LyricsSource, LyricsProviderState>> =
        _lyricsProviderStates.asStateFlow()

    /** Completed hits are retained for the playing track so choosing one is instant. */
    private val lyricsProviderResults = ConcurrentHashMap<LyricsSource, LyricsRepository.Result>()

    /**
     * Provider hits retained per song across plays, keyed on cleaned
     * title + artist (not video id: a lossless substitution swaps the id
     * under the same song). The playing track's map above used to be
     * cleared on every [loadLyrics], so a replay started from
     * NOT_FETCHED everywhere and a provider that then missed reported
     * "not found" for lyrics it had already delivered. Seeding from here
     * (and from the repository's disk cache behind it) keeps FOUND true.
     */
    private val retainedLyricsBySong:
        MutableMap<String, MutableMap<LyricsSource, LyricsRepository.Result>> =
        Collections.synchronizedMap(
            object : LinkedHashMap<String, MutableMap<LyricsSource, LyricsRepository.Result>>(
                50, 0.75f, true,
            ) {
                override fun removeEldestEntry(
                    eldest: Map.Entry<String, MutableMap<LyricsSource, LyricsRepository.Result>>,
                ) = size > 50
            },
        )

    private fun lyricsSongKey(title: String, artist: String): String {
        val fold = Regex("[^\\p{L}\\p{N}]+")
        val t = title.forLyricsSearch().lowercase().replace(fold, " ").trim()
        val a = artist.artistForLyricsSearch().lowercase().replace(fold, " ").trim()
        return "$t|$a"
    }

    private data class LyricsRequest(
        val videoId: String,
        val title: String,
        val artist: String,
        val durationMs: Long,
        val album: String?,
    )

    private var currentLyricsRequest: LyricsRequest? = null
    private var lyricsGeneration = 0L
    private var selectedLyricsSource: LyricsSource? = null

    /**
     * What the loaded lyrics are for. Both the track *and* the settings that
     * chose them, so switching a source on or off re-runs the lookup rather
     * than leaving the last answer sitting on a player that would now find a
     * different one.
     */
    private var lyricsFor: List<Any>? = null

    /**
     * The lookup key whose total miss already got its one automatic
     * retry. Without this the retry below rescheduled itself after every
     * miss, re-racing every provider for the rest of the song — a slower
     * version of the storm this round removes. A different track or a
     * settings change is a different key and earns its own retry.
     */
    private var lyricsAutoRetriedKey: List<Any>? = null

    /**
     * Called as the playing track changes; cheap no-op when already loaded.
     *
     * [localUri] is the file this track plays from when it is on the device,
     * and it is tried before the network: a downloaded track had its lyrics
     * fetched once already and written into its own file (see `LyricsTag`), so
     * asking the same servers again is a round trip to arrive at a string that
     * is on disk — and one that fails outright with the connection off, which
     * is what made a downloaded song show nothing offline.
     */
    fun loadLyrics(
        videoId: String,
        title: String,
        artist: String,
        durationMs: Long,
        album: String? = null,
        localUri: String? = null,
    ) {
        val sources = if (AppSettings.syncedLyrics.value) {
            AppSettings.lyricsSources.value
        } else {
            emptySet()
        }
        val key = lyricsLookupKey(
            videoId, sources, AppSettings.lyricsSourceOrder.value, AppSettings.prioritizeSyllableSync.value,
        )
        if (lyricsFor == key) {
            // The key deliberately excludes duration, so the re-trigger
            // carrying the settled length used to be dropped here and
            // every provider stayed matched against whichever length the
            // first trigger happened to carry — the previous track's, a
            // rounded catalogue length, a substitute's. If nothing has
            // been found yet and the length has since moved materially,
            // ask again with the real one. Lyrics already showing are
            // never disturbed by a length settling around them.
            val previous = currentLyricsRequest
            val nothingYet = _lyrics.value.isNullOrEmpty() &&
                lyricsProviderResults.isEmpty()
            val lengthMoved = previous != null && previous.videoId == videoId &&
                durationMs > 0L &&
                kotlin.math.abs(previous.durationMs - durationMs) > 4_000L
            if (!nothingYet || !lengthMoved) {
                // Keep the sheet-tap request on the latest length even
                // when this trigger itself is a duplicate.
                if (previous != null && previous.videoId == videoId && durationMs > 0L) {
                    currentLyricsRequest = previous.copy(durationMs = durationMs)
                }
                return
            }
        }
        // The duration lands a beat after the track, and a database match needs
        // it. Turned away here rather than inside the job below: claiming the
        // lookup first and giving it up asynchronously means the very re-trigger
        // that carries the duration can arrive while the claim still stands, be
        // dropped as a duplicate, and leave the track marked as being looked up
        // by nobody — which is what left a paused track loading for ever, since
        // pausing is when the duration is most likely to arrive a frame late.
        if (localUri == null && durationMs <= 0L) return
        lyricsFor = key
        lyricsGeneration += 1
        val generation = lyricsGeneration
        currentLyricsRequest = LyricsRequest(videoId, title, artist, durationMs, album)
        selectedLyricsSource = null
        manualLyricsJobs.values.forEach(Job::cancel)
        manualLyricsJobs.clear()
        // Seed from what this song already produced on an earlier play
        // instead of resetting every provider to NOT_FETCHED: FOUND is a
        // fact about the song, not about this play of it.
        val retained = synchronized(retainedLyricsBySong) {
            retainedLyricsBySong[lyricsSongKey(title, artist)]?.toMap()
        }.orEmpty().filterKeys { it in sources }
        lyricsProviderResults.clear()
        lyricsProviderResults.putAll(retained)
        _lyricsProviderStates.value = LyricsSource.entries.associateWith { source ->
            if (source in retained) LyricsProviderState.FOUND
            else LyricsProviderState.NOT_FETCHED
        }
        // Show the best retained answer at once — synced first, lrc.red
        // ahead of equals — so a replay never sits on "Getting the
        // lyrics" for words already in hand. The race below still runs
        // (the repository answers instantly from its own cache when the
        // best class is already held) and may upgrade this.
        val retainedBest = bestRetainedLyrics()
        // Convert-to-video seeds this id's catalogue lines into
        // ServiceLyrics.cache, but the retained key is title+artist and
        // the video row's title differs ("(Official Video)"), so the
        // seed was the only copy and the strip sat at lines=0 while a
        // fresh lookup against the video duration missed. Show it; the
        // race below may still upgrade it, never blank it.
        val seeded = if (retainedBest == null) {
            ServiceLyrics.cache[videoId]?.takeIf { it.isNotEmpty() }
        } else {
            null
        }
        _lyrics.value = retainedBest?.lines ?: seeded
        _lyricsSource.value = retainedBest?.source
        if (retainedBest != null) {
            ServiceLyrics.cache[videoId] = retainedBest.lines
            ServiceLyrics.lines.value = retainedBest.lines
        }
        lyricsJob?.cancel()
        if (sources.isEmpty()) {
            // Switched off, or every source unticked. Nothing to look up, and
            // nothing to say about it — the player drops the lyric strip
            // rather than reporting a track with no lyrics.
            _lyricsChecked.value = true
            return
        }
        _lyricsChecked.value = retainedBest != null || seeded != null
        val allCanonicalRetained = LyricsSource.offered
            .filter {
                it in sources &&
                    it != LyricsSource.GENIUS &&
                    it != LyricsSource.SIMP_MUSIC &&
                    it != LyricsSource.MEGALOBIZ
            }
            .all { it in retained }
        if (retainedBest != null && retainedBest.lines.any { it.timeMs > 0 } && allCanonicalRetained) {
            return
        }
        lyricsJob = viewModelScope.launch {
            // The file first, and without the duration gate below: a length is
            // only needed to *match* a track against a stranger's database, and
            // nothing is being matched here — these lyrics were written into
            // this exact file, for this exact recording.
            // Plain words from the file: shown at once, but they only stand in
            // until a source answers with timing. Most taggers store lyrics
            // untimed (an MP3's USLT nearly always is), and ending the lookup
            // on them would cost every such file the synced lyrics it got
            // before the file's own words were read at all.
            var embeddedPlain: List<LyricLine>? = null
            if (localUri != null) {
                EmbeddedLyrics.forUri(getApplication(), localUri)?.let { embedded ->
                    _lyrics.value = embedded
                    // No source to name: what the file records is the lyrics,
                    // not which of the eight services they came from months ago.
                    _lyricsSource.value = null
                    _lyricsChecked.value = true
                    if (EmbeddedLyrics.isSynced(embedded)) {
                        ServiceLyrics.cache[videoId] = embedded
                        return@launch
                    }
                    embeddedPlain = embedded
                }
            }
            if (durationMs <= 0L) {
                // Duration arrives a beat after the track does; wait for it.
                lyricsFor = null
                return@launch
            }
            var found: LyricsRepository.Result? = null
            // One race, under a cap that actually fits it. The cap used
            // to be 9s wrapped around two attempts, but one race may
            // legitimately take its 7s pick deadline plus the lazy
            // last-resort caps after it — so the second attempt was
            // unreachable whenever the first ran to deadline, and the cap
            // cancelled the first mid-last-resort, settling every row to
            // "Tap to fetch" on a song a manual tap then loaded. A total
            // miss still retries by itself below, sooner and with the
            // latest duration. Hits are applied as providers land, so
            // the longer cap never leaves a found song unshown; on
            // timeout the best retained hit is applied below.
            withTimeoutOrNull(LYRICS_LOOKUP_CAP_MS) {
                // Video-mode titles carry "(Music Video)" (Cheques
                // lines=0): databases know the song title only.
                val lyricsTitle = title
                    .replace(Regex("(?i)\\s*\\((official\\s+)?(music\\s+)?video\\)"), "")
                    .trim().ifBlank { title }
                found = LyricsRepository.lyrics(
                    videoId, lyricsTitle, artist, durationMs, album, sources,
                    AppSettings.lyricsSourceOrder.value, AppSettings.prioritizeSyllableSync.value,
                    onSourceStarted = { source -> providerStarted(generation, source) },
                    onSourceResult = { source, result ->
                        providerFinished(generation, source, result)
                    },
                    onSourceCancelled = { source -> providerCancelled(generation, source) },
                )
            }
            if (generation != lyricsGeneration) return@launch
            Log.d("Wavr", "lyrics lookup '$title': lines=${found?.lines?.size ?: 0} synced=${found?.lines?.count { it.timeMs > 0 } ?: 0}")
            if (found == null) found = bestRetainedLyrics()
            if (found != null) lyricsAutoRetriedKey = null
            if (found == null && selectedLyricsSource == null &&
                generation == lyricsGeneration && _lyrics.value.isNullOrEmpty()
            ) {
                // Nothing anywhere (yet): do not claim this lookup forever.
                // Clearing the claim lets the next trigger ask afresh
                // instead of being dropped as a duplicate. But no next
                // trigger comes on its own — the effect keys do not change
                // — so a total miss sat lyric-less until a manual tap.
                // Ask once more by ourselves, generation-guarded.
                lyricsFor = null
                if (lyricsAutoRetriedKey != key) {
                    lyricsAutoRetriedKey = key
                    viewModelScope.launch {
                        // Soon, not 20s later, and with the latest length
                        // the player has since reported — the captured one
                        // may be the wrong length that made the first race
                        // miss. Once only: see [lyricsAutoRetriedKey].
                        delay(5_000L)
                        if (generation == lyricsGeneration && _lyrics.value.isNullOrEmpty()) {
                            val latestDuration = currentLyricsRequest
                                ?.takeIf { it.videoId == videoId }
                                ?.durationMs?.takeIf { it > 0L } ?: durationMs
                            loadLyrics(videoId, title, artist, latestDuration, album, localUri)
                        }
                    }
                }
            }
            // A selection whose provider missed must not block the answer
            // another provider already gave.
            if (selectedLyricsSource != null &&
                !lyricsProviderResults.containsKey(selectedLyricsSource)
            ) {
                selectedLyricsSource = null
            }
            val picked = selectedLyricsSource?.let(lyricsProviderResults::get)
            // The file's own words beat a stranger's untimed copy; only timing,
            // or a provider the listener picked by hand, displaces them.
            val selected = picked
                ?: found?.takeIf { embeddedPlain == null || EmbeddedLyrics.isSynced(it.lines) }
            if (selected != null && picked == null &&
                _lyricsSource.value == LyricsSource.LRC_RED &&
                _lyrics.value?.any { it.timeMs > 0 } == true &&
                selected.source != LyricsSource.LRC_RED &&
                selected.lines.none { it.isWordSynced }
            ) {
                // lrc.red landed (and auto-applied) while the race was
                // settling on a faster fallback: the pinned first
                // source already showing must not be overwritten by
                // the race's lesser pick.
            } else if (selected == null && _lyrics.value?.any { it.timeMs > 0 } == true) {
                // An auto-applied synced answer is already showing; a
                // race that settled on nothing must not blank it.
            } else if (selected == null && embeddedPlain != null) {
                _lyrics.value = embeddedPlain
                _lyricsSource.value = null
            } else {
                _lyrics.value = selected?.lines
                _lyricsSource.value = selected?.source
            }
            // Hand the lock screen the same answer: it reads this cache
            // before racing the providers itself, so lyrics found in-app
            // are already there when the phone is locked.
            _lyrics.value?.takeIf { it.isNotEmpty() }?.let { lines ->
                ServiceLyrics.cache[videoId] = lines
                // Always replace: keeping the old value when non-null left
                // the previous track's lines on the lock screen.
                ServiceLyrics.lines.value = lines
                // Converted to video: these catalogue lines are what the
                // video's lyric clock reads, so the lock screen finds them
                // under the video's id too, whenever they arrived.
                ServiceLyrics.timing.value
                    ?.takeIf { it.sourceId == videoId }
                    ?.let { timing ->
                        ServiceLyrics.cache[timing.videoId] = lines
                        ServiceLyrics.lines.value = lines
                    }
            }
            _lyricsChecked.value = true
        }
    }

    // Upcoming-track lyrics warming lives in PlayerConnection, the one
    // place that sees track changes; a second, uncalled copy here only
    // invited the two to drift apart.

    /**
     * Selects a provider from the player drawer. Completed hits are applied
     * from memory; misses are inert; only an untouched provider goes online.
     */
    fun selectLyricsProvider(source: LyricsSource) {
        val request = currentLyricsRequest ?: return
        when (_lyricsProviderStates.value[source]) {
            LyricsProviderState.FOUND -> {
                selectedLyricsSource = source
                lyricsProviderResults[source]?.let(::showLyricsResult)
            }
            LyricsProviderState.FETCHING -> {
                // Apply it as soon as the already-running automatic attempt completes.
                selectedLyricsSource = source
            }
            LyricsProviderState.NOT_FETCHED, null -> {
                selectedLyricsSource = source
                fetchLyricsProvider(request, lyricsGeneration, source)
            }
            LyricsProviderState.NOT_FOUND -> {
                // A miss is not a fact worth keeping: tapping retries just
                // this provider (the repository cache answers instantly if
                // it has since found the song).
                selectedLyricsSource = source
                fetchLyricsProvider(request, lyricsGeneration, source)
            }
        }
    }

    private fun fetchLyricsProvider(
        request: LyricsRequest,
        generation: Long,
        source: LyricsSource,
    ) {
        if (manualLyricsJobs[source]?.isActive == true) return
        manualLyricsJobs[source] = viewModelScope.launch {
            LyricsRepository.lyrics(
                videoId = request.videoId,
                title = request.title,
                artist = request.artist,
                durationMs = request.durationMs,
                album = request.album,
                sources = setOf(source),
                order = listOf(source),
                prioritizeSyllableSync = false,
                onSourceStarted = { provider -> providerStarted(generation, provider) },
                onSourceResult = { provider, result ->
                    providerFinished(generation, provider, result)
                },
                onSourceCancelled = { provider -> providerCancelled(generation, provider) },
            )
        }
    }

    private fun providerStarted(generation: Long, source: LyricsSource) {
        if (generation != lyricsGeneration) return
        // A re-race (retry, replay, upgrade hunt) must not demote a
        // provider that already found this song back to FETCHING — and
        // then to NOT_FOUND when the second attempt happens to miss.
        _lyricsProviderStates.update { states ->
            if (states[source] == LyricsProviderState.FOUND) states
            else states + (source to LyricsProviderState.FETCHING)
        }
    }

    /** Best hit in hand: word-synced, then line-synced, then plain; lrc.red wins ties. */
    private fun bestRetainedLyrics(): LyricsRepository.Result? {
        fun rank(result: LyricsRepository.Result) = when {
            result.lines.any { it.isWordSynced } -> 2
            result.lines.any { it.timeMs > 0 } -> 1
            else -> 0
        }
        return lyricsProviderResults.values
            .filter { it.lines.isNotEmpty() }
            .maxWithOrNull(
                compareBy<LyricsRepository.Result> { rank(it) }
                    .thenBy { if (it.source == LyricsSource.LRC_RED) 1 else 0 },
            )
    }

    private fun providerFinished(
        generation: Long,
        source: LyricsSource,
        result: LyricsRepository.Result?,
    ) {
        if (generation != lyricsGeneration) return
        if (result == null || result.lines.isEmpty()) {
            // A miss never overwrites an earlier hit for this song.
            if (!lyricsProviderResults.containsKey(source)) {
                _lyricsProviderStates.update { it + (source to LyricsProviderState.NOT_FOUND) }
            }
            if (selectedLyricsSource == source) {
                // The picked provider missed: release the selection and
                // apply the best answer another provider already gave,
                // instead of leaving found lyrics unapplied behind a
                // dead pick.
                selectedLyricsSource = null
                if (_lyrics.value.isNullOrEmpty()) {
                    bestRetainedLyrics()?.let {
                        showLyricsResult(it)
                        publishToLockScreen(it)
                    }
                }
            }
            return
        }
        lyricsProviderResults[source] = result
        currentLyricsRequest?.let { request ->
            synchronized(retainedLyricsBySong) {
                retainedLyricsBySong.getOrPut(
                    lyricsSongKey(request.title, request.artist),
                ) { ConcurrentHashMap() }[source] = result
            }
        }
        _lyricsProviderStates.update { it + (source to LyricsProviderState.FOUND) }
        // A selection that already ended in a miss no longer blocks
        // auto-apply of a found answer.
        if (selectedLyricsSource != null &&
            _lyricsProviderStates.value[selectedLyricsSource] ==
            LyricsProviderState.NOT_FOUND
        ) {
            selectedLyricsSource = null
        }
        if (selectedLyricsSource == source) {
            showLyricsResult(result)
            publishToLockScreen(result)
        } else if (selectedLyricsSource == null && result.lines.none { it.timeMs > 0 } &&
            _lyrics.value.isNullOrEmpty()
        ) {
            // Plain words in hand beat "Getting the lyrics": show them
            // now; a synced answer arriving later still upgrades via the
            // branch below. (Plain hits used to never auto-apply, so a
            // song only LRCLIB/YouTube Music had sat loading with its
            // lyrics already found.)
            showLyricsResult(result)
            publishToLockScreen(result)
        } else if (selectedLyricsSource == null && result.lines.any { it.timeMs > 0 }) {
            // A synced answer is already in hand: show it now rather than
            // leaving "Finding the right words" up until the whole race
            // (and every blocking loser behind it) has finished. The pick
            // still lands afterwards and replaces this if it chose better.
            // A later answer displaces the shown one only by being a
            // better class (word-synced over line-synced) or by being
            // lrc.red, the pinned first provider, at the same class.
            val current = _lyrics.value
            val currentSynced = current?.any { it.timeMs > 0 } == true
            val currentWordSynced = current?.any { it.isWordSynced } == true
            val incomingWordSynced = result.lines.any { it.isWordSynced }
            val better = !currentSynced ||
                (incomingWordSynced && !currentWordSynced) ||
                (source == LyricsSource.LRC_RED &&
                    _lyricsSource.value != LyricsSource.LRC_RED &&
                    incomingWordSynced == currentWordSynced)
            if (better) {
                showLyricsResult(result)
                publishToLockScreen(result)
            }
        }
    }

    private fun providerCancelled(generation: Long, source: LyricsSource) {
        if (generation != lyricsGeneration) return
        val wasFetching =
            _lyricsProviderStates.value[source] == LyricsProviderState.FETCHING
        _lyricsProviderStates.update { states ->
            if (states[source] == LyricsProviderState.FETCHING &&
                !lyricsProviderResults.containsKey(source)
            ) {
                states + (source to LyricsProviderState.NOT_FETCHED)
            } else {
                states
            }
        }
        // A tap may have selected a provider while the priority race was still
        // using it. If that race then cancels the loser, honour the tap with a
        // dedicated request instead of leaving the row stuck at "Fetching".
        // Only while it was actually fetching: a late cancellation landing
        // after the lookup settled must not re-fire the tap for ever.
        if (wasFetching && selectedLyricsSource == source) {
            currentLyricsRequest?.let { fetchLyricsProvider(it, generation, source) }
        }
    }

    private fun showLyricsResult(result: LyricsRepository.Result) {
        _lyrics.value = result.lines
        _lyricsSource.value = result.source
        _lyricsChecked.value = true
    }

    /** Cache + lock-screen publish for an auto-applied or picked result. */
    private fun publishToLockScreen(result: LyricsRepository.Result) {
        val videoId = currentLyricsRequest?.videoId ?: return
        if (result.lines.isEmpty()) return
        ServiceLyrics.cache[videoId] = result.lines
        ServiceLyrics.lines.value = result.lines
        ServiceLyrics.timing.value
            ?.takeIf { it.sourceId == videoId }
            ?.let { timing ->
                ServiceLyrics.cache[timing.videoId] = result.lines
                ServiceLyrics.lines.value = result.lines
            }
    }

    private val _account = MutableStateFlow<Account?>(null)
    val account: StateFlow<Account?> = _account.asStateFlow()

    /**
     * The Spotify listener, when Spotify is the catalogue in use.
     *
     * The YouTube [account] carries no avatar at all — its `thumbnailUrl` is
     * always null — so every place that drew "the listener" drew a blank
     * circle and the Google display name beside it. With Spotify as the
     * primary catalogue that is the wrong identity to show anyway: the name
     * and photo the listener sees in Spotify are the ones they recognise.
     * Null when Spotify is off or not connected, and callers fall back to
     * [account].
     */
    private val _spotifyAccount = MutableStateFlow<SpotifyAccount?>(null)
    val spotifyAccount: StateFlow<SpotifyAccount?> = _spotifyAccount.asStateFlow()

    /** Refreshes [spotifyAccount]; cheap and idempotent, called with [loadAccount]. */
    fun loadSpotifyAccount() {
        if (!AppSettings.spotifyPrimaryActive) {
            _spotifyAccount.value = null
            return
        }
        viewModelScope.launch {
            val profile = runCatching { SpotifyCatalog.account() }.getOrNull()
            _spotifyAccount.value = profile?.takeIf { it.id.isNotBlank() || it.name != null }
        }
    }

    /**
     * The channels this login can act as. Empty until the picker asks for
     * them — it is one more request per sign-in and nothing else on the
     * settings page needs the answer.
     */
    private val _channels = MutableStateFlow<List<AccountChannel>>(emptyList())
    val channels: StateFlow<List<AccountChannel>> = _channels.asStateFlow()

    private val _channelsLoading = MutableStateFlow(false)
    val channelsLoading: StateFlow<Boolean> = _channelsLoading.asStateFlow()

    /**
     * The chosen channel's [AccountChannel.key], or null while the app is
     * acting as whichever channel YouTube Music serves by default.
     */
    private val _selectedChannelKey = MutableStateFlow(
        authStore.activeSession?.activeProfileId ?: authStore.channelPageId ?: authStore.channelDataSyncId,
    )
    val selectedChannelKey: StateFlow<String?> = _selectedChannelKey.asStateFlow()

    private val _selectedChannelName = MutableStateFlow(
        authStore.activeSession?.profiles?.firstOrNull { it.profileId == authStore.activeProfileId }?.name
            ?: authStore.channelName,
    )
    val selectedChannelName: StateFlow<String?> = _selectedChannelName.asStateFlow()

    /** Source of truth for Google sessions and their YouTube identities. */
    private val _googleAccounts = MutableStateFlow(authStore.sessions)
    val googleAccounts: StateFlow<List<GoogleAccountSession>> = _googleAccounts.asStateFlow()
    private val _activeAccountId = MutableStateFlow(authStore.activeSession?.accountId)
    val activeAccountId: StateFlow<String?> = _activeAccountId.asStateFlow()
    private val _activeProfileId = MutableStateFlow(authStore.activeProfileId)
    val activeProfileId: StateFlow<String?> = _activeProfileId.asStateFlow()

    private val _history = MutableStateFlow<UiState<List<Song>>>(UiState.Loading)
    val history: StateFlow<UiState<List<Song>>> = _history.asStateFlow()

    private var likesRequest: kotlinx.coroutines.Deferred<List<SpotifyTrack>>? = null
    private var libraryFetch: Job? = null
    private var libraryRetry: Job? = null
    private var libraryLastSuccess = 0L
    private var sessionGeneration = 0L
    private var listenerSince = HomeFeedStore.sessionStart(AppSettings.spotifySpdcToken.value)
    private var remoteHistory = emptyList<SpotifyTrack>()
    private fun localRecents(): List<ShelfItem> {
        val local = ListeningStats.recentlyPlayed(50).filter { it.playedAtMs >= listenerSince }
            .map { it.playedAtMs to it.asShelfItem() }
        val remote = remoteHistory.map { (it.playedAtMs ?: 0L) to it.asShelfItem() }
        return uniqueHistory((local + remote).sortedByDescending { it.first }.map { it.second })
    }

    private fun uniqueHistory(items: List<ShelfItem>): List<ShelfItem> = items
        .distinctBy { it.videoId ?: it.spotifyId ?: it.title }
        .distinctBy { it.title.lowercase() to it.subtitle.substringBefore(" · ").lowercase() }
        .take(50)
    private var homeRequest: Job? = null
    private var homeRetry: Job? = null
    private val pageSnapshots = object : LinkedHashMap<String, DetailPage>(16, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, DetailPage>) = size > 12
    }

    private fun scheduleHomeRecovery() {
        if (homeRetry?.isActive == true || SpotifyLibrary.rateLimitRemainingMs() <= 0L) return
        val session = sessionGeneration
        homeRetry = viewModelScope.launch {
            // A second 429 may extend the deadline. Never retry early.
            while (SpotifyLibrary.rateLimitRemainingMs() > 0L) delay(SpotifyLibrary.rateLimitRemainingMs() + 500L)
            if (session == sessionGeneration && homeRequest?.isActive != true) {
                homeRequest = viewModelScope.launch { loadSpotifyHomeNow(false) }
                homeRequest?.join()
            }
        }
    }
    private val _library = MutableStateFlow<UiState<LibraryPage>>(UiState.Loading)
    val library: StateFlow<UiState<LibraryPage>> = _library.asStateFlow()

    /** In-memory cache is partitioned by account and profile; it is never shared. */
    private data class ListenerSnapshot(
        val account: Account?, val library: UiState<LibraryPage>,
        val history: UiState<List<Song>>, val playlists: List<UserPlaylist>,
        val owned: Map<String, Boolean>,
    )
    private val listenerCache = mutableMapOf<String, ListenerSnapshot>()

    /** True while an account switch is in flight; surfaced for UI and recovery. */
    private val _accountSwitching = MutableStateFlow(false)
    val accountSwitching: StateFlow<Boolean> = _accountSwitching.asStateFlow()

    /**
     * Album / artist / playlist pages, as a stack — opening an artist from an
     * album page and pressing back returns to the album, not to search.
     */
    private val _detailStack = MutableStateFlow<List<DetailPage>>(emptyList())
    val detailStack: StateFlow<List<DetailPage>> = _detailStack.asStateFlow()

    /**
     * The app's back stack: the routes pushed over the tabs, interleaved with
     * [detailStack]. Held here so it survives a configuration change along
     * with the release pages it is ordered against.
     */
    val navigator = AppNavigator(
        detailDepth = { _detailStack.value.size },
        popDetail = ::closeDetail,
        clearDetails = ::clearDetail,
    )

    /** UI-side continuation fetches that can be handed to the playback service. */
    private val fillInJobs = mutableMapOf<String, Job>()

    private val _releaseLibrary = MutableStateFlow<Map<String, LibraryState>>(emptyMap())

    /**
     * Library state of releases that are only a card on some page — the artist
     * page's top release — keyed by browse id. They have no page of their own on
     * the stack to carry it, so it is read off the release and kept here.
     */
    val releaseLibrary: StateFlow<Map<String, LibraryState>> = _releaseLibrary.asStateFlow()

    /** Reads whether the release [browseId] is saved, once; a no-op if already known. */
    fun loadReleaseLibrary(browseId: String) {
        if (browseId in _releaseLibrary.value) return
        viewModelScope.launch {
            YtMusicRepository.releaseLibraryState(browseId).getOrNull()?.let { state ->
                _releaseLibrary.value += (browseId to state)
            }
        }
    }

    /** Saves the release [browseId] to the library or takes it out, as [toggleLibrary] does for a page. */
    fun toggleReleaseLibrary(browseId: String) {
        if (!requireSignIn()) return
        viewModelScope.launch {
            val current = _releaseLibrary.value[browseId]
                ?: YtMusicRepository.releaseLibraryState(browseId).getOrNull()
                ?: return@launch
            val target = !current.saved
            _releaseLibrary.value += (browseId to current.copy(saved = target))
            if (YtMusicRepository.setSaved(current.playlistId, target).isSuccess) {
                libraryStale = true
            } else {
                _releaseLibrary.value += (browseId to current)
            }
        }
    }


    /** Set once per launch if GitHub has a release newer than this build. */
    val updateAvailable: StateFlow<AppUpdateChecker.UpdateInfo?> = AppUpdateChecker.available

    // ---- Ratings, library and playlists -------------------------------------

    /**
     * Ratings this session has set, which win over whatever the library feed
     * last said.
     *
     * Kept apart from the library rather than folded into it because the two
     * answer different questions: Liked Music is what YouTube knew when the
     * page was fetched, and this is what the user has done since. Layering
     * them ([likeStatuses]) means a tap shows immediately without the library
     * having to be re-fetched, and a later refresh can't undo it.
     */
    /** Every rating known for this account: the library's, then this session's. */
    val likeStatuses: StateFlow<Map<String, LikeStatus>> =
        combine(_library, LikeState.overrides) { library, overrides ->
            val liked = (library as? UiState.Success)?.data?.likedSongs
                ?.associate { it.videoId to LikeStatus.LIKE }
                .orEmpty()
            liked + overrides
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    fun likeStatusOf(videoId: String): LikeStatus =
        likeStatuses.value[videoId] ?: LikeStatus.INDIFFERENT

    /**
     * Sets (or clears) the thumbs rating on [videoId].
     *
     * Written to the screen first and rolled back if YouTube refuses. A rating
     * is a one-tap, low-stakes action taken while a song is playing; waiting
     * on a round trip before the heart fills reads as the tap not having
     * registered, and people tap again.
     */
    fun setLike(videoId: String, status: LikeStatus, song: Song? = null) {
        // Spotify-primary: the heart writes to Spotify Liked Songs when
        // this row carries a Spotify identity. Dislike has no Spotify
        // equivalent, so it only clears the local state.
        val spotifyPrimaryMode = spotifyPrimary()
        val spotifyId = if (spotifyPrimaryMode) {
            song?.spotifyId?.takeIf { it.isNotBlank() } ?: spotifyIdOf(videoId)
        } else null
        if (spotifyId != null) {
            val previous = likeStatusOf(videoId)
            if (previous == status) {
                // Already liked, but the lists may not show it yet.
                if (status == LikeStatus.LIKE) {
                    spliceIntoLikedLists(song ?: findKnownSong(videoId, spotifyId))
                }
                return
            }
            LikeState.set(videoId, status)
            if (status == LikeStatus.LIKE) {
                spliceIntoLikedLists(song ?: findKnownSong(videoId, spotifyId))
            }
            viewModelScope.launch {
                runCatching {
                    SpotifyCatalog.setLiked(spotifyId, status == LikeStatus.LIKE)
                }.onSuccess {
                    libraryStale = true
                    if (status != LikeStatus.LIKE) {
                        dropFromLikedLists(videoId, spotifyId)
                    } else {
                        // The page may have loaded stale while this was
                        // in flight; put the song back on top.
                        spliceIntoLikedLists(song ?: findKnownSong(videoId, spotifyId))
                    }
                }.onFailure { err ->
                    TrackLog.w("Wavr", "Spotify setLiked failed for $spotifyId: ${err.message}")
                    LikeState.set(videoId, previous)
                    if (status == LikeStatus.LIKE) dropFromLikedLists(videoId, spotifyId)
                }
            }
            return
        }
        // Spotify-primary user tapped Like on a Radio / Autoplay / YouTube track
        // whose Spotify ID isn't cached yet: respond instantly, resolve on Spotify
        // in the background, and persist to Spotify Liked Songs.
        if (spotifyPrimaryMode) {
            val known = song ?: findKnownSong(videoId, null)
            val previous = likeStatusOf(videoId)
            if (previous == status) {
                if (status == LikeStatus.LIKE) spliceIntoLikedLists(known)
                return
            }
            LikeState.set(videoId, status)
            if (status == LikeStatus.LIKE) {
                spliceIntoLikedLists(known)
            } else {
                dropFromLikedLists(videoId, null)
            }
            if (known != null) {
                viewModelScope.launch {
                    val query = listOf(known.title, known.artist)
                        .filter { it.isNotBlank() }
                        .joinToString(" ")
                    val resolvedId = runCatching {
                        SpotifyCatalog.search(query, limit = 5).tracks.firstOrNull { candidate ->
                            candidate.title.equals(known.title, ignoreCase = true) ||
                                candidate.title.contains(known.title, ignoreCase = true) ||
                                known.title.contains(candidate.title, ignoreCase = true)
                        }?.id ?: SpotifyCatalog.search(query, limit = 1).tracks.firstOrNull()?.id
                    }.onFailure { err ->
                        TrackLog.w("Wavr", "Spotify lookup for Like failed ($query): ${err.message}")
                    }.getOrNull()
                    if (!resolvedId.isNullOrBlank()) {
                        spotifyIdByVideoId[videoId] = resolvedId
                        runCatching {
                            SpotifyCatalog.setLiked(resolvedId, status == LikeStatus.LIKE)
                        }.onSuccess {
                            libraryStale = true
                            if (status == LikeStatus.LIKE) {
                                spliceIntoLikedLists(known.copy(spotifyId = resolvedId))
                            } else {
                                dropFromLikedLists(videoId, resolvedId)
                            }
                        }.onFailure { err ->
                            TrackLog.w("Wavr", "Spotify setLiked failed for resolved $resolvedId: ${err.message}")
                            LikeState.set(videoId, previous)
                            if (status == LikeStatus.LIKE) dropFromLikedLists(videoId, resolvedId)
                        }
                    }
                }
            }
            return
        }
        if (!requireSignIn()) return
        val previous = likeStatusOf(videoId)
        if (previous == status) {
            if (status == LikeStatus.LIKE) {
                spliceIntoLikedLists(song ?: findKnownSong(videoId, null))
            }
            return
        }
        LikeState.set(videoId, status)
        if (status == LikeStatus.LIKE) {
            spliceIntoLikedLists(song ?: findKnownSong(videoId, null))
        }
        viewModelScope.launch {
            YtMusicRepository.rate(videoId, status).fold(
                onSuccess = {
                    // Liked Music is now out of date either way.
                    libraryStale = true
                    if (status != LikeStatus.LIKE) dropFromLikedLists(videoId)
                    // Clearing the heart means forgetting the song, not
                    // demoting it — see [forgetFromLibrary].
                    val unliked = previous == LikeStatus.LIKE &&
                        status == LikeStatus.INDIFFERENT
                    if (unliked) forgetFromLibrary(videoId)
                },
                onFailure = {
                    LikeState.set(videoId, previous)
                    if (status == LikeStatus.LIKE) dropFromLikedLists(videoId)
                },
            )
        }
    }

    /**
     * Takes an un-liked track out of the library as well, and reports whether
     * it did.
     *
     * Liking and saving are two independent flags on YouTube's side, and
     * clearing only the first leaves the song saved — still feeding the
     * Library tab's Artists shelf, still in the library feeds, with nowhere
     * left in this app to reach it and finish the job. Clearing the heart
     * reads as "forget this song", so it clears both.
     *
     * The token is fetched here rather than taken from [songMenu] because the
     * heart in the player never opens a menu, so there is often nothing
     * cached to take. One extra request, on an action nobody performs in bulk.
     * A song that was never saved has no removal token and this is a no-op.
     */
    private suspend fun forgetFromLibrary(videoId: String): Boolean {
        val menu = YtMusicRepository.songMenu(videoId).getOrNull() ?: return false
        val token = menu.removeFromLibraryToken?.takeIf { menu.inLibrary } ?: return false
        if (YtMusicRepository.setLibraryStatus(token).isFailure) return false
        // The menu may be the one on screen; don't leave it offering a
        // removal that has already happened.
        _songMenu.value = _songMenu.value?.copy(inLibrary = false)
        return true
    }

    /**
     * Takes an un-liked track out of the lists that exist *because* it was
     * liked — the Library tab's Liked Music section, and the Liked Music page
     * itself if it happens to be open.
     *
     * Marking the library stale isn't enough on its own: that only acts when
     * the tab is next opened, and un-liking is nearly always done from inside
     * one of these two lists, looking straight at the row. Leaving it there
     * reads as the tap not having worked — the menu says "Like" again while
     * the song sits in Liked Music.
     *
     * The mirror of [spliceIntoLikedLists]: a like goes in at the top at
     * once, an un-like comes out at once, and the next fetch reconciles
     * the order with the server's.
     */
    private fun dropFromLikedLists(videoId: String, spotifyId: String? = spotifyIdOf(videoId)) {
        sessionLikedSongs = sessionLikedSongs.filterNot {
            isSameTrack(it, videoId, spotifyId)
        }
        val library = (_library.value as? UiState.Success)?.data
        if (library != null && library.likedSongs.any { isSameTrack(it, videoId, spotifyId) }) {
            _library.value = UiState.Success(
                library.copy(
                    likedSongs = library.likedSongs.filterNot {
                        isSameTrack(it, videoId, spotifyId)
                    },
                ),
            )
        }
        _detailStack.value = _detailStack.value.map { page ->
            val songs = (page.songs as? UiState.Success)?.data
            val likedPage = page.browseId == SPOTIFY_PAGE_PREFIX + SpotifyLibrary.LIKED_ID ||
                page.browseId == YtMusicRepository.LIKED_MUSIC
            if (!likedPage || songs == null) {
                page
            } else {
                page.copy(
                    songs = UiState.Success(
                        songs.filterNot { isSameTrack(it, videoId, spotifyId) },
                    ),
                )
            }
        }
    }

    /** The heart: liked becomes neutral, anything else becomes liked. */
    fun toggleLike(videoId: String) = setLike(
        videoId,
        if (likeStatusOf(videoId) == LikeStatus.LIKE) LikeStatus.INDIFFERENT else LikeStatus.LIKE,
    )

    /** As [toggleLike], carrying the row so Liked Songs can show it at once. */
    fun toggleLike(song: Song) {
        registerSpotifyId(song)
        setLike(
            song.videoId,
            if (likeStatusOf(song.videoId) == LikeStatus.LIKE) {
                LikeStatus.INDIFFERENT
            } else {
                LikeStatus.LIKE
            },
            song,
        )
    }

    /** As [toggleLike], for the thumb-down. */
    fun toggleDislike(videoId: String): LikeStatus? {
        if (!spotifyPrimary() && !requireSignIn()) return null
        val previous = likeStatusOf(videoId)
        setLike(
            videoId,
            if (previous == LikeStatus.DISLIKE) {
                LikeStatus.INDIFFERENT
            } else {
                LikeStatus.DISLIKE
            },
        )
        return previous
    }

    /**
     * Saves the album or playlist [browseId] to the library, or takes it out.
     *
     * Written to the screen first and rolled back if YouTube refuses, for the
     * same reason [setLike] is: it is one tap on a page the user is looking at,
     * and a control that waits on a round trip before it changes reads as a tap
     * that missed.
     *
     * A page with no [DetailPage.library] is one YouTube never offered to save
     * — a local page, an auto-playlist, a generated mix — and the UI has no
     * control on it to have been tapped, so this is a no-op rather than a guess.
     */
    fun toggleLibrary(browseId: String) {
        if (!requireSignIn()) return
        val current = _detailStack.value.firstOrNull { it.browseId == browseId }?.library ?: return
        val target = !current.saved
        setSavedOnPage(browseId, target)
        viewModelScope.launch {
            if (YtMusicRepository.setSaved(current.playlistId, target).isSuccess) {
                // The Library tab's Albums/Playlists shelf is now out of date.
                libraryStale = true
            } else {
                setSavedOnPage(browseId, current.saved)
            }
        }
    }

    /**
     * Subscribes to the artist page [browseId]'s channel, or unsubscribes.
     *
     * The release equivalent is [toggleLibrary], and this behaves the same way:
     * optimistic, rolled back on refusal, and a no-op on a page whose header
     * never offered a subscribe button — a signed-out response among them.
     */
    fun toggleSubscription(browseId: String) {
        if (!requireSignIn()) return
        // Artist headers sometimes omit the subscribe button (signed-out shape,
        // header drift) even though the page is a real channel: for a UC…
        // browse id the channel id is the browse id itself, so Follow can
        // still work instead of silently doing nothing.
        val current = _detailStack.value
            .firstOrNull { it.browseId == browseId }?.subscription
            ?: browseId.takeIf { it.startsWith("UC") }
                ?.let { SubscriptionState(channelId = it, subscribed = false) }
            ?: return
        val target = !current.subscribed
        setSubscribedOnPage(browseId, target)
        viewModelScope.launch {
            if (YtMusicRepository.setSubscribed(current.channelId, target).isSuccess) {
                // The Library tab's Subscriptions shelf is now out of date.
                libraryStale = true
            } else {
                setSubscribedOnPage(browseId, current.subscribed)
            }
        }
    }

    /** As [setSavedOnPage], for the artist header's subscribe button. */
    private fun setSubscribedOnPage(browseId: String, subscribed: Boolean) {
        _detailStack.value = _detailStack.value.map { page ->
            val subscription = page.subscription
            if (page.browseId != browseId) {
                page
            } else if (subscription == null) {
                // Header never stated a subscription; record the optimistic
                // state so the Follow pill flips (and rolls back) visibly.
                if (browseId.startsWith("UC")) {
                    page.copy(
                        subscription = SubscriptionState(
                            channelId = browseId,
                            subscribed = subscribed,
                        ),
                    )
                } else {
                    page
                }
            } else {
                page.copy(subscription = subscription.copy(subscribed = subscribed))
            }
        }
    }

    /**
     * Restates whether a page is saved. By id rather than by index: the user may
     * have pushed or popped pages while the write was in flight.
     */
    private fun setSavedOnPage(browseId: String, saved: Boolean) {
        _detailStack.value = _detailStack.value.map { page ->
            val library = page.library
            if (page.browseId != browseId || library == null) {
                page
            } else {
                page.copy(library = library.copy(saved = saved))
            }
        }
    }

    /**
     * The open track menu's account state, or null while it is still being
     * fetched. Only one menu can be open at a time, so one slot is enough.
     */
    private val _songMenu = MutableStateFlow<SongMenu?>(null)
    val songMenu: StateFlow<SongMenu?> = _songMenu.asStateFlow()

    private var songMenuJob: Job? = null

    /** In-flight liked-library continuation sync — see [syncLikedMusic]. */
    private var likedSyncJob: Job? = null

    /**
     * Loads the account state behind an opening track menu — the library
     * tokens, and any rating the response happens to state.
     *
     * The rating is only ever taken when it *adds* something: a LIKE or a
     * DISLIKE the library couldn't have told us, such as a disliked track or
     * one liked past the tenth page of Liked Music. An INDIFFERENT is
     * discarded.
     *
     * That asymmetry is not fussiness. This lookup reads a watch queue, and a
     * watch queue routinely renders a liked track with no rating on it at all;
     * believing that silence downgraded songs sitting in Liked Music to
     * "not liked" a beat after their menu opened — the label changing under
     * the user, with no request sent and nothing removed.
     */
    fun loadSongMenu(videoId: String?) {
        songMenuJob?.cancel()
        _songMenu.value = null
        if (videoId == null || !_signedIn.value) return
        songMenuJob = viewModelScope.launch {
            val menu = YtMusicRepository.songMenu(videoId).getOrNull() ?: return@launch
            _songMenu.value = menu
            LikeState.rememberStated(videoId, menu.likeStatus)
        }
    }

    /** The account's own playlists, for the picker and the library tab. */
    private val _playlists = MutableStateFlow<List<UserPlaylist>>(emptyList())
    val playlists: StateFlow<List<UserPlaylist>> = _playlists.asStateFlow()

    private val _playlistsLoading = MutableStateFlow(false)
    val playlistsLoading: StateFlow<Boolean> = _playlistsLoading.asStateFlow()

    /** Re-fetched rather than cached for the session: playlists are edited here. */
    fun loadPlaylists() {
        if (_playlistsLoading.value) return
        if (spotifyPrimary()) {
            if (SpotifyLibrary.rateLimitRemainingMs() > 0L) return
            _playlistsLoading.value = true
            val generation = sessionGeneration
            viewModelScope.launch {
                runCatching { SpotifyLibrary.playlists() }
                    .onSuccess { list ->
                        if (generation != sessionGeneration) return@onSuccess
                        _playlists.value = list
                            .filterNot { it.id == SpotifyLibrary.LIKED_ID }
                            .map { playlist ->
                                UserPlaylist(
                                    playlistId = "spotify:" + playlist.id,
                                    title = playlist.name,
                                    subtitle = playlist.owner.orEmpty(),
                                    thumbnailUrl = playlist.imageUrl,
                                )
                            }
                    }
                _playlistsLoading.value = false
            }
            return
        }
        if (!_signedIn.value) return
        val identity = listenerKey()
        _playlistsLoading.value = true
        viewModelScope.launch {
            YtMusicRepository.userPlaylists().onSuccess { if (identity == listenerKey()) _playlists.value = it }
            if (identity == listenerKey()) _playlistsLoading.value = false
        }
    }

    /**
     * The library feed's Playlists shelf, rewritten by [edit].
     *
     * Every playlist edit has to do this by hand, because the library tab reads
     * `_library` and nothing else — [playlists] is the picker's list, not the
     * tab's — so a rename that only updated that list left the card on screen
     * still bearing the old name.
     *
     * Re-fetching instead is what this replaces, and it did not work: YouTube's
     * `FEmusic_liked_playlists` is eventually consistent, and a fetch fired the
     * moment an edit returns reliably answers with the state from *before* it.
     * So the edit was applied, the feed denied it, and the denial is what
     * reached the screen — the bug this exists to fix. The re-fetch still
     * happens, via [libraryStale], once the tab is next opened and the feed has
     * caught up.
     *
     * A shelf that isn't there yet is created by [edit] returning rows for it
     * (a first playlist has no shelf to add to), and one left empty is dropped —
     * see [LibraryScreen], which draws the create tile with or without a shelf.
     */
    private fun editPlaylistShelf(edit: (List<ShelfItem>) -> List<ShelfItem>) {
        val page = (_library.value as? UiState.Success)?.data ?: return
        val existing = page.shelves.firstOrNull { it.title == YtMusicRepository.PLAYLISTS_SHELF }
        val items = edit(existing?.items.orEmpty())
        if (items == existing?.items) return
        val shelves = when {
            existing == null && items.isEmpty() -> return
            // No shelf yet: this is the account's first playlist, so the feed
            // has never had one to send. Leads the page, as the feed orders it.
            existing == null ->
                listOf(HomeShelf(YtMusicRepository.PLAYLISTS_SHELF, items)) + page.shelves
            // Emptied by deleting the last playlist. Dropped rather than left as
            // a heading over nothing; the create tile is drawn either way.
            items.isEmpty() -> page.shelves.filterNot { it === existing }
            else -> page.shelves.map { if (it === existing) existing.copy(items = items) else it }
        }
        _library.value = UiState.Success(page.copy(shelves = shelves))
    }

    /**
     * Restates a playlist's name everywhere it is currently drawn: its card in
     * the library, the picker's list, and its own open page — header and top
     * bar both, which read [DetailPage.title].
     */
    private fun setPlaylistTitle(playlist: UserPlaylist, title: String) {
        _playlists.value = _playlists.value.map {
            if (it.playlistId == playlist.playlistId) it.copy(title = title) else it
        }
        editPlaylistShelf { items ->
            items.map { if (it.browseId == playlist.browseId) it.copy(title = title) else it }
        }
        _detailStack.value = _detailStack.value.map {
            if (it.browseId == playlist.browseId) it.copy(title = title) else it
        }
    }

    /**
     * Adds [song] to every playlist in [playlists] — the picker's ticked rows —
     * and reports how each went, once, when they all have.
     *
     * Not optimistic, unlike a rating: the picker closes on the tap and there is
     * nothing left of it to update, and a playlist that shows a track it turned
     * out not to have taken is worse than one that shows it a moment late. The
     * playlist's own page is the exception — see [addOne].
     *
     * YouTube itself has no objection to a duplicate row, so whether the track
     * is already there is checked here, against the playlist's open page or a
     * fresh fetch of it, and a real duplicate is never sent.
     *
     * One at a time rather than all at once: each check reads the playlist it
     * is about, and a burst of parallel edits is exactly what YouTube answers
     * with a rate limit. The duplicate check is per playlist, so a track
     * already in one of them is skipped there and still added to the rest.
     */
    fun addToPlaylists(
        playlists: List<UserPlaylist>,
        song: Song,
        onResult: (added: Int, alreadyThere: Int, failed: Int) -> Unit = { _, _, _ -> },
    ) {
        if (playlists.isEmpty()) return
        if (!spotifyPrimary() && !requireSignIn()) return
        viewModelScope.launch {
            val outcomes = playlists.map { addOne(it, song) }
            onResult(
                outcomes.count { it == AddOutcome.ADDED },
                outcomes.count { it == AddOutcome.ALREADY_THERE },
                outcomes.count { it == AddOutcome.FAILED },
            )
        }
    }

    /** Adds every distinct song in [songs] to each selected playlist, serially. */
    fun addSongsToPlaylists(
        playlists: List<UserPlaylist>,
        songs: List<Song>,
        onResult: (added: Int, alreadyThere: Int, failed: Int) -> Unit = { _, _, _ -> },
    ) {
        if (songs.isEmpty()) return onResult(0, 0, 0)
        // Answered either way: the queue's picker waits on this to close.
        if (playlists.isEmpty()) return onResult(0, 0, songs.size)
        if (!spotifyPrimary() && !requireSignIn()) return onResult(0, 0, songs.size)
        if (spotifyPrimary()) {
            viewModelScope.launch {
                var added = 0
                var failed = 0
                for (playlist in playlists) {
                    for (song in songs.distinctBy { it.videoId }) {
                        when (addOne(playlist, song)) {
                            AddOutcome.ADDED, AddOutcome.ALREADY_THERE -> added++
                            AddOutcome.FAILED -> failed++
                        }
                    }
                }
                onResult(added, 0, failed)
            }
            return
        }
        viewModelScope.launch {
            var addedCount = 0
            var alreadyThereCount = 0
            var failedCount = 0
            val uniqueSongs = songs.distinctBy { it.videoId }
            playlists.forEach { playlist ->
                val openSongs = (_detailStack.value.firstOrNull { it.browseId == playlist.browseId }
                    ?.songs as? UiState.Success)?.data
                val known = openSongs ?: YtMusicRepository.allSongs(playlist.browseId).getOrNull()
                val knownIds = known?.mapTo(HashSet()) { it.videoId }
                val missing = uniqueSongs.filterNot { it.videoId in knownIds.orEmpty() }
                alreadyThereCount += uniqueSongs.size - missing.size
                missing.chunked(50).forEach { chunk ->
                    YtMusicRepository.addToPlaylist(playlist.playlistId, chunk.map { it.videoId }).fold(
                        onSuccess = { returned ->
                            libraryStale = true
                            addedCount += chunk.size
                            chunk.forEach { song ->
                                appendToOpenPlaylist(playlist.browseId, song, returned[song.videoId])
                            }
                        },
                        onFailure = { failedCount += chunk.size },
                    )
                }
            }
            onResult(addedCount, alreadyThereCount, failedCount)
        }
    }

    private enum class AddOutcome { ADDED, ALREADY_THERE, FAILED }

    private suspend fun addOne(playlist: UserPlaylist, song: Song): AddOutcome {
        if (playlist.playlistId.startsWith("spotify:")) {
            val playlistId = playlist.playlistId.removePrefix("spotify:")
            val trackId = song.spotifyId ?: spotifyIdOf(song.videoId)
                ?: runCatching {
                    SpotifyCatalog.search(
                        listOf(song.title, song.artist).filter { it.isNotBlank() }
                            .joinToString(" "),
                        limit = 5,
                    ).tracks.firstOrNull()?.id
                }.getOrNull()
                ?: return AddOutcome.FAILED
            return runCatching {
                SpotifyCatalog.addToPlaylist(playlistId, listOf(trackId))
            }.fold(
                onSuccess = {
                    libraryStale = true
                    AddOutcome.ADDED
                },
                onFailure = { AddOutcome.FAILED },
            )
        }
        val openSongs = (_detailStack.value.firstOrNull { it.browseId == playlist.browseId }
            ?.songs as? UiState.Success)?.data
        val known = openSongs
            ?: YtMusicRepository.allSongs(playlist.browseId).getOrNull()
        if (known?.any { it.videoId == song.videoId } == true) return AddOutcome.ALREADY_THERE
        return YtMusicRepository.addToPlaylist(playlist.playlistId, listOf(song.videoId)).fold(
            onSuccess = { added ->
                libraryStale = true
                // The playlist's page may be open behind the picker — it is
                // reachable from a row's own menu on it — so the track goes
                // into it for the same reason [addSuggestedSong] does.
                appendToOpenPlaylist(playlist.browseId, song, added[song.videoId])
                AddOutcome.ADDED
            },
            onFailure = { AddOutcome.FAILED },
        )
    }

    /**
     * Creates a playlist, seeded with [song] when the flow started from a
     * track's menu — one request, so it can't half-succeed into an empty
     * playlist the user has to add to again.
     */
    fun createPlaylist(title: String, privacy: PlaylistPrivacy, song: Song? = null) {
        val name = title.trim().ifBlank { text(R.string.new_playlist) }
        if (spotifyPrimary()) {
            viewModelScope.launch {
                runCatching {
                    val playlistId = SpotifyCatalog.createPlaylist(name)
                    val trackId = song?.let {
                        it.spotifyId ?: spotifyIdOf(it.videoId)
                    }
                    if (trackId != null) {
                        SpotifyCatalog.addToPlaylist(playlistId, listOf(trackId))
                    }
                    playlistId
                }.onSuccess { playlistId ->
                    libraryStale = true
                    _playlists.value = listOf(
                        UserPlaylist(
                            playlistId = "spotify:$playlistId",
                            title = name,
                            subtitle = if (song != null) "1 song" else "",
                            thumbnailUrl = song?.thumbnailUrl,
                        ),
                    ) + _playlists.value
                    editPlaylistShelf { items ->
                        listOf(
                            ShelfItem(
                                title = name,
                                subtitle = "",
                                thumbnailUrl = song?.thumbnailUrl,
                                videoId = null,
                                browseId = SPOTIFY_PAGE_PREFIX + playlistId,
                            ),
                        ) + items
                    }
                }
            }
            return
        }
        if (!requireSignIn()) return
        viewModelScope.launch {
            YtMusicRepository.createPlaylist(
                title = name,
                privacy = privacy,
                videoIds = listOfNotNull(song?.videoId),
            ).fold(
                onSuccess = { playlistId ->
                    publishCreatedPlaylist(
                        playlistId = playlistId,
                        title = name,
                        subtitle = if (song != null) "1 song" else "",
                        thumbnailUrl = song?.thumbnailUrl,
                    )
                },
                onFailure = {},
            )
        }
    }

    /** Account-only batch create; never falls back to a different destination. */
    fun createPlaylist(
        title: String,
        privacy: PlaylistPrivacy,
        songs: List<Song>,
        onResult: (added: Int, alreadyThere: Int, failed: Int) -> Unit,
    ) {
        if (songs.isEmpty()) {
            onResult(0, 0, 0)
            return
        }
        if (!requireSignIn()) {
            onResult(0, 0, songs.size)
            return
        }
        val name = title.trim().ifBlank { text(R.string.new_playlist) }
        val uniqueSongs = songs.distinctBy { it.videoId }
        viewModelScope.launch {
            val initial = uniqueSongs.take(50)
            val playlistId = YtMusicRepository.createPlaylist(
                title = name,
                privacy = privacy,
                videoIds = initial.map { it.videoId },
            ).getOrNull()
            if (playlistId == null) {
                onResult(0, 0, songs.size)
                return@launch
            }
            val accepted = initial.mapTo(HashSet()) { it.videoId }
            // Each later chunk has its own acknowledgement; a rejected chunk
            // cannot be counted merely because the initial create succeeded.
            uniqueSongs.drop(50).chunked(50).forEach { chunk ->
                if (YtMusicRepository.addToPlaylist(playlistId, chunk.map { it.videoId }).isSuccess) {
                    accepted.addAll(chunk.map { it.videoId })
                }
            }
            publishCreatedPlaylist(
                playlistId = playlistId,
                title = name,
                subtitle = getApplication<Application>().resources.getQuantityString(
                    R.plurals.song_count_plural, accepted.size, accepted.size,
                ),
                thumbnailUrl = uniqueSongs.firstOrNull { it.videoId in accepted }?.thumbnailUrl,
            )
            val counted = HashSet<String>()
            var added = 0
            var alreadyThere = 0
            var failed = 0
            songs.forEach { song ->
                when {
                    song.videoId !in accepted -> failed++
                    counted.add(song.videoId) -> added++
                    else -> alreadyThere++
                }
            }
            onResult(added, alreadyThere, failed)
        }
    }

    /** Publish only metadata established by an acknowledged account create. */
    private fun publishCreatedPlaylist(
        playlistId: String,
        title: String,
        subtitle: String,
        thumbnailUrl: String?,
    ) {
        // The account owns a playlist it has just created; no lookup needed.
        setPlaylistOwned("VL$playlistId", true)
        libraryStale = true
        val created = UserPlaylist(
            playlistId = playlistId,
            title = title,
            subtitle = subtitle,
            thumbnailUrl = thumbnailUrl,
        )
        _playlists.value = listOf(created) +
            _playlists.value.filterNot { it.playlistId == created.playlistId }
        editPlaylistShelf { items ->
            listOf(
                ShelfItem(
                    title = created.title,
                    subtitle = created.subtitle,
                    thumbnailUrl = created.thumbnailUrl,
                    videoId = null,
                    browseId = created.browseId,
                ),
            ) + items.filterNot { it.browseId == created.browseId }
        }
    }

    fun createPlaylistWithVideoIds(
        title: String,
        privacy: PlaylistPrivacy,
        videoIds: List<String>,
        songs: List<Song> = emptyList(),
        /** [savedLocally] is true when the playlist went to this device, not YouTube Music. */
        onResult: ((browseId: String?, title: String, savedLocally: Boolean) -> Unit)? = null,
    ) {
        val name = title.trim().ifBlank { text(R.string.new_playlist) }
        viewModelScope.launch {
            if (authStore.isSignedIn) {
                val initialBatch = videoIds.take(50)
                YtMusicRepository.createPlaylist(
                    title = name,
                    privacy = privacy,
                    videoIds = initialBatch,
                ).fold(
                    onSuccess = { playlistId ->
                        if (videoIds.size > 50) {
                            videoIds.drop(50).chunked(50).forEach { chunk ->
                                YtMusicRepository.addToPlaylist(playlistId, chunk)
                            }
                        }
                        setPlaylistOwned("VL$playlistId", true)
                        libraryStale = true
                        val created = UserPlaylist(
                            playlistId = playlistId,
                            title = name,
                            subtitle = "${videoIds.size} songs",
                            thumbnailUrl = null,
                        )
                        _playlists.value = listOf(created) +
                            _playlists.value.filterNot { it.playlistId == created.playlistId }
                        editPlaylistShelf { items ->
                            listOf(
                                ShelfItem(
                                    title = created.title,
                                    subtitle = created.subtitle,
                                    thumbnailUrl = created.thumbnailUrl,
                                    videoId = null,
                                    browseId = created.browseId,
                                ),
                            ) + items.filterNot { it.browseId == created.browseId }
                        }
                        onResult?.invoke(created.browseId, created.title, false)
                    },
                    onFailure = {
                        val local = com.music.wavr.data.spotify.LocalPlaylistStore.savePlaylist(name, songs)
                        onResult?.invoke(local.browseId, local.title, true)
                    },
                )
            } else {
                val local = com.music.wavr.data.spotify.LocalPlaylistStore.savePlaylist(name, songs)
                onResult?.invoke(local.browseId, local.title, true)
            }
        }
    }

    /**
     * Drops [song] from the playlist page it is being read on, and takes the
     * row out from under the reader rather than waiting for a re-fetch.
     */
    fun removeFromPlaylist(browseId: String, song: Song) {
        if (browseId.startsWith(SPOTIFY_PAGE_PREFIX)) {
            val trackId = song.spotifyId ?: spotifyIdOf(song.videoId) ?: return
            val playlistId = browseId.removePrefix(SPOTIFY_PAGE_PREFIX)
            viewModelScope.launch {
                runCatching { SpotifyCatalog.removeFromPlaylist(playlistId, trackId) }
                    .onSuccess {
                        libraryStale = true
                        _detailStack.value = _detailStack.value.map { page ->
                            val songs = (page.songs as? UiState.Success)?.data
                            if (page.browseId != browseId || songs == null) {
                                page
                            } else {
                                page.copy(
                                    songs = UiState.Success(
                                        songs.filterNot { it.videoId == song.videoId },
                                    ),
                                )
                            }
                        }
                    }
            }
            return
        }
        val setVideoId = song.setVideoId ?: return
        if (!requireSignIn()) return
        val playlistId = browseId.removePrefix("VL")
        viewModelScope.launch {
            YtMusicRepository.removeFromPlaylist(
                playlistId,
                listOf(setVideoId to song.videoId),
            ).fold(
                onSuccess = {
                    libraryStale = true
                    _detailStack.value = _detailStack.value.map { page ->
                        val songs = (page.songs as? UiState.Success)?.data
                        if (page.browseId != browseId || songs == null) {
                            page
                        } else {
                            page.copy(
                                songs = UiState.Success(
                                    songs.filterNot { it.setVideoId == setVideoId },
                                ),
                            )
                        }
                    }
                },
                onFailure = {},
            )
        }
    }

    /**
     * Adds one of [DetailPage.suggestedSongs] to the playlist it was suggested
     * for: out of that section, and into the track list above it.
     *
     * Both halves, because either alone is a worse answer than doing nothing.
     * Only removing it — which is what this used to do — reads as the track
     * having been discarded rather than added: it leaves the Suggested list and
     * turns up nowhere, and the playlist it was added to looks unchanged until
     * the page is closed and reopened. Only adding it would leave YouTube still
     * suggesting a track that is now in the playlist.
     *
     * The row goes in complete, per-entry id included, because
     * [YtMusicRepository.addToPlaylist] reports the one it was just filed
     * under — so "Remove from this playlist" works on it immediately rather
     * than after a re-fetch. A response that named no id still adds the row;
     * it just can't offer to take it back out yet.
     */
    fun addSuggestedSong(browseId: String, song: Song) {
        if (!requireSignIn()) return
        val playlistId = browseId.removePrefix("VL")
        viewModelScope.launch {
            YtMusicRepository.addToPlaylist(playlistId, listOf(song.videoId)).fold(
                onSuccess = { added ->
                    libraryStale = true
                    _detailStack.value = _detailStack.value.map { page ->
                        if (page.browseId != browseId) {
                            page
                        } else {
                            page.copy(
                                suggestedSongs = page.suggestedSongs
                                    .filterNot { it.videoId == song.videoId },
                            )
                        }
                    }
                    appendToOpenPlaylist(browseId, song, added[song.videoId])
                },
                onFailure = {},
            )
        }
    }

    /**
     * Puts [song] at the end of the playlist page at [browseId], if that page
     * is open — where YouTube itself puts it, so the order survives the next
     * fetch.
     *
     * An empty playlist counts as open: it renders as an empty-state message, and the
     * first track added to one has to replace that message rather than be
     * dropped for want of a list to join. Only that message, though — any other
     * error is a page that failed to load, whose real contents are unknown, and
     * answering it with a one-track listing would be a playlist invented out of
     * a network failure. A page still loading is left alone too: the fetch in
     * flight is newer than this and will land with the addition already in it.
     */
    private fun appendToOpenPlaylist(browseId: String, song: Song, setVideoId: String?) {
        val added = song.copy(setVideoId = setVideoId)
        _detailStack.value = _detailStack.value.map { page ->
            if (page.browseId != browseId) return@map page
            val songs = when (val state = page.songs) {
                is UiState.Success -> state.data
                is UiState.Error -> if (state.message == text(R.string.no_tracks_here)) emptyList() else return@map page
                UiState.Loading -> return@map page
            }
            // Already there — a track added twice is two real entries on
            // YouTube's side, but a duplicate row from a double tap is not
            // something the user asked for.
            if (songs.any { it.videoId == song.videoId }) return@map page
            page.copy(
                songs = UiState.Success(
                    songs + added.copy(
                        thumbnailUrl = added.thumbnailUrl ?: page.thumbnailUrl,
                    ),
                ),
            )
        }
    }

    /**
     * Renames a playlist, and says so everywhere it is named — see
     * [setPlaylistTitle]. Renaming is nearly always done from the playlist's
     * own page or its card, so there is always something on screen still
     * showing the old name.
     */
    fun renamePlaylist(playlist: UserPlaylist, title: String) {
        if (!requireSignIn()) return
        val name = title.trim()
        if (name.isBlank() || name == playlist.title) return
        viewModelScope.launch {
            YtMusicRepository.renamePlaylist(playlist.playlistId, name).fold(
                onSuccess = {
                    setPlaylistTitle(playlist, name)
                    libraryStale = true
                },
                onFailure = {},
            )
        }
    }

    /**
     * The playlist's entries as they stand on YouTube, for the reorder page —
     * see [YtMusicRepository.playlistEntries] for why not the open page's list.
     */
    fun loadPlaylistEntries(playlist: UserPlaylist, onResult: (Result<List<Song>>) -> Unit) {
        if (!requireSignIn()) return onResult(Result.failure(IllegalStateException("signed out")))
        viewModelScope.launch {
            onResult(YtMusicRepository.playlistEntries(playlist.browseId))
        }
    }

    /**
     * Saves a new running order for [playlist], sent as the fewest moves that
     * get from [original] to [reordered], and puts the open page — if this
     * playlist's is — into that order straight away rather than after a
     * re-fetch the feed may answer with the old order.
     */
    fun reorderPlaylist(
        playlist: UserPlaylist,
        original: List<Song>,
        reordered: List<Song>,
        onResult: (Boolean) -> Unit = {},
    ) {
        if (!requireSignIn()) return onResult(false)
        viewModelScope.launch {
            YtMusicRepository.reorderPlaylist(
                playlist.playlistId,
                current = original.mapNotNull { it.setVideoId },
                target = reordered.mapNotNull { it.setVideoId },
            ).fold(
                onSuccess = {
                    libraryStale = true
                    _detailStack.value = _detailStack.value.map { page ->
                        if (page.browseId != playlist.browseId || page.songs !is UiState.Success) {
                            page
                        } else {
                            page.copy(songs = UiState.Success(reordered.withArtwork(page.thumbnailUrl)))
                        }
                    }
                    onResult(true)
                },
                onFailure = { onResult(false) },
            )
        }
    }

    fun deletePlaylist(playlist: UserPlaylist) {
        if (!requireSignIn()) return
        viewModelScope.launch {
            YtMusicRepository.deletePlaylist(playlist.playlistId).fold(
                onSuccess = {
                    _playlists.value = _playlists.value
                        .filterNot { it.playlistId == playlist.playlistId }
                    // The card in the library tab, which is the surface the
                    // deletion was almost certainly ordered from — and which the
                    // re-fetch that used to stand in for this left in place; see
                    // [editPlaylistShelf].
                    editPlaylistShelf { items ->
                        items.filterNot { it.browseId == playlist.browseId }
                    }
                    // Its page may be the one open; a deleted playlist has
                    // nothing left to show.
                    _detailStack.value = _detailStack.value
                        .filterNot { it.browseId == playlist.browseId }
                    navigator.onDetailStackShrunk(_detailStack.value.size)
                    libraryStale = true
                },
                onFailure = {},
            )
        }
    }

    /**
     * Whether [browseId] is a playlist this account can be asked to edit.
     *
     * Only ever yes for a playlist [playlistOwned] has confirmed the account
     * made. "In this account's library" is not the same thing and cannot stand
     * in for it: `FEmusic_liked_playlists` lists a playlist saved from someone
     * else in exactly the shape it lists one this account created, so a lookup
     * in [playlists] alone called a stranger's playlist editable and the menus
     * offered Rename and Delete on it — neither of which YouTube would have
     * honoured.
     *
     * Strict rather than permissive-until-proven, so that every surface gives
     * the same answer for the same playlist. The permissive version was right on
     * a playlist's own page — where the page load supplies the answer — and
     * wrong on a card until that page had been opened once, which is a menu that
     * changes its mind about what a playlist is depending on where it is held.
     */
    fun editablePlaylist(browseId: String?): UserPlaylist? {
        if (browseId == null || _playlistOwned.value[browseId] != true) return null
        return _playlists.value.firstOrNull { it.browseId == browseId }
    }

    /**
     * Which playlists in this account's library the account actually made, by
     * browse id — see
     * [com.music.wavr.data.innertube.InnertubeParser.parsePlaylistOwned].
     * An id absent from the map is one nothing has asked about yet, which is not
     * the same as a no.
     *
     * Observable, because the answer routinely arrives after whatever wanted it
     * is already on screen: a card's menu opens with nothing fetched, and the
     * rows that depend on this appear as [resolvePlaylistOwnership] answers.
     */
    private val _playlistOwned = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val playlistOwned: StateFlow<Map<String, Boolean>> = _playlistOwned.asStateFlow()

    /**
     * Finds out who made the playlist at [browseId], if it isn't already known.
     *
     * Only the playlist's own page states this, so a surface that has no page —
     * a card in the library, a search result — has to ask for one. Which is why
     * this is on demand rather than swept up front: the alternative is a request
     * per playlist every time the library loads, for a question most of them
     * will never be asked.
     *
     * Silent about anything that isn't a playlist in this account's library.
     * Nothing else can be renamed or deleted whatever the answer, so asking
     * would be a request spent to rule out what was never on offer.
     */
    fun resolvePlaylistOwnership(browseId: String?) {
        if (!_signedIn.value || browseId == null) return
        if (browseId in _playlistOwned.value || browseId in ownershipInFlight) return
        if (_playlists.value.none { it.browseId == browseId }) return
        ownershipInFlight += browseId
        viewModelScope.launch {
            YtMusicRepository.playlistOwned(browseId).onSuccess { owned ->
                if (owned != null) setPlaylistOwned(browseId, owned)
            }
            // Released either way. A failed lookup that stayed marked would
            // never be retried, leaving Rename off the user's own playlist for
            // the rest of the session over one dropped request.
            ownershipInFlight -= browseId
        }
    }

    /** Guards against a second lookup while the first is still out. */
    private val ownershipInFlight = mutableSetOf<String>()

    private fun setPlaylistOwned(browseId: String, owned: Boolean) {
        _playlistOwned.value = _playlistOwned.value + (browseId to owned)
    }


    /**
     * Guards every account write. All of them are signed-in-only, and the UI
     * hides them for guests — this is the backstop for a session that expired
     * between the menu opening and the tap.
     */
    private fun requireSignIn(): Boolean = _signedIn.value

    /**
     * Whether the library needs re-fetching. Set by every write above and
     * acted on when the tab is next opened, for the same reason [homeStale]
     * exists: rearranging a page under whoever is reading it is worse than
     * showing it a moment out of date.
     */
    private var libraryStale = false

    /** Call when the library tab becomes visible. */
    fun onLibraryShown() {
        loadPlaylists()
        if (!libraryStale) return
        libraryStale = false
        if (_library.value is UiState.Success) refresh(Feed.LIBRARY)
    }

    init {
        // Lyrics found once must survive replay and restart: point the
        // repository's persistent per-provider cache at app storage
        // before any track asks it for words.
        LyricsRepository.installCacheDir(
            File(getApplication<Application>().filesDir, "lyrics-cache"),
        )
        startSearchPipeline()
        startSpotifyTypeaheadPipeline()
        // The feed this device last drew goes up before any request leaves. A
        // warm start shows shelves, not skeletons, and the refresh below swaps
        // them in place - the same shape as Spotishit's seeded state.
        HomeFeedStore.load(AppSettings.spotifySpdcToken.value).takeIf { it.isNotEmpty() }?.let { cached ->
            if (_home.value !is UiState.Success) _home.value = UiState.Success(cached)
        }
        // A brand-new install has no catalogue to display behind the sign-in sheet.
        // Wait for Skip or Continue, including when the token changes during onboarding.
        viewModelScope.launch {
            AppSettings.onboardingComplete.first { it }
            loadHome()
        }
        // Profile photo+name now, not behind the 4s library delay below:
        // seeded from disk first, refreshed by this one shared read.
        viewModelScope.launch {
            AppSettings.onboardingComplete.first { it }
            homeRequest?.join()
            SpotifyProfile.ensureLoaded()
        }
        // Library/playlists wait behind Home (1.11.67): firing them with
        // Home's dozen shelves at launch tripped Spotify's 429 gate and
        // the whole app sat busy for the 30-40s cooldown, bottom bar
        // included. Home first; the rest follows once it has had the
        // wire to itself. Cached lists cover the gap on screen.
        viewModelScope.launch {
            AppSettings.onboardingComplete.first { it }
            delay(4_000L)
            homeRequest?.join()
            if (_signedIn.value) {
                loadLibrary()
                loadAccount()
                if (!spotifyPrimary()) loadPlaylists()
            } else if (spotifyPrimary()) {
                loadLibrary()
                if (!spotifyPrimary()) loadPlaylists()
            }
        }
        viewModelScope.launch {
            // Connecting/disconnecting Spotify, or flipping the primary
            // toggle, re-reads the catalogue tabs from the new source.
            var session = AppSettings.spotifySpdcToken.value
            combine(
                AppSettings.spotifySpdcToken,
                AppSettings.spotifyPrimaryCatalog,
            ) { token, primary -> token to primary }
                .drop(1)
                .collect { (token, _) ->
                    if (token != session) {
                        session = token
                        listenerSince = HomeFeedStore.sessionStart(token)
                        remoteHistory = emptyList()
                        sessionGeneration++
                        pageSnapshots.clear()
                        artistPages.clear()
                        pageRecovery?.cancel()
                        lastManualHomeRefresh = -60_000L
                        homeRetry?.cancel()
                        homeLoadGeneration.incrementAndGet()
                        homeRequest?.cancel()
                        likesRequest?.cancel()
                        likesRequest = null
                        libraryFetch?.cancel()
                        libraryRetry?.cancel()
                        libraryLastSuccess = 0L
                        sessionLikedSongs = emptyList()
                        _playlists.value = emptyList()
                        _library.value = UiState.Loading
                        val cached = HomeFeedStore.load(token)
                        _home.value = if (cached.isEmpty()) UiState.Loading else UiState.Success(cached)
                        SpotifyCatalog.retireFeed()
                    }
                    if (!AppSettings.onboardingComplete.value) return@collect
                    loadHome()
                    val generation = sessionGeneration
                    viewModelScope.launch {
                        homeRequest?.join()
                        if (generation == sessionGeneration) {
                            loadLibrary()
                            if (!spotifyPrimary()) loadPlaylists()
                        }
                    }
                }
        }
        // Resume or roll back an account switch that died mid-flight.
        recoverPendingAccountTransition()
        viewModelScope.launch {
            // drop(1): the current value is just the count so far, not a play.
            ListeningStats.recentRevision.collect { if (spotifyPrimary()) refreshHomeRecents() }
        }
        viewModelScope.launch {
            BoundedContextRequests.snapshot.collect { snapshot ->
                snapshot?.let(::applyBoundedContextSnapshot)
            }
        }
        viewModelScope.launch {
            AppSettings.filterNonMusicAudio.drop(1).collect {
                if (_detailStack.value.any { page -> page.browseId == "local:all" }) {
                    reloadLocalDetail("local:all")
                }
            }
        }
        viewModelScope.launch {
            // Emptied from Settings while the folder sits open underneath.
            AudioCache.contentsChanged.drop(1).collect {
                if (_detailStack.value.any { page -> page.browseId == CACHE_FOLDER_BROWSE_ID }) {
                    reloadLocalDetail(CACHE_FOLDER_BROWSE_ID)
                }
            }
        }
        viewModelScope.launch {
            AppSettings.webdavUrl.drop(1).collect {
                reloadRemoteDetail(com.music.wavr.data.webdav.WebDavConfig.BROWSE_ID)
            }
        }
        viewModelScope.launch {
            combine(
                AppSettings.smbHost,
                AppSettings.smbShare,
                AppSettings.smbBasePath,
                AppSettings.smbUsername,
                AppSettings.smbPassword,
            ) { fields -> fields.toList() }
                .drop(1)
                .debounce(300)
                .collect { reloadRemoteDetail(com.music.wavr.data.smb.SmbConfig.BROWSE_ID) }
        }
        viewModelScope.launch {
            // A leftover APK only means "Install Now" for the session that
            // downloaded it — see AppUpdateChecker.clearCache.
            AppUpdateChecker.clearCache(getApplication())
            if (AppSettings.inAppUpdatesEnabled.value) AppUpdateChecker.check(context = getApplication())
        }
    }

    /**
     * Whether a play has been registered since the home feed was last fetched.
     *
     * The feed leads with listening history, so it's out of date the moment a
     * track starts — but re-fetching there would rearrange the page under
     * whoever is reading it, and the tab is usually in the background anyway.
     * It's re-fetched when the tab is next opened instead.
     */
    private var homeStale = false

    /** Call when the home tab becomes visible. */
    fun onHomeShown() {
        if (!homeStale) return
        homeStale = false
        // A first load already in flight will pick the new play up by itself.
        refreshHomeRecents()
    }

    /**
     * Re-fetches only the Recents shelf, swapping it in place. The rest of
     * Home stays exactly as it was, so a shelf someone was eyeing doesn't
     * vanish because a track started playing.
     */
    private fun refreshHomeRecents() {
        if (spotifyPrimary()) {
            // A play only invalidates Recents. Keep the other shelves warm.
            val generation = homeLoadGeneration.get()
            viewModelScope.launch {
                val recent = localRecents()
                if (generation == homeLoadGeneration.get() && recent.isNotEmpty()) {
                    val before = (_home.value as? UiState.Success)?.data.orEmpty()
                    val old = before.firstOrNull { it.title == "Recently played" }?.items.orEmpty()
                    _home.value = UiState.Success(listOf(HomeShelf("Recently played",
                        uniqueHistory(recent + old))) +
                        before.filterNot { it.title == "Recently played" })
                }
            }
            return
        }
        if (!_signedIn.value) return
        val identity = listenerKey()
        val generation = homeLoadGeneration.get()
        viewModelScope.launch {
            YtMusicRepository.homeRecentlyPlayed().onSuccess { shelf ->
                // A full load that started meanwhile fetches Recents itself.
                if (!isCurrentHomeLoad(identity, generation)) return@onSuccess
                shelf?.let { publishHomeShelves(listOf(it), prepend = true) }
            }
        }
    }

    private fun loadAccount() {
        val identity = listenerKey()
        // Beside the YouTube account: the Spotify listener is the identity the
        // UI shows whenever Spotify is the catalogue, and it is the only one
        // that carries an avatar.
        loadSpotifyAccount()
        viewModelScope.launch {
            val account = YtMusicRepository.account().getOrNull()
            if (identity != listenerKey()) return@launch
            _account.value = account
            // A channel picked in the in-app browser arrives as ids and nothing
            // else — the page's `ytcfg` never says what the channel is called.
            // The account menu, asked *as* that channel, answers with its name,
            // which is what the settings row needs to show.
            if (account != null && _selectedChannelKey.value != null) {
                _selectedChannelName.value = account.name
                val accountId = _activeAccountId.value
                val profileId = _activeProfileId.value
                val session = accountId?.let { id -> authStore.sessions.firstOrNull { it.accountId == id } }
                val updated = session?.let { saved -> saved.copy(
                    name = account.name, email = account.email,
                    profiles = saved.profiles.map { profile ->
                        if (profile.profileId == profileId) profile.copy(
                            name = account.name, handle = account.email, avatar = account.thumbnailUrl,
                        ) else profile
                    },
                ) }
                if (updated != null) {
                    authStore.upsertSession(updated, activate = false)
                    _googleAccounts.value = authStore.sessions
                }
            }
        }
    }

    /**
     * A feed that can be pulled down to refresh. Tracked per feed rather than
     * as one flag: a pull on Library while Home is still refreshing in the
     * background shouldn't leave the wrong tab showing a loader.
     */
    enum class Feed { HOME, EXPLORE, LIBRARY, MIXES }

    private val _refreshing = MutableStateFlow(emptySet<Feed>())
    val refreshing: StateFlow<Set<Feed>> = _refreshing.asStateFlow()

    /**
     * Re-fetches [feed] in place. Unlike the `load*` entry points this leaves
     * the current content on screen rather than dropping back to the loading
     * state — a refresh that swapped the page for a spinner would be a worse
     * experience than the stale content it replaces.
     */
    fun refresh(feed: Feed) {
        if (feed in _refreshing.value) return
        if (feed == Feed.MIXES && !_signedIn.value) return
        if (feed == Feed.LIBRARY && !_signedIn.value && !spotifyPrimary()) return
        val identity = listenerKey()
        _refreshing.value = _refreshing.value + feed
        viewModelScope.launch {
            try {
                // Bounded: a hung/rate-limited refresh must complete or
                // time out, never leave the pull spinner stuck. The
                // finally below clears it on success, error, 429 and
                // timeout alike (previously an exception skipped the
                // clear, and Spotify Home returned instantly while its
                // real load ran detached, so the spinner lied both ways).
                val done = withTimeoutOrNull(REFRESH_TIMEOUT_MS) {
                    when (feed) {
                        Feed.HOME -> refreshHome(identity)
                        Feed.EXPLORE -> fetchExplore()
                        Feed.LIBRARY -> if (spotifyPrimary()) fetchSpotifyLibrary() else fetchLibrary(identity)
                        Feed.MIXES -> fetchMixes(identity)
                    }
                    true
                }
                if (done == null) {
                    Log.w("Wavr", "refresh $feed timed out after ${REFRESH_TIMEOUT_MS}ms")
                }
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                Log.w("Wavr", "refresh $feed failed: ${failure.message}", failure)
            } finally {
                _refreshing.value = _refreshing.value - feed
            }
        }
    }

    fun loadExplore() {
        exploreRequested = true
        _explore.value = UiState.Loading
        viewModelScope.launch { fetchExplore() }
    }

    private var exploreRequested = false

    /** Call when the Explore tab becomes visible; loads it the first time. */
    fun onExploreShown() {
        if (!exploreRequested) loadExplore()
    }

    /** Whose mixes are on screen, so an account switch loads the new listener's. */
    private var mixesRequestedFor: String? = null
    private var mixesRequested = false

    fun loadMixes() {
        mixesRequested = true
        val identity = listenerKey()
        mixesRequestedFor = identity
        _mixes.value = UiState.Loading
        viewModelScope.launch { fetchMixes(identity) }
    }

    /**
     * Call when the mixes page becomes visible, and again whenever the account
     * may have changed; loads only the first time, or for a different listener.
     */
    fun onMixesShown() {
        if (!spotifyPrimary()) return
        if (!mixesRequested || mixesRequestedFor != listenerKey()) loadMixes()
    }

    private suspend fun fetchMixes(identity: String?) {
        val state: UiState<List<KeyedMix>> = if (spotifyPrimary()) {
            val picked = LinkedHashMap<String, KeyedMix>()
            fun addPlaylist(id: String, name: String, owner: String?, imageUrl: String?) {
                val cleanId = id.trim()
                if (cleanId.isEmpty() || name.isBlank()) return
                val browseId = SPOTIFY_PAGE_PREFIX + cleanId
                picked.putIfAbsent(
                    browseId,
                    KeyedMix(
                        item = ShelfItem(
                            title = name,
                            subtitle = owner?.takeIf { it.isNotBlank() } ?: "Spotify Radio",
                            thumbnailUrl = imageUrl,
                            videoId = null,
                            browseId = browseId,
                        ),
                        englishTitle = name,
                    ),
                )
            }
            SpotifyCatalog.cachedHomeSections().forEach { (sectionTitle, row) ->
                val isMixSection = sectionTitle.contains("radio", ignoreCase = true) ||
                    sectionTitle.contains("mix", ignoreCase = true) ||
                    sectionTitle.contains("made for", ignoreCase = true)
                row.playlists.forEach { pl ->
                    if (isMixSection || pl.name.contains("radio", ignoreCase = true) || pl.name.contains("mix", ignoreCase = true)) {
                        addPlaylist(pl.id, pl.name, pl.owner, pl.imageUrl)
                    }
                }
            }
            runCatching { SpotifyCatalog.radioPlaylists(24) }.getOrDefault(emptyList())
                .forEach { addPlaylist(it.id, it.name, it.owner, it.imageUrl) }
            runCatching { SpotifyCatalog.madeForYou(20) }.getOrDefault(emptyList())
                .forEach { addPlaylist(it.id, it.name, it.owner, it.imageUrl) }
            if (picked.size < 6) {
                runCatching { SpotifyCatalog.search("Radio", limit = 20, fast = true).playlists }
                    .getOrDefault(emptyList())
                    .forEach { addPlaylist(it.id, it.name, it.owner, it.imageUrl) }
            }
            if (picked.size < 6) {
                runCatching { SpotifyCatalog.search("Daily Mix", limit = 16, fast = true).playlists }
                    .getOrDefault(emptyList())
                    .forEach { addPlaylist(it.id, it.name, it.owner, it.imageUrl) }
            }
            if (picked.isNotEmpty()) {
                UiState.Success(picked.values.toList())
            } else {
                val cd = SpotifyLibrary.rateLimitRemainingMs("searchDesktop")
                if (cd > 0L) UiState.Error(rateLimitedMessage(cd))
                else UiState.Success(emptyList())
            }
        } else {
            YtMusicRepository.mixedForYouKeyed().fold(
                onSuccess = { UiState.Success(it) },
                onFailure = { UiState.Error(it.friendly()) },
            )
        }
        // A switch while this was in flight has already asked for the new
        // listener's; this answer is for someone who is no longer here.
        if (identity == listenerKey()) _mixes.value = state
    }

    private suspend fun fetchExplore() {
        // Signed-out Explore works on the anonymous Spotify token.
        val result = runCatching { SpotifyCatalog.categories() }
        result.onFailure { failure ->
            if (failure is CancellationException) throw failure
            Log.w("Wavr", "Spotify explore categories failed: ${failure.message}", failure)
        }
        val categories = result.getOrDefault(emptyList())
        _explore.value = when {
            categories.isNotEmpty() -> UiState.Success(listOf(MoodGenreSection(
                "Spotify categories",
                categories.map { MoodGenre(it.name, SPOTIFY_CATEGORY_PREFIX + it.id, null, it.imageUrl) },
            )))
            result.isFailure -> UiState.Error(text(R.string.something_went_wrong))
            else -> UiState.Error(text(R.string.nothing_to_explore))
        }
    }

    fun openMoodGenre(item: MoodGenre) {
        _selectedMoodGenre.value = item
        _moodGenreShelves.value = UiState.Loading
        if (item.browseId.startsWith(SPOTIFY_CATEGORY_PREFIX)) {
            viewModelScope.launch {
                val result = runCatching {
                    withTimeoutOrNull(PAGE_LOAD_DEADLINE_MS) {
                        // Every section the page came back with, in order, with
                        // the categories list when it carries one. This used to
                        // be categoryPlaylists, which flattened the response to
                        // its first row of playlists.
                        SpotifyCatalog.categoryShelves(
                            item.browseId.removePrefix(SPOTIFY_CATEGORY_PREFIX),
                            categoryName = item.title,
                        )
                    }
                }
                result.exceptionOrNull()?.let { failure ->
                    if (failure is CancellationException) throw failure
                    Log.w("Wavr", "Spotify category '${item.title}' failed: ${failure.message}", failure)
                }
                val shelves = result.getOrNull().orEmpty()
                val cooldownMs = SpotifyLibrary.rateLimitRemainingMs()
                // Every ending is terminal. A category whose section came back
                // empty used to leave the page on its skeleton forever; the
                // Podcasts page is exactly this one.
                _moodGenreShelves.value = when {
                    shelves.isNotEmpty() -> UiState.Success(shelves)
                    cooldownMs > 0 -> UiState.Error(rateLimitedMessage(cooldownMs))
                    result.isFailure || result.getOrNull() == null ->
                        UiState.Error("Spotify did not answer for ${item.title}. Retry.")
                    else -> UiState.Error(text(R.string.nothing_to_explore))
                }
            }
            return
        }
        viewModelScope.launch {
            _moodGenreShelves.value = YtMusicRepository.moodGenreShelves(item.browseId, item.params).fold(
                onSuccess = { shelves ->
                    if (shelves.isEmpty()) UiState.Error(text(R.string.nothing_to_explore))
                    else UiState.Success(shelves)
                },
                onFailure = { UiState.Error(it.friendly()) },
            )
        }
    }

    fun closeMoodGenre(): Boolean {
        if (_selectedMoodGenre.value == null) return false
        _selectedMoodGenre.value = null
        return true
    }

    /** Tapping a tab should leave any pushed page behind. */
    fun clearDetail() {
        if (_detailStack.value.isNotEmpty()) _detailStack.value = emptyList()
        navigator.onDetailStackShrunk(0)
    }

    fun loadHome() {
        // Signed out / Skip too: Home is Spotify's public shelves
        // (Charts, New releases, Podcasts, Radio, categories) on the
        // anonymous token, with the sign-in card on top — never an
        // empty page, never YouTube trending/albums.
        loadSpotifyHome(refresh = false)
        return
        val identity = listenerKey()
        val generation = homeLoadGeneration.incrementAndGet()
        _home.value = UiState.Loading
        homeContinuation = null
        homeSeenTitles.clear()
        _homeLoadingMore.value = false
        _homeRecentlyPlayedLoading.value = _signedIn.value
        // The core feed plus one browse per supplement. Recently played is left
        // out: it has its own skeleton at the head of the page rather than the
        // one at the tail.
        _homePendingShelves.value = 1 + YtMusicRepository.HOME_SUPPLEMENT_BROWSE_IDS.size
        loadTopPicks(identity, rebuild = false)
        viewModelScope.launch {
            launch {
                try {
                    YtMusicRepository.home()
                        .onSuccess { feed ->
                            if (!isCurrentHomeLoad(identity, generation)) return@onSuccess
                            homeContinuation = feed.continuation
                            publishHomeShelves(feed.shelves)
                        }
                        .onFailure { failure ->
                            if (isCurrentHomeLoad(identity, generation) && _home.value !is UiState.Success) {
                                _home.value = UiState.Error(failure.friendly())
                            }
                        }
                } finally {
                    homeShelfRequestSettled(identity, generation)
                }
            }
            if (_signedIn.value) {
                launch {
                    YtMusicRepository.homeRecentlyPlayed()
                        .onSuccess { shelf ->
                            if (isCurrentHomeLoad(identity, generation)) {
                                _homeRecentlyPlayedLoading.value = false
                                shelf?.let { publishHomeShelves(listOf(it), prepend = true) }
                            }
                        }
                        .onFailure {
                            if (isCurrentHomeLoad(identity, generation)) _homeRecentlyPlayedLoading.value = false
                        }
                }
            }
            YtMusicRepository.HOME_SUPPLEMENT_BROWSE_IDS.forEach { browseId ->
                launch {
                    try {
                        YtMusicRepository.homeSupplement(browseId).onSuccess { shelves ->
                            if (isCurrentHomeLoad(identity, generation)) publishHomeShelves(shelves)
                        }
                    } finally {
                        homeShelfRequestSettled(identity, generation)
                    }
                }
            }
        }
    }

    /**
     * Home from Spotify (1.11.44): recently played, top tracks, the
     * account's playlists, saved albums and followed artists. Track cards
     * carry their Spotify id and a pending video id; tapping one resolves
     * its audio match on the spot (see MainActivity's playRadio), so Home
     * itself never waits on YouTube matching. If Spotify refuses (expired
     * session, endpoint change) the old YouTube home is the safety
     * fallback, logged as such — the app must not open dead.
     */
    /**
     * One Spotify shelf: a failure costs only that shelf, is logged with its
     * name and real message, and is collected in [errors] so an all-empty
     * page can show the real reason instead of a silent blank/sign-in card.
     */
    private val shelfReads = Semaphore(2)

    private suspend fun <T> shelfOrEmpty(
        name: String,
        errors: MutableList<String>,
        block: suspend () -> List<T>,
    ): List<T> = runCatching {
        shelfReads.withPermit {
            if (SpotifyLibrary.rateLimitRemainingMs() > 0L) {
                errors.add("$name: cooling down")
                emptyList()
            } else block()
        }
    }.getOrElse { failure ->
        if (failure is CancellationException) throw failure
        Log.w("Wavr", "Spotify shelf '$name' failed: ${failure.message}", failure)
        errors.add("$name: ${failure.message ?: failure.javaClass.simpleName}")
        emptyList()
    }

    private fun loadSpotifyHome(refresh: Boolean) {
        if (!AppSettings.onboardingComplete.value || homeRequest?.isActive == true) return
        homeRequest = viewModelScope.launch { loadSpotifyHomeNow(refresh) }
    }

    /** What a page says when Spotify's 429 cooldown is what is holding it up. */
    private fun rateLimitedMessage(cooldownMs: Long): String =
        "Spotify paused new requests. Try again after " + java.text.DateFormat.getTimeInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(System.currentTimeMillis() + cooldownMs + 1000L))

    /**
     * How long the whole home gather may take before the page publishes what it
     * has. Twelve shelf requests over one connection, and a single one that
     * never answers used to leave Home on its skeleton for as long as the
     * screen stayed open.
     */
    private val HOME_LOAD_DEADLINE_MS = 15_000L

    /** The same deadline for a category page - Podcasts is one. */
    private val PAGE_LOAD_DEADLINE_MS = 20_000L

    /**
     * Suspending core, so pull-to-refresh actually awaits the load it
     * started (and its timeout can cancel it) instead of returning
     * instantly while the shelves load detached.
     */
    private var lastManualHomeRefresh = -60_000L

    private fun libraryShortcut(): HomeShelf = HomeShelf(
        YtMusicRepository.PLAYLISTS_SHELF,
        listOf(ShelfItem("Liked Songs", "Spotify", null, null, SPOTIFY_PAGE_PREFIX + SpotifyLibrary.LIKED_ID)),
    )

    private suspend fun loadSpotifyHomeNow(refresh: Boolean) {
        val generation = homeLoadGeneration.incrementAndGet()
        val session = AppSettings.spotifySpdcToken.value
        val onScreen = (_home.value as? UiState.Success)?.data.orEmpty()
        val libraryRows = (_library.value as? UiState.Success)?.data?.shelves.orEmpty()
        val initialRows = onScreen.ifEmpty {
            withContext(Dispatchers.IO) {
                (HomeFeedStore.load(session) + catalogueRows() + libraryRows +
                    HomeFeedStore.load(session, "library:")).filter { it.items.isNotEmpty() }.distinctBy { it.title }
            }
        }
        val localHistory = localRecents()
        val previousShelves = if (localHistory.isEmpty()) initialRows else {
            val past = initialRows.firstOrNull { it.title == "Recently played" }?.items.orEmpty()
            listOf(HomeShelf("Recently played", uniqueHistory(localHistory + past))) +
                initialRows.filterNot { it.title == "Recently played" }
        }
        if (generation != homeLoadGeneration.get() || session != AppSettings.spotifySpdcToken.value) return
        if (onScreen.isEmpty() && previousShelves.isNotEmpty()) _home.value = UiState.Success(previousShelves)
        // A provider in cooldown is not asked. Firing the twelve shelves into a
        // 429 is how one rate limit became a screen that kept hammering: the
        // feed already in hand stays, and the retry waits for the cooldown.
        val coolingDownMs = SpotifyLibrary.rateLimitRemainingMs()
        if (coolingDownMs > 0) {
            Log.w("Wavr", "Spotify cooling down ${coolingDownMs}ms; keeping the feed in hand")
            // A cooldown is exactly when the top shelf used to vanish. The
            // local list still knows what this phone played, so it is published
            // rather than an error page (1.11.62).
            if (previousShelves.none { it.title == "Recently played" }) {
                val local = localRecents()
                if (local.isNotEmpty()) {
                    _home.value = UiState.Success(listOf(HomeShelf("Recently played", local)) + previousShelves)
                }
            }
            if (previousShelves.isEmpty() && _home.value !is UiState.Success) {
                _home.value = if (session.isNotBlank()) UiState.Success(listOf(libraryShortcut()))
                    else UiState.Error(rateLimitedMessage(coolingDownMs))
            }
            _homeRecentlyPlayedLoading.value = false
            scheduleHomeRecovery()
            return
        }
        // Never blank a page that already has shelves: the slowest of the
        // twelve requests used to hold first paint even when a cached copy was
        // on screen. A cold start with nothing to show still gets its skeleton.
        if (!refresh && previousShelves.isEmpty()) _home.value = UiState.Loading
        val now = android.os.SystemClock.elapsedRealtime()
        if (refresh && now - lastManualHomeRefresh >= 45_000L) {
            lastManualHomeRefresh = now
            SpotifyCatalog.expireShelfCaches()
        }
        homeContinuation = null
        _homeLoadingMore.value = false
        // Skeleton only when no Recently played shelf is on screen yet;
        // on refresh the existing shelf stays put (no duplicate).
        _homeRecentlyPlayedLoading.value =
            previousShelves.none { it.title == "Recently played" }
        _homePendingShelves.value = 0
        // Top Picks is built from YouTube shelves; Spotify home has none.
        _topPicks.value = emptyList()
        _topPicksLoading.value = false
        try {
            val shelfErrors = Collections.synchronizedList(mutableListOf<String>())
            val shelves = withTimeoutOrNull(HOME_LOAD_DEADLINE_MS) {
            runCatching {
                coroutineScope {
                    val recent = async {
                        val tracks = shelfOrEmpty("Recently played", shelfErrors) { SpotifyCatalog.recentlyPlayed(50) }
                        if (tracks.isNotEmpty() && generation == homeLoadGeneration.get() &&
                            session == AppSettings.spotifySpdcToken.value) {
                            remoteHistory = tracks
                            val head = HomeShelf("Recently played", localRecents())
                            _home.value = UiState.Success(listOf(head) + previousShelves.filterNot { it.title == head.title })
                            _homeRecentlyPlayedLoading.value = false
                        }
                        tracks
                    }
                    // Give recent plays the first permit before discovery starts.
                    val madeForYou = async { shelfOrEmpty("Made For You", shelfErrors) { SpotifyCatalog.madeForYou() } }
                    // The remaining discovery rows share the same Home payload. Library
                    // owns personal collections so starting Home cannot trigger a second sync.
                    val newReleases = async { shelfOrEmpty("New releases for you", shelfErrors) { SpotifyCatalog.newReleases() } }
                    val trending = async { shelfOrEmpty("Charts", shelfErrors) { SpotifyCatalog.featuredPlaylists() } }
                    val podcasts = async { shelfOrEmpty("Podcasts", shelfErrors) { SpotifyCatalog.podcasts() } }
                    val radio = async { shelfOrEmpty("Radio", shelfErrors) { SpotifyCatalog.radioPlaylists() } }
                    val homeArtists = async { shelfOrEmpty("Artists", shelfErrors) { SpotifyCatalog.homeArtists() } }
                    buildList {
                        // Recently played FIRST, Made For You second —
                        // always, when Spotify is connected and either
                        // shelf has (or had, via stale cache) content.
                        // Local fallback (1.11.62): when Spotify refuses or
                        // rate-limits the read the shelf is empty, and an
                        // empty shelf is dropped - which is why Recently
                        // played disappeared from the top of the feed instead
                        // of showing what had just been played.
                        recent.await()
                        val recentItems = uniqueHistory(localRecents() +
                            previousShelves.firstOrNull { it.title == "Recently played" }?.items.orEmpty())
                        recentItems.takeIf { it.isNotEmpty() }?.let { items ->
                            add(HomeShelf("Recently played", items))
                        }
                        madeForYou.await().takeIf { it.isNotEmpty() }?.let { list ->
                            add(HomeShelf("Made For You", list.map { playlist ->
                                ShelfItem(playlist.name, playlist.owner.orEmpty(),
                                    playlist.imageUrl, null, SPOTIFY_PAGE_PREFIX + playlist.id)
                            }))
                        }
                        addAll(libraryRows)
                        newReleases.await().takeIf { it.isNotEmpty() }?.let { list ->
                            add(HomeShelf("New releases for you", list.map { album ->
                                ShelfItem(album.name, album.artist, album.imageUrl, null,
                                    SPOTIFY_ALBUM_PREFIX + album.id)
                            }))
                        }
                        trending.await().takeIf { it.isNotEmpty() }?.let { list ->
                            add(HomeShelf("Charts", list.map { playlist ->
                                ShelfItem(playlist.name, playlist.owner.orEmpty(),
                                    playlist.imageUrl, null, SPOTIFY_PAGE_PREFIX + playlist.id)
                            }))
                        }
                        podcasts.await().takeIf { it.isNotEmpty() }?.let { list ->
                            add(HomeShelf("Podcasts", list.map { show ->
                                ShelfItem(show.name, show.publisher ?: "Podcast",
                                    show.imageUrl, null, SPOTIFY_SHOW_PREFIX + show.id)
                            }))
                        }
                        radio.await().takeIf { it.isNotEmpty() }?.let { list ->
                            add(HomeShelf("Radio", list.map { playlist ->
                                ShelfItem(playlist.name, playlist.owner.orEmpty(),
                                    playlist.imageUrl, null, SPOTIFY_PAGE_PREFIX + playlist.id)
                            }))
                        }
                        homeArtists.await().takeIf { it.isNotEmpty() }?.let { list ->
                            add(HomeShelf("Artists", list.map { artist ->
                                ShelfItem(artist.name, "Artist", artist.imageUrl, null,
                                    SPOTIFY_ARTIST_PREFIX + artist.id)
                            }))
                        }
                    }
                }
            }.getOrNull()
            }
            if (generation != homeLoadGeneration.get()) return
            if (shelves.isNullOrEmpty()) {
                val fallback = withContext(Dispatchers.Default) { catalogueRows() }
                if (generation != homeLoadGeneration.get() || session != AppSettings.spotifySpdcToken.value) return
                val local = localRecents()
                val retained = (_home.value as? UiState.Success)?.data.orEmpty()
                val visible = buildList {
                    if (local.isNotEmpty() && retained.none { it.title == "Recently played" })
                        add(HomeShelf("Recently played", local))
                    addAll(retained)
                    addAll(fallback)
                }
                if (visible.isNotEmpty()) _home.value = UiState.Success(visible.distinctBy { it.title })
                Log.w("Wavr", "Spotify home empty; shelf errors: $shelfErrors")
                // Terminal, whatever the reason: a feed that keeps a skeleton
                // up after its request has ended is worse than one that says
                // there is nothing here.
                if (_home.value !is UiState.Success) {
                    val cooldownMs = SpotifyLibrary.rateLimitRemainingMs()
                    _home.value = if (cooldownMs > 0 && session.isNotBlank()) UiState.Success(listOf(libraryShortcut()))
                    else UiState.Error(
                        when {
                            cooldownMs > 0 -> rateLimitedMessage(cooldownMs)
                            shelfErrors.isNotEmpty() ->
                                "Couldn’t refresh Home. Try again in a moment."
                            _signedIn.value -> "Spotify did not answer in time. Retry."
                            else -> text(R.string.spotify_sign_in)
                        },
                    )
                }
                return
            }
            if (shelfErrors.isNotEmpty()) {
                Log.w("Wavr", "Spotify home partial; shelf errors: $shelfErrors")
            }
            // A shelf that failed this load (429 above all) keeps its
            // previous copy in place instead of silently vanishing —
            // Recently played especially. Only a clean, error-free
            // load may legitimately drop a shelf.
            val merged = if (shelfErrors.isEmpty() && SpotifyLibrary.rateLimitRemainingMs() == 0L) {
                shelves
            } else {
                val freshTitles = shelves.map { it.title }.toSet()
                val kept = previousShelves.filter { it.title !in freshTitles }
                if (kept.isNotEmpty()) {
                    Log.w(
                        "Wavr",
                        "Spotify home keeping previous shelves after errors: " +
                            kept.map { it.title },
                    )
                }
                (shelves + kept).sortedBy { shelf ->
                    // Recently played is FIRST whenever it exists; the
                    // rest keep fresh-then-kept order.
                    if (shelf.title == "Recently played") 0 else 1
                }
            }
            val extras = withContext(Dispatchers.Default) {
                catalogueRows()
            }
            if (generation != homeLoadGeneration.get() || session != AppSettings.spotifySpdcToken.value) return
            val combined = (merged + extras).groupBy { it.title }.values.map { rows ->
                rows.first().copy(items = rows.flatMap { it.items }.distinctBy { it.videoId ?: it.browseId ?: it.title })
            }
            homeSeenTitles.clear()
            homeSeenTitles.addAll(combined.map { it.title.lowercase(Locale.ROOT) })
            _home.value = UiState.Success(combined)
            if (combined.isNotEmpty() && SpotifyLibrary.rateLimitRemainingMs() == 0L)
                withContext(Dispatchers.IO) { HomeFeedStore.save(combined, session) }
        } finally {
            if (generation == homeLoadGeneration.get()) scheduleHomeRecovery()
            if (generation == homeLoadGeneration.get()) {
                _homeRecentlyPlayedLoading.value = false
            }
        }
    }

    private fun catalogueRows() = SpotifyCatalog.cachedHomeSections().map { (title, row) ->
        HomeShelf(title, buildList {
            addAll(row.tracks.map { it.asShelfItem() })
            row.albums.forEach { add(ShelfItem(it.name, it.artist, it.imageUrl, null, SPOTIFY_ALBUM_PREFIX + it.id)) }
            row.playlists.forEach { add(ShelfItem(it.name, it.owner.orEmpty(), it.imageUrl, null, SPOTIFY_PAGE_PREFIX + it.id)) }
            row.artists.forEach { add(ShelfItem(it.name, "Artist", it.imageUrl, null, SPOTIFY_ARTIST_PREFIX + it.id)) }
        })
    }

    private fun loadHomeYouTubeFallback() {
        // Same body as loadHome's YouTube path, minus the Spotify gate.
        val identity = listenerKey()
        val generation = homeLoadGeneration.incrementAndGet()
        homeContinuation = null
        homeSeenTitles.clear()
        _homePendingShelves.value = 1 + YtMusicRepository.HOME_SUPPLEMENT_BROWSE_IDS.size
        loadTopPicks(identity, rebuild = false)
        viewModelScope.launch {
            try {
                YtMusicRepository.home()
                    .onSuccess { feed ->
                        if (!isCurrentHomeLoad(identity, generation)) return@onSuccess
                        homeContinuation = feed.continuation
                        publishHomeShelves(feed.shelves)
                    }
                    .onFailure { failure ->
                        if (isCurrentHomeLoad(identity, generation) && _home.value !is UiState.Success) {
                            _home.value = UiState.Error(failure.friendly())
                        }
                    }
            } finally {
                homeShelfRequestSettled(identity, generation)
            }
        }
    }

    /**
     * A locally recorded play as a shelf card.
     *
     * The id is kept as the track's own: a play recorded here already played in
     * this app, so its id resolves the same way it did then. No Spotify prefix
     * is added, because a locally played YouTube-backed track would not survive
     * one.
     */
    private fun ListeningStats.RecentPlay.asShelfItem() = ShelfItem(
        title = title,
        subtitle = artist,
        thumbnailUrl = thumbnailUrl,
        videoId = videoId,
        browseId = null,
        durationText = durationText,
    )

    private fun SpotifyTrack.asShelfItem() = ShelfItem(
        title = title,
        // Recently played timing (1.11.67), Spotishit-style: when it was
        // heard rides in the subtitle. Spotify's played_at is the source;
        // shelves without it keep the plain artist line.
        subtitle = playedAtMs?.let { at ->
            val mins = ((System.currentTimeMillis() - at) / 60000L).coerceAtLeast(0L)
            val whenText = when {
                mins < 1L -> "just now"
                mins < 60L -> "${mins}m ago"
                mins < 24L * 60L -> "${mins / 60L}h ago"
                else -> "${mins / (24L * 60L)}d ago"
            }
            "$artist · $whenText"
        } ?: artist,
        thumbnailUrl = imageUrl,
        videoId = SPOTIFY_PENDING_PREFIX + id,
        browseId = null,
        durationText = durationMs.takeIf { it > 0 }?.let { ms ->
            "%d:%02d".format(ms / 60000, ms / 1000 % 60)
        },
        spotifyId = id,
    )

    /**
     * Puts the Top Picks row on screen. A row lasts one hour of the clock —
     * 3:00 to 4:00, not sixty minutes from whenever it was first built — and
     * the first open in a new hour builds the next one. Until that's ready the
     * last row stays up, so Home never waits on it; within the hour an open
     * makes no requests for it at all. [rebuild] builds one regardless.
     */
    private fun loadTopPicks(identity: String?, rebuild: Boolean) {
        topPicksJob?.cancel()
        val file = File(getApplication<Application>().filesDir, TOP_PICKS_FILE)
        val slot = topPicksSlot()
        topPicksJob = viewModelScope.launch {
            val stored = withContext(Dispatchers.IO) {
                runCatching { file.takeIf { it.exists() }?.readText() }.getOrNull()?.let(TopPicks::decode)
            }?.takeIf { it.listener == identity && it.picks.isNotEmpty() }
            stored?.let { AppleArtistPhotos.seed(it.photos) }
            if (stored != null) {
                _topPicks.value = stored.picks
                topPicksSlotShown = stored.day
            } else if (!rebuild) {
                _topPicks.value = null
            }
            if (!rebuild && stored?.day == slot) {
                _topPicksLoading.value = false
                return@launch
            }
            _topPicksLoading.value = _topPicks.value == null
            val picks = buildTopPicks()?.takeIf { it.isNotEmpty() }
            if (identity != listenerKey()) return@launch
            _topPicksLoading.value = false
            if (picks == null) {
                if (_topPicks.value == null) _topPicks.value = emptyList()
                return@launch
            }
            _topPicks.value = picks
            topPicksSlotShown = slot
            withContext(Dispatchers.IO) {
                runCatching {
                    file.writeText(TopPicks.encode(TopPicks.Stored(identity, slot, picks, AppleArtistPhotos.snapshot())))
                }
            }
        }
    }

    /** The hour the row on screen was built in, e.g. `2026-10-21T15`. */
    private var topPicksSlotShown: String? = null

    /**
     * Called when the app comes back to the foreground: if the clock has
     * crossed into a new hour since the row on screen was built, build the
     * next one. A no-op otherwise, and while one is building.
     */
    fun refreshTopPicksIfStale() {
        if (topPicksJob?.isActive == true) return
        if (topPicksSlotShown == null || topPicksSlotShown == topPicksSlot()) return
        loadTopPicks(listenerKey(), rebuild = false)
    }

    /** Which hour of the clock [now] falls in: the date and the hour, 00 to 23. */
    private fun topPicksSlot(now: LocalDateTime = LocalDateTime.now()): String =
        "${now.toLocalDate()}T%02d".format(now.hour)

    private suspend fun buildTopPicks(): List<TopPick>? {
        // Home's first page may already hold the account's mixes; give it a
        // moment to land so the builder reads them off it instead of asking.
        val shelves = withTimeoutOrNull(8_000L) { _home.first { it !is UiState.Loading } }
            .let { (it as? UiState.Success)?.data.orEmpty() }
        return try {
            TopPicks.build(shelves, localTaste())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Wavr", "topPicks failed: ${e.message}")
            null
        }
    }

    /** This app's own Replay chart for the month — Top Picks' second opinion, and all it has signed out. */
    private suspend fun localTaste(): TopPicks.LocalTaste {
        val month = runCatching { ListeningStats.summary(ReplayPeriod.THIS_MONTH) }.getOrNull()
            ?: return TopPicks.LocalTaste()
        return TopPicks.LocalTaste(
            artists = month.artists.take(10).map { ArtistRef(name = it.title, browseId = it.browseId) },
            songs = month.songs.take(5).map { it.song },
            genres = month.genres.take(3).map { it.title },
        )
    }

    /**
     * One of the parallel first-page requests has finished. Ignored once a newer
     * load has taken over, which has already reset the count for its own fan-out.
     */
    private fun homeShelfRequestSettled(identity: String?, generation: Long) {
        if (!isCurrentHomeLoad(identity, generation)) return
        _homePendingShelves.value = (_homePendingShelves.value - 1).coerceAtLeast(0)
    }

    private fun isCurrentHomeLoad(identity: String?, generation: Long) =
        identity == listenerKey() && generation == homeLoadGeneration.get()

    private fun publishHomeShelves(shelves: List<HomeShelf>, prepend: Boolean = false) {
        val existing = (_home.value as? UiState.Success)?.data.orEmpty()
        if (prepend) {
            // YouTube's core home can also contain a stale "Recently played"
            // shelf. The dedicated history endpoint wins and replaces it.
            val replacing = shelves.map { it.title.lowercase(Locale.ROOT) }.toSet()
            homeSeenTitles.addAll(replacing)
            _home.value = UiState.Success(shelves + existing.filterNot {
                it.title.lowercase(Locale.ROOT) in replacing
            })
            return
        }
        val added = shelves.withoutRepeatsOf(existing)
            .filter { homeSeenTitles.add(it.title.lowercase(Locale.ROOT)) }
        if (added.isNotEmpty()) _home.value = UiState.Success(existing + added)
    }

    /** Refreshes the core feed without blanking the current Play page first. */
    private suspend fun refreshHome(identity: String?) {
        // Even a cache hit or a cooldown must yield a frame with refreshing=true.
        // Material's pull indicator otherwise misses the state change and stays at threshold.
        if (homeRequest?.isActive != true && homeRetry?.isActive != true) loadSpotifyHome(refresh = true)
        refreshHomeRecents()
        delay(220L)
        withTimeoutOrNull(900L) { homeRequest?.join() }
        val wait = SpotifyLibrary.rateLimitRemainingMs()
        if (wait > 0L) {
            android.widget.Toast.makeText(getApplication<Application>(),
                "Saved view · Spotify paused updates for " + ((wait + 999) / 1000) + "s",
                android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    private suspend fun refreshHomeYouTube(identity: String?) = coroutineScope {
        val recent = if (_signedIn.value) async { YtMusicRepository.homeRecentlyPlayed() } else null
        // Top Picks keeps to its hour; a pull refreshes the feed, not the
        // picks, unless the hour has already turned over.
        if (topPicksJob?.isActive != true) loadTopPicks(identity, rebuild = false)
        YtMusicRepository.home().onSuccess { feed ->
            if (identity != listenerKey()) return@onSuccess
            homeContinuation = feed.continuation
            homeSeenTitles.clear()
            val shelves = feed.shelves.withoutRepeatsOf(emptyList())
                .filter { homeSeenTitles.add(it.title.lowercase(Locale.ROOT)) }
            if (shelves.isNotEmpty()) _home.value = UiState.Success(shelves)
        }
        recent?.await()?.onSuccess { shelf ->
            if (identity == listenerKey()) shelf?.let { publishHomeShelves(listOf(it), prepend = true) }
        }
    }

    /**
     * Called as the Home list nears its end. A no-op while a page is already
     * in flight, once the feed is exhausted, or before the first page has
     * loaded — [homeContinuation] covers all three by construction.
     */
    fun loadMoreHome() {
        if (spotifyPrimary()) return
        val token = homeContinuation ?: return
        if (_homeLoadingMore.value) return
        val identity = listenerKey()
        _homeLoadingMore.value = true
        viewModelScope.launch {
            YtMusicRepository.moreHome(token).onSuccess { feed ->
                if (identity == listenerKey()) {
                    val existing = (_home.value as? UiState.Success)?.data ?: emptyList()
                    val added = feed.shelves.withoutRepeatsOf(existing)
                        .filter { homeSeenTitles.add(it.title.lowercase(Locale.ROOT)) }
                    // A page with nothing new signals the feed has looped back on
                    // itself rather than run dry with a token still attached —
                    // treat it the same as exhausted so scrolling can't spin here.
                    homeContinuation = feed.continuation.takeIf { added.isNotEmpty() }
                    if (added.isNotEmpty()) _home.value = UiState.Success(existing + added)
                }
            }
            if (identity == listenerKey()) _homeLoadingMore.value = false
        }
    }

    fun loadLibrary() {
        if (spotifyPrimary()) {
            if (_library.value is UiState.Success &&
                android.os.SystemClock.elapsedRealtime() - libraryLastSuccess < 30_000L) return
            if (_library.value !is UiState.Success) {
                val saved = HomeFeedStore.load(AppSettings.spotifySpdcToken.value, "library:")
                _library.value = if (saved.isEmpty()) UiState.Loading
                    else UiState.Success(LibraryPage(emptyList(), emptyList(), saved))
            }
            viewModelScope.launch { fetchSpotifyLibrary() }
            return
        }
        _library.value = UiState.Error(text(R.string.spotify_sign_in))
    }

    // Opening Liked Songs while Library is warming should not start a second
    // paginated walk. Keep each complete page visible if the next one fails.
    private suspend fun readLikes(): List<SpotifyTrack> {
        likesRequest?.takeIf { it.isActive }?.let { return it.await() }
        val generation = sessionGeneration
        val request = viewModelScope.async {
            SpotifyLibrary.tracks(SpotifyLibrary.LIKED_ID) { tracks ->
                if (tracks.isNotEmpty()) viewModelScope.launch {
                    if (generation != sessionGeneration) return@launch
                    val id = SPOTIFY_PAGE_PREFIX + SpotifyLibrary.LIKED_ID
                    if (_detailStack.value.any { it.browseId == id }) {
                        val rows = withSessionLikes(tracks.map { it.asPendingSong() })
                        _detailStack.value = _detailStack.value.map { page ->
                            val count = (page.songs as? UiState.Success)?.data?.size ?: 0
                            if (page.browseId == id && rows.size > count)
                                page.copy(songs = UiState.Success(rows)) else page
                        }
                    }
                }
            }
        }
        likesRequest = request
        val result = request.await()
        val owner = AppSettings.spotifySpdcToken.value
        if (generation == sessionGeneration && owner.isNotBlank()) {
            val snapshot = result.take(60).map { it.asShelfItem().copy(subtitle = it.artist) }
            withContext(Dispatchers.IO) {
                HomeFeedStore.save(listOf(HomeShelf("Liked Songs", snapshot)), owner, "likes:")
            }
        }
        return result
    }

    /** Startup, pull-to-refresh and retry share a single read for this session. */
    private suspend fun fetchSpotifyLibrary() {
        libraryFetch?.takeIf { it.isActive }?.let { it.join(); return }
        val generation = sessionGeneration
        val job = viewModelScope.launch { readLibrary(generation, retry = true) }
        libraryFetch = job
        job.join()
    }

    private suspend fun readLibrary(generation: Long, retry: Boolean) {
        val previous = (_library.value as? UiState.Success)?.data
        fun coolingDown(): Boolean {
            val wait = SpotifyLibrary.rateLimitRemainingMs()
            if (wait <= 0L) return false
            if (_library.value !is UiState.Success) {
                val saved = (_home.value as? UiState.Success)?.data.orEmpty().filter {
                    it.title in setOf("Your Spotify playlists", "Saved albums", "Artists you follow")
                }
                val fallback = saved.ifEmpty { HomeFeedStore.load(AppSettings.spotifySpdcToken.value, "library:") }
                _library.value = UiState.Success(LibraryPage(withSessionLikes(emptyList()), emptyList(),
                    fallback.ifEmpty { listOf(libraryShortcut()) }))
            }
            if (retry && libraryRetry?.isActive != true) {
                libraryRetry = viewModelScope.launch {
                    while (generation == sessionGeneration && spotifyPrimary()) {
                        val left = SpotifyLibrary.rateLimitRemainingMs()
                        if (left <= 0L) break
                        delay(left + 500L)
                    }
                    delay(2500L)
                    if (generation == sessionGeneration && libraryFetch?.isActive != true && spotifyPrimary()) {
                        libraryFetch = viewModelScope.launch { readLibrary(generation, retry = false) }
                    }
                }
            }
            return true
        }
        if (coolingDown()) return
        val shelfErrors = Collections.synchronizedList(mutableListOf<String>())
        val page = runCatching {
            coroutineScope {
                val liked = async {
                    shelfOrEmpty("Liked Songs", shelfErrors) {
                        readLikes()
                    }
                }
                val top = async {
                    delay(1800L)
                    shelfOrEmpty("Top tracks", shelfErrors) { SpotifyCatalog.topTracks(50) }
                }
                // Liked Songs stays in this list as a normal playlist row.
                val playlists = async {
                    delay(450L)
                    shelfOrEmpty("Playlists", shelfErrors) {
                        SpotifyLibrary.playlists().also { rows ->
                            if (generation == sessionGeneration) {
                                _playlists.value = rows.filterNot { it.id == SpotifyLibrary.LIKED_ID }.map {
                                    UserPlaylist(playlistId = "spotify:" + it.id, title = it.name,
                                        subtitle = it.owner.orEmpty(), thumbnailUrl = it.imageUrl)
                                }
                            }
                        }
                    }
                }
                val albums = async {
                    delay(900L)
                    shelfOrEmpty("Albums", shelfErrors) { SpotifyCatalog.savedAlbums(50) }
                }
                val artists = async {
                    delay(1350L)
                    shelfOrEmpty("Artists", shelfErrors) { SpotifyCatalog.followedArtists(50) }
                }
                val loadedLikes = liked.await()
                if (generation != sessionGeneration) throw CancellationException("Retired library")
                val likedSongs = withSessionLikes(
                    loadedLikes.map { it.asPendingSong() },
                ).take(100)
                likedSongs.forEach(::registerSpotifyId)
                com.music.wavr.data.LikeState.seedLiked(
                    likedSongs.flatMap { listOfNotNull(it.videoId, it.spotifyId, it.spotifyTrackId) }.toSet(),
                )
                LibraryPage(
                    likedSongs = likedSongs,
                    librarySongs = top.await().map { it.asPendingSong() }
                        .onEach(::registerSpotifyId),
                    shelves = buildList {
                        // Liked Songs stays a normal row in this list, after
                        // the account's own playlists — never first/hero.
                        playlists.await()
                            .sortedBy { it.id == SpotifyLibrary.LIKED_ID }
                            .takeIf { it.isNotEmpty() }?.let { list ->
                            add(
                                HomeShelf(
                                    YtMusicRepository.PLAYLISTS_SHELF,
                                    list.map { playlist ->
                                        ShelfItem(
                                            title = playlist.name,
                                            subtitle = playlist.owner.orEmpty(),
                                            thumbnailUrl = playlist.imageUrl,
                                            videoId = null,
                                            browseId = SPOTIFY_PAGE_PREFIX + playlist.id,
                                        )
                                    },
                                ),
                            )
                        }
                        albums.await().takeIf { it.isNotEmpty() }?.let { list ->
                            add(
                                HomeShelf(
                                    "Albums",
                                    list.map { album ->
                                        ShelfItem(
                                            title = album.name,
                                            subtitle = album.artist,
                                            thumbnailUrl = album.imageUrl,
                                            videoId = null,
                                            browseId = SPOTIFY_ALBUM_PREFIX + album.id,
                                        )
                                    },
                                ),
                            )
                        }
                        artists.await().takeIf { it.isNotEmpty() }?.let { list ->
                            add(
                                HomeShelf(
                                    "Artists",
                                    list.map { artist ->
                                        ShelfItem(
                                            title = artist.name,
                                            subtitle = "Artist",
                                            thumbnailUrl = artist.imageUrl,
                                            videoId = null,
                                            browseId = SPOTIFY_ARTIST_PREFIX + artist.id,
                                        )
                                    },
                                ),
                            )
                        }
                    },
                )
            }
        }.getOrNull()
        if (generation != sessionGeneration || !spotifyPrimary()) return
        if (page == null || page.isEmpty) {
            if (coolingDown()) return
            if (previous == null) _library.value = UiState.Error(
                if (shelfErrors.isEmpty()) text(R.string.library_empty)
                else "Couldn’t refresh your library. Please try again.")
            return
        }
        if (shelfErrors.isEmpty()) {
            HomeFeedStore.save(page.shelves, AppSettings.spotifySpdcToken.value, "library:")
            libraryLastSuccess = android.os.SystemClock.elapsedRealtime()
            libraryRetry?.cancel()
            _library.value = UiState.Success(page)
        } else {
            val missing = previous?.shelves.orEmpty().filter { old -> page.shelves.none { it.title == old.title } }
            _library.value = UiState.Success(page.copy(
                likedSongs = if (shelfErrors.any { it.startsWith("Liked Songs:") } && previous != null)
                    withSessionLikes(previous.likedSongs) else page.likedSongs,
                librarySongs = page.librarySongs.ifEmpty { previous?.librarySongs.orEmpty() },
                shelves = page.shelves + missing,
            ))
            if (retry && SpotifyLibrary.rateLimitRemainingMs() > 0) coolingDown()
        }
    }

    private suspend fun fetchLibrary(identity: String?) {
        val next = YtMusicRepository.library().fold(
            onSuccess = { page ->
                // Liked Music is published with just its first page on the tab;
                // the rest of the collection is synced into LikeState here, in
                // this ViewModel's scope, so it is cancelled with the screen and
                // a liked track past the first page still reads as liked.
                page.likedContinuation?.let { token -> syncLikedMusic(identity, token) }
                if (page.isEmpty) UiState.Error(text(R.string.library_empty))
                else UiState.Success(page.copy(likedContinuation = null))
            },
            onFailure = { UiState.Error(it.friendly()) },
        )
        if (identity == listenerKey()) _library.value = next
    }

    /**
     * Follows Liked Music's continuation chain to exhaustion, seeding each
     * page's ids into [LikeState] so every liked track reads as liked.
     *
     * Scoped to [viewModelScope] — a re-fetch of the library cancels and
     * replaces it, and it dies with the screen. It only ever seeds ids, never
     * retaining the full songs for pages already behind the tab.
     *
     * [identity] is the listener this token belongs to, checked before every
     * page: [LikeState] is a single shared map, not scoped per account, so a
     * sync still in flight when the listener switches must stop rather than
     * go on seeding the old account's likes into the new one's session.
     */
    private fun syncLikedMusic(identity: String?, token: String) {
        likedSyncJob?.cancel()
        likedSyncJob = viewModelScope.launch {
            YtMusicRepository.syncLikedMusic(token) { next ->
                if (identity != listenerKey()) null else YtMusicRepository.moreSongs(next).getOrNull()
            }
        }
    }

    /**
     * The account's listening history.
     *
     * Loaded on each visit rather than cached: it is a page whose whole subject
     * is what happened most recently, and one that opened showing the state it
     * was in last time would be answering a different question. Guests get the
     * signed-out message straight away, since there is no account to have a
     * history on.
     */
    fun loadHistory() {
        // Spotify session is the sign-in now (1.11.50): Recently Played
        // must not gate on the old YouTube signed-in flag.
        if (spotifyPrimary()) {
            _history.value = UiState.Loading
            viewModelScope.launch {
                // Empty and failed are different states: collapsing both into
                // Error("Nothing played yet") made the TV show "Couldn't
                // Load / Nothing played yet" even when the session was fine
                // (and hid real failures behind the same message).
                val result = runCatching {
                    SpotifyCatalog.recentlyPlayed(limit = 50).map { it.asPendingSong() }
                }
                result.onFailure { Log.w("Wavr", "spotify recently played failed: ${it.message}") }
                _history.value = result.fold(
                    onSuccess = { songs -> UiState.Success(songs) },
                    onFailure = {
                        UiState.Error("Couldn't load recently played. Check the TV's connection, or sign in to Spotify again.")
                    },
                )
            }
            return
        }
        if (!_signedIn.value) {
            _history.value = UiState.Error(text(R.string.history_sign_in_required))
            return
        }
        val identity = listenerKey()
        _history.value = UiState.Loading
        viewModelScope.launch {
            val next = YtMusicRepository.history().fold(
                onSuccess = { songs ->
                    if (songs.isEmpty()) UiState.Error(text(R.string.history_empty))
                    else UiState.Success(songs)
                },
                onFailure = { UiState.Error(it.friendly()) },
            )
            if (identity == listenerKey()) _history.value = next
        }
    }

    /** Removes a track from the account's listening history via its feedback token. Optimistically removes it from the in-memory list on success; leaves the list untouched on failure. */
    fun removeFromHistory(token: String, onSuccess: () -> Unit = {}, onFailure: (Throwable) -> Unit = {}) {
        viewModelScope.launch {
            YtMusicRepository.removeFromHistory(token).onSuccess {
                // Optimistically remove only the first entry whose feedbackToken matches, so the list updates immediately without a loading flash
                val current = _history.value
                if (current is UiState.Success) {
                    _history.value = current.copy(data = current.data.filterNot { it.feedbackToken == token })
                }
                // Invalidate the in-memory history cache so the next load fetches fresh data from YouTube
                YtMusicRepository.invalidateHistoryCache()
                onSuccess()
            }.onFailure {
                // Keep the existing history list untouched — do NOT replace it with an error
                Log.w("Wavr", "removeFromHistory failed: ${it.message}")
                onFailure(it)
            }
        }
    }

    /** Recent searches, kept on device as rich entity records. */
    val searchHistory: StateFlow<List<SearchHistoryEntity>> = SearchHistory.recent

    /**
     * Records a full entity payload in the history — used when the user taps
     * a suggestion, result row, or typeahead card so the recents list shows
     * real artwork and metadata instead of raw text.
     */
    fun recordEntity(entity: SearchHistoryEntity) = SearchHistory.record(entity)

    /**
     * Records a track entity from a search hit.
     * Checks _typeaheadResults first (live media while typing), then _results
     * (committed search). Falls back to recording the raw query if no song data
     * is available.
     */
    fun recordSearch() {
        val q = _query.value.trim()
        if (q.isEmpty()) return
        // Prefer typeahead results — they are live and always available while typing.
        val fromTypeahead = _typeaheadResults.value.firstOrNull {
            it is SearchResult.TopTrack || it is SearchResult.Track
        }
        if (fromTypeahead is SearchResult.Track) {
            recordEntity(SearchHistoryEntity(
                id = fromTypeahead.song.videoId,
                title = fromTypeahead.song.title,
                subtitle = listOfNotNull(fromTypeahead.song.artist).joinToString(" · "),
                artworkUrl = fromTypeahead.song.thumbnailUrl,
                entityType = EntityType.TRACK,
            ))
            return
        }
        if (fromTypeahead is SearchResult.TopTrack) {
            recordEntity(SearchHistoryEntity(
                id = fromTypeahead.song.videoId,
                title = fromTypeahead.song.title,
                subtitle = listOfNotNull(fromTypeahead.song.artist).joinToString(" · "),
                artworkUrl = fromTypeahead.song.thumbnailUrl,
                entityType = EntityType.TRACK,
            ))
            return
        }
        // Fall back to committed search results.
        val topResult = (_results.value as? UiState.Success)?.data?.firstOrNull {
            it is SearchResult.TopTrack || it is SearchResult.Track
        }
        if (topResult is SearchResult.Track) {
            recordEntity(SearchHistoryEntity(
                id = topResult.song.videoId,
                title = topResult.song.title,
                subtitle = listOfNotNull(topResult.song.artist).joinToString(" · "),
                artworkUrl = topResult.song.thumbnailUrl,
                entityType = EntityType.TRACK,
            ))
        } else if (topResult is SearchResult.TopTrack) {
            recordEntity(SearchHistoryEntity(
                id = topResult.song.videoId,
                title = topResult.song.title,
                subtitle = listOfNotNull(topResult.song.artist).joinToString(" · "),
                artworkUrl = topResult.song.thumbnailUrl,
                entityType = EntityType.TRACK,
            ))
        } else {
            // Fallback: record as a raw-text entity for backwards compatibility
            recordEntity(SearchHistoryEntity(
                id = "q:$q",
                title = q,
                subtitle = "",
                artworkUrl = null,
                entityType = EntityType.TRACK,
            ))
        }
    }

    /**
     * Runs a term the user picked out of a list rather than typed — a recent
     * search, or one of [suggestions] — and floats it to the top of the
     * history. Picking is as deliberate as submitting, so it searches on the
     * spot.
     *
     * Recording happens downstream via [recordSearch] when the user actually
     * interacts with a result (taps a song, album, or artist card), which
     * ensures the saved entity carries real artwork and metadata instead of
     * a blank placeholder.
     */
    fun searchFor(term: String) {
        _query.value = term
        searchSubmitted = true
        _suggestions.value = emptyList()
        _typeaheadResults.value = emptyList()
        // Signed in, like any search the user commits to: an anonymous search
        // ranks by what is popular, not by what this account listens to. A
        // term picked here is a whole query, the same one YouTube Music's own
        // app files in history when its suggestion is tapped.
        runSearch()
    }

    fun removeSearch(id: String) = SearchHistory.remove(id)

    fun clearSearchHistory() = SearchHistory.clear()

    fun onQueryChange(newValue: String) {
        _query.value = newValue
        if (newValue.isBlank()) {
            searchSubmitted = false
            // Invalidate anything still in flight so a late answer cannot
            // repopulate the cleared field.
            newestRequestId.incrementAndGet()
            searchSession = null
            _suggestions.value = emptyList()
            _typeaheadResults.value = emptyList()
            _results.value = null
            addonSearchJob?.cancel()
            _addonResults.value = null
            // The list is about to switch from search results to recent
            // searches (or the empty state) — without this it can keep
            // whatever scroll offset the results list was left at, landing
            // the new, much shorter list somewhere other than the top.
            _searchScrollReset.value += 1
            return
        }
        // Reset the submission gate so the typeahead pipeline fires again.
        searchSubmitted = false
        // The Library source answers from the device on every keystroke (see
        // [libraryResults]); Spotify typeahead has nothing to add to it.
        // Non-Spotify sources keep the old typing search.
        if (_searchSource.value != SearchSource.SPOTIFY) {
            runSearch(fromTyping = true)
            return
        }
        // Single typing pipeline (1.11.83): the typeahead fetch below is the
        // search — it publishes suggestions, typeahead cards AND the full
        // results. Typing used to ALSO run runSearch(fromTyping) on its own
        // 400ms debounce, so every pause fired two identical
        // SpotifyCatalog.search(limit=30) calls racing/cancelling each other.
        // Invalidate any committed search still in flight so its late answer
        // cannot overwrite what typing is about to show.
        newestRequestId.incrementAndGet()
        searchSession = null
        _searchLoadingMore.value = false
        // The typed text is the first suggestion row immediately, before the
        // debounced Spotify search answers (see [startSpotifyTypeaheadPipeline]).
        // Keep the previous completions and results on screen meanwhile —
        // blanking them per keystroke is what made search feel slow.
        // Instant paint: exact/prefix cached rows for the text just typed go
        // up in this same frame, before any network answer (Spotishit-fast).
        val instantKey = cacheKey(newValue.trim(), _filter.value)
        // Prefix rows paint filtered to the text just typed (Spotishit's
        // hitsOfShorterText): every typed word must appear in the row,
        // so stale prefix rows never lead the list.
        val typedWords = newValue.trim().lowercase(Locale.ROOT)
            .split(Regex("\\s+")).filter { it.isNotEmpty() }
        val cachedMatches = (searchCache.get(instantKey)?.rows ?: prefixMatch(newValue.trim(), _filter.value)
            ?.filter { row ->
                val haystack = when (row) {
                    is SearchResult.TopTrack -> "${row.song.title} ${row.song.artist}"
                    is SearchResult.Track -> "${row.song.title} ${row.song.artist}"
                    is SearchResult.Browse -> "${row.item.title} ${row.item.subtitle}"
                }.lowercase(Locale.ROOT)
                typedWords.all { it in haystack }
            })
            ?.takeIf { it.isNotEmpty() }
        val immediate = cachedMatches ?: if (_filter.value == SearchFilter.ALL || _filter.value == SearchFilter.SONGS) {
            val library = (_library.value as? UiState.Success)?.data
            val recent = (_home.value as? UiState.Success)?.data.orEmpty()
                .firstOrNull { it.title == "Recently played" }?.items.orEmpty().asSequence().mapNotNull { item ->
                    val id = item.videoId ?: return@mapNotNull null
                    Song(id, item.title, item.subtitle.substringBefore(" · "), item.thumbnailUrl,
                        spotifyId = item.spotifyId, durationText = item.durationText)
                }
            (recent + library?.likedSongs.orEmpty().asSequence() + library?.librarySongs.orEmpty().asSequence())
                .take(600).filter { song -> typedWords.all { word ->
                    song.title.contains(word, true) || song.artist.contains(word, true)
                } }.distinctBy { it.spotifyId ?: it.videoId }.take(TYPEAHEAD_MAX_RESULTS)
                .map { SearchResult.Track(it) }.toList()
        } else emptyList()
        _typeaheadResults.value = immediate.take(TYPEAHEAD_MAX_RESULTS)
        _results.value = if (immediate.isEmpty()) UiState.Loading else UiState.Success(immediate)
        _suggestions.value = (listOf(newValue) + _suggestions.value.drop(1))
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase(Locale.ROOT) }
            .take(8)
        suggestRequests.tryEmit(newValue)
    }

    /**
     * Commits the current query text: clears suggestions/typeahead, runs the
     * full search, and records the term in history for future recall.
     */
    fun submitSearch() {
        val q = _query.value.trim()
        if (q.isEmpty() || _searchSource.value == SearchSource.LIBRARY) return
        searchSubmitted = true
        _suggestions.value = emptyList()
        _typeaheadResults.value = emptyList()
        if (_searchSource.value == SearchSource.ADDONS) {
            runAddonSearch(q)
            return
        }
        runSearch(refresh = true)
    }

    /**
     * Asks every enabled addon for [q] in parallel. A slow or failing addon
     * only costs its own rows; the list is the rest of them, round-robin so
     * no single catalogue buries the others.
     */
    private fun runAddonSearch(q: String) {
        SearchHistory.recordAddonQuery(q)
        addonSearchJob?.cancel()
        _searchScrollReset.value += 1
        // Every enabled addon, including ones the connection's quality setting
        // skips for playback: their rows are still worth seeing, and the
        // search page dims them and says why on a tap — see `isBlocked` there.
        // Addon servers, NoteBurner (an addon under its own kind) and the
        // built-in SoundCloud: every catalogue the listener can search by
        // hand. Lossless/JioSaavn stay substitution-only, as before.
        val addons = SourceRegistry.active().filter {
            it is AddonSource || it.kind == SourceKind.SOUNDCLOUD
        }
        if (addons.isEmpty()) {
            _addonResults.value = UiState.Error(text(R.string.search_addons_none))
            return
        }
        _addonResults.value = UiState.Loading
        addonSearchJob = viewModelScope.launch {
            val perAddon = coroutineScope {
                addons.map { addon ->
                    async {
                        withTimeoutOrNull(ADDON_SEARCH_TIMEOUT_MS) {
                            runCatching { addon.search(q, limit = ADDON_SEARCH_LIMIT) }.getOrDefault(emptyList())
                        } ?: emptyList()
                    }
                }.map { it.await() }
            }
            val merged = buildList {
                val longest = perAddon.maxOfOrNull { it.size } ?: 0
                for (i in 0 until longest) perAddon.forEach { rows -> rows.getOrNull(i)?.let(::add) }
            }
            _addonResults.value = UiState.Success(merged)
        }
    }

    /**
     * Points the Search tab at Spotify, the Local Music folder, or addons.
     *
     * The query carries over: whatever is in the field is answered again by
     * the source just picked, so flipping is a way to compare the two rather
     * than a reset.
     */
    fun setSearchSource(source: SearchSource) {
        if (_searchSource.value == source) return
        _searchSource.value = source
        _suggestions.value = emptyList()
        _typeaheadResults.value = emptyList()
        _searchScrollReset.value += 1
        when (source) {
            SearchSource.LIBRARY -> loadLibrarySongs()
            SearchSource.SPOTIFY -> submitSearch()
            SearchSource.ADDONS -> if (_query.value.isNotBlank()) submitSearch()
        }
    }

    /**
     * Reads the Local Music folder for the Library source. Re-read on every
     * switch to it, so files added since — or a permission granted since —
     * are in the next answer; the last list stays up meanwhile.
     */
    fun loadLibrarySongs() {
        viewModelScope.launch {
            val context = getApplication<Application>()
            _librarySongs.value = if (!LocalMediaRepository.hasStoragePermission(context)) {
                UiState.Error(text(R.string.storage_required_read))
            } else {
                runCatching { LocalMediaRepository.getLocalMusic(context) }.fold(
                    onSuccess = { songs ->
                        if (songs.isEmpty()) UiState.Error(text(R.string.no_local_audio_found))
                        else UiState.Success(songs)
                    },
                    onFailure = { UiState.Error(text(R.string.no_local_audio_found)) },
                )
            }
        }
    }

    fun onFilterChange(value: SearchFilter) {
        if (_filter.value == value) return
        _filter.value = value
        searchSubmitted = true
        // A tab already fetched for this query is shown from the cache rather
        // than asked again; one that has not been is fetched signed in, so its
        // ranking is the account's like the rest of the search.
        runSearch()
    }

    /**
     * A search asked for, as a request the pipeline below decides what to do
     * with.
     *
     * [requestId] is what makes a late answer harmless: a response is only
     * written to the screen if its id is still the newest one asked for.
     *
     * [refresh] sends the request even when this exact query is cached: an
     * explicit submit is what files the query in the account's history, and
     * what the user reaches for to get a fresh answer.
     */
    private data class SearchRequest(
        val query: String,
        val filter: SearchFilter,
        val requestId: Long,
        val refresh: Boolean = false,
        /**
         * Asked for by typing rather than by an explicit submit, so it waits out
         * [TYPING_SEARCH_DEBOUNCE_MS] first. The last keystroke wins: the
         * debounce drops the ones in between before they cost a request.
         */
        val fromTyping: Boolean = false,
    )

    private fun cacheKey(query: String, filter: SearchFilter) = "${filter.name}:$query"

    /**
     * The results of the longest earlier query this one starts with — near
     * enough to leave up while the narrower search runs.
     */
    private fun prefixMatch(query: String, filter: SearchFilter): List<SearchResult>? {
        val prefix = "${filter.name}:"
        return searchCache.snapshot()
            .filterKeys { it.startsWith(prefix) && query.startsWith(it.removePrefix(prefix), true) }
            .maxByOrNull { it.key.length }
            ?.value
            ?.rows
    }

    private fun runSearch(refresh: Boolean = false, fromTyping: Boolean = false) {
        val query = _query.value
        if (query.isBlank()) {
            // Nothing in flight can still be waiting to overwrite this: the
            // id it would be checked against has already moved past it.
            newestRequestId.incrementAndGet()
            searchSession = null
            _searchLoadingMore.value = false
            _results.value = null
            return
        }
        val id = newestRequestId.incrementAndGet()
        _searchScrollReset.value += 1
        searchSession = null
        _searchLoadingMore.value = false
        searchRequests.tryEmit(SearchRequest(query, _filter.value, id, refresh, fromTyping))
    }

    /**
     * The search pipeline, started once and left running for the lifetime of
     * the view model.
     *
     * The point of it being one long-lived collector is that a new search no
     * longer cancels the request before it out of a fresh coroutine.
     * Cancelling a call mid-flight tears down its socket, and on a pooled HTTP
     * client that is felt by whatever picks that connection up next — which is
     * how one search could end in "Software caused connection abort" for a
     * request that was never itself in any trouble.
     *
     * There is no debounce here any more, and nothing to absorb: a search is
     * only ever asked for by a deliberate act — the search button, a
     * suggestion or history row, a filter tab — so the request that arrives is
     * already the one the user meant, and making them wait out a timer for it
     * would be a delay with nothing behind it. Spotify typing goes through
     * the single [startSpotifyTypeaheadPipeline], which publishes results
     * itself; this pipeline serves submit, filter tabs, history picks and
     * non-Spotify typing.
     */
    @OptIn(FlowPreview::class)
    private fun startSearchPipeline() = viewModelScope.launch {
        searchRequests
            // Typing gets the pause it needs; a submit goes out at once. The
            // debounce is what makes a search start while he is still typing
            // instead of waiting for the keyboard's search key.
            .debounce { request -> if (request.fromTyping) TYPING_SEARCH_DEBOUNCE_MS else 0L }
            .collectLatest { request ->
                // Trimmed, so submit/filter/history share cache entries with
                // the typing pipeline, which also trims.
                val query = request.query.trim()
                val key = cacheKey(query, request.filter)
                // Something to look at immediately: the exact answer if this
                // query has been run before, otherwise the closest earlier
                // one. Only fall back to a spinner with neither.
                val exact = searchCache.get(key)
                // Rows the typeahead already fetched for this exact text are a
                // real answer, not a placeholder: paint them and let the full
                // search replace them when it lands.
                val typed = _typeaheadResults.value
                    .takeIf {
                        request.fromTyping &&
                            it.isNotEmpty() &&
                            _query.value.trim().equals(query, ignoreCase = true)
                    }
                // Last resort: whatever is already on screen stays up while
                // the fetch runs instead of blanking to a spinner.
                val onScreen = (_results.value as? UiState.Success)?.data
                    ?.takeIf { it.isNotEmpty() }
                val cached = exact?.rows ?: prefixMatch(query, request.filter) ?: typed ?: onScreen
                _results.value = cached?.let { UiState.Success(it) } ?: UiState.Loading
                // An explicit submit still has to reach the server even when
                // the same query is cached: that call is what records it in
                // the account's history.
                if (exact != null && !request.refresh) {
                    searchSession = SearchSession(key, request.requestId, request.filter, exact.continuation)
                    return@collectLatest
                }

                if (request.filter.requiresAuth && !spotifyPrimary()) {
                    _results.value = UiState.Error(text(R.string.library_sign_in_description))
                    return@collectLatest
                }

                // Search is YouTube's alone. A module is a *substitution*
                // layer, not a catalogue to browse: it never has cover art,
                // radio, related tracks or an album page, so its rows arrived
                // in the results list looking like YouTube's and then behaved
                // nothing like them. Every track found here takes the ordinary
                // YouTube path and is handed to the module at playback time —
                // see [SourceResolver.substituteForYouTube] — which upgrades
                // the ones it holds without any of them having to be a
                // separate row to pick between.
                // Spotify-primary: search reads Spotify's catalogue. Rows
                // are pending Spotify rows; tapping resolves the audio
                // match. A Spotify failure falls back to YouTube search,
                // logged — never a dead Search tab.
                if (_searchSource.value == SearchSource.SPOTIFY) {
                    // Signed-out search works on the anonymous token.
                    val searchResult = runCatching {
                        withTimeoutOrNull(6_000L) { spotifySearchRowsRetryingBusy(query, request.filter) }
                            ?: error("Search timed out")
                    }
                    searchResult.onFailure { failure ->
                        if (failure is CancellationException) throw failure
                        Log.w(
                            "Wavr",
                            "Spotify search '$query' failed: ${failure.message}",
                            failure,
                        )
                    }
                    val spotifyRows = searchResult.getOrNull()
                    if (request.requestId != newestRequestId.get()) return@collectLatest
                    if (!spotifyRows.isNullOrEmpty()) {
                        searchCache.put(
                            key,
                            SearchCacheEntry(spotifyRows, null),
                        )
                        searchSession = SearchSession(key, request.requestId, request.filter, null)
                        _results.value = UiState.Success(spotifyRows)
                        return@collectLatest
                    }
                    // Keep any rows already on screen; with nothing to show,
                    // a plain message — never the raw busy/429 text.
                    if (cached.isNullOrEmpty()) {
                        _results.value = UiState.Error(searchResult.exceptionOrNull()?.friendly() ?: text(R.string.no_results))
                    }
                    return@collectLatest
                }
                // Signed in whenever there is an account: YouTube ranks a
                // search by the listener's history, and an anonymous one is
                // what filled results with songs the user never plays.
                val result = YtMusicRepository.searchPage(query, request.filter, anonymous = false)
                // A search that has been superseded shouldn't land on screen,
                // whether it succeeded or failed.
                if (request.requestId != newestRequestId.get()) return@collectLatest
                _results.value = result.fold(
                    onSuccess = { page -> published(page, key, request.requestId) },
                    onFailure = { failure -> UiState.Error(failure.friendly()) },
                )
            }
    }

    /**
     * Continues the visible search only when the list reaches its end. This is
     * deliberately separate from the first-page request: waiting for every
     * continuation was the reason a search sat on a spinner for seconds.
     */
    fun loadMoreSearchResults() {
        if (spotifyPrimary()) return
        val session = searchSession ?: return
        val token = session.continuation ?: return
        if (_searchLoadingMore.value) return
        _searchLoadingMore.value = true
        viewModelScope.launch {
            val next = YtMusicRepository.searchContinuation(token, session.filter)
            val stillCurrent = searchSession == session && session.requestId == newestRequestId.get()
            if (stillCurrent) {
                next.onSuccess { page ->
                    val current = (_results.value as? UiState.Success)?.data.orEmpty()
                    val merged = (current + page.rows).distinctBy(::searchResultKey)
                    searchCache.put(session.key, SearchCacheEntry(merged, page.continuation))
                    searchSession = session.copy(continuation = page.continuation)
                    _results.value = UiState.Success(merged)
                }
                _searchLoadingMore.value = false
            }
        }
    }

    /**
     * The single typing pipeline (1.11.83): typing debounces
     * [TYPEAHEAD_DEBOUNCE_MS], then ONE [SpotifyCatalog.search] (via
     * [spotifySearchRows], official-first ranking inside) feeds the text
     * suggestion rows, the playable typeahead cards AND the full results —
     * typing no longer also fires runSearch(fromTyping) into a second,
     * duplicate search. The current filter is honoured, so typing under
     * Songs/Albums/Artists/Playlists narrows that tab directly.
     *
     * A query already in [searchCache] (typed before, submitted, or a
     * filter tab revisited) publishes instantly with no network. A failure
     * is logged with its real message and leaves the previous results and
     * suggestions standing — no raw busy/429 ever reaches the screen; it
     * never reopens over a committed search.
     */
    @OptIn(FlowPreview::class)
    private fun startSpotifyTypeaheadPipeline() = viewModelScope.launch {
        // Local matches appear immediately. Coalesce rapid typing before remote lookup.
        val lock = Any()
        var running = 0
        var waiting: String? = null
        val retried = mutableSetOf<String>()

        suspend fun process(input: String) {
            val q = input.trim()
            // Only the exact current text is worth a round trip; a
            // queued prefix the typist already passed is dropped, as
            // Spotishit's waiting slot drops it. In-flight requests
            // are never cancelled - their answers are dropped below.
            if (q.isEmpty() || searchSubmitted ||
                _searchSource.value != SearchSource.SPOTIFY ||
                _query.value.trim() != q
            ) {
                return
            }
            val filter = _filter.value
            val key = cacheKey(q, filter)
            val rows = searchCache.get(key)?.rows ?: run {
                // Signed-out typeahead works on the anonymous token.
                val fetched = try {
                    withTimeoutOrNull(4_500L) { spotifySearchRowsRetryingBusy(q, filter, fast = true) }
                        ?: error("Search timed out")
                } catch (failure: CancellationException) {
                    throw failure
                } catch (failure: Exception) {
                    Log.w(
                        "Wavr",
                        "Spotify typeahead '$q' failed: ${failure.message}",
                        failure,
                    )
                    // One quiet retry if this text is still current:
                    // a busy/refused moment must recover by itself,
                    // never sit on screen as an error. Rows already
                    // up stay up meanwhile.
                    if (!searchSubmitted && _query.value.trim() == q && _filter.value == filter &&
                        _results.value is UiState.Loading && failure !is com.music.wavr.data.spotify.SpotifyRateLimitedException) {
                        _results.value = UiState.Error(failure.friendly())
                    }
                    if (synchronized(lock) { retried.add(q.lowercase(Locale.ROOT)) }) {
                        viewModelScope.launch {
                            delay(
                                if (failure is com.music.wavr.data.spotify.SpotifyRateLimitedException) {
                                    failure.retryAfterMs.coerceIn(1_200L, 4_000L)
                                } else 1_800L,
                            )
                            if (!searchSubmitted && _query.value.trim() == q) {
                                suggestRequests.tryEmit(q)
                            }
                        }
                    }
                    return
                }
                if (fetched.isNotEmpty()) {
                    synchronized(lock) { retried.remove(q.lowercase(Locale.ROOT)) }
                    searchCache.put(key, SearchCacheEntry(fetched, null))
                }
                fetched
            }
            // The field is live throughout: drop answers typed past,
            // and never repopulate over a committed search.
            if (searchSubmitted || _query.value.trim() != q || _filter.value != filter || _searchSource.value != SearchSource.SPOTIFY) return
            _typeaheadResults.value = rows.take(TYPEAHEAD_MAX_RESULTS)
            if (rows.isNotEmpty()) {
                _results.value = UiState.Success(rows)
            } else if ((_results.value as? UiState.Success)?.data.isNullOrEmpty()) {
                _results.value = UiState.Error(text(R.string.no_results))
            }
            _suggestions.value = (
                listOf(input) + rows.mapNotNull { row ->
                    when (row) {
                        is SearchResult.TopTrack -> row.song.title
                        is SearchResult.Track -> row.song.title
                        is SearchResult.Browse -> row.item.title
                    }
                }
                ).filter { it.isNotBlank() }
                .distinctBy { it.lowercase(Locale.ROOT) }
                .take(8)
        }

        fun launchSuggest(input: String) {
            viewModelScope.launch {
                try {
                    process(input)
                } finally {
                    val next = synchronized(lock) {
                        running--
                        val queued = waiting
                        waiting = null
                        if (queued != null) running++
                        queued
                    }
                    if (next != null) launchSuggest(next)
                }
            }
        }

        suggestRequests.debounce(TYPEAHEAD_DEBOUNCE_MS).collect { input ->
            val startNow = synchronized(lock) {
                if (running < 1) {
                    running++
                    true
                } else {
                    waiting = input
                    false
                }
            }
            if (startNow) launchSuggest(input)
        }
    }

    /** Warm Spotify search (token + connection) when Search opens. */
    fun warmSearch() {
        viewModelScope.launch { runCatching { SpotifyCatalog.warmSearch() } }
    }

    /**
     * [spotifySearchRows] with one quiet retry when Spotify says busy /
     * rate-limited — Spotishit waits and retries internally instead of
     * surfacing the busy error, so wavr does the same. The delay is
     * cancellable: a newer keystroke (collectLatest) abandons the retry.
     */
    private suspend fun spotifySearchRowsRetryingBusy(
        query: String,
        filter: SearchFilter,
        fast: Boolean = false,
    ): List<SearchResult> = try {
        spotifySearchRows(query, filter, fast)
    } catch (failure: CancellationException) {
        throw failure
    } catch (failure: Exception) {
        val message = failure.message.orEmpty()
        val busy = message.contains("busy", ignoreCase = true) ||
            message.contains("429") ||
            message.contains("rate", ignoreCase = true)
        if (!busy) throw failure
        if (fast) throw failure
        delay(BUSY_RETRY_DELAY_MS)
        spotifySearchRows(query, filter)
    }

    /** Spotify search rows for [filter]; VIDEOS has no Spotify meaning, so it reads as songs. */
    private suspend fun spotifySearchRows(
        query: String,
        filter: SearchFilter,
        fast: Boolean = false,
    ): List<SearchResult> {
        val results = SpotifyCatalog.search(query, limit = if (fast) 12 else 30, fast = fast)
        // Official first: title starting with the query (52 -> 52 Bars)
        // above sped/slowed/karaoke/cover twins, stable otherwise.
        val q = query.trim().lowercase()
        val derivatives = listOf(
            "sped", "slowed", "karaoke", "cover", "tribute", "nightcore",
            "reverb", "instrumental", "remix",
        ).filter { it !in q }
        val rankedTracks = results.tracks.sortedByDescending { track ->
            val title = track.title.lowercase()
            var score = 0
            if (title == q) score += 100
            else if (title.startsWith("$q ") || title.startsWith("$q-") || title.startsWith("$q(")) score += 80
            else if (title.startsWith(q)) score += 60
            else if (q in title) score += 30
            // "teri yaad a" against "Teri Yaad": the query runs past the
            // title, so no prefix test fires and unrelated rows led.
            // Token-wise: every query word prefix-matches a title word
            // (or the title is a word-prefix of the query) ranks just
            // under a plain title prefix.
            val titleWords = title.split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
            val queryWords = q.split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
            if (queryWords.isNotEmpty() && titleWords.isNotEmpty() &&
                queryWords.all { qw -> titleWords.any { it.startsWith(qw) || (it.length >= 2 && qw.startsWith(it)) } }
            ) {
                score += 55
            }
            val artistLower = track.artist.lowercase()
            if (artistLower.isNotEmpty() && (artistLower == q || q in artistLower)) score += 20
            if (derivatives.any { it in title }) score -= 50
            score
        }
        val tracks = rankedTracks.map { track ->
            track.asPendingSong().also(::registerSpotifyId)
        }
        return when (filter) {
            SearchFilter.SONGS, SearchFilter.VIDEOS, SearchFilter.LIBRARY ->
                tracks.map { SearchResult.Track(it) }
            SearchFilter.ALBUMS -> results.albums.map { album ->
                SearchResult.Browse(
                    BrowseItem(
                        browseId = SPOTIFY_ALBUM_PREFIX + album.id,
                        title = album.name,
                        subtitle = album.artist,
                        thumbnailUrl = album.imageUrl,
                        type = BrowseType.ALBUM,
                    ),
                )
            }
            SearchFilter.ARTISTS -> results.artists.map { artist ->
                SearchResult.Browse(
                    BrowseItem(
                        browseId = SPOTIFY_ARTIST_PREFIX + artist.id,
                        title = artist.name,
                        subtitle = "Artist",
                        thumbnailUrl = artist.imageUrl,
                        type = BrowseType.ARTIST,
                    ),
                )
            }
            SearchFilter.PLAYLISTS -> results.playlists.map { playlist ->
                SearchResult.Browse(
                    BrowseItem(
                        browseId = SPOTIFY_PAGE_PREFIX + playlist.id,
                        title = playlist.name,
                        subtitle = playlist.owner.orEmpty(),
                        thumbnailUrl = playlist.imageUrl,
                        type = BrowseType.PLAYLIST,
                    ),
                )
            }
            SearchFilter.ALL -> buildList {
                tracks.firstOrNull()?.let { add(SearchResult.TopTrack(it)) }
                addAll(tracks.drop(1).take(5).map { SearchResult.Track(it) })
                addAll(
                    results.artists.take(4).map { artist ->
                        SearchResult.Browse(
                            BrowseItem(
                                browseId = SPOTIFY_ARTIST_PREFIX + artist.id,
                                title = artist.name,
                                subtitle = "Artist",
                                thumbnailUrl = artist.imageUrl,
                                type = BrowseType.ARTIST,
                            ),
                        )
                    },
                )
                addAll(tracks.drop(6).take(9).map { SearchResult.Track(it) })
                addAll(
                    results.artists.drop(4).take(1).map { artist ->
                        SearchResult.Browse(
                            BrowseItem(
                                browseId = SPOTIFY_ARTIST_PREFIX + artist.id,
                                title = artist.name,
                                subtitle = "Artist",
                                thumbnailUrl = artist.imageUrl,
                                type = BrowseType.ARTIST,
                            ),
                        )
                    },
                )
                addAll(
                    results.albums.take(8).map { album ->
                        SearchResult.Browse(
                            BrowseItem(
                                browseId = SPOTIFY_ALBUM_PREFIX + album.id,
                                title = album.name,
                                subtitle = album.artist,
                                thumbnailUrl = album.imageUrl,
                                type = BrowseType.ALBUM,
                            ),
                        )
                    },
                )
                addAll(
                    results.playlists.take(8).map { playlist ->
                        SearchResult.Browse(
                            BrowseItem(
                                browseId = SPOTIFY_PAGE_PREFIX + playlist.id,
                                title = playlist.name,
                                subtitle = playlist.owner.orEmpty(),
                                thumbnailUrl = playlist.imageUrl,
                                type = BrowseType.PLAYLIST,
                            ),
                        )
                    },
                )
            }
        }
    }

    /** Caches and publishes the initial result page without waiting for later pages. */
    private fun published(
        page: YtMusicRepository.SearchPage,
        key: String,
        requestId: Long,
    ): UiState<List<SearchResult>> {
        val rows = page.rows
        if (rows.isEmpty()) return UiState.Error(text(R.string.no_results))
        searchCache.put(key, SearchCacheEntry(rows, page.continuation))
        searchSession = SearchSession(key, requestId, _filter.value, page.continuation)
        prefetchTopResult(rows)
        return UiState.Success(rows)
    }

    private fun searchResultKey(row: SearchResult): String = when (row) {
        is SearchResult.TopTrack -> "v:${row.song.videoId}"
        is SearchResult.Track -> "v:${row.song.videoId}"
        is SearchResult.Browse -> "b:${row.item.browseId}"
    }

    /**
     * The enabled non-YouTube sources, asked at the same time and returned
     * split at YouTube's own place in the order.
     *
     * The split is what makes the Sources screen's ordering visible where it
     * matters most. A library server ranked above YouTube puts its own copies
     * at the top of the results — which is the whole point of ranking it there —
     * and one ranked below appears under them instead.
     *
     * Only the Songs filter fans out: albums, artists and playlists are
     * browse-shaped, and [MusicSource] deliberately answers for tracks only.
     *
     * Asked of the playback list rather than every enabled source, so a result
     * offered here is one this connection's ceiling would actually let play —
     * a row that can only be tapped into a YouTube stream is a lie about where
     * the track is coming from.
     */
    private suspend fun sourceResults(
        query: String,
        filter: SearchFilter,
    ): Pair<List<SearchResult>, List<SearchResult>> = coroutineScope {
        if (filter != SearchFilter.SONGS) return@coroutineScope emptyList<SearchResult>() to emptyList()
        val active = SourceRegistry.activeForPlayback()
        val youtubeRank = active.indexOfFirst { it.kind == SourceKind.YOUTUBE }
            .let { if (it < 0) active.size else it }

        val answers = active
            .filter { it.kind != SourceKind.YOUTUBE }
            .map { source ->
                source to async {
                    // Per-source, so one slow or unreachable server delays the
                    // results by at most this much rather than for as long as
                    // its socket takes to give up.
                    runCatching {
                        withTimeout(SOURCE_SEARCH_TIMEOUT_MS) { source.search(query, SOURCE_SEARCH_LIMIT) }
                    }.getOrDefault(emptyList())
                }
            }

        val above = mutableListOf<SearchResult>()
        val below = mutableListOf<SearchResult>()
        answers.forEach { (source, job) ->
            val rows = job.await().map { SearchResult.Track(it) }
            val rank = active.indexOfFirst { it.configId == source.configId }
            if (rank in 0 until youtubeRank) above += rows else below += rows
        }
        above to below
    }

    /**
     * Warms the stream URL for the top song result the instant results land,
     * not when it's tapped. [AudioCache] gives a head start to whatever's
     * already queued; a fresh search has nothing queued yet, and the top
     * result is overwhelmingly what gets tapped — see [play][MainActivity.play].
     * The exact search result is warmed because video tracks now play their
     * own audio by default; catalogue matching is only requested manually.
     */
    private fun prefetchTopResult(rows: List<SearchResult>) {
        val song = rows.firstNotNullOfOrNull {
            when (it) {
                is SearchResult.TopTrack -> it.song
                is SearchResult.Track -> it.song
                is SearchResult.Browse -> null
            }
        } ?: return
        // Direct Source Stream fetches nothing before it is played. Warming
        // here would also pin JioSaavn's quick answer ahead of the addon.
        if (DirectSourceGate.isActive()) return
        viewModelScope.launch {
            runCatching {
                val audio = song
                // A source-backed row resolves through its own source already
                // and never takes the YouTube path — warming either half of
                // this for one would be work nothing asks for.
                if (SourceRegistry.parseTrackKey(audio.videoId) != null) return@runCatching
                // JioSaavn first, on the same reasoning as the queue's
                // read-ahead: it is the copy that will actually be played if it
                // has the track, so warming YouTube's URL instead warms the one
                // that loses. Pinned through [StreamChoice] so playback opens
                // this very stream rather than racing for it again — see
                // [SourceResolver.prefetchSubstitute], which requires it.
                val warmed = SourceResolver.prefetchSubstitute(
                    TrackMatcher.Target(
                        title = audio.title,
                        artist = audio.artist,
                        durationSec = TrackMatcher.secondsOf(audio.durationText),
                        album = audio.albumName,
                        isExplicit = audio.isExplicit,
                        isVideo = audio.isVideo,
                    ),
                )
                if (warmed != null) {
                    StreamChoice.remember(audio.videoId, warmed, substituted = true)
                    return@runCatching
                }
                // Disabled, or hasn't got it: the tap path falls back to
                // YouTube, so that is what is worth having ready.
                StreamResolver.resolve(audio.videoId)
            }
        }
    }

    companion object {
        /** Today's Top Picks row, kept so the next launch paints it before any request. */
        private const val TOP_PICKS_FILE = "top_picks_v4.json"

        /** Per-addon budget for the Addons search tab; a slow addon is left out, not waited on. */
        private const val ADDON_SEARCH_TIMEOUT_MS = 12_000L

        /**
         * Hard cap on one automatic lyrics lookup: the repository's 7s
         * pick deadline plus its three 3s lazy last-resort caps, with
         * room for the cache read — a cap shorter than the race it wraps
         * cancels the race it was meant to bound.
         */
        private const val LYRICS_LOOKUP_CAP_MS = 18_000L
        private const val ADDON_SEARCH_LIMIT = 20

        /** How many Spotify tracks are looked up on YouTube Music at once. */
        private const val SPOTIFY_MATCH_PARALLELISM = 10

        /** Pull-to-refresh hard cap: spinner clears by then, whatever Spotify does. */
        private const val REFRESH_TIMEOUT_MS = 30_000L

        /** Artist-page rows matched eagerly; the rest resolve on tap. */
        private const val ARTIST_MATCH_CAP = 60

        /**
         * How long a keystroke waits before the typeahead is asked about it.
         *
         * Not the search's timer — searches aren't on a timer any more. This
         * one only stops a fast typist spending a round trip per letter, so it
         * wants to be as short as it can be while still collapsing a burst:
         * long enough that "cold" isn't four lookups, short enough that the
         * list is up by the time the thumb has left the key.
         */
        // 90ms coalesces a burst of letters into one request; firing a
        // full search per letter is what earned the 429 + skeleton.
        const val TYPEAHEAD_DEBOUNCE_MS = 280L

        /**
         * How long typing settles before a search is asked for. Long enough that
         * "on top" is one request rather than six, short enough that the results
         * are up before the thumb leaves the keyboard.
         */
        const val TYPING_SEARCH_DEBOUNCE_MS = 0L

        /** One quiet wait-and-retry when Spotify answers busy/429; never shown. */
        const val BUSY_RETRY_DELAY_MS = 700L

        /**
         * Maximum number of live media results shown in the typeahead dropdown.
         * Enough to give variety without making the list unscrollable.
         */
        const val TYPEAHEAD_MAX_RESULTS = 15

        const val SEARCH_CACHE_ENTRIES = 100

        /**
         * How long any one source gets to answer a search.
         *
         * Short on purpose: these run alongside the YouTube search, and their
         * only job is to be *there* when it lands. A home server reached over
         * a VPN that takes eight seconds has effectively not answered, and
         * holding the whole result list for it would make search feel worse
         * for the sake of results the user can still get by searching again.
         */
        const val SOURCE_SEARCH_TIMEOUT_MS = 4000L

        /** Enough to be worth scrolling, short enough not to bury YouTube's own rows. */
        const val SOURCE_SEARCH_LIMIT = 12

        /**
         * What a page with an empty listing says.
         *
         * Named because it is a state one can be got *out* of, not just a
         * message: an own playlist with nothing in it lands here, and adding the
         * first track to it has to be able to tell "this page is empty" apart
         * from "this page failed to load" — see [appendToOpenPlaylist].
         */

        /**
         * What a downloaded playlist's page says once the files under it are
         * gone.
         *
         * A record here outlives the folder it names — the user is expected to
         * manage Downloads with a file manager — so this is a state its page has
         * to be able to reach, not an error. Named because three places say it:
         * the page, its refresh, and the long-press menu that queues it without
         * opening it.
         */

        fun browseTypeOf(browseId: String, fallback: BrowseType = BrowseType.OTHER): BrowseType = when {
            // Built for playlists, but an album downloaded whole opens through
            // the same prefix, and its page should read as the album it is.
            browseId.startsWith(Downloads.PLAYLIST_PREFIX) ->
                Downloads.recordIdOf(browseId)
                    ?.let { Downloads.collections.value[it] }
                    ?.takeIf { !it.playlist }
                    ?.let { BrowseType.ALBUM }
                    ?: BrowseType.PLAYLIST
            browseId.startsWith(LocalGroups.PREFIX) -> LocalGroups.typeOf(browseId) ?: fallback
            browseId.startsWith(OfflinePlaylists.PREFIX) -> BrowseType.PLAYLIST
            browseId.startsWith("UC") -> BrowseType.ARTIST
            browseId.startsWith("MPREb") || browseId.startsWith("VLOLAK") || browseId.startsWith("OLAK") -> BrowseType.ALBUM
            browseId.startsWith("VL") || browseId.startsWith("PL") -> BrowseType.PLAYLIST
            else -> fallback
        }
    }

    /**
     * A remote file library behind a `local:` page: how to list it and what
     * an empty listing says. One entry per library keeps the detail loader,
     * the refresher and the queue collector from each repeating the switch —
     * a third library adds one line here and nothing anywhere else.
     */
    private data class RemoteLibrary(
        val emptyRes: Int,
        val songs: suspend () -> List<Song>,
    )

    private fun remoteLibrary(browseId: String): RemoteLibrary? = when (browseId) {
        com.music.wavr.data.webdav.WebDavConfig.BROWSE_ID ->
            RemoteLibrary(
                R.string.webdav_empty,
                com.music.wavr.data.webdav.WebDavRepository::getSongs,
            )
        com.music.wavr.data.smb.SmbConfig.BROWSE_ID ->
            RemoteLibrary(
                R.string.smb_empty,
                com.music.wavr.data.smb.SmbRepository::getSongs,
            )
        else -> null
    }

    private suspend fun remoteSongsState(remote: RemoteLibrary): UiState<List<Song>> =
        com.music.wavr.data.remote.RemoteListing.state(runCatching { remote.songs() }, text(remote.emptyRes))

    /**
     * Re-reads an open remote-library page after its server settings change.
     * A no-op when the page isn't open — the next visit lists fresh anyway.
     */
    private fun reloadRemoteDetail(browseId: String) {
        if (_detailStack.value.any { page -> page.browseId == browseId }) {
            reloadLocalDetail(browseId)
        }
    }

    fun openDetail(
        browseId: String,
        title: String,
        subtitle: String = "",
        thumbnailUrl: String? = null,
        type: BrowseType = BrowseType.OTHER,
    ) {
        // A fast double tap used to push two identical loading pages and launch
        // two identical browse requests. Besides wasting the connection, both
        // completions then raced to update every matching browse id in the
        // stack. The page is pushed synchronously, so this closes that window
        // without suppressing a deliberate revisit after the first page loads.
        if (_detailStack.value.lastOrNull()?.let {
                it.browseId == browseId && it.songs is UiState.Loading
            } == true
        ) return
        if (browseId.startsWith(SPOTIFY_CATEGORY_PREFIX)) {
            openMoodGenre(MoodGenre(title, browseId, null, thumbnailUrl))
            return
        }
        if (browseId.startsWith(SPOTIFY_PAGE_PREFIX) ||
            browseId.startsWith(SPOTIFY_ALBUM_PREFIX) ||
            browseId.startsWith(SPOTIFY_ARTIST_PREFIX) ||
            browseId.startsWith(SPOTIFY_SHOW_PREFIX)
        ) {
            openSpotifyPage(browseId, title, subtitle, thumbnailUrl)
            return
        }
        val resolved = browseTypeOf(browseId, type)
        _detailStack.value += DetailPage(
            browseId = browseId,
            title = title,
            subtitle = subtitle,
            thumbnailUrl = thumbnailUrl,
            songs = UiState.Loading,
            type = resolved,
        )
        viewModelScope.launch {
            var sections = emptyList<HomeShelf>()
            // Callers that open an artist from a track — the player, the
            // long-press menu — only have that track's cover art and its full
            // credit ("A, B & C") to hand, so the page swaps in the artist's
            // own picture and name once they arrive.
            var artwork: String? = null
            var name: String? = null
            /**
             * The credit line, when the page had to supply its own.
             *
             * Only a link tapped outside the app arrives with neither — see
             * [com.music.wavr.playback.MusicLink]. Every other caller was
             * looking at a card that already said this.
             */
            var credit: String? = null
            /** Set when the track list carries on past its first response. */
            var more: String? = null
            /** Tracks YouTube offers to round the playlist out — see [DetailPage.suggestedSongs]. */
            var suggested: List<Song> = emptyList()
            /** Whether this release is already saved — see [DetailPage.library]. */
            var library: LibraryState? = null
            /** YouTube's own "About" blurb — see [DetailPage.description]. */
            var description: String? = null
            /** Artist header stats — see [DetailPage.subscriberCountText]. */
            var subscriberCountText: String? = null
            var monthlyListenerCount: String? = null
            /** Whether this artist is subscribed to — see [DetailPage.subscription]. */
            var subscription: SubscriptionState? = null
            val localPlaylist = com.music.wavr.data.spotify.LocalPlaylistStore.getPlaylist(browseId)
            val remote = remoteLibrary(browseId)
            // A release downloaded whole and opened by its YouTube id — the
            // Playlists shelf, a search hit — used to wait on the network for
            // tracks already on the device, and showed an error with no
            // connection at all. Its downloaded copy goes up first; the
            // online listing replaces it if and when that arrives.
            val onDevice = if (localPlaylist == null && remote == null && !browseId.startsWith("local:")) {
                downloadedCopyOf(browseId)
            } else {
                emptyList()
            }
            if (onDevice.isNotEmpty()) {
                _detailStack.value = _detailStack.value.map {
                    if (it.browseId == browseId && it.songs is UiState.Loading) it.copy(songs = UiState.Success(onDevice)) else it
                }
            }
            if (localPlaylist != null) {
                name = localPlaylist.title
                credit = getApplication<Application>().getString(R.string.local_playlist_subtitle, localPlaylist.songs.size)
                artwork = localPlaylist.songs.firstOrNull { !it.thumbnailUrl.isNullOrBlank() }?.thumbnailUrl
            }
            // Named by the store rather than by whatever opened it, which
            // may be a "Playing from" label from before a rename.
            OfflinePlaylists.get(browseId)?.let { name = it.title }
            val local = localPageState(browseId)
            // Reopened by id alone — the player's "Playing from" — a page off
            // the device arrives with only its title, and offline nothing from
            // YouTube or Apple ever lends it a cover. It takes the cover and
            // credit its own card had instead.
            if (local is UiState.Success) {
                val record = Downloads.recordIdOf(browseId)?.let { Downloads.collections.value[it] }
                val group = LocalGroups.groupOf(browseId, local.data)
                if (thumbnailUrl == null) artwork = record?.thumbnailUrl ?: group?.thumbnailUrl
                if (subtitle.isBlank()) credit = (record?.subtitle ?: group?.subtitle)?.ifBlank { null }
            }
            val state = when {
                local != null -> local
                resolved == BrowseType.ARTIST -> {
                    val spotifyMatch = if (spotifyPrimary() && title.isNotBlank()) {
                        runCatching {
                            SpotifyCatalog.search(title, limit = 10).artists.let { list ->
                                list.firstOrNull { it.name.equals(title.trim(), ignoreCase = true) }
                                    ?: list.firstOrNull()
                            }
                        }.getOrNull()
                    } else null
                    val spotifyArtistPage = if (spotifyMatch != null) {
                        runCatching { SpotifyCatalog.artistPage(spotifyMatch.id, artistName = spotifyMatch.name) }.getOrNull()
                    } else null
                    if (spotifyMatch != null && spotifyArtistPage != null &&
                        (spotifyArtistPage.topTracks.isNotEmpty() || spotifyArtistPage.albums.isNotEmpty())
                    ) {
                        artwork = spotifyMatch.imageUrl ?: thumbnailUrl
                        name = spotifyMatch.name
                        description = spotifyArtistPage.about
                        val relAlbums = spotifyArtistPage.albums
                        val featPlaylists = spotifyArtistPage.featuring.ifEmpty {
                            runCatching { SpotifyCatalog.search(spotifyMatch.name, limit = 12).playlists }
                                .getOrDefault(emptyList())
                        }
                        sections = listOfNotNull(
                            relAlbums.takeIf { it.isNotEmpty() }?.let { list ->
                                HomeShelf("Albums", list.map { a ->
                                    ShelfItem(a.name, a.artist, a.imageUrl, null, SPOTIFY_ALBUM_PREFIX + a.id)
                                })
                            },
                            featPlaylists.takeIf { it.isNotEmpty() }?.let { list ->
                                HomeShelf("Featured on", list.map { pl ->
                                    ShelfItem(pl.name, pl.owner.orEmpty(), pl.imageUrl, null, SPOTIFY_PAGE_PREFIX + pl.id)
                                })
                            },
                        )
                        val rows = spotifyArtistPage.topTracks.ifEmpty { spotifyArtistPage.allTracks }
                            .map { it.asPendingSong().also(::registerSpotifyId) }
                        if (rows.isEmpty()) UiState.Error(text(R.string.no_tracks_here))
                        else UiState.Success(rows)
                    } else {
                        YtMusicRepository.artistPage(browseId).fold(
                            onSuccess = { page ->
                                val baseSections = if (spotifyPrimary()) {
                                    val spotifyFeat = runCatching {
                                        SpotifyCatalog.search(page.name?.ifBlank { title } ?: title, limit = 12).playlists
                                    }.getOrDefault(emptyList())
                                    val filtered = page.sections.filterNot {
                                        it.title.contains("featured on", ignoreCase = true) ||
                                            it.title.contains("featuring", ignoreCase = true)
                                    }
                                    if (spotifyFeat.isNotEmpty()) {
                                        filtered + HomeShelf("Featured on", spotifyFeat.map { pl ->
                                            ShelfItem(pl.name, pl.owner.orEmpty(), pl.imageUrl, null, SPOTIFY_PAGE_PREFIX + pl.id)
                                        })
                                    } else filtered
                                } else page.sections
                                sections = baseSections
                                artwork = page.thumbnailUrl
                                name = page.name
                                description = page.description
                                subscriberCountText = page.subscriberCountText
                                monthlyListenerCount = page.monthlyListenerCount
                                subscription = page.subscription
                                if (page.songs.isEmpty()) {
                                    UiState.Error(text(R.string.no_tracks_here))
                                } else {
                                    UiState.Success(page.songs.withArtwork(thumbnailUrl ?: artwork))
                                }
                            },
                            onFailure = { UiState.Error(it.friendly()) },
                        )
                    }
                }
                else -> {
                    YtMusicRepository.browseSongs(browseId).fold(
                        onSuccess = { page ->
                            // Free here — the page that returned these rows is
                            // the one thing that states who made the playlist,
                            // so its own menu never has to go and ask. Recorded
                            // even when the listing came back empty.
                            page.owned?.let { setPlaylistOwned(browseId, it) }
                            // Only for the caller that had nothing: a card's own
                            // title is what the user just tapped, and must not
                            // be swapped for the header's wording underneath them.
                            page.header?.let { header ->
                                if (title.isBlank()) name = header.title
                                // Album cards often only carry the artist, while
                                // the page header also carries the release year.
                                // Prefer that richer line so the year appears
                                // directly below the artist on the album page.
                                if (resolved == BrowseType.ALBUM && header.subtitle.isNotBlank()) {
                                    credit = header.subtitle
                                } else if (subtitle.isBlank()) {
                                    credit = header.subtitle
                                }
                                if (thumbnailUrl == null) artwork = header.thumbnailUrl
                            }
                            description = page.description
                            if (page.songs.isEmpty()) {
                                UiState.Error(text(R.string.no_tracks_here))
                            } else {
                                more = page.continuation
                                suggested = page.suggested.withArtwork(thumbnailUrl ?: artwork)
                                library = page.library
                                UiState.Success(page.songs.withArtwork(thumbnailUrl ?: artwork))
                            }
                        },
                        onFailure = { UiState.Error(it.friendly()) },
                    )
                }
            }
            // Update by id — the user may have pushed another page meanwhile.
            // A page showing its downloaded copy takes only a real listing: a
            // failed or empty fetch leaves the downloaded tracks up.
            _detailStack.value = _detailStack.value.map {
                if (it.browseId == browseId &&
                    (it.songs is UiState.Loading || (onDevice.isNotEmpty() && state is UiState.Success))
                ) {
                    it.copy(
                        songs = state,
                        sections = sections,
                        thumbnailUrl = artwork ?: it.thumbnailUrl,
                        title = name ?: it.title,
                        subtitle = credit ?: it.subtitle,
                        suggestedSongs = suggested,
                        continuation = more,
                        library = library,
                        description = description,
                        subscriberCountText = subscriberCountText,
                        monthlyListenerCount = monthlyListenerCount,
                        subscription = subscription,
                    )
                } else {
                    it
                }
            }
            // Only once the first page is on screen: [fillIn] appends to it,
            // and has nothing to append to before this.
            more?.let { fillIn(browseId, it, thumbnailUrl ?: artwork) }
        }
    }

    /**
     * A Spotify playlist opened as an ordinary playlist page.
     *
     * Spotify's rows go up as soon as they are read, each marked as still
     * waiting on its YouTube Music version (see [isMatchPending]); the matches
     * then arrive in order and swap the rows in place, so the page is usable
     * before the last song has been found.
     */
    fun canRetrySpotifyPage(id: String) = id.startsWith(SPOTIFY_PAGE_PREFIX) ||
        id.startsWith(SPOTIFY_ALBUM_PREFIX) ||
        id.startsWith(SPOTIFY_ARTIST_PREFIX) ||
        id.startsWith(SPOTIFY_SHOW_PREFIX)

    /** Replace just the release, so Back returns to the original shelf. */
    fun swipeAlbum(from: String, to: ShelfItem) {
        val stack = _detailStack.value
        val current = stack.lastOrNull() ?: return
        val id = to.browseId ?: return
        if (current.browseId != from || current.type != BrowseType.ALBUM || id == from) return
        if (!id.startsWith(SPOTIFY_ALBUM_PREFIX) && browseTypeOf(id) != BrowseType.ALBUM) return
        _detailStack.value = stack.dropLast(1)
        openDetail(id, to.title, to.subtitle, to.thumbnailUrl, BrowseType.ALBUM)
    }

    fun retrySpotifyPage(id: String) {
        val page = _detailStack.value.lastOrNull() ?: return
        if (page.browseId == id && page.songs is UiState.Error && canRetrySpotifyPage(id)) {
            openSpotifyPage(id, page.title, page.subtitle, page.thumbnailUrl, retry = true)
        }
    }

    // Only the selected artist can request further pages. Keep a cursor per open page,
    // separate from playback IDs, so retries resume at the first unfinished release.
    class ArtistCursor {
        val albums = linkedMapOf<String, ArtistRelease>()
        val scanned = mutableSetOf<String>()
        var offset: Int? = 0
        var busy by androidx.compose.runtime.mutableStateOf(false)
        var moreReleases by androidx.compose.runtime.mutableStateOf(true)
        var moreSongs by androidx.compose.runtime.mutableStateOf(true)
        var issue by androidx.compose.runtime.mutableStateOf<String?>(null)
    }
    private val artistPages = androidx.compose.runtime.mutableStateMapOf<String, ArtistCursor>()
    fun artistCursor(id: String) = artistPages[id]

    fun loadArtistBatch(id: String, songs: Boolean) {
        val cursor = artistPages[id] ?: return
        fun active() = artistPages[id] === cursor && _detailStack.value.lastOrNull()?.browseId == id
        if (!active() || cursor.busy) return
        cursor.busy = true
        cursor.issue = null
        viewModelScope.launch {
            fun publish(additions: List<Song> = emptyList()) {
                if (!active()) return
                val page = _detailStack.value.last()
                val groups = listOf("Albums", "Singles & EPs", "Compilations", "Appears on")
                val releases = cursor.albums.values.groupBy {
                    when (it.releaseType) {
                        "SINGLE", "EP" -> groups[1]
                        "COMPILATION" -> groups[2]
                        "APPEARS_ON" -> groups[3]
                        else -> groups[0]
                    }
                }
                val rows = groups.mapNotNull { name ->
                    releases[name]?.let { albums ->
                        HomeShelf(name, albums.map {
                            ShelfItem(it.name, it.artist, it.imageUrl, null, SPOTIFY_ALBUM_PREFIX + it.id)
                        })
                    }
                }
                val before = page.sections.filter { it.title == "Artist Pick" || it.title == "Popular releases" }
                val after = page.sections.filterNot { it.title in groups || it in before }
                val found = (page.songs as? UiState.Success)?.data.orEmpty()
                val combined = (found + additions).distinctBy { it.spotifyId ?: it.videoId }
                val updated = page.copy(sections = before + rows + after,
                    songs = if (combined.isEmpty()) page.songs else UiState.Success(combined))
                _detailStack.value = _detailStack.value.dropLast(1) + updated
                pageSnapshots[id] = updated
            }
            try {
                suspend fun extend() {
                    val offset = cursor.offset ?: return
                    val (added, next) = SpotifyCatalog.artistReleases(id.removePrefix(SPOTIFY_ARTIST_PREFIX), offset)
                    if (!active()) return
                    added.forEach { cursor.albums.putIfAbsent(it.id, it) }
                    cursor.offset = next
                    publish()
                }
                if (!songs) {
                    // Drain pages sequentially. Stop on navigation, a repeated page or a provider cooldown.
                    do {
                        val previous = cursor.offset ?: break
                        val count = cursor.albums.size
                        extend()
                        if (!active() || (cursor.offset ?: break) <= previous ||
                            (previous > 0 && cursor.albums.size == count) || SpotifyLibrary.rateLimitRemainingMs() > 0) break
                        delay(1200L)
                    } while (active() && SpotifyLibrary.rateLimitRemainingMs() == 0L)
                } else {
                    if (cursor.albums.keys.all { it in cursor.scanned }) extend()
                    val batch = cursor.albums.values.filterNot { it.id in cursor.scanned }.take(4)
                    var unavailable = false
                    for (release in batch) {
                        if (!active()) break
                        val tracks = try {
                            SpotifyCatalog.albumTracks(release.id, release.name, release.imageUrl)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failed: Exception) {
                            if (SpotifyLibrary.rateLimitRemainingMs() > 0) throw failed
                            unavailable = true
                            cursor.albums.remove(release.id)
                            cursor.albums[release.id] = release
                            continue
                        }
                        if (!active()) break
                        val artistName = _detailStack.value.last().title
                        val own = if (release.releaseType in setOf("COMPILATION","APPEARS_ON"))
                            tracks.filter { it.artist.contains(artistName, ignoreCase = true) } else tracks
                        cursor.scanned += release.id
                        publish(own.map { it.asPendingSong() })
                    }
                    if (unavailable) cursor.issue = "Some releases didn’t load. Try again or open an album below."
                }
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: Exception) {
                val wait = SpotifyLibrary.rateLimitRemainingMs("queryArtistOverview")
                cursor.issue = if (wait > 0L) rateLimitedMessage(wait) else
                    "More releases are unavailable right now. You can still open the albums shown."
            } finally {
                cursor.moreReleases = cursor.offset != null
                cursor.moreSongs = cursor.moreReleases || cursor.albums.keys.any { it !in cursor.scanned }
                cursor.busy = false
            }
        }
    }

    private var pageRecovery: Job? = null

    private fun openSpotifyPage(
        browseId: String, title: String, subtitle: String, thumbnailUrl: String?, retry: Boolean = false, autoRecovery: Boolean = false,
    ) {
        val generation = sessionGeneration
        val savedLikes = if (browseId == SPOTIFY_PAGE_PREFIX + SpotifyLibrary.LIKED_ID) {
            withSessionLikes((_library.value as? UiState.Success)?.data?.likedSongs.orEmpty().ifEmpty {
                HomeFeedStore.load(AppSettings.spotifySpdcToken.value, "likes:").firstOrNull()?.items.orEmpty().mapNotNull { item ->
                    val key = item.spotifyId ?: return@mapNotNull null
                    Song(videoId = SPOTIFY_PENDING_PREFIX + key, title = item.title, artist = item.subtitle.orEmpty(),
                        thumbnailUrl = item.thumbnailUrl, durationText = item.durationText, spotifyId = key)
                }
            })
        } else emptyList()
        val restored = pageSnapshots[browseId]
        if (restored != null && !retry && artistPages[browseId] != null) {
            _detailStack.value += restored
            return
        }
        val initial = restored ?: DetailPage(
            browseId = browseId,
            title = title,
            subtitle = subtitle,
            thumbnailUrl = thumbnailUrl,
            songs = if (savedLikes.isEmpty()) UiState.Loading else UiState.Success(savedLikes),
            type = when {
                browseId.startsWith(SPOTIFY_ALBUM_PREFIX) -> BrowseType.ALBUM
                browseId.startsWith(SPOTIFY_ARTIST_PREFIX) -> BrowseType.ARTIST
                else -> BrowseType.PLAYLIST
            },
        )
        _detailStack.value = if (retry) _detailStack.value.dropLast(1) + initial else _detailStack.value + initial
        pageRecovery?.cancel()
        viewModelScope.launch {
            val playlistId = browseId.removePrefix(SPOTIFY_PAGE_PREFIX)
            fun recoverAfterLimit() {
                if (autoRecovery || SpotifyLibrary.rateLimitRemainingMs() <= 0L) return
                pageRecovery?.cancel()
                pageRecovery = viewModelScope.launch {
                    while (SpotifyLibrary.rateLimitRemainingMs() > 0L)
                        delay(SpotifyLibrary.rateLimitRemainingMs() + 300L)
                    if (generation == sessionGeneration && _detailStack.value.lastOrNull()?.browseId == browseId)
                        openSpotifyPage(browseId, title, subtitle, thumbnailUrl, retry = true, autoRecovery = true)
                }
            }
            fun open() = generation == sessionGeneration && _detailStack.value.any { it.browseId == browseId }
            fun setSongs(songs: UiState<List<Song>>) {
                if (!open()) return
                // A Liked Songs fetch started before a like returns without
                // the song; session likes stay on top of it.
                val merged = if (
                    browseId == SPOTIFY_PAGE_PREFIX + SpotifyLibrary.LIKED_ID &&
                    songs is UiState.Success
                ) {
                    UiState.Success(withSessionLikes(songs.data))
                } else {
                    songs
                }
                _detailStack.value = _detailStack.value.map {
                    if (it.browseId == browseId) it.copy(songs = merged) else it
                }
            }
            // The list only had a thumbnail; the full-size cover replaces it
            // once this page has asked for it. Playlists only — album and
            // artist cards already carry their art.
            val pageLimitOp = when {
                browseId.startsWith(SPOTIFY_SHOW_PREFIX) -> "REST"
                browseId.startsWith(SPOTIFY_ALBUM_PREFIX) -> "getAlbum"
                browseId.startsWith(SPOTIFY_ARTIST_PREFIX) -> "queryArtistOverview"
                browseId.startsWith(SPOTIFY_PAGE_PREFIX) -> "fetchPlaylist"
                else -> "background"
            }
            val cooldown = SpotifyLibrary.rateLimitRemainingMs(pageLimitOp)
            if (cooldown > 0L) {
                recoverAfterLimit()
                if (restored == null && savedLikes.isEmpty()) setSongs(UiState.Error(rateLimitedMessage(cooldown)))
                return@launch
            }
            if (thumbnailUrl.isNullOrBlank() && browseId.startsWith(SPOTIFY_PAGE_PREFIX) && playlistId != SpotifyLibrary.LIKED_ID) {
                launch {
                    val cover = runCatching { SpotifyLibrary.cover(playlistId) }.getOrNull()
                        ?: return@launch
                    if (!open()) return@launch
                    _detailStack.value = _detailStack.value.map {
                        if (it.browseId == browseId) it.copy(thumbnailUrl = cover) else it
                    }
                }
            }
            fun setSections(sections: List<HomeShelf>) {
                if (!open()) return
                _detailStack.value = _detailStack.value.map {
                    if (it.browseId == browseId) it.copy(sections = sections) else it
                }
            }
            val tracks = runCatching {
                when {
                    browseId.startsWith(SPOTIFY_SHOW_PREFIX) -> {
                        val showId = browseId.removePrefix(SPOTIFY_SHOW_PREFIX)
                        runCatching {
                            SpotifyCatalog.showEpisodes(showId, showName = title, imageUrl = thumbnailUrl)
                        }.getOrElse { failure ->
                            val limited = failure as? com.music.wavr.data.spotify.SpotifyRateLimitedException
                            if (failure is CancellationException || (limited?.retryAfterMs ?: 0L) > 8_000L) throw failure
                            val waitMs = (limited?.retryAfterMs ?: 1_500L).coerceAtLeast(500L) + 250L
                            TrackLog.w("Wavr", "show $showId failed (${failure.message}); waiting ${waitMs}ms and asking once more")
                            kotlinx.coroutines.delay(waitMs)
                            SpotifyCatalog.showEpisodes(showId, showName = title, imageUrl = thumbnailUrl)
                        }.also { list ->
                            setSongs(UiState.Success(list.map { it.asPendingSong() }))
                        }
                    }
                    browseId.startsWith(SPOTIFY_ALBUM_PREFIX) -> {
                        // Album tap used to land on a raw Spotify timeout
                        // (1.11.68): one patient retry like the artist page,
                        // Spotishit-style (wait what Spotify named, ask once
                        // more), cache serves repeat opens instantly.
                        val albumId = browseId.removePrefix(SPOTIFY_ALBUM_PREFIX)
                        runCatching {
                            SpotifyCatalog.albumTracks(albumId, albumName = title, imageUrl = thumbnailUrl)
                        }.getOrElse { failure ->
                            val limited = failure as? com.music.wavr.data.spotify.SpotifyRateLimitedException
                            if (failure is CancellationException || (limited?.retryAfterMs ?: 0L) > 8_000L) throw failure
                            val waitMs = (limited?.retryAfterMs ?: 1_500L).coerceAtLeast(500L) + 250L
                            TrackLog.w("Wavr", "album $albumId failed (${failure.message}); waiting ${waitMs}ms and asking once more")
                            kotlinx.coroutines.delay(waitMs)
                            SpotifyCatalog.albumTracks(albumId, albumName = title, imageUrl = thumbnailUrl)
                        }.also { list ->
                            setSongs(UiState.Success(list.map { it.asPendingSong() }))
                        }
                    }
                    browseId.startsWith(SPOTIFY_ARTIST_PREFIX) -> {
                        // Full artist page: top + discography songs as
                        // the list, Albums shelf, and the artist's own
                        // official Videos list (YouTube profile shelf
                        // only — never search results).
                        // A cold artist page under a rate limit used to land
                        // straight on an empty page with the raw 429 on screen.
                        // Wait out the cooldown Spotify itself named, once, and
                        // ask again: a couple of seconds of patience is the
                        // difference between "the artist page is broken" and the
                        // page appearing. If the second ask is refused too, the
                        // caller's error path is unchanged.
                        val artistId = browseId.removePrefix(SPOTIFY_ARTIST_PREFIX)
                        val page = runCatching {
                            SpotifyCatalog.artistPage(artistId, artistName = title)
                        }.getOrElse { failure ->
                            val limited = failure as? com.music.wavr.data.spotify.SpotifyRateLimitedException
                            if (limited == null || limited.retryAfterMs > 8_000L) throw failure
                            val waitMs = limited.retryAfterMs.coerceAtLeast(500L) + 250L
                            TrackLog.w(
                                "Wavr",
                                "artist page $artistId rate-limited; waiting ${waitMs}ms and asking once more",
                            )
                            kotlinx.coroutines.delay(waitMs)
                            SpotifyCatalog.artistPage(artistId, artistName = title)
                        }
                        setSongs(UiState.Success(page.allTracks.map { it.asPendingSong() }))
                        // Spotify-style discography shelves (1.11.54):
                        // Albums, then Singles & EPs, then Compilations.
                        fun releaseShelf(title: String, albums: List<com.music.wavr.data.spotify.SpotifyAlbum>) =
                            albums.takeIf { it.isNotEmpty() }?.let { list ->
                                HomeShelf(title, list.map { album ->
                                    ShelfItem(
                                        title = album.name,
                                        subtitle = listOfNotNull(
                                            album.releaseType?.lowercase()
                                                ?.replaceFirstChar { it.uppercase() },
                                            album.artist.takeIf { it.isNotBlank() },
                                        ).joinToString(" · "),
                                        thumbnailUrl = album.imageUrl,
                                        videoId = null,
                                        browseId = SPOTIFY_ALBUM_PREFIX + album.id,
                                    )
                                })
                            }
                        fun playlistShelf(title: String, playlists: List<com.music.wavr.data.spotify.SpotifyPlaylist>) =
                            playlists.takeIf { it.isNotEmpty() }?.let { list ->
                                HomeShelf(title, list.map { playlist ->
                                    ShelfItem(playlist.name, playlist.owner.orEmpty(), playlist.imageUrl, null,
                                        SPOTIFY_PAGE_PREFIX + playlist.id)
                                })
                            }
                        val albumShelves = listOfNotNull(
                            releaseShelf("Artist Pick", listOfNotNull(page.artistPick)),
                            releaseShelf("Popular releases", page.popularReleases),
                            releaseShelf("Albums", page.albums.filter {
                                it.releaseType == null || it.releaseType == "ALBUM"
                            }),
                            releaseShelf("Singles & EPs", page.albums.filter {
                                it.releaseType == "SINGLE" || it.releaseType == "EP"
                            }),
                            releaseShelf("Compilations", page.albums.filter {
                                it.releaseType == "COMPILATION"
                            }),
                            playlistShelf("Featured on", page.featuring.ifEmpty { runCatching { SpotifyCatalog.search(title, limit = 12).playlists }.getOrDefault(emptyList()) }),
                            page.about?.takeIf { it.isNotBlank() }?.let { about ->
                                HomeShelf("About", listOf(ShelfItem(
                                    title = title, subtitle = about.take(280),
                                    thumbnailUrl = thumbnailUrl, videoId = null, browseId = null,
                                )))
                            },
                        )
                        if (open()) {
                            val cursor = ArtistCursor()
                            page.albums.forEach { cursor.albums[it.id] = it }
                            artistPages.keys.filter { old -> _detailStack.value.none { it.browseId == old } }
                                .forEach { artistPages.remove(it) }
                            artistPages[browseId] = cursor
                            setSections(albumShelves)
                            if (page.allTracks.isEmpty() && cursor.albums.isNotEmpty()) {
                                loadArtistBatch(browseId, songs = true)
                            }
                        }
                        page.allTracks
                    }
                    playlistId == SpotifyLibrary.LIKED_ID -> readLikes().also { list ->
                        setSongs(UiState.Success(list.map { it.asPendingSong() }))
                    }
                    else -> SpotifyLibrary.tracks(playlistId) { soFar ->
                        setSongs(UiState.Success(soFar.map { it.asPendingSong() }))
                    }
                }
            }.getOrElse {
                // Never the raw Spotify timeout/429 text on screen.
                TrackLog.w("Wavr", "Spotify page $browseId failed: ${it.message}")
                if (it is CancellationException) throw it
                if (open()) recoverAfterLimit()
                val current = _detailStack.value.lastOrNull { page -> page.browseId == browseId }
                if ((current?.songs as? UiState.Success)?.data.isNullOrEmpty()) {
                    val remaining = SpotifyLibrary.rateLimitRemainingMs(pageLimitOp)
                    setSongs(UiState.Error(if (remaining > 0L) rateLimitedMessage(remaining)
                        else "Couldn’t load these tracks. Try again."))
                }
                return@launch
            }
            if (tracks.isEmpty()) {
                if (artistPages[browseId]?.albums?.isNotEmpty() == true) return@launch
                if (open()) recoverAfterLimit()
                if (restored != null || savedLikes.isEmpty().not()) return@launch
                val left = SpotifyLibrary.rateLimitRemainingMs(pageLimitOp)
                setSongs(UiState.Error(if (left > 0L) rateLimitedMessage(left) else text(R.string.spotify_empty_tracks)))
                return@launch
            }
            fun rememberPage() {
                if (open() && (playlistId != SpotifyLibrary.LIKED_ID)) {
                    _detailStack.value.lastOrNull { it.browseId == browseId }?.let { pageSnapshots[browseId] = it }
                }
            }
            rememberPage()
            val gate = Semaphore(SPOTIFY_MATCH_PARALLELISM)
            // A full discography is hundreds of rows; matching every one
            // eagerly is a request storm. The first rows (top tracks
            // lead the list) match now, the rest stay pending and
            // resolve on tap like any pending Spotify row.
            val matchCap = if (browseId.startsWith(SPOTIFY_ARTIST_PREFIX)) {
                ARTIST_MATCH_CAP
            } else {
                tracks.size
            }
            coroutineScope {
                tracks.take(matchCap).forEachIndexed { index, track ->
                    launch {
                        gate.withPermit {
                            if (!open()) return@withPermit
                            val match = runCatching { SpotifyImporter.matchTrack(track) }.getOrNull()
                            val found = match?.copy(thumbnailUrl = track.imageUrl ?: match.thumbnailUrl)
                                ?.also(::registerSpotifyId)
                                ?: track.asPendingSong().let {
                                    it.copy(videoId = SPOTIFY_MISSING_PREFIX + track.id)
                                }
                            if (!open()) return@withPermit
                            _detailStack.value = _detailStack.value.map { page ->
                                val list = (page.songs as? UiState.Success<List<Song>>)?.data
                                if (page.browseId == browseId && list != null && index < list.size && list[index].spotifyId == track.id) {
                                    page.copy(songs = UiState.Success(list.toMutableList().also { it[index] = found }))
                                } else page
                            }
                        }
                    }
                }
            }
            rememberPage()
        }
    }

    /** Last track each topic started with, so the next tap starts elsewhere. */
    private val lastTopicTrack = mutableMapOf<String, String>()

    /**
     * Home's Santa cap and topic chips: tracks for a topic from the
     * Spotify catalogue, shuffled so every tap starts on a different
     * song. Search order is deterministic — unshuffled, the cap played
     * the same first hit (Sia's Snowman) on every tap.
     */
    fun topicSongs(query: String, onResult: (List<Song>) -> Unit) {
        viewModelScope.launch {
            val songs = runCatching {
                SpotifyCatalog.search(query, limit = 30).tracks
                    .map { it.asPendingSong().also(::registerSpotifyId) }
            }.getOrDefault(emptyList())
            if (songs.size < 2) {
                onResult(songs)
                return@launch
            }
            val shuffled = songs.shuffled().toMutableList()
            val last = lastTopicTrack[query]
            if (last != null && shuffled.first().videoId == last) {
                val swapWith = shuffled.indexOfFirst { it.videoId != last }
                if (swapWith > 0) {
                    val first = shuffled[0]
                    shuffled[0] = shuffled[swapWith]
                    shuffled[swapWith] = first
                }
            }
            lastTopicTrack[query] = shuffled.first().videoId
            onResult(shuffled)
        }
    }

    private fun SpotifyTrack.asPendingSong() = Song(
        videoId = SPOTIFY_PENDING_PREFIX + id,
        title = title,
        artist = artist,
        thumbnailUrl = imageUrl,
        durationText = durationMs.takeIf { it > 0 }?.let { ms ->
            "%d:%02d".format(ms / 60000, ms / 1000 % 60)
        },
        albumName = album,
        spotifyId = id,
    )

    /**
     * Pushes one album, playlist or artist out of a device folder as a page of
     * its own, with the rows the folder already had in hand — so it opens on
     * its tracks rather than on a skeleton while the folder is read again.
     * [reloadLocalDetail] keeps it current from there, like any `local:` page.
     */
    fun openLocalGroup(group: LocalGroup) {
        if (_detailStack.value.lastOrNull()?.browseId == group.browseId) return
        _detailStack.value += DetailPage(
            browseId = group.browseId,
            title = group.title,
            subtitle = group.subtitle,
            thumbnailUrl = group.thumbnailUrl,
            songs = if (group.songs.isEmpty()) UiState.Error(text(R.string.no_tracks_here)) else UiState.Success(group.songs),
            type = group.type,
        )
    }

    /** Renames an open page in place — a device playlist, whose title is the store's. */
    fun retitleDetail(browseId: String, title: String) {
        if (title.isBlank()) return
        _detailStack.value = _detailStack.value.map { if (it.browseId == browseId) it.copy(title = title) else it }
    }

    fun reloadLocalDetail(browseId: String) {
        viewModelScope.launch {
            val state = localPageState(browseId) ?: return@launch
            _detailStack.value = _detailStack.value.map {
                if (it.browseId == browseId) {
                    it.copy(songs = state)
                } else it
            }
        }
    }

    /**
     * The listing behind a page whose tracks come from this device or a file
     * server rather than YouTube — a device folder, a release downloaded whole,
     * a playlist in the app's own store, a remote library, or one album or
     * artist grouped out of a folder — or null for every other page.
     *
     * The one place each of those is read, so opening a page, refreshing it
     * and queueing it from a menu can't disagree about what is on it.
     */
    private suspend fun localPageState(browseId: String): UiState<List<Song>>? {
        val context = getApplication<Application>()
        fun nonEmpty(songs: List<Song>, empty: () -> String): UiState<List<Song>> =
            if (songs.isEmpty()) UiState.Error(empty()) else UiState.Success(songs)

        if (OfflinePlaylists.isOfflinePlaylist(browseId)) {
            // A playlist deleted while its page was still reachable — from
            // "Playing from", say — is an empty page, not a YouTube lookup.
            val playlist = OfflinePlaylists.get(browseId) ?: return UiState.Error(text(R.string.no_tracks_here))
            return nonEmpty(LocalMediaRepository.present(context, playlist.songs)) {
                text(if (playlist.isLiked) R.string.offline_liked_empty else R.string.offline_playlist_empty)
            }
        }
        com.music.wavr.data.spotify.LocalPlaylistStore.getPlaylist(browseId)?.let { playlist ->
            return nonEmpty(playlist.songs) { text(R.string.spotify_import_empty_playlist) }
        }
        remoteLibrary(browseId)?.let { return remoteSongsState(it) }
        LocalGroups.folderOf(browseId)?.let { folderId ->
            // Read off a fresh listing of the folder it came from: a grouping
            // has nothing of its own to read, and whatever the folder says
            // when it can't be listed is what this page says too.
            return when (val folder = localPageState(folderId)) {
                is UiState.Success -> nonEmpty(LocalGroups.songsOf(browseId, folder.data)) { text(R.string.no_tracks_here) }
                null -> UiState.Error(text(R.string.no_tracks_here))
                else -> folder
            }
        }
        return when {
            Downloads.recordIdOf(browseId) != null ->
                nonEmpty(downloadedPlaylist(browseId)) { text(R.string.downloaded_playlist_empty) }
            browseId == "local:downloads" ->
                nonEmpty(Downloads.getDownloadedSongs(context)) { "No downloaded tracks" }
            browseId == CACHE_FOLDER_BROWSE_ID -> cachedSongsState()
            browseId == "local:all" -> if (!LocalMediaRepository.hasStoragePermission(context)) {
                UiState.Error(text(R.string.storage_required_read))
            } else {
                nonEmpty(LocalMediaRepository.getLocalMusic(context)) { text(R.string.no_local_audio_found) }
            }
            else -> null
        }
    }

    /**
     * The tracks of the downloaded playlist [browseId] names that are still on
     * disk, in the order the playlist had.
     *
     * The download record already names those files, so opening this page must
     * not scan every unrelated download first. [Downloads.getCollectionSongs]
     * verifies only this collection and still collapses aliases that point to
     * the same saved file.
     *
     * Empty is the honest answer for a record whose files have all been deleted
     * from under it, and callers turn that into an empty-state message rather than
     * into a blank page.
     */
    private suspend fun downloadedPlaylist(browseId: String): List<Song> {
        val id = Downloads.recordIdOf(browseId) ?: return emptyList()
        return Downloads.getCollectionSongs(getApplication(), id)
    }

    /**
     * The downloaded copy of the release YouTube calls [browseId], if there
     * is one. A playlist is filed under whichever id it was downloaded from,
     * which may or may not carry the `VL` its page id does.
     */
    private suspend fun downloadedCopyOf(browseId: String): List<Song> {
        val bare = browseId.removePrefix("VL")
        val id = Downloads.collections.value.keys.firstOrNull { it.removePrefix("VL") == bare } ?: return emptyList()
        return Downloads.getCollectionSongs(getApplication(), id)
    }

    /**
     * The Cached songs folder: the YouTube and JioSaavn tracks the song cache
     * is holding, most recently played first. See [AudioCache.cachedSongs].
     */
    private suspend fun cachedSongsState(): UiState<List<Song>> {
        val songs = AudioCache.cachedSongs().map { it.song }
        return if (songs.isEmpty()) UiState.Error(text(R.string.cached_songs_empty)) else UiState.Success(songs)
    }

    /**
     * Follows a detail page's continuations in the background, appending each
     * page to what is already being read.
     *
     * A playlist of a few hundred tracks is several round trips, and taking
     * them before showing anything meant a spinner for all of them. Growing
     * the list underneath the reader is also what makes it safe to keep
     * following continuations however deep the playlist runs — nobody is
     * waiting on the last one — so a playlist past YouTube's ~1000-track,
     * ten-page shelf still loads to the end instead of stopping there.
     *
     * Stops the moment the page leaves the stack: there is no one to append
     * for. A page that adds nothing new (below) is the other exit, for a feed
     * that loops back on itself instead of running dry.
     */
    private fun fillIn(browseId: String, token: String, artworkFallback: String?) {
        fillInJobs[browseId]?.cancel()
        fillInJobs[browseId] = viewModelScope.launch {
            // Publish and draw the first response before spending the shared
            // connection on page two. On a long playlist the continuation can
            // otherwise start in the same main-loop turn as the state update,
            // making a ready first screen feel as if it were still loading.
            delay(150)
            var next: String? = token
            while (next != null) {
                val token = next
                // One dropped request used to end the walk for good, leaving a
                // long playlist cut short on screen and in its menu (#1178).
                val fetched = retryingOrNull(FILL_IN_RETRIES_MS) {
                    YtMusicRepository.moreSongs(token).getOrNull()
                } ?: return@launch
                // Repository calls may finish after cancellation. Do not let
                // an in-flight UI page append after the playback service has
                // taken the continuation over.
                currentCoroutineContext().ensureActive()
                // The same page can be on the stack twice (opened again from
                // inside itself). One walk per browseId grows every copy; a
                // second walk replaces the first, so each copy merges by key
                // and only takes a token from a page that taught it something.
                val stack = _detailStack.value
                if (stack.none { it.browseId == browseId }) return@launch
                var progressed = false
                val updated = stack.map { current ->
                    if (current.browseId != browseId) return@map current
                    val existing = (current.songs as? UiState.Success)?.data ?: return@map current
                    val known = existing.mapTo(HashSet()) { it.contextEntryKey() }
                    val added = fetched.songs
                        .filter { known.add(it.contextEntryKey()) }
                        .withArtwork(artworkFallback)
                    val knownVideoIds = (existing + added).mapTo(HashSet()) { it.videoId }
                    // Suggestions can arrive on a later page than the real
                    // tracks, once the playlist's own continuation runs dry —
                    // see parsePlaylistShelf — so they're tracked separately
                    // rather than folded into [known].
                    val knownSuggested = current.suggestedSongs.mapTo(HashSet()) { it.videoId }
                    val addedSuggested = fetched.suggested
                        .filter { it.videoId !in knownVideoIds && knownSuggested.add(it.videoId) }
                        .withArtwork(artworkFallback)
                    if (added.isEmpty() && addedSuggested.isEmpty()) return@map current
                    progressed = true
                    current.copy(
                        songs = UiState.Success(existing + added),
                        suggestedSongs = current.suggestedSongs + addedSuggested,
                        continuation = fetched.continuation,
                    )
                }
                // A page with nothing new for any copy means the feed has looped
                // back rather than run dry with a token still attached.
                if (!progressed) return@launch
                _detailStack.value = updated
                next = fetched.continuation
            }
        }.also { job ->
            job.invokeOnCompletion {
                if (fillInJobs[browseId] === job) fillInJobs.remove(browseId)
            }
        }
    }

    /**
     * Applies the service-owned canonical context to its matching open page.
     *
     * The service only materialises a small queue window, while its registry
     * keeps the complete canonical list. Mirroring that registry here avoids a
     * page that appears to stop growing as soon as playback starts.
     */
    private fun applyBoundedContextSnapshot(snapshot: BoundedContextRequests.Snapshot) {
        val browseId = snapshot.request.source.id ?: return
        val stack = _detailStack.value
        val index = stack.indexOfLast { it.browseId == browseId }
        if (index < 0) return
        val page = stack[index]
        if (page.type != BrowseType.ALBUM && page.type != BrowseType.PLAYLIST) return
        // Exactly one loader walks the continuation. While the service owns
        // it the page's own fill-in stops; when the service gives up (or never
        // took it — a party, a Cast race) the page resumes from the newest token.
        if (snapshot.serviceOwned) {
            if (snapshot.continuationToken != null) fillInJobs.remove(browseId)?.cancel()
        } else if (snapshot.released && snapshot.continuationToken != null &&
            fillInJobs[browseId]?.isActive != true
        ) {
            fillIn(browseId, snapshot.continuationToken, page.thumbnailUrl)
        }
        val existing = (page.songs as? UiState.Success)?.data ?: return
        val known = existing.mapTo(HashSet()) { it.contextEntryKey() }
        val added = snapshot.songs
            .filter { known.add(it.contextEntryKey()) }
            .withArtwork(page.thumbnailUrl)
        // Never move the page's token backwards: a page whose own fill-in is
        // ahead of the service would otherwise hand a later tap a token for
        // songs it already has, which the registry rejects as a duplicate page.
        val continuation = if (snapshot.songs.size >= existing.size) snapshot.continuationToken else page.continuation
        if (added.isEmpty() && page.continuation == continuation) return
        _detailStack.value = stack.toMutableList().also {
            it[index] = page.copy(
                songs = UiState.Success(existing + added),
                continuation = continuation,
            )
        }
    }

    /**
     * Returns the newest page snapshot for a bounded playback handoff. The
     * page's own fill-in keeps running until the service reports that it has
     * taken the continuation over (see [applyBoundedContextSnapshot]); the
     * tap may yet go down another path, and cancelling here left the page
     * permanently cut short whenever it did.
     */
    fun takePlaybackContext(browseId: String): DetailPage? {
        val stack = _detailStack.value
        val index = stack.indexOfLast { it.browseId == browseId }
        if (index < 0) return null
        val mirrored = BoundedContextRequests.snapshot.value
            ?.takeIf { it.request.source.id == browseId }
        if (mirrored != null) {
            applyBoundedContextSnapshot(mirrored)
            return _detailStack.value.getOrNull(index)
        }
        return stack[index]
    }

    /**
     * An album's track listing doesn't repeat the cover on every row — the
     * page carries it once — so rows arrive with no artwork and stay blank
     * through to the queue and the notification. Fall back to the page's.
     */
    private fun List<Song>.withArtwork(fallback: String?): List<Song> {
        if (fallback == null) return this
        return map { if (it.thumbnailUrl == null) it.copy(thumbnailUrl = fallback) else it }
    }

    /**
     * Home and Explore cards don't say what they point at, and an artist
     * fetched as an album only yields the five songs on its landing page.
     * YouTube's browse ids are prefixed by kind, so use that.
     *
     * Public because the long-press menus ask the same question of a card
     * before offering to queue what is behind it — an artist is not a running
     * order, so it gets no queue actions.
     */
    fun browseTypeOf(browseId: String, fallback: BrowseType = BrowseType.OTHER): BrowseType =
        Companion.browseTypeOf(browseId, fallback)

    /**
     * Every track behind an album or playlist, handed to [onResult] once it is
     * all in.
     *
     * What a long-press on a card is acting on. A card has nothing but a browse
     * id — its page was never opened, so there is no track list anywhere to
     * read — and "add this album to the queue" means the whole album, so this
     * follows continuations to the end rather than taking the first page.
     *
     * Runs in [viewModelScope], not the caller's: the sheet the tap came from
     * closes immediately, and a three-hundred-track playlist must not be
     * abandoned halfway because of it.
     */
    fun collectSongs(
        browseId: String,
        artworkFallback: String? = null,
        onResult: (Result<List<Song>>) -> Unit,
    ) {
        viewModelScope.launch {
            val result = if (browseId.startsWith(SPOTIFY_PAGE_PREFIX) ||
                browseId.startsWith(SPOTIFY_ALBUM_PREFIX) ||
                browseId.startsWith(SPOTIFY_ARTIST_PREFIX) ||
                browseId.startsWith(SPOTIFY_SHOW_PREFIX)
            ) {
                // A Spotify page's id means nothing to YouTube: asking it for
                // the tracks (the fallthrough below) came back empty, so every
                // queue action on a Spotify playlist silently queued nothing.
                // Read the playlist from Spotify and match it, the way its
                // page does.
                runCatching { spotifyPlaylistSongs(browseId) }
            } else {
                when (val local = localPageState(browseId)) {
                    is UiState.Success -> Result.success(local.data)
                    is UiState.Error -> Result.failure(IllegalStateException(local.message))
                    UiState.Loading -> Result.failure(IllegalStateException(text(R.string.no_tracks_here)))
                    null -> YtMusicRepository.allSongs(browseId)
                }
            }
            onResult(result.map { it.withArtwork(artworkFallback) })
        }
    }

    /**
     * Every matched track of the Spotify playlist [browseId] names, in order.
     *
     * The open page's rows are reused once matching has finished there;
     * otherwise the playlist is read and matched here, so a queue action on
     * a card — whose page was never opened — lands the same songs opening
     * the page and waiting would. Tracks with no YouTube Music counterpart
     * are left out; what matched still queues.
     */
    private suspend fun spotifyPlaylistSongs(browseId: String): List<Song> {
        val open = _detailStack.value.lastOrNull { it.browseId == browseId }
            ?.let { (it.songs as? UiState.Success)?.data }
        if (open != null && open.none { it.isMatchPending }) {
            return open.filterNot { it.isUnresolvedSpotify }
                .ifEmpty { throw IllegalStateException(text(R.string.spotify_empty_tracks)) }
        }
        val tracks = when {
            browseId.startsWith(SPOTIFY_SHOW_PREFIX) ->
                SpotifyCatalog.showEpisodes(browseId.removePrefix(SPOTIFY_SHOW_PREFIX))
            browseId.startsWith(SPOTIFY_ALBUM_PREFIX) ->
                SpotifyCatalog.albumTracks(browseId.removePrefix(SPOTIFY_ALBUM_PREFIX))
            browseId.startsWith(SPOTIFY_ARTIST_PREFIX) ->
                SpotifyCatalog.artistPage(browseId.removePrefix(SPOTIFY_ARTIST_PREFIX)).allTracks
            else -> SpotifyLibrary.tracks(browseId.removePrefix(SPOTIFY_PAGE_PREFIX))
        }
        if (tracks.isEmpty()) throw IllegalStateException(text(R.string.spotify_empty_tracks))
        val gate = Semaphore(SPOTIFY_MATCH_PARALLELISM)
        val songs = coroutineScope {
            tracks.map { track ->
                async {
                    gate.withPermit {
                        runCatching { SpotifyImporter.matchTrack(track) }.getOrNull()
                            ?.let { it.copy(thumbnailUrl = it.thumbnailUrl ?: track.imageUrl) }
                    }
                }
            }.awaitAll().filterNotNull()
        }
        return songs.ifEmpty { throw IllegalStateException(text(R.string.spotify_empty_tracks)) }
    }

    /** Pops one page; returns false when there was nothing to pop. */
    fun closeDetail(): Boolean {
        val stack = _detailStack.value
        if (stack.isEmpty()) return false
        _detailStack.value = stack.dropLast(1)
        navigator.onDetailStackShrunk(_detailStack.value.size)
        return true
    }

    /**
     * Loads the channel list, unless it is already in hand.
     *
     * @param force refetch even if it is — after a switch, since the list
     *   itself reports which channel is active.
     */
    fun loadChannels(force: Boolean = false) {
        if (!_signedIn.value) return
        if (_channelsLoading.value) return
        if (!force && _channels.value.isNotEmpty()) return
        viewModelScope.launch {
            _channelsLoading.value = true
            YtMusicRepository.accountChannels()
                .onSuccess {
                    _channels.value = it
                    persistDetectedProfiles(it)
                }
            _channelsLoading.value = false
        }
    }

    /**
     * Acts as [channel] from here on.
     *
     * Everything already on screen belongs to the channel being left — its
     * library, its hearts, its playlists — so the switch clears them and
     * refetches rather than letting the new identity's pages arrive one at a
     * time on top of the old one's.
     */
    fun selectChannel(channel: AccountChannel) {
        val accountId = _activeAccountId.value ?: return
        val profile = YouTubeProfile(
            profileId = profileId(channel.pageId, channel.dataSyncId, channel.name),
            name = channel.name, handle = channel.subtitle, avatar = channel.thumbnailUrl,
            pageId = channel.pageId, dataSyncId = channel.dataSyncId,
            isBrandAccount = channel.pageId != null,
        )
        selectProfile(accountId, profile.profileId, profile)
    }

    /**
     * A session lifted out of the in-app browser — a fresh sign-in, or the same
     * login now pointed at a different channel.
     *
     * One path for both because they differ in exactly one thing: whether the
     * cookie is new. What follows — adopt the identity the captured page
     * reported, remember it, and refetch everything that belongs to a listener
     * — is the same work either way.
     */
    fun onWebSession(
        session: CapturedSession,
        mode: WebSessionMode,
        onComplete: (Boolean) -> Unit = {},
    ) {
        if (!session.loggedIn) {
            onComplete(false)
            return
        }
        val oldAccountId = _activeAccountId.value
        val oldProfileId = _activeProfileId.value
        viewModelScope.launch {
            // Validate the exact cookie/profile pair before writing any of it.
            // The old implementation persisted first and unconditionally set
            // signedIn=true; a half-finished channel chooser therefore became
            // a durable broken "Personal" account.
            Innertube.cookie = session.cookie
            Innertube.adoptSessionScope(
                pageId = session.pageId,
                dataSyncId = session.dataSyncId,
                authUser = session.authUser,
                visitorData = session.visitorData,
                clientVersion = session.clientVersion,
                loggedIn = true,
            )
            Innertube.selectChannel(session.pageId, session.dataSyncId, session.authUser)

            val account = withTimeoutOrNull(20_000L) {
                var result = YtMusicRepository.account()
                if (result.isFailure) {
                    delay(750L)
                    result = YtMusicRepository.account()
                }
                result.getOrNull()
            }
            if (account == null) {
                restoreActiveSession(oldAccountId, oldProfileId)
                onComplete(false)
                return@launch
            }

            // A channel switch is another identity under the same Google
            // login, never a new Google account. For a fresh sign-in, matching
            // a non-empty email upgrades the existing entry instead of adding
            // a duplicate after cookies rotate.
            val accountId = when (mode) {
                WebSessionMode.SWITCH_CHANNEL -> oldAccountId
                WebSessionMode.SIGN_IN -> authStore.sessions.firstOrNull {
                    account.email.isNotBlank() && it.email.equals(account.email, ignoreCase = true)
                }?.accountId ?: sessionId(session.cookie, null)
            }
            if (accountId == null) {
                restoreActiveSession(oldAccountId, oldProfileId)
                onComplete(false)
                return@launch
            }
            val previous = authStore.sessions.firstOrNull { it.accountId == accountId }
            val selectedProfileId = profileId(session.pageId, session.dataSyncId, account.name)
            val profile = YouTubeProfile(
                profileId = selectedProfileId,
                name = account.name,
                handle = account.email,
                avatar = account.thumbnailUrl,
                pageId = session.pageId,
                dataSyncId = session.dataSyncId,
                authUser = session.authUser,
                isBrandAccount = session.pageId != null,
            )
            val hasRealIdentity = profile.pageId != null || profile.dataSyncId != null
            val profiles = previous?.profiles.orEmpty().filterNot { known ->
                known.profileId == profile.profileId ||
                    (hasRealIdentity && known.profileId.startsWith("profile:"))
            } + profile
            val stored = GoogleAccountSession(
                accountId = accountId,
                cookie = session.cookie,
                name = account.name,
                email = account.email,
                profiles = profiles,
                activeProfileId = profile.profileId,
            )

            val wasSignedIn = _signedIn.value
            if (wasSignedIn) cacheCurrentListener()
            authStore.upsertSession(stored)
            authStore.cookie = session.cookie // legacy compatibility only
            _googleAccounts.value = authStore.sessions
            _activeAccountId.value = accountId
            _activeProfileId.value = profile.profileId
            _selectedChannelKey.value = profile.profileId
            _selectedChannelName.value = account.name
            _account.value = account
            _channels.value = emptyList()
            _signedIn.value = true

            // Every resolver verdict and personalised page belongs to the
            // identity that was active before validation succeeded.
            StreamResolver.onSessionChanged()
            if (wasSignedIn) clearListenerState()
            reloadForAccount()
            loadChannels(force = true)
            onComplete(true)
        }
    }

    /** Put request signing back exactly as it was after a rejected candidate. */
    private fun restoreActiveSession(accountId: String?, selectedProfileId: String?) {
        val account = authStore.sessions.firstOrNull { it.accountId == accountId }
        val profile = account?.profiles?.firstOrNull { it.profileId == selectedProfileId }
        Innertube.cookie = account?.cookie
        Innertube.selectChannel(profile?.pageId, profile?.dataSyncId, profile?.authUser)
    }

    /** Selects an identity without ever allowing a response to replace it. */
    fun selectProfile(accountId: String, selectedProfileId: String, supplied: YouTubeProfile? = null) {
        val source = _googleAccounts.value.firstOrNull { it.accountId == accountId } ?: return
        val profile = supplied ?: source.profiles.firstOrNull { it.profileId == selectedProfileId } ?: return
        if (accountId == _activeAccountId.value && profile.profileId == _activeProfileId.value) return
        cacheCurrentListener()
        val index = source.profiles.indexOfFirst { it.profileId == profile.profileId }
        val updatedProfiles = if (index >= 0) {
            source.profiles.toMutableList().apply { set(index, profile) }
        } else {
            source.profiles + profile
        }
        val updated = source.copy(
            profiles = updatedProfiles,
            activeProfileId = profile.profileId,
        )
        authStore.upsertSession(updated)
        authStore.select(accountId, profile.profileId)
        _googleAccounts.value = authStore.sessions
        _activeAccountId.value = accountId
        _activeProfileId.value = profile.profileId
        authStore.cookie = updated.cookie
        Innertube.cookie = updated.cookie
        Innertube.selectChannel(profile.pageId, profile.dataSyncId, profile.authUser)
        _selectedChannelKey.value = profile.profileId
        _selectedChannelName.value = profile.name
        StreamResolver.onSessionChanged()
        clearListenerState(restoreCached = true)
        reloadForAccount()
    }

    /** Returns false at an edge, allowing the avatar to play its elastic cue. */
    fun stepProfile(forward: Boolean): Boolean {
        val target = adjacentProfile(_googleAccounts.value, _activeAccountId.value, _activeProfileId.value, forward)
            ?: return false
        selectProfile(target.first, target.second)
        return true
    }

    fun removeAccount(accountId: String) {
        val fallback = authStore.removeAccount(accountId)
        forgetListenerCache(accountId)
        _googleAccounts.value = authStore.sessions
        if (fallback == null) { signOut(); return }
        selectProfile(fallback.accountId, fallback.activeProfileId ?: fallback.profiles.firstOrNull()?.profileId ?: return)
    }

    /**
     * Switches the active account without deleting the one being left.
     *
     * Account A's credentials and persisted data stay in A's encrypted namespace;
     * A's volatile session (WebView cookies, listener cache, UI state, party
     * membership) is detached before B is activated, so B can never read or use
     * A's session. The transition is persisted so a process death in the middle
     * can be resumed on the next launch instead of leaving both accounts'
     * state interleaved.
     */
    fun switchAccount(targetAccountId: String) {
        if (targetAccountId.isBlank() || targetAccountId == _activeAccountId.value) return
        val target = authStore.sessions.firstOrNull { it.accountId == targetAccountId } ?: return
        // Checked before anything is detached: finding out there is no profile
        // to activate only after A's party, listener state and Google cookies
        // are gone would leave A half torn down and the journal replaying a
        // switch that can never complete.
        if (target.profiles.isEmpty()) return
        viewModelScope.launch {
            _accountSwitching.value = true
            val from = _activeAccountId.value
            authStore.beginTransition(from, targetAccountId)
            try {
                // Detach the account being left. Party membership is released
                // first so a switch cannot carry A's party into B's session.
                if (from != null) {
                    runCatching { com.music.wavr.data.listentogether.ListenTogether.leaveParty() }
                    // Preserve A's cache under A's key so it restores on return;
                    // B cannot read it (different key) and the screen is cleared below.
                    cacheCurrentListener()
                    clearListenerState()
                    BrowserSession.clearGoogleCookies()
                }
                // Activate the target from its own stored state only.
                val session = authStore.sessions.first { it.accountId == targetAccountId }
                val profile = session.profiles.firstOrNull { it.profileId == session.activeProfileId }
                    ?: session.profiles.firstOrNull()
                if (profile == null) {
                    // Nothing to activate under; leave the transition recorded
                    // for recovery and bail out rather than half-activating.
                    return@launch
                }
                authStore.upsertSession(session.copy(activeProfileId = profile.profileId), activate = false)
                authStore.select(targetAccountId, profile.profileId)
                _googleAccounts.value = authStore.sessions
                _activeAccountId.value = targetAccountId
                _activeProfileId.value = profile.profileId
                authStore.cookie = session.cookie
                Innertube.cookie = session.cookie
                Innertube.selectChannel(profile.pageId, profile.dataSyncId, profile.authUser)
                _selectedChannelKey.value = profile.profileId
                _selectedChannelName.value = profile.name
                _signedIn.value = AuthStore.hasApiSid(session.cookie)
                StreamResolver.onSessionChanged()
                clearListenerState(restoreCached = true)
                reloadForAccount()
                authStore.clearTransition()
            } catch (e: Throwable) {
                // Transition stays recorded; recovery will resume or roll back.
                android.util.Log.e("Wavr", "account switch to $targetAccountId failed: ${e.message}")
            } finally {
                _accountSwitching.value = false
            }
        }
    }

    private fun recoverPendingAccountTransition() {
        val transition = authStore.pendingTransition() ?: return
        // Died after the target was activated but before the journal was
        // cleared: the switch is done. Without this, switchAccount(target)
        // returns early (already active) and the journal replays every launch.
        if (com.music.wavr.auth.AccountTransitionRules.shouldClear(transition, _activeAccountId.value)) {
            authStore.clearTransition()
            return
        }
        val available = authStore.sessions.map { it.accountId }.toSet()
        viewModelScope.launch {
            when {
                com.music.wavr.auth.AccountTransitionRules.isRecoverable(transition, available) -> {
                    // Resume activating the target; detach state was already cleared.
                    switchAccount(transition.to)
                }
                com.music.wavr.auth.AccountTransitionRules.rollbackTarget(transition, available) != null -> {
                    val source = transition.from
                    authStore.clearTransition()
                    if (source != null && source in available) switchAccount(source)
                }
                else -> authStore.clearTransition()
            }
        }
    }

    private fun persistDetectedProfiles(channels: List<AccountChannel>) {
        val accountId = _activeAccountId.value ?: return
        val current = authStore.sessions.firstOrNull { it.accountId == accountId } ?: return
        val detected = channels.map { channel -> YouTubeProfile(
            profileId(channel.pageId, channel.dataSyncId, channel.name), channel.name, channel.subtitle,
            channel.thumbnailUrl, channel.pageId, channel.dataSyncId,
            isBrandAccount = channel.pageId != null,
        ) }
        // A profile captured before its channel existed carries a provisional,
        // name-hash id (see profileId()) rather than the pageId/dataSyncId Google
        // reports here once the channel is live. Once Google actually reports a
        // channel, that placeholder is stale — it would have been listed here
        // too if it still lacked real ids — and it's dropped rather than kept
        // alongside the identity it was standing in for. An empty response
        // (channel not created yet, or a transient miss) must never drop it.
        val stalePlaceholder = if (detected.isEmpty()) emptySet() else current.profiles
            .filter { it.profileId.startsWith("profile:") }
            .map { it.profileId }
            .toSet()
        // Keep the captured active identity if Google's endpoint temporarily
        // omits it; an empty/partial response must never erase a selection.
        val profiles = (current.profiles.filter { known ->
            known.profileId !in stalePlaceholder && detected.none { it.profileId == known.profileId }
        } + detected)
        val selected = when {
            current.activeProfileId != null && current.activeProfileId !in stalePlaceholder -> current.activeProfileId
            current.activeProfileId in stalePlaceholder -> detected.singleOrNull()?.profileId
            else -> null
        } ?: profiles.firstOrNull()?.profileId
        authStore.upsertSession(current.copy(profiles = profiles, activeProfileId = selected), activate = false)
        _googleAccounts.value = authStore.sessions
    }

    /**
     * Drops everything on screen that belongs to the identity being left.
     *
     * The hearts, the playlists and the library are all answers to "who is
     * asking", so keeping them across a switch shows the new channel the old
     * one's music until each page happens to be refetched.
     */
    private fun cacheCurrentListener() {
        val key = listenerKey() ?: return
        listenerCache[key] = ListenerSnapshot(
            _account.value, _library.value, _history.value, _playlists.value, _playlistOwned.value,
        )
    }

    private fun listenerKey(): String? = _activeAccountId.value?.let { accountId ->
        _activeProfileId.value?.let { profileId -> listenerCacheKey(accountId, profileId) }
    }

    /**
     * Drops what is cached for an account that is no longer signed in.
     *
     * The cache is in memory only, so this is not about the disk — it is about a
     * removed login's library, history and playlists staying readable in the
     * process after the account itself is gone. Removing an account is a
     * lifecycle boundary; the data behind it leaves with it.
     */
    private fun forgetListenerCache(accountId: String) {
        listenerCache.keys -= listenerCacheKeysOf(listenerCache.keys, accountId)
    }

    private fun clearListenerState(restoreCached: Boolean = false) {
        _account.value = null
        likedSyncJob?.cancel()
        LikeState.clear()
        _playlistsLoading.value = false
        _playlists.value = emptyList()
        _playlistOwned.value = emptyMap()
        ownershipInFlight.clear()
        _songMenu.value = null
        _library.value = UiState.Loading
        _history.value = UiState.Loading
        if (restoreCached) listenerCache[listenerKey()]?.let { cached ->
            _account.value = cached.account
            _library.value = cached.library
            _history.value = cached.history
            _playlists.value = cached.playlists
            _playlistOwned.value = cached.owned
        }
    }

    /**
     * Everything that is "the signed-in listener's", refetched.
     *
     * The scope comes first, and inside one coroutine rather than beside them:
     * which channel the session acts as decides what "the library" and "the
     * history" even refer to, so loading them first and scoping second shows
     * the listener the wrong account's music and then silently disagrees with
     * itself.
     */
    private fun reloadForAccount() {
        viewModelScope.launch {
            Innertube.ensureSessionScope()
            loadHome()
            loadLibrary()
            loadAccount()
            loadPlaylists()
        }
    }

    fun signOut() {
        // In a multi-account install, sign out removes only the current Google
        // session and restores another one. A legacy single-account install
        // retains the familiar full sign-out behaviour.
        val current = _activeAccountId.value
        if (current != null && authStore.sessions.size > 1) {
            removeAccount(current)
            return
        }
        viewModelScope.launch { runCatching { com.music.wavr.data.listentogether.ListenTogether.leaveParty() } }
        authStore.signOut()
        listenerCache.clear()
        Innertube.cookie = null
        // The mirror image: verdicts reached with a session in hand say nothing
        // about what an anonymous walk will be told, and the clients stood down
        // for refusing the session deserve a fresh hearing without it.
        StreamResolver.onSessionChanged()
        _signedIn.value = false
        _account.value = null
        Innertube.selectChannel(null, null)
        _channels.value = emptyList()
        _selectedChannelKey.value = null
        _selectedChannelName.value = null
        _googleAccounts.value = emptyList()
        _activeAccountId.value = null
        _activeProfileId.value = null
        _library.value = UiState.Loading
        // Ratings and playlists belong to the account that just left; keeping
        // them would show the next signed-in user someone else's hearts.
        likedSyncJob?.cancel()
        LikeState.clear()
        _playlists.value = emptyList()
        _playlistOwned.value = emptyMap()
        ownershipInFlight.clear()
        _songMenu.value = null
        loadHome()
    }

    private fun Throwable.friendly(): String = when {
        message?.contains("resolve host", true) == true ||
            message?.contains("Unable to resolve", true) == true -> text(R.string.no_internet_connection)
        message?.contains("401") == true || message?.contains("403") == true ->
            text(R.string.something_went_wrong)
        else -> message ?: text(R.string.something_went_wrong)
    }

    private fun text(id: Int): String = getApplication<Application>().getString(id)
}

/** Waits before each retry of a page's fill-in, as the service's own loader waits. */
private val FILL_IN_RETRIES_MS = longArrayOf(2_000L, 5_000L, 15_000L)

/** [attempt], then again after each of [waitsMs] while it answers null; null if it never answers. */
internal suspend fun <T : Any> retryingOrNull(waitsMs: LongArray, attempt: suspend () -> T?): T? {
    attempt()?.let { return it }
    for (wait in waitsMs) {
        delay(wait)
        attempt()?.let { return it }
    }
    return null
}

/**
 * What one lyrics lookup for the playing track was made under. The order and
 * the syllable preference pick a different answer from the same providers, so
 * a change in either is a new lookup, as switching a source on or off is.
 */
/**
 * The in-memory listener cache is partitioned by identity.
 *
 * The account id comes first and the profile after it, so an account's entries are
 * exactly the keys carrying its `"<accountId>:"` prefix — which is what makes it
 * possible to drop one account's cached library without touching another's.
 */
internal fun listenerCacheKey(accountId: String, profileId: String): String = "$accountId:$profileId"

/** Every cache key still holding [accountId]'s listener data. */
internal fun listenerCacheKeysOf(keys: Collection<String>, accountId: String): List<String> =
    keys.filter { key -> key.startsWith("$accountId:") }

internal fun lyricsLookupKey(
    videoId: String,
    sources: Set<LyricsSource>,
    order: List<LyricsSource>,
    prioritizeSyllableSync: Boolean,
): List<Any> = listOf(videoId, sources, order, prioritizeSyllableSync)
