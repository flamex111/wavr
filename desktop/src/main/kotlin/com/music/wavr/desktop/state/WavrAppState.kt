package com.music.wavr.desktop.state

import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.innertube.InnerTubeXResolver
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.lyrics.LyricsRepository
import com.music.bitchord.data.lyrics.LyricsSource
import com.music.bitchord.data.model.BrowseItem
import com.music.bitchord.data.model.spotifyShareUrl
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.DetailPage
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.UiState
import com.music.bitchord.data.model.durationMillis
import com.music.bitchord.data.model.isUnresolvedSpotify
import com.music.bitchord.data.spotify.SPOTIFY_ALBUM_PREFIX
import com.music.bitchord.data.spotify.SPOTIFY_ARTIST_PREFIX
import com.music.bitchord.data.spotify.SPOTIFY_PAGE_PREFIX
import com.music.bitchord.data.spotify.SpotifyCatalog
import com.music.bitchord.data.spotify.SpotifyImportTrack
import com.music.bitchord.data.spotify.SpotifyImporter
import com.music.bitchord.data.spotify.SpotifyLibrary
import com.music.bitchord.data.spotify.SpotifyTrack
import com.music.wavr.desktop.DesktopSpotifyAuth
import com.music.bitchord.playback.QueueBuilder
import com.music.wavr.desktop.player.DesktopPlayerHost
import com.music.wavr.desktop.player.MpvPlayerEngine
import com.music.wavr.desktop.storage.DesktopConfigStore
import com.music.wavr.desktop.storage.DesktopPaths
import com.music.wavr.desktop.storage.DesktopSettings
import com.music.wavr.desktop.storage.LibrarySortOrder
import com.music.wavr.desktop.storage.LibraryStore
import com.music.wavr.desktop.storage.PersistedLibrary
import com.music.wavr.desktop.storage.SavedAlbum
import com.music.wavr.desktop.storage.SavedPlaylist
import com.music.wavr.desktop.storage.StoredSong
import com.music.wavr.desktop.storage.WavrThemeMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.Closeable
import java.util.UUID

enum class WavrTab {
    HOME,
    LIBRARY,
    SEARCH,
    SPOTIFY,
    SETTINGS,
}

enum class LibrarySegment {
    RECENT,
    ARTISTS,
    ALBUMS,
    SONGS,
    MADE_FOR_YOU,
    DOWNLOADS,
    PLAYLISTS,
    LIKED,
}

data class LyricsUiState(
    val trackId: String? = null,
    val loading: Boolean = false,
    val lines: List<LyricLine> = emptyList(),
    val source: LyricsSource? = null,
    val error: String? = null,
    /** Per-provider outcome for the Now Playing provider sheet. */
    val providerStates: Map<LyricsSource, com.music.bitchord.ui.LyricsProviderState> = emptyMap(),
)

data class SpotifyImportUiState(
    val urlInput: String = "",
    val isImporting: Boolean = false,
    val stageText: String = "",
    val playlistName: String = "",
    val completed: Int = 0,
    val total: Int = 0,
    val matchedSongs: List<Song> = emptyList(),
    val unmatchedTracks: List<SpotifyImportTrack> = emptyList(),
    val error: String? = null,
    val savedNotice: String? = null,
)

data class WavrUiState(
    val activeTab: WavrTab = WavrTab.HOME,
    val librarySegment: LibrarySegment = LibrarySegment.ALBUMS,
    val librarySearchQuery: String = "",
    val settings: DesktopSettings = DesktopSettings(),
    val savedAlbums: List<SavedAlbum> = emptyList(),
    val savedPlaylists: List<SavedPlaylist> = emptyList(),
    val likedSongs: List<Song> = emptyList(),
    val history: List<Song> = emptyList(),
    val homeLoading: Boolean = false,
    val homeError: String? = null,
    val homeShelves: List<HomeShelf> = emptyList(),
    val coverflowAlbums: List<SavedAlbum> = emptyList(),
    val activeCoverflowIndex: Int = 0,
    val rankedItems: List<ShelfItem> = emptyList(),
    val searchQuery: String = "",
    val searchFilter: SearchFilter = SearchFilter.ALL,
    val searchSuggestions: List<String> = emptyList(),
    val searchLoading: Boolean = false,
    val searchResults: List<SearchResult> = emptyList(),
    val searchError: String? = null,
    val detailPage: DetailPage? = null,
    val detailLoading: Boolean = false,
    val showNowPlaying: Boolean = false,
    val showQueueDrawer: Boolean = false,
    val showLyricsPanel: Boolean = false,
    val lyrics: LyricsUiState = LyricsUiState(),
    val spotifyImport: SpotifyImportUiState = SpotifyImportUiState(),
    val toastMessage: String? = null,
)

class WavrAppState(
    private val store: LibraryStore = LibraryStore(),
    autoLoadNetwork: Boolean = true,
) : Closeable {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val player = MpvPlayerEngine(
        onTrackStarted = { song ->
            recordHistory(song)
            loadLyricsFor(song)
        },
    )

    init {
        // The sharedUi player surfaces (video picture, video-mode choice)
        // read the engine through the host.
        DesktopPlayerHost.attach(player)
        DesktopPlayerHost.messageHandler = { showToast(it) }
        scope.launch {
            player.state.collect { DesktopPlayerHost.setVideoMode(it.videoMode) }
        }
    }


    private val _ui = MutableStateFlow(WavrUiState())
    val ui: StateFlow<WavrUiState> = _ui.asStateFlow()

    private var lyricsJob: Job? = null
    private var searchJob: Job? = null
    private var suggestJob: Job? = null
    private var detailJob: Job? = null
    private var spotifyJob: Job? = null

    init {
        InnerTubeXResolver.init(
            filesDir = DesktopPaths.dataDir,
            store = DesktopConfigStore(),
            poTokenProvider = null,
        )

        val persisted = store.load()
        _ui.update {
            it.copy(
                settings = persisted.settings,
                savedAlbums = persisted.savedAlbums,
                savedPlaylists = persisted.savedPlaylists,
                likedSongs = persisted.likedSongs.map(StoredSong::toSong),
                history = persisted.history.map(StoredSong::toSong),
                coverflowAlbums = persisted.savedAlbums,
            )
        }
        DesktopSpotifyAuth.install(persisted.settings.spotifySpdc)
        player.configure(
            customMpvPath = persisted.settings.mpvCustomPath,
            audioQualityKbps = persisted.settings.audioQualityKbps,
            gapless = persisted.settings.gaplessEnabled,
            autoplay = persisted.settings.autoplayEnabled,
            videoMode = persisted.settings.videoModeEnabled,
            volume = persisted.settings.volume,
        )

        if (autoLoadNetwork) {
            refreshHome()
        }
    }

    fun selectTab(tab: WavrTab) {
        _ui.update { it.copy(activeTab = tab, detailPage = null, showNowPlaying = false) }
    }

    fun setLibrarySegment(seg: LibrarySegment) {
        _ui.update { it.copy(librarySegment = seg) }
    }

    fun setLibrarySearchQuery(q: String) {
        _ui.update { it.copy(librarySearchQuery = q) }
    }

    fun cycleLibrarySort() {
        val next = when (_ui.value.settings.librarySortOrder) {
            LibrarySortOrder.RECENT -> LibrarySortOrder.TITLE
            LibrarySortOrder.TITLE -> LibrarySortOrder.ARTIST
            LibrarySortOrder.ARTIST -> LibrarySortOrder.RECENT
        }
        updateSettings { it.copy(librarySortOrder = next) }
        showToast("Sorted by ${next.label}")
    }

    fun cycleLibraryGridDensity() {
        val nextCols = when (_ui.value.settings.libraryGridColumns) {
            4 -> 5
            5 -> 6
            else -> 4
        }
        updateSettings { it.copy(libraryGridColumns = nextCols) }
    }

    fun toggleTheme() {
        val next = if (_ui.value.settings.theme == WavrThemeMode.OBSIDIAN) {
            WavrThemeMode.BONE
        } else {
            WavrThemeMode.OBSIDIAN
        }
        setTheme(next)
    }

    fun setTheme(mode: WavrThemeMode) {
        updateSettings { it.copy(theme = mode) }
    }

    fun setAudioQuality(kbps: Int) {
        updateSettings { it.copy(audioQualityKbps = kbps) }
        player.configure(
            customMpvPath = _ui.value.settings.mpvCustomPath,
            audioQualityKbps = kbps,
            gapless = _ui.value.settings.gaplessEnabled,
            autoplay = _ui.value.settings.autoplayEnabled,
            videoMode = _ui.value.settings.videoModeEnabled,
            volume = player.state.value.volume,
        )
    }

    fun setCustomMpvPath(path: String) {
        updateSettings { it.copy(mpvCustomPath = path) }
        player.refreshMpvStatus(path)
    }

    fun setGapless(enabled: Boolean) {
        updateSettings { it.copy(gaplessEnabled = enabled) }
        player.configure(
            customMpvPath = _ui.value.settings.mpvCustomPath,
            audioQualityKbps = _ui.value.settings.audioQualityKbps,
            gapless = enabled,
            autoplay = _ui.value.settings.autoplayEnabled,
            videoMode = _ui.value.settings.videoModeEnabled,
            volume = player.state.value.volume,
        )
    }

    fun setAutoplay(enabled: Boolean) {
        updateSettings { it.copy(autoplayEnabled = enabled) }
        player.configure(
            customMpvPath = _ui.value.settings.mpvCustomPath,
            audioQualityKbps = _ui.value.settings.audioQualityKbps,
            gapless = _ui.value.settings.gaplessEnabled,
            autoplay = enabled,
            videoMode = _ui.value.settings.videoModeEnabled,
            volume = player.state.value.volume,
        )
    }

    /** Spotify primary catalogue: connected (cookie stored) + toggle on. */
    private fun spotifyPrimary(): Boolean =
        _ui.value.settings.spotifySpdc.isNotBlank()

    fun setSpotifySpdc(cookie: String) {
        updateSettings { it.copy(spotifySpdc = cookie.trim()) }
        DesktopSpotifyAuth.install(cookie)
        refreshHome()
    }

    fun setSpotifyPrimaryCatalog(enabled: Boolean) {
        updateSettings { it.copy(spotifyPrimaryCatalog = enabled) }
        refreshHome()
    }

    fun setVolume(vol: Int) {
        player.setVolume(vol)
        updateSettings { it.copy(volume = vol.coerceIn(0, 100)) }
    }

    fun setShowNowPlaying(show: Boolean) {
        _ui.update { it.copy(showNowPlaying = show) }
        if (show) {
            player.state.value.currentTrack?.let { current ->
                if (_ui.value.lyrics.trackId != current.videoId && !_ui.value.lyrics.loading) {
                    loadLyricsFor(current)
                }
            }
        }
    }

    fun toggleQueueDrawer() {
        // The queue and lyrics drawers share the right edge; one at a time.
        _ui.update { it.copy(showQueueDrawer = !it.showQueueDrawer, showLyricsPanel = false) }
    }

    fun setShowQueueDrawer(show: Boolean) {
        _ui.update { it.copy(showQueueDrawer = show) }
    }

    fun toggleLyricsPanel() {
        val opening = !_ui.value.showLyricsPanel
        _ui.update { it.copy(showLyricsPanel = opening, showQueueDrawer = false) }
        if (opening) {
            // Lyrics already load on every track start; this only covers a
            // panel opened before the first load ever ran.
            player.state.value.currentTrack?.let { current ->
                if (_ui.value.lyrics.trackId != current.videoId && !_ui.value.lyrics.loading) {
                    loadLyricsFor(current)
                }
            }
        }
    }

    fun selectCoverflowIndex(index: Int) {
        val albums = _ui.value.coverflowAlbums
        if (albums.isEmpty()) return
        _ui.update { it.copy(activeCoverflowIndex = index.coerceIn(0, albums.lastIndex)) }
    }

    fun stepCoverflow(delta: Int) {
        val albums = _ui.value.coverflowAlbums
        if (albums.isEmpty()) return
        val next = (_ui.value.activeCoverflowIndex + delta).mod(albums.size)
        _ui.update { it.copy(activeCoverflowIndex = next) }
    }

    fun playCoverflowAlbum(album: SavedAlbum) {
        if (album.tracks.isNotEmpty()) {
            player.playTracks(album.tracks.map(StoredSong::toSong), 0)
            return
        }
        val browseId = album.browseId
        if (!browseId.isNullOrBlank()) {
            scope.launch {
                val songs = YtMusicRepository.allSongs(browseId).getOrNull().orEmpty()
                if (songs.isNotEmpty()) {
                    player.playTracks(songs, 0)
                } else {
                    openBrowse(browseId, album.title, album.artist, album.thumbnailUrl, BrowseType.ALBUM)
                }
            }
        }
    }

    fun refreshHome() {
        // Signed out too: Spotify public shelves on the anonymous
        // token, never an empty page, never YouTube shelves.
        refreshSpotifyHome()
    }

    /** Home from Spotify; falls back to the old home if Spotify refuses. */
    private fun refreshSpotifyHome() {
        scope.launch {
            _ui.update { it.copy(homeLoading = true, homeError = null) }
            val previousShelves = _ui.value.homeShelves
            try {
            // Bounded like phone pull-to-refresh: loading always clears
            // (finally), a 429/timeout keeps the previous shelves.
            val shelves = withTimeoutOrNull(30_000L) {
            runCatching {
                coroutineScope {
                    val recent = async {
                        runCatching { SpotifyCatalog.recentlyPlayed() }.getOrDefault(emptyList())
                    }
                    val madeForYou = async {
                        runCatching { SpotifyCatalog.madeForYou() }.getOrDefault(emptyList())
                    }
                    val top = async {
                        runCatching { SpotifyCatalog.topTracks() }.getOrDefault(emptyList())
                    }
                    val playlists = async {
                        runCatching { SpotifyLibrary.playlists() }.getOrDefault(emptyList())
                    }
                    val albums = async {
                        runCatching { SpotifyCatalog.savedAlbums() }.getOrDefault(emptyList())
                    }
                    val artists = async {
                        runCatching { SpotifyCatalog.followedArtists() }.getOrDefault(emptyList())
                    }
                    val newReleases = async {
                        runCatching { SpotifyCatalog.newReleases() }.getOrDefault(emptyList())
                    }
                    val trending = async {
                        runCatching { SpotifyCatalog.featuredPlaylists() }.getOrDefault(emptyList())
                    }
                    val podcasts = async {
                        runCatching { SpotifyCatalog.podcasts() }.getOrDefault(emptyList())
                    }
                    val radio = async {
                        runCatching { SpotifyCatalog.radioPlaylists() }.getOrDefault(emptyList())
                    }
                    val homeArtists = async {
                        runCatching { SpotifyCatalog.homeArtists() }.getOrDefault(emptyList())
                    }
                    buildList {
                        // Recently played FIRST, Made For You second.
                        recent.await().takeIf { it.isNotEmpty() }?.let { tracks ->
                            add(HomeShelf("Recently played", tracks.map { it.asShelfItem() }))
                        }
                        madeForYou.await().takeIf { it.isNotEmpty() }?.let { list ->
                            add(HomeShelf("Made For You", list.map { playlist ->
                                ShelfItem(playlist.name, playlist.owner.orEmpty(),
                                    playlist.imageUrl, null, SPOTIFY_PAGE_PREFIX + playlist.id)
                            }))
                        }
                        top.await().takeIf { it.isNotEmpty() }?.let { tracks ->
                            add(HomeShelf("Top artists & tracks", tracks.map { it.asShelfItem() }))
                        }
                        playlists.await().takeIf { it.isNotEmpty() }?.let { list ->
                            add(
                                HomeShelf(
                                    "Your Spotify playlists",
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
                                    "Saved albums",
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
                                    show.imageUrl, null, SPOTIFY_PAGE_PREFIX + show.id)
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
                        artists.await().takeIf { it.isNotEmpty() }?.let { list ->
                            add(
                                HomeShelf(
                                    "Artists you follow",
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
                    }
                }
            }.getOrNull()
            }
            if (shelves.isNullOrEmpty()) {
                System.err.println("wavr: Spotify home failed; keeping previous shelves")
                if (previousShelves.isEmpty()) {
                    _ui.update {
                        it.copy(homeShelves = emptyList(),
                            rankedItems = emptyList(), homeError = "Sign in with Spotify")
                    }
                }
                return@launch
            }
            // Shelves missing from a partial load keep their previous
            // copy (transient 429 must not hide Recently played).
            val freshTitles = shelves.map { it.title }.toSet()
            val merged = (shelves + previousShelves.filter { it.title !in freshTitles })
                .sortedBy { if (it.title == "Recently played") 0 else 1 }
            val ranked = merged.flatMap { it.items }
                .filter { !it.thumbnailUrl.isNullOrBlank() }
                .distinctBy { it.videoId ?: it.browseId ?: it.title }
                .take(8)
            _ui.update {
                it.copy(homeShelves = merged, rankedItems = ranked)
            }
            } finally {
                _ui.update { it.copy(homeLoading = false) }
            }
        }
    }

    private fun SpotifyTrack.asShelfItem() = ShelfItem(
        title = title,
        subtitle = artist,
        thumbnailUrl = imageUrl,
        videoId = "sp:$id",
        browseId = null,
        durationText = durationMs.takeIf { it > 0 }?.let { ms ->
            "%d:%02d".format(ms / 60000, ms / 1000 % 60)
        },
        spotifyId = id,
    )

    private fun refreshYouTubeHome() {
        scope.launch {
            _ui.update { it.copy(homeLoading = true, homeError = null) }
            val result = YtMusicRepository.home()
            result.onSuccess { feed ->
                val shelves = feed.shelves
                val albumCards = shelves.flatMap { it.items }
                    .filter { !it.browseId.isNullOrBlank() && !it.thumbnailUrl.isNullOrBlank() }
                    .distinctBy { it.browseId }
                    .take(18)
                    .mapIndexed { idx, item ->
                        SavedAlbum(
                            id = item.browseId ?: "yt-$idx",
                            title = item.title,
                            artist = item.subtitle.substringBefore("•").trim().ifBlank { "Spotify" },
                            year = Regex("""\b(19|20)\d{2}\b""").find(item.subtitle)?.value ?: "",
                            trackCount = 0,
                            thumbnailUrl = item.thumbnailUrl,
                            browseId = item.browseId,
                        )
                    }

                val ranked = shelves.flatMap { it.items }
                    .filter { !it.thumbnailUrl.isNullOrBlank() }
                    .distinctBy { it.videoId ?: it.browseId ?: it.title }
                    .take(8)

                _ui.update { s ->
                    val mergedCoverflow = if (s.savedAlbums.size >= 5) {
                        s.savedAlbums
                    } else {
                        (s.savedAlbums + albumCards).distinctBy { it.id }.take(12)
                    }
                    // Also seed library grid view with live browsed albums if user has not saved any yet
                    val gridAlbums = if (s.savedAlbums.isNotEmpty()) s.savedAlbums else albumCards
                    s.copy(
                        homeLoading = false,
                        homeShelves = shelves,
                        coverflowAlbums = mergedCoverflow,
                        activeCoverflowIndex = (mergedCoverflow.size / 2).coerceIn(0, (mergedCoverflow.size - 1).coerceAtLeast(0)),
                        rankedItems = ranked,
                        savedAlbums = gridAlbums,
                    )
                }
            }.onFailure { err ->
                _ui.update {
                    it.copy(
                        homeLoading = false,
                        homeError = err.message ?: "Sign in with Spotify",
                    )
                }
            }
        }
    }

    fun onSearchQueryChanged(query: String) {
        _ui.update { it.copy(searchQuery = query) }
        suggestJob?.cancel()
        if (query.trim().length < 2) {
            _ui.update { it.copy(searchSuggestions = emptyList()) }
            return
        }
        return
        @Suppress("UNREACHABLE_CODE")
        suggestJob = scope.launch {
            val sug = YtMusicRepository.searchSuggestions(query.trim()).getOrNull().orEmpty()
            _ui.update { it.copy(searchSuggestions = sug.take(6)) }
        }
    }

    fun setSearchFilter(filter: SearchFilter) {
        _ui.update { it.copy(searchFilter = filter) }
        if (_ui.value.searchQuery.isNotBlank()) {
            submitSearch(_ui.value.searchQuery, filter)
        }
    }

    fun submitSearch(query: String = _ui.value.searchQuery, filter: SearchFilter = _ui.value.searchFilter) {
        val clean = query.trim()
        if (clean.isEmpty()) return
        _ui.update {
            it.copy(
                activeTab = WavrTab.SEARCH,
                detailPage = null,
                searchQuery = clean,
                searchFilter = filter,
                searchLoading = true,
                searchError = null,
                searchSuggestions = emptyList(),
            )
        }
        searchJob?.cancel()
        searchJob = scope.launch {
            if (spotifyPrimary()) {
                val rows = runCatching { spotifySearchRows(clean, filter) }.getOrNull()
                if (!rows.isNullOrEmpty()) {
                    _ui.update { it.copy(searchLoading = false, searchResults = rows) }
                    return@launch
                }
                System.err.println("wavr: Spotify search failed/empty; no YouTube fallback presented")
            }
            _ui.update { it.copy(searchLoading = false, searchError = "Sign in with Spotify") }
            return@launch
            @Suppress("UNREACHABLE_CODE")
            YtMusicRepository.search(clean, filter)
                .onSuccess { results ->
                    _ui.update { it.copy(searchLoading = false, searchResults = results) }
                }
                .onFailure { err ->
                    _ui.update { it.copy(searchLoading = false, searchError = err.message ?: "Search failed") }
                }
        }
    }

    private suspend fun spotifySearchRows(
        query: String,
        filter: SearchFilter,
    ): List<SearchResult> {
        val results = SpotifyCatalog.search(query, limit = 30)
        val tracks = results.tracks.map { track ->
            Song(
                videoId = "sp:" + track.id,
                title = track.title,
                artist = track.artist,
                thumbnailUrl = track.imageUrl,
                durationText = track.durationMs.takeIf { it > 0 }?.let { ms ->
                    "%d:%02d".format(ms / 60000, ms / 1000 % 60)
                },
                albumName = track.album,
                spotifyId = track.id,
            )
        }
        return when (filter) {
            SearchFilter.SONGS, SearchFilter.VIDEOS, SearchFilter.LIBRARY ->
                tracks.map { SearchResult.Track(it) }
            SearchFilter.ALBUMS -> results.albums.map { album ->
                SearchResult.Browse(
                    BrowseItem(
                        SPOTIFY_ALBUM_PREFIX + album.id,
                        album.name,
                        album.artist,
                        album.imageUrl,
                        BrowseType.ALBUM,
                    ),
                )
            }
            SearchFilter.ARTISTS -> results.artists.map { artist ->
                SearchResult.Browse(
                    BrowseItem(
                        SPOTIFY_ARTIST_PREFIX + artist.id,
                        artist.name,
                        "Artist",
                        artist.imageUrl,
                        BrowseType.ARTIST,
                    ),
                )
            }
            SearchFilter.PLAYLISTS -> results.playlists.map { playlist ->
                SearchResult.Browse(
                    BrowseItem(
                        SPOTIFY_PAGE_PREFIX + playlist.id,
                        playlist.name,
                        playlist.owner.orEmpty(),
                        playlist.imageUrl,
                        BrowseType.PLAYLIST,
                    ),
                )
            }
            SearchFilter.ALL -> buildList {
                tracks.firstOrNull()?.let { add(SearchResult.TopTrack(it)) }
                addAll(tracks.drop(1).take(14).map { SearchResult.Track(it) })
                addAll(
                    results.artists.take(5).map { artist ->
                        SearchResult.Browse(
                            BrowseItem(
                                SPOTIFY_ARTIST_PREFIX + artist.id,
                                artist.name,
                                "Artist",
                                artist.imageUrl,
                                BrowseType.ARTIST,
                            ),
                        )
                    },
                )
                addAll(
                    results.albums.take(8).map { album ->
                        SearchResult.Browse(
                            BrowseItem(
                                SPOTIFY_ALBUM_PREFIX + album.id,
                                album.name,
                                album.artist,
                                album.imageUrl,
                                BrowseType.ALBUM,
                            ),
                        )
                    },
                )
                addAll(
                    results.playlists.take(8).map { playlist ->
                        SearchResult.Browse(
                            BrowseItem(
                                SPOTIFY_PAGE_PREFIX + playlist.id,
                                playlist.name,
                                playlist.owner.orEmpty(),
                                playlist.imageUrl,
                                BrowseType.PLAYLIST,
                            ),
                        )
                    },
                )
            }
        }
    }

    fun openShelfItem(item: ShelfItem) {
        if (!item.videoId.isNullOrBlank()) {
            val song = Song(
                videoId = item.videoId!!,
                title = item.title,
                artist = if (item.spotifyId != null) {
                    item.subtitle.ifBlank { "Unknown Artist" }
                } else {
                    item.subtitle.substringBefore("•").trim().ifBlank { "Unknown Artist" }
                },
                thumbnailUrl = item.thumbnailUrl,
                isVideo = item.isVideo,
                durationText = item.durationText,
                spotifyId = item.spotifyId,
            )
            if (song.isUnresolvedSpotify) {
                scope.launch {
                    val matched = runCatching {
                        SpotifyImporter.matchTrack(
                            SpotifyTrack(
                                id = song.spotifyId ?: song.videoId.removePrefix("sp:"),
                                title = song.title,
                                artist = song.artist,
                                album = song.albumName,
                                durationMs = 0,
                                imageUrl = song.thumbnailUrl,
                            ),
                        )
                    }.getOrNull()
                    if (matched != null) {
                        player.playSingle(matched)
                    } else {
                        showToast("No playable match for ${song.title}")
                    }
                }
            } else {
                player.playSingle(song)
            }
            return
        }
        if (!item.browseId.isNullOrBlank()) {
            openBrowse(
                browseId = item.browseId!!,
                title = item.title,
                subtitle = item.subtitle,
                thumbnailUrl = item.thumbnailUrl,
                type = if (item.browseId!!.startsWith("MPRE")) BrowseType.ALBUM else BrowseType.PLAYLIST,
            )
            return
        }
        showToast("Nothing to open for ${item.title}")
    }

    /** Saves queue-selection / add-all songs as a Library playlist. */
    fun saveSongsAsPlaylist(songs: List<Song>) {
        if (songs.isEmpty()) {
            showToast("No songs selected")
            return
        }
        val name = "Queue · ${songs.size} songs"
        val playlist = SavedPlaylist(
            id = "queue-${UUID.randomUUID().toString().take(8)}",
            name = name,
            description = "Saved from the queue · ${songs.size} tracks",
            thumbnailUrl = songs.firstOrNull()?.thumbnailUrl,
            source = "queue",
            tracks = songs.map(StoredSong::from),
        )
        _ui.update { it.copy(savedPlaylists = listOf(playlist) + it.savedPlaylists) }
        persist()
        showToast("Saved '$name' to Library")
    }

    /**
     * Now Playing lyrics-provider pick: refetch from that source alone.
     * A miss keeps the lyrics already on screen and marks the provider.
     */
    fun selectLyricsProvider(source: LyricsSource) {
        val song = player.state.value.currentTrack ?: return
        if (_ui.value.lyrics.source == source) return
        lyricsJob?.cancel()
        _ui.update {
            it.copy(
                lyrics = it.lyrics.copy(
                    providerStates = it.lyrics.providerStates +
                        (source to com.music.bitchord.ui.LyricsProviderState.FETCHING),
                ),
            )
        }
        lyricsJob = scope.launch {
            val dur = player.state.value.durationMs.takeIf { it > 0L } ?: song.durationMillis()
            val result = runCatching {
                LyricsRepository.lyrics(
                    videoId = song.videoId,
                    title = song.title,
                    artist = song.artist,
                    durationMs = dur,
                    album = song.albumName,
                    sources = setOf(source),
                    order = listOf(source),
                )
            }.getOrNull()
            if (player.state.value.currentTrack?.videoId != song.videoId) return@launch
            _ui.update {
                val states = it.lyrics.providerStates + (source to
                    if (result != null && result.lines.isNotEmpty()) {
                        com.music.bitchord.ui.LyricsProviderState.FOUND
                    } else {
                        com.music.bitchord.ui.LyricsProviderState.NOT_FOUND
                    })
                if (result != null && result.lines.isNotEmpty()) {
                    it.copy(
                        lyrics = LyricsUiState(
                            trackId = song.videoId,
                            loading = false,
                            lines = result.lines,
                            source = result.source,
                            error = null,
                            providerStates = states,
                        ),
                    )
                } else {
                    it.copy(lyrics = it.lyrics.copy(providerStates = states))
                }
            }
            if (result == null || result.lines.isEmpty()) {
                showToast("No lyrics from ${source.label} for this track")
            }
        }
    }

    fun openBrowseItem(item: BrowseItem) {
        openBrowse(item.browseId, item.title, item.subtitle, item.thumbnailUrl, item.type)
    }

    fun openSavedAlbum(album: SavedAlbum) {
        if (album.tracks.isNotEmpty() && album.browseId.isNullOrBlank()) {
            _ui.update {
                it.copy(
                    detailPage = DetailPage(
                        browseId = album.id,
                        title = album.title,
                        subtitle = listOfNotNull(album.artist.takeIf { a -> a.isNotBlank() }, album.year.takeIf { y -> y.isNotBlank() }).joinToString(" · "),
                        thumbnailUrl = album.thumbnailUrl,
                        songs = UiState.Success(album.tracks.map(StoredSong::toSong)),
                        type = BrowseType.ALBUM,
                    ),
                    detailLoading = false,
                )
            }
            return
        }
        val bid = album.browseId ?: album.id
        openBrowse(
            browseId = bid,
            title = album.title,
            subtitle = listOfNotNull(album.artist.takeIf { it.isNotBlank() }, album.year.takeIf { it.isNotBlank() }).joinToString(" · "),
            thumbnailUrl = album.thumbnailUrl,
            type = BrowseType.ALBUM,
            fallbackTracks = album.tracks.map(StoredSong::toSong),
        )
    }

    fun openSavedPlaylist(playlist: SavedPlaylist) {
        _ui.update {
            it.copy(
                detailPage = DetailPage(
                    browseId = playlist.id,
                    title = playlist.name,
                    subtitle = playlist.description.ifBlank { "${playlist.tracks.size} tracks · ${playlist.source}" },
                    thumbnailUrl = playlist.thumbnailUrl ?: playlist.tracks.firstOrNull()?.thumbnailUrl,
                    songs = UiState.Success(playlist.tracks.map(StoredSong::toSong)),
                    type = BrowseType.PLAYLIST,
                ),
                detailLoading = false,
            )
        }
    }

    fun openBrowse(
        browseId: String,
        title: String,
        subtitle: String,
        thumbnailUrl: String?,
        type: BrowseType,
        fallbackTracks: List<Song> = emptyList(),
    ) {
        _ui.update {
            it.copy(
                detailLoading = true,
                detailPage = DetailPage(
                    browseId = browseId,
                    title = title,
                    subtitle = subtitle,
                    thumbnailUrl = thumbnailUrl,
                    songs = if (fallbackTracks.isNotEmpty()) UiState.Success(fallbackTracks) else UiState.Loading,
                    type = type,
                ),
            )
        }
        detailJob?.cancel()
        detailJob = scope.launch {
            if (browseId.startsWith(SPOTIFY_PAGE_PREFIX) ||
                browseId.startsWith(SPOTIFY_ALBUM_PREFIX) ||
                browseId.startsWith(SPOTIFY_ARTIST_PREFIX)
            ) {
                val tracks = runCatching {
                    when {
                        browseId.startsWith(SPOTIFY_ALBUM_PREFIX) -> SpotifyCatalog.albumTracks(
                            browseId.removePrefix(SPOTIFY_ALBUM_PREFIX),
                            albumName = title,
                            imageUrl = thumbnailUrl,
                        )
                        browseId.startsWith(SPOTIFY_ARTIST_PREFIX) ->
                            SpotifyCatalog.artistPage(
                                browseId.removePrefix(SPOTIFY_ARTIST_PREFIX),
                                artistName = title,
                            ).allTracks
                        else -> SpotifyLibrary.tracks(
                            browseId.removePrefix(SPOTIFY_PAGE_PREFIX),
                        )
                    }
                }.getOrNull()
                if (tracks.isNullOrEmpty()) {
                    _ui.update { s ->
                        s.copy(
                            detailLoading = false,
                            detailPage = s.detailPage?.copy(
                                songs = UiState.Error("Spotify page could not be loaded"),
                            ),
                        )
                    }
                    return@launch
                }
                // Match in parallel; unmatched rows stay pending and say so.
                // Artist discographies are capped like phone (60 eager).
                val matchCap = if (browseId.startsWith(SPOTIFY_ARTIST_PREFIX)) 60 else tracks.size
                val songs = coroutineScope {
                    tracks.mapIndexed { index, track ->
                        async {
                            (if (index < matchCap) {
                                runCatching { SpotifyImporter.matchTrack(track) }.getOrNull()
                            } else {
                                null
                            })
                                ?: Song(
                                    videoId = "sp-miss:" + track.id,
                                    title = track.title,
                                    artist = track.artist,
                                    thumbnailUrl = track.imageUrl,
                                    albumName = track.album,
                                    spotifyId = track.id,
                                )
                        }
                    }.awaitAll()
                }
                val sections = if (browseId.startsWith(SPOTIFY_ARTIST_PREFIX)) {
                    val page = runCatching {
                        SpotifyCatalog.artistPage(
                            browseId.removePrefix(SPOTIFY_ARTIST_PREFIX),
                            artistName = title,
                        )
                    }.getOrNull()
                    val videos = YtMusicRepository.artistOfficialVideos(title)
                        .getOrDefault(emptyList())
                    buildList {
                        page?.albums?.takeIf { it.isNotEmpty() }?.let { albums ->
                            add(HomeShelf("Albums", albums.map { album ->
                                ShelfItem(album.name, album.artist, album.imageUrl, null,
                                    SPOTIFY_ALBUM_PREFIX + album.id)
                            }))
                        }
                        if (videos.isNotEmpty()) {
                            add(HomeShelf("Videos", videos.map { video ->
                                ShelfItem(video.title, video.artist, video.thumbnailUrl,
                                    video.videoId, null, isVideo = true,
                                    durationText = video.durationText)
                            }))
                        }
                    }
                } else {
                    emptyList()
                }
                _ui.update {
                    it.copy(
                        detailLoading = false,
                        detailPage = DetailPage(
                            browseId = browseId,
                            title = title,
                            subtitle = subtitle,
                            thumbnailUrl = thumbnailUrl,
                            songs = UiState.Success(songs),
                            type = type,
                            sections = sections,
                        ),
                    )
                }
                return@launch
            }
            val res = YtMusicRepository.browseSongs(browseId)
            res.onSuccess { page ->
                val resolvedTitle = page.header?.title?.takeIf { it.isNotBlank() } ?: title
                val resolvedSubtitle = page.header?.subtitle?.takeIf { it.isNotBlank() } ?: subtitle
                val resolvedThumb = page.header?.thumbnailUrl ?: thumbnailUrl
                _ui.update {
                    it.copy(
                        detailLoading = false,
                        detailPage = DetailPage(
                            browseId = browseId,
                            title = resolvedTitle,
                            subtitle = resolvedSubtitle,
                            thumbnailUrl = resolvedThumb,
                            songs = UiState.Success(page.songs),
                            type = type,
                            continuation = page.continuation,
                            description = page.description,
                        ),
                    )
                }
            }.onFailure { err ->
                if (fallbackTracks.isEmpty()) {
                    _ui.update { s ->
                        s.copy(
                            detailLoading = false,
                            detailPage = s.detailPage?.copy(songs = UiState.Error(err.message ?: "Could not load tracks")),
                        )
                    }
                } else {
                    _ui.update { it.copy(detailLoading = false) }
                }
            }
        }
    }

    fun closeDetail() {
        _ui.update { it.copy(detailPage = null) }
    }

    /** Opens the playing track's album page, from the Now Playing album link. */
    fun openSongAlbum(song: Song) {
        val id = song.albumId ?: run {
            showToast("No album page linked for ${song.title}")
            return
        }
        _ui.update { it.copy(showNowPlaying = false) }
        openBrowse(
            browseId = id,
            title = song.albumName ?: song.title,
            subtitle = song.artist,
            thumbnailUrl = song.thumbnailUrl,
            type = BrowseType.ALBUM,
        )
    }

    /** Opens an artist page from the Now Playing credit line; untracked credits get a toast. */
    fun openSongArtist(browseId: String?, name: String) {
        if (browseId.isNullOrBlank()) {
            showToast("No artist page linked for $name")
            return
        }
        _ui.update { it.copy(showNowPlaying = false) }
        openBrowse(
            browseId = browseId,
            title = name,
            subtitle = "Artist",
            thumbnailUrl = null,
            type = BrowseType.ARTIST,
        )
    }

    fun toggleLike(song: Song) {
        val current = _ui.value.likedSongs
        val exists = current.any { it.videoId == song.videoId }
        val updated = if (exists) current.filterNot { it.videoId == song.videoId } else listOf(song) + current
        _ui.update { it.copy(likedSongs = updated) }
        persist()
        showToast(if (exists) "Removed from Liked Songs" else "Added to Liked Songs")
        // Spotify-primary: the heart also writes to Spotify Liked Songs.
        val spotifyId = song.spotifyId
        if (spotifyPrimary() && spotifyId != null) {
            scope.launch {
                runCatching { SpotifyCatalog.setLiked(spotifyId, !exists) }
                    .onFailure {
                        System.err.println("wavr: Spotify like failed: ${it.message}")
                    }
            }
        }
    }

    fun isLiked(videoId: String): Boolean = _ui.value.likedSongs.any { it.videoId == videoId }

    // --- Track options menu actions -------------------------------------
    // Everything the ⋮ menu offers, backed by the player, the library
    // store and the radio endpoint that already power autoplay.

    fun playNext(song: Song) {
        player.playNext(song)
        showToast("Playing '${song.title}' next")
    }

    fun addToQueue(song: Song) {
        player.addToQueue(song)
        showToast("Added '${song.title}' to queue")
    }

    /**
     * Starts a radio station seeded on [song]: similar tracks from the same
     * watch-queue endpoint autoplay extends with, pruned by [QueueBuilder].
     * Seeding on the playing track keeps it playing and replaces what was
     * queued after it; seeding on any other track plays it first.
     */
    fun startRadio(song: Song) {
        showToast("Starting radio from '${song.title}'…")
        scope.launch {
            val candidates = YtMusicRepository.radio(song.videoId).getOrNull().orEmpty()
            val added = QueueBuilder.extend(listOf(song), candidates, limit = 25)
            if (added.isEmpty()) {
                showToast("Couldn't start radio for '${song.title}'")
                return@launch
            }
            val playback = player.state.value
            if (playback.currentTrack?.videoId == song.videoId && playback.queueIndex >= 0) {
                player.replaceUpcoming(added)
            } else {
                player.playTracks(listOf(song) + added, 0)
            }
            showToast("Radio started · ${added.size} similar tracks queued")
        }
    }

    /** Adds [song] to a saved playlist, or removes it if it is already there. */
    fun toggleSongInPlaylist(song: Song, playlistId: String) {
        var added = false
        var playlistName = ""
        val updated = _ui.value.savedPlaylists.map { playlist ->
            if (playlist.id != playlistId) {
                playlist
            } else {
                playlistName = playlist.name
                if (playlist.tracks.any { it.videoId == song.videoId }) {
                    playlist.copy(tracks = playlist.tracks.filterNot { it.videoId == song.videoId })
                } else {
                    added = true
                    playlist.copy(tracks = playlist.tracks + StoredSong.from(song))
                }
            }
        }
        _ui.update { it.copy(savedPlaylists = updated) }
        persist()
        showToast(
            if (added) "Added '${song.title}' to $playlistName"
            else "Removed '${song.title}' from $playlistName",
        )
    }

    fun createPlaylistWithSong(name: String, song: Song) {
        val playlist = SavedPlaylist(
            id = "local-${UUID.randomUUID()}",
            name = name,
            tracks = listOf(StoredSong.from(song)),
        )
        _ui.update { it.copy(savedPlaylists = listOf(playlist) + it.savedPlaylists) }
        persist()
        showToast("Created '$name' with '${song.title}'")
    }

    /** Share: the track's YouTube Music link on the system clipboard. */
    fun copyTrackLink(song: Song) {
        val link = song.localUri?.takeIf { it.isNotBlank() }
            ?: song.spotifyShareUrl()
        val copied = runCatching {
            val clipboard = java.awt.Toolkit.getDefaultToolkit().systemClipboard
            clipboard.setContents(java.awt.datatransfer.StringSelection(link), null)
        }.isSuccess
        showToast(if (copied) "Link copied" else "Couldn't copy the link")
    }

    fun toggleSaveAlbum(detail: DetailPage) {
        val existing = _ui.value.savedAlbums
        val already = existing.any { it.id == detail.browseId || it.browseId == detail.browseId }
        val songs = (detail.songs as? UiState.Success)?.data.orEmpty()
        val updated = if (already) {
            existing.filterNot { it.id == detail.browseId || it.browseId == detail.browseId }
        } else {
            val newAlbum = SavedAlbum(
                id = detail.browseId,
                title = detail.title,
                artist = detail.subtitle.substringBefore("·").substringBefore("•").trim().ifBlank { "Artist" },
                year = Regex("""\b(19|20)\d{2}\b""").find(detail.subtitle)?.value ?: "",
                trackCount = songs.size,
                thumbnailUrl = detail.thumbnailUrl,
                browseId = detail.browseId,
                tracks = songs.map(StoredSong::from),
            )
            listOf(newAlbum) + existing
        }
        _ui.update { it.copy(savedAlbums = updated, coverflowAlbums = if (updated.isNotEmpty()) updated else it.coverflowAlbums) }
        persist()
        showToast(if (already) "Removed from Library" else "Saved to Albums")
    }

    fun isAlbumSaved(browseId: String): Boolean =
        _ui.value.savedAlbums.any { it.id == browseId || it.browseId == browseId }

    fun loadLyricsFor(song: Song) {
        lyricsJob?.cancel()
        _ui.update {
            it.copy(
                lyrics = LyricsUiState(
                    trackId = song.videoId,
                    loading = true,
                    lines = emptyList(),
                    source = null,
                    error = null,
                ),
            )
        }
        lyricsJob = scope.launch {
            val dur = player.state.value.durationMs.takeIf { it > 0L } ?: song.durationMillis()
            val result = runCatching {
                LyricsRepository.lyrics(
                    videoId = song.videoId,
                    title = song.title,
                    artist = song.artist,
                    durationMs = dur,
                    album = song.albumName,
                    prioritizeSyllableSync = true,
                )
            }.getOrNull()

            _ui.update {
                it.copy(
                    lyrics = LyricsUiState(
                        trackId = song.videoId,
                        loading = false,
                        lines = result?.lines.orEmpty(),
                        source = result?.source,
                        error = if (result == null || result.lines.isEmpty()) "No synced lyrics found for this track." else null,
                    ),
                )
            }
        }
    }

    fun onSpotifyUrlChanged(url: String) {
        _ui.update { it.copy(spotifyImport = it.spotifyImport.copy(urlInput = url, error = null, savedNotice = null)) }
    }

    fun startSpotifyImport() {
        val raw = _ui.value.spotifyImport.urlInput.trim()
        val playlistId = SpotifyImporter.extractPlaylistId(raw)
        if (playlistId == null) {
            _ui.update {
                it.copy(
                    spotifyImport = it.spotifyImport.copy(
                        error = "Paste a valid Spotify playlist link (https://open.spotify.com/playlist/...)",
                    ),
                )
            }
            return
        }

        spotifyJob?.cancel()
        spotifyJob = scope.launch {
            _ui.update {
                it.copy(
                    spotifyImport = it.spotifyImport.copy(
                        isImporting = true,
                        stageText = "Fetching Spotify playlist…",
                        error = null,
                        savedNotice = null,
                        matchedSongs = emptyList(),
                        unmatchedTracks = emptyList(),
                        completed = 0,
                        total = 0,
                    ),
                )
            }
            runCatching {
                val (name, tracks) = SpotifyImporter.fetchPlaylistTracks(playlistId)
                _ui.update {
                    it.copy(
                        spotifyImport = it.spotifyImport.copy(
                            playlistName = name,
                            total = tracks.size,
                            stageText = "Matching ${tracks.size} tracks…",
                        ),
                    )
                }
                val (matched, unmatched) = SpotifyImporter.resolveToSongs(
                    tracks = tracks,
                    onProgress = { done, total ->
                        _ui.update {
                            it.copy(
                                spotifyImport = it.spotifyImport.copy(
                                    completed = done,
                                    total = total,
                                    stageText = "Matched $done of $total tracks…",
                                ),
                            )
                        }
                    },
                )
                _ui.update {
                    it.copy(
                        spotifyImport = it.spotifyImport.copy(
                            isImporting = false,
                            playlistName = name,
                            matchedSongs = matched,
                            unmatchedTracks = unmatched,
                            stageText = "Ready — ${matched.size} of ${tracks.size} matched",
                        ),
                    )
                }
            }.onFailure { err ->
                _ui.update {
                    it.copy(
                        spotifyImport = it.spotifyImport.copy(
                            isImporting = false,
                            error = err.message ?: "Spotify import failed. Make sure the playlist is public.",
                        ),
                    )
                }
            }
        }
    }

    fun saveImportedSpotifyPlaylist(playImmediately: Boolean) {
        val imp = _ui.value.spotifyImport
        if (imp.matchedSongs.isEmpty()) return
        val newPlaylist = SavedPlaylist(
            id = "spotify-${UUID.randomUUID().toString().take(8)}",
            name = imp.playlistName.ifBlank { "Imported Spotify Playlist" },
            description = "Imported from Spotify · ${imp.matchedSongs.size} tracks",
            thumbnailUrl = imp.matchedSongs.firstOrNull()?.thumbnailUrl,
            source = "spotify",
            tracks = imp.matchedSongs.map(StoredSong::from),
        )
        _ui.update {
            it.copy(
                savedPlaylists = listOf(newPlaylist) + it.savedPlaylists,
                spotifyImport = it.spotifyImport.copy(savedNotice = "Saved '${newPlaylist.name}' to Library"),
            )
        }
        persist()
        if (playImmediately) {
            player.playTracks(imp.matchedSongs, 0)
        }
    }

    // --- Convert to video / convert to audio -------------------------------
    // Desktop counterpart of the phone's version switch: resolve the other
    // cut of the playing recording and swap the queue item in place,
    // keeping the position (mapped through YouTube's own time map when it
    // paired the two cuts). The picture itself is the existing embedded
    // libmpv surface; the audio reload is the engine's ordinary load path.

    private val _convertInProgress = MutableStateFlow(false)
    val convertInProgress: StateFlow<Boolean> = _convertInProgress.asStateFlow()

    private var convertPrefetchJob: Job? = null

    /** The exact rows a conversion came from, so converting back returns to them. */
    @Volatile private var convertedAudioRow: Song? = null
    @Volatile private var convertedVideoRow: Song? = null

    /** Swap targets whose start must not re-record history (same recording). */
    private val swapHistorySkip = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    // Warm the video version a few seconds into an audio track, so the
    // Convert tap swaps from cache instead of paying search + stream
    // resolution while the listener waits (the phone does the same).
    private val convertPrefetchWatcher = scope.launch {
        var lastTrackId: String? = null
        player.state.collect { playback ->
            val track = playback.currentTrack
            if (track != null && track.videoId != lastTrackId) {
                lastTrackId = track.videoId
                prefetchConvertVideo(track)
            }
        }
    }

    private fun prefetchConvertVideo(song: Song) {
        convertPrefetchJob?.cancel()
        if (song.isVideo || song.localPath != null || song.videoId.isBlank()) return
        convertPrefetchJob = scope.launch {
            kotlinx.coroutines.delay(350L)
            if (player.state.value.currentTrack?.videoId != song.videoId) return@launch
            val video = runCatching { YtMusicRepository.resolveVideo(song) }.getOrNull()
                ?: return@launch
            if (video.videoId == song.videoId) return@launch
            // Warm the picture stream too, paused, the way the engine
            // pre-warms video tracks, so the tap pays only the swap.
            runCatching {
                val core = com.music.wavr.desktop.player.MpvVideoCore.shared
                if (com.music.wavr.desktop.player.MpvVideoCore.supported() &&
                    !core.isLoaded(video.videoId) &&
                    player.state.value.currentTrack?.videoId == song.videoId &&
                    !player.state.value.videoMode
                ) {
                    if (core.load(video.videoId, null)) core.setPaused(true)
                }
            }
        }
    }

    /**
     * The words do not change with the cut: carry lyrics already found for
     * [from] across to [to]'s id, instead of a cold lookup against the
     * video's title and intro-inflated runtime. Called after the swap, so
     * it also cancels the lookup the track start just launched.
     */
    private fun seedLyricsAcrossSwitch(from: Song, to: Song) {
        val current = _ui.value.lyrics
        if (current.trackId == from.videoId && current.lines.isNotEmpty()) {
            lyricsJob?.cancel()
            _ui.update {
                it.copy(lyrics = current.copy(trackId = to.videoId, loading = false, error = null))
            }
        }
    }

    /** [resolved] wearing [from]'s queue identity, as the phone's swap does. */
    private fun versionTarget(resolved: Song, from: Song): Song = resolved.copy(
        queueTier = from.queueTier,
        queueEntryId = from.queueEntryId,
        radioName = from.radioName,
        playbackSource = from.playbackSource,
        playbackSourceType = from.playbackSourceType,
        playbackSourceId = from.playbackSourceId,
    )

    /**
     * Where the playhead falls in the other cut. Exact when YouTube paired
     * the two and stated a time map; a search-found pair has no measured
     * offset on desktop yet, so it swaps at the same timestamp (the phone
     * measures the offset from the audio heads — not ported here).
     */
    private fun mappedPositionMs(from: Song, to: Song, positionMs: Long): Long {
        val map = YtMusicRepository.versionTimeMap(from.videoId, to.videoId)
            ?: YtMusicRepository.versionTimeMap(to.videoId, from.videoId)?.inverted()
        val mapped = map?.map(positionMs) ?: positionMs
        val limit = to.durationMillis().takeIf { it > 0L }
        return if (limit != null) {
            mapped.coerceIn(0L, (limit - 1_000L).coerceAtLeast(0L))
        } else {
            mapped.coerceAtLeast(0L)
        }
    }

    fun convertCurrentToVideo() {
        val current = player.state.value.currentTrack ?: return
        if (_convertInProgress.value) return
        if (current.isVideo) {
            player.setVideoMode(true)
            setShowNowPlaying(true)
            return
        }
        if (current.localPath != null || current.videoId.isBlank()) {
            showToast("No video version for this track")
            return
        }
        if (!com.music.wavr.desktop.player.DesktopPlayerHost.musicVideoSupported) {
            // Honest instead of swapping to a video track whose picture can
            // never render here (the thumbnail-only Windows build): the
            // audio keeps playing and the listener is told why.
            showToast("Video picture unavailable on this build (libmpv not found)")
            return
        }
        // Open the player on the tap, not after the resolve: with the
        // prefetch warm the swap below is near-instant, and even on a cold
        // resolve the listener sees "Finding video…" in the player instead
        // of tapping a button that appears to do nothing.
        setShowNowPlaying(true)
        _convertInProgress.value = true
        scope.launch {
            try {
                val video = runCatching { YtMusicRepository.resolveVideo(current, forceRetry = true) }.getOrNull()
                if (player.state.value.currentTrack?.videoId != current.videoId) return@launch
                if (video == null || video.videoId == current.videoId) {
                    // Honest, and not permanent: a failed search is not
                    // remembered as "no video" (see resolveVideo), so the
                    // button stays live for another try.
                    showToast("No video version found for this track")
                    return@launch
                }
                convertedAudioRow = current
                convertedVideoRow = video
                val target = versionTarget(video.copy(isVideo = true), current)
                val position = mappedPositionMs(current, target, player.state.value.positionMs)
                swapHistorySkip += target.videoId
                player.swapCurrentTrackVersion(target, position, videoMode = true)
                seedLyricsAcrossSwitch(current, target)
                setShowNowPlaying(true)
            } finally {
                _convertInProgress.value = false
            }
        }
    }

    fun convertCurrentToAudio() {
        val current = player.state.value.currentTrack ?: return
        if (_convertInProgress.value) return
        if (!current.isVideo) {
            player.setVideoMode(false)
            return
        }
        _convertInProgress.value = true
        scope.launch {
            try {
                val remembered = convertedAudioRow
                    ?.takeIf { convertedVideoRow?.videoId == current.videoId }
                val audio = remembered
                    ?: runCatching { YtMusicRepository.resolveAudio(current) }.getOrNull()
                if (player.state.value.currentTrack?.videoId != current.videoId) return@launch
                if (audio == null || audio.videoId == current.videoId) {
                    showToast("No audio version found for this track")
                    return@launch
                }
                convertedVideoRow = current
                convertedAudioRow = audio
                YtMusicRepository.rememberVideoVersion(audio.videoId, current)
                val target = versionTarget(
                    audio.copy(isVideo = false, isVideoOrigin = true),
                    current,
                )
                val position = mappedPositionMs(current, target, player.state.value.positionMs)
                swapHistorySkip += target.videoId
                player.swapCurrentTrackVersion(target, position, videoMode = false)
                seedLyricsAcrossSwitch(current, target)
            } finally {
                _convertInProgress.value = false
            }
        }
    }

    fun showToast(message: String) {
        _ui.update { it.copy(toastMessage = message) }
    }

    fun clearToast() {
        _ui.update { it.copy(toastMessage = null) }
    }

    private fun recordHistory(song: Song) {
        // A convert swap restarts the same recording in its other cut;
        // that is not a new play and must not duplicate the history row.
        if (swapHistorySkip.remove(song.videoId)) return
        _ui.update { s ->
            val updated = (listOf(song) + s.history.filterNot { it.videoId == song.videoId }).take(50)
            s.copy(history = updated)
        }
        persist()
    }

    private fun updateSettings(transform: (DesktopSettings) -> DesktopSettings) {
        _ui.update { it.copy(settings = transform(it.settings)) }
        persist()
    }

    private fun persist() {
        val s = _ui.value
        store.save(
            PersistedLibrary(
                settings = s.settings,
                savedAlbums = s.savedAlbums,
                savedPlaylists = s.savedPlaylists,
                likedSongs = s.likedSongs.map(StoredSong::from),
                history = s.history.map(StoredSong::from),
            ),
        )
    }

    override fun close() {
        lyricsJob?.cancel()
        searchJob?.cancel()
        suggestJob?.cancel()
        detailJob?.cancel()
        spotifyJob?.cancel()
        player.close()
        scope.cancel()
    }
}
