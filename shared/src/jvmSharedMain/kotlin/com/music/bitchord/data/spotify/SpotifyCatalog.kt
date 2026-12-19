package com.music.bitchord.data.spotify

import com.music.bitchord.data.DebugLog as Log
import com.music.bitchord.data.Http
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** Page-id prefixes for Spotify collections opened as ordinary detail pages. */
const val SPOTIFY_ALBUM_PREFIX = "spotify:album:"
const val SPOTIFY_ARTIST_PREFIX = "spotify:artist:"
const val SPOTIFY_CATEGORY_PREFIX = "spotify:category:"

data class SpotifyAlbum(
    val id: String,
    val name: String,
    val artist: String,
    val imageUrl: String?,
)

data class SpotifyArtist(
    val id: String,
    val name: String,
    val imageUrl: String?,
)

data class SpotifyCategory(
    val id: String,
    val name: String,
    val imageUrl: String?,
)

data class SpotifySearchResults(
    val tracks: List<SpotifyTrack>,
    val albums: List<SpotifyAlbum>,
    val artists: List<SpotifyArtist>,
    val playlists: List<SpotifyPlaylist>,
)

data class SpotifyAccount(
    val id: String,
    val name: String?,
    val imageUrl: String?,
)

/**
 * Spotify as wavr's primary catalogue.
 *
 * 1.11.47: search/home/explore go through the web player's Pathfinder
 * GraphQL (`api-partner.spotify.com/pathfinder/v2/query`, the same endpoint
 * and bearer [SpotifyLibrary] uses for libraryV3, which is proven on
 * device) instead of `api.spotify.com/v1` REST, which answered empty on
 * device and whose browse endpoints Spotify has deprecated/removed.
 * REST remains only as a logged fallback for the few reads Pathfinder has
 * no verified operation for (top tracks / recently played when the home
 * feed carries no such section) and for playlist create/remove.
 *
 * Persisted-query hashes rotate with web-player builds. Known hashes are
 * tried first; on failure the current hashes are extracted at runtime
 * from the open.spotify.com JS bundles and cached in memory, then the
 * call is retried once. Every call logs its operation/endpoint, HTTP
 * code on failure and result count, so a dead shelf is never silent.
 *
 * Responses are parsed by a defensive recursive walk keyed on
 * `uri`/`__typename`, not on exact response paths, so shape drift in a
 * section/wrapper does not empty the results.
 *
 * Idea credited to Spotishit (obeliskbots, AGPL-3.0) — reimplemented
 * here, no Spotishit code copied.
 */
object SpotifyCatalog {
    private const val TAG = "SpotifyCatalog"
    private const val API = "https://api.spotify.com/v1"
    private const val WEB_PLAYER = "https://open.spotify.com/"
    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/122.0.0.0 Safari/537.36"
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val mediaType = "application/json; charset=utf-8".toMediaType()

    /**
     * Last verified persisted-query hashes (web player 1.3.6.x, late
     * 2026). Only a starting point: [gql] refreshes them from the live
     * bundle when one stops working.
     */
    private val knownHashes = mapOf(
        "searchDesktop" to "eef7cc54888d91bdd6802623477873caa3948ae173a0c34fd86827b267e94c03",
        "searchTracks" to "b02683192a98dde7966b5e6655a79eeb62713eab703eda9902c932818dd52751",
        "searchAlbums" to "202cb3305e31e5a0767ba7925f28bd728cf8f8b0217e6da43909056071cd70e9",
        "searchArtists" to "7bf95d754fdbe32c8b161fbbe54d1ae50974900df4dce4c8f1afcbcad153224d",
        "searchPlaylists" to "d520014e748f9ea44f7707d8df1819867ac1205e8b7f3e28f22fe5fc858921b1",
        "home" to "5fb7da7a03ee2776c0670856609cb85a189a3cecc36cc160b91cde79063b9cf1",
        "browseAll" to "dbd8b55e09a58afc52eab438bc228ba28fd72ac2f2148c6c26354980e4579001",
        // browsePage has no verified hash yet; it is extracted at runtime
        // from the bundle, and categoryPlaylists falls back to
        // browseSection/REST when extraction finds nothing.
        "getAlbum" to "11c9cad9cb24c4f9e25ef9456f68621cfd6006a90f679e729c1d2f2fd70dfe16",
        "queryArtistOverview" to "9f8134ef565e78621f1e1793555bd6633c5ac144ae0f89604ed3ae3f80b3c8e6",
        "profileAttributes" to "08ffb4730af3746e04a8301396f20875dbbce10c75243803091a9274eacc8ac0",
        "isCurated" to "e4ed1f91a2cc5415befedb85acf8671dc1a4bf3ca1a5b945a6386101a22e28a6",
        "addToLibrary" to "896ebcb47815681340860d121cb5d494e157e2a78d3950385cd54e0393c67148",
        "removeFromLibrary" to "896ebcb47815681340860d121cb5d494e157e2a78d3950385cd54e0393c67148",
        "addToPlaylist" to "b907ad6b088d5bf7680fa81198996d58398c2d55dfcdf59fcc959e0be98a418a",
    )

    /** Hashes extracted from the live web-player bundle this session. */
    private val extractedHashes = ConcurrentHashMap<String, String>()
    private val hashRefreshMutex = Mutex()

    @Volatile
    private var lastHashRefreshAt = 0L

    /** Stable per-process id sent as the home feed's `sp_t`. */
    private val spT: String = UUID.randomUUID().toString()

    private val homeMutex = Mutex()

    @Volatile
    private var homeCache: Pair<Long, JsonObject>? = null

    /** True once a Spotify session cookie is stored and tokens can be minted. */
    suspend fun connected(): Boolean = SpotifyLibrary.auth?.tokens() != null

    suspend fun account(): SpotifyAccount = withContext(Dispatchers.IO) {
        runCatching {
            val root = gql("profileAttributes", buildJsonObject {})
            val profile = root.obj("data")?.obj("me")?.obj("profile")
                ?: throw IllegalStateException("profileAttributes: no me.profile")
            SpotifyAccount(
                id = profile.str("username")
                    ?: profile.str("uri")?.substringAfterLast(":").orEmpty(),
                name = profile.str("name"),
                imageUrl = profile.imageUrl(),
            ).also { Log.d(TAG, "account via profileAttributes id=${it.id} name=${it.name}") }
        }.getOrElse { failure ->
            Log.w(TAG, "account profileAttributes failed (${failure.message}); REST /me fallback")
            val root = get("$API/me")
            SpotifyAccount(
                id = root.str("id").orEmpty(),
                name = root.str("display_name"),
                imageUrl = root.arr("images")?.firstImageUrl(),
            ).also { Log.d(TAG, "account via REST /me id=${it.id}") }
        }
    }

    suspend fun search(query: String, limit: Int = 20): SpotifySearchResults =
        withContext(Dispatchers.IO) {
            val capped = limit.coerceIn(1, 50)
            val variables = buildJsonObject {
                put("searchTerm", query)
                put("offset", 0)
                put("limit", capped)
                put("numberOfTopResults", 5)
                put("includeAudiobooks", true)
                put("includeAuthors", true)
                put("includePreReleases", true)
                put("includeAlbumPreReleases", false)
                put("includeEpisodeContentRatingsV2", true)
            }
            val primary = runCatching { collect(gql("searchDesktop", variables)).results(capped) }
                .onFailure { Log.w(TAG, "searchDesktop failed (${it.message}); tab-search fallback") }
                .getOrNull()
            if (primary != null && primary.total() > 0) {
                Log.d(
                    TAG,
                    "search '$query' via searchDesktop tracks=${primary.tracks.size} " +
                        "albums=${primary.albums.size} artists=${primary.artists.size} " +
                        "playlists=${primary.playlists.size}",
                )
                return@withContext primary
            }
            // searchDesktop empty/failed is exactly the 1.11.46 symptom;
            // the per-tab operations have verified variables, so ask them
            // before believing the catalogue is empty.
            val bag = Bag()
            for (operation in listOf("searchTracks", "searchAlbums", "searchArtists", "searchPlaylists")) {
                runCatching { walk(gql(operation, variables), bag) }
                    .onFailure { Log.w(TAG, "$operation fallback failed: ${it.message}") }
            }
            val fallback = bag.results(capped)
            Log.d(
                TAG,
                "search '$query' via tab ops tracks=${fallback.tracks.size} " +
                    "albums=${fallback.albums.size} artists=${fallback.artists.size} " +
                    "playlists=${fallback.playlists.size} (searchDesktop total=${primary?.total()})",
            )
            if (fallback.total() > 0) fallback else primary ?: fallback
        }

    suspend fun topTracks(limit: Int = 20): List<SpotifyTrack> = withContext(Dispatchers.IO) {
        val fromHome = runCatching {
            homeSections()
                .filter { it.title.containsAny("top", "favourite", "favorite") }
                .flatMap { collect(it.items).tracks.values }
                .distinctBy { it.id }
        }.onFailure { Log.w(TAG, "topTracks home read failed: ${it.message}") }
            .getOrDefault(emptyList())
        if (fromHome.isNotEmpty()) {
            Log.d(TAG, "topTracks via home sections count=${fromHome.size}")
            return@withContext fromHome.take(limit.coerceIn(1, 50))
        }
        val tracks = get("$API/me/top/tracks?limit=${limit.coerceIn(1, 50)}&time_range=short_term")
            .let { collect(it).tracks.values.toList() }
        Log.d(TAG, "topTracks via REST count=${tracks.size}")
        tracks
    }

    suspend fun recentlyPlayed(limit: Int = 20): List<SpotifyTrack> =
        withContext(Dispatchers.IO) {
            val fromHome = runCatching {
                homeSections()
                    .filter { it.title.containsAny("recent", "recents") }
                    .flatMap { collect(it.items).tracks.values }
                    .distinctBy { it.id }
            }.onFailure { Log.w(TAG, "recentlyPlayed home read failed: ${it.message}") }
                .getOrDefault(emptyList())
            if (fromHome.isNotEmpty()) {
                Log.d(TAG, "recentlyPlayed via home sections count=${fromHome.size}")
                return@withContext fromHome.take(limit.coerceIn(1, 50))
            }
            val items = get("$API/me/player/recently-played?limit=${limit.coerceIn(1, 50)}")
                .arr("items").orEmpty()
            // The same track played twice is one card, not two.
            val tracks = items.mapNotNull { element ->
                element.jsonObject.obj("track")?.let { collect(it).tracks.values.firstOrNull() }
            }.distinctBy { it.id }
            Log.d(TAG, "recentlyPlayed via REST count=${tracks.size}")
            tracks
        }

    /** New releases (albums) for Home, from the Pathfinder home feed. */
    suspend fun newReleases(limit: Int = 20): List<SpotifyAlbum> =
        withContext(Dispatchers.IO) {
            val sections = homeSections()
            val titled = sections
                .filter { it.title.containsAny("new release", "what's new", "whats new", "new music") }
                .flatMap { collect(it.items).albums.values }
                .distinctBy { it.id }
            val albums = titled.ifEmpty {
                sections.flatMap { collect(it.items).albums.values }.distinctBy { it.id }
            }
            Log.d(TAG, "newReleases via home count=${albums.size} titled=${titled.size}")
            albums.take(limit.coerceIn(1, 50))
        }

    /** Trending/featured playlists for Home, from the Pathfinder home feed. */
    suspend fun featuredPlaylists(limit: Int = 20): List<SpotifyPlaylist> =
        withContext(Dispatchers.IO) {
            val sections = homeSections()
            fun List<SpotifyPlaylist>.usable() =
                filterNot { it.name.equals("Liked Songs", ignoreCase = true) }
            val titled = sections
                .filter {
                    it.title.containsAny(
                        "chart", "trending", "featured", "made for you", "popular",
                    )
                }
                .flatMap { collect(it.items).playlists.values }
                .distinctBy { it.id }
                .usable()
            val playlists = titled.ifEmpty {
                sections.flatMap { collect(it.items).playlists.values }
                    .distinctBy { it.id }
                    .usable()
            }
            Log.d(TAG, "featuredPlaylists via home count=${playlists.size} titled=${titled.size}")
            playlists.take(limit.coerceIn(1, 50))
        }

    /** Explore categories (Music, Mood, Workout, ...) from browseAll. */
    suspend fun categories(limit: Int = 50): List<SpotifyCategory> =
        withContext(Dispatchers.IO) {
            val variables = buildJsonObject {
                putJsonObject("pagePagination") {
                    put("offset", 0)
                    put("limit", 10)
                }
                putJsonObject("sectionPagination") {
                    put("offset", 0)
                    put("limit", 99)
                }
                put("browseEndUserIntegration", "INTEGRATION_WEB_PLAYER")
            }
            val fromBrowse = runCatching { collect(gql("browseAll", variables)).categories.values.toList() }
                .onFailure { Log.w(TAG, "categories browseAll failed (${it.message}); REST fallback") }
                .getOrDefault(emptyList())
            if (fromBrowse.isNotEmpty()) {
                Log.d(TAG, "categories via browseAll count=${fromBrowse.size}")
                return@withContext fromBrowse.take(limit.coerceIn(1, 50))
            }
            val root = get("$API/browse/categories?limit=${limit.coerceIn(1, 50)}")
            val categories = root.obj("categories")?.arr("items").orEmpty()
                .mapNotNull { element ->
                    val item = element.jsonObject
                    val id = item.str("id") ?: return@mapNotNull null
                    val name = item.str("name")?.takeIf { it.isNotBlank() }
                        ?: return@mapNotNull null
                    SpotifyCategory(id, name, item.arr("icons")?.firstImageUrl())
                }
            Log.d(TAG, "categories via REST count=${categories.size}")
            categories
        }

    /**
     * Playlists inside one Explore category. [categoryId] is either a
     * browse page id (`page:<id>` / `genre:<id>`, as [categories] stores
     * it) or a legacy REST category slug.
     */
    suspend fun categoryPlaylists(categoryId: String, limit: Int = 30): List<SpotifyPlaylist> =
        withContext(Dispatchers.IO) {
            val capped = limit.coerceIn(1, 50)
            val uri = when {
                categoryId.startsWith("spotify:") -> categoryId
                categoryId.contains(":") -> "spotify:$categoryId"
                else -> "spotify:page:$categoryId"
            }
            val pageVariables = buildJsonObject {
                putJsonObject("pagePagination") {
                    put("offset", 0)
                    put("limit", 10)
                }
                putJsonObject("sectionPagination") {
                    put("offset", 0)
                    put("limit", capped)
                }
                put("uri", uri)
                put("browseEndUserIntegration", "INTEGRATION_WEB_PLAYER")
                put("includeEpisodeContentRatingsV2", true)
            }
            val fromPage = runCatching { collect(gql("browsePage", pageVariables)).playlists.values.toList() }
                .onFailure { Log.w(TAG, "categoryPlaylists browsePage $uri failed: ${it.message}") }
                .getOrDefault(emptyList())
            if (fromPage.isNotEmpty()) {
                Log.d(TAG, "categoryPlaylists $uri via browsePage count=${fromPage.size}")
                return@withContext fromPage.take(capped)
            }
            val sectionVariables = buildJsonObject {
                put("uri", uri.replace("spotify:page:", "spotify:section:"))
                put("offset", 0)
                put("limit", capped)
                put("includeEpisodeContentRatingsV2", true)
            }
            val fromSection = runCatching {
                collect(gql("browseSection", sectionVariables)).playlists.values.toList()
            }.onFailure { Log.w(TAG, "categoryPlaylists browseSection $uri failed: ${it.message}") }
                .getOrDefault(emptyList())
            if (fromSection.isNotEmpty()) {
                Log.d(TAG, "categoryPlaylists $uri via browseSection count=${fromSection.size}")
                return@withContext fromSection.take(capped)
            }
            // Legacy REST category slug; throws with HTTP code when refused.
            val playlists = collect(
                get("$API/browse/categories/$categoryId/playlists?limit=$capped"),
            ).playlists.values.toList()
            Log.d(TAG, "categoryPlaylists $categoryId via REST count=${playlists.size}")
            playlists
        }

    suspend fun savedAlbums(limit: Int = 30): List<SpotifyAlbum> =
        withContext(Dispatchers.IO) {
            val capped = limit.coerceIn(1, 50)
            val fromLibrary = runCatching {
                collect(SpotifyLibrary.libraryItems("Albums", capped)).albums.values.toList()
            }.onFailure { Log.w(TAG, "savedAlbums libraryV3 failed (${it.message}); REST fallback") }
                .getOrDefault(emptyList())
            if (fromLibrary.isNotEmpty()) {
                Log.d(TAG, "savedAlbums via libraryV3 count=${fromLibrary.size}")
                return@withContext fromLibrary.take(capped)
            }
            val albums = get("$API/me/albums?limit=$capped")
                .arr("items").orEmpty()
                .mapNotNull { element ->
                    element.jsonObject.obj("album")
                        ?.let { collect(it).albums.values.firstOrNull() }
                }
            Log.d(TAG, "savedAlbums via REST count=${albums.size}")
            albums
        }

    suspend fun followedArtists(limit: Int = 30): List<SpotifyArtist> =
        withContext(Dispatchers.IO) {
            val capped = limit.coerceIn(1, 50)
            val fromLibrary = runCatching {
                collect(SpotifyLibrary.libraryItems("Artists", capped)).artists.values.toList()
            }.onFailure { Log.w(TAG, "followedArtists libraryV3 failed (${it.message}); REST fallback") }
                .getOrDefault(emptyList())
            if (fromLibrary.isNotEmpty()) {
                Log.d(TAG, "followedArtists via libraryV3 count=${fromLibrary.size}")
                return@withContext fromLibrary.take(capped)
            }
            val artists = get("$API/me/following?type=artist&limit=$capped")
                .obj("artists")?.arr("items").orEmpty()
                .mapNotNull { collect(it).artists.values.firstOrNull() }
            Log.d(TAG, "followedArtists via REST count=${artists.size}")
            artists
        }

    /** Every track of an album; album tracks carry no cover of their own. */
    suspend fun albumTracks(
        albumId: String,
        albumName: String? = null,
        imageUrl: String? = null,
    ): List<SpotifyTrack> = withContext(Dispatchers.IO) {
        val collected = mutableListOf<SpotifyTrack>()
        var offset = 0
        var pathfinderFailed = false
        while (true) {
            val variables = buildJsonObject {
                put("uri", "spotify:album:$albumId")
                put("locale", "")
                put("offset", offset)
                put("limit", 50)
            }
            val page = runCatching { collect(gql("getAlbum", variables)).tracks.values.toList() }
                .onFailure {
                    Log.w(TAG, "albumTracks getAlbum $albumId offset=$offset failed: ${it.message}")
                    pathfinderFailed = true
                }
                .getOrDefault(emptyList())
            if (pathfinderFailed) break
            // The album node itself is not a track; only its track list
            // walks into the bag, in response order.
            val fresh = page.filterNot { track -> collected.any { it.id == track.id } }
            collected += fresh
            if (page.size < 50 || fresh.isEmpty()) break
            offset += page.size
        }
        if (collected.isNotEmpty()) {
            Log.d(TAG, "albumTracks $albumId via getAlbum count=${collected.size}")
            return@withContext collected.map {
                it.copy(album = it.album ?: albumName, imageUrl = it.imageUrl ?: imageUrl)
            }
        }
        val rest = mutableListOf<SpotifyTrack>()
        var next: String? = "$API/albums/$albumId/tracks?limit=50"
        while (next != null) {
            val root = get(next)
            rest += root.arr("items").orEmpty().mapNotNull { element ->
                collect(element).tracks.values.firstOrNull()
                    ?.copy(album = albumName, imageUrl = imageUrl)
            }
            next = root.str("next")
        }
        Log.d(TAG, "albumTracks $albumId via REST count=${rest.size}")
        rest
    }

    suspend fun artistTopTracks(artistId: String): List<SpotifyTrack> =
        withContext(Dispatchers.IO) {
            val variables = buildJsonObject {
                put("uri", "spotify:artist:$artistId")
                put("locale", "")
                put("preReleaseV2", true)
                put("includePrerelease", true)
            }
            val fromOverview = runCatching {
                // Prefer the discography.topTracks subtree when present so
                // pinned/related tracks elsewhere on the page stay out.
                val root = gql("queryArtistOverview", variables)
                val topTracks = findObject(root) { it.obj("topTracks")?.arr("items") != null }
                    ?.obj("topTracks")
                collect(topTracks ?: root).tracks.values.toList()
            }.onFailure {
                Log.w(TAG, "artistTopTracks queryArtistOverview $artistId failed (${it.message}); REST fallback")
            }.getOrDefault(emptyList())
            if (fromOverview.isNotEmpty()) {
                Log.d(TAG, "artistTopTracks $artistId via queryArtistOverview count=${fromOverview.size}")
                return@withContext fromOverview.take(10)
            }
            val tracks = collect(get("$API/artists/$artistId/top-tracks?market=from_token"))
                .tracks.values.toList()
            Log.d(TAG, "artistTopTracks $artistId via REST count=${tracks.size}")
            tracks
        }

    suspend fun isLiked(trackId: String): Boolean = withContext(Dispatchers.IO) {
        val variables = buildJsonObject {
            putJsonArray("uris") { add("spotify:track:$trackId") }
        }
        runCatching {
            val root = gql("isCurated", variables)
            val lookup = root.obj("data")?.arr("lookup")?.firstOrNull()?.jsonObject
            lookup?.obj("data")?.bool("isCurated")
                ?: throw IllegalStateException("isCurated: no lookup data")
        }.onFailure { Log.w(TAG, "isLiked isCurated $trackId failed (${it.message}); REST fallback") }
            .getOrElse {
                val root = get("$API/me/tracks/contains?ids=$trackId")
                root.toString().contains("true")
            }
            .also { Log.d(TAG, "isLiked $trackId=$it") }
    }

    /** Like/unlike on Spotify itself (Liked Songs), not on YouTube Music. */
    suspend fun setLiked(trackId: String, liked: Boolean) {
        libraryWrite("spotify:track:$trackId", liked, "setLiked") {
            execute(
                Request.Builder()
                    .url("$API/me/tracks?ids=$trackId")
                    .apply {
                        if (liked) put("".toRequestBody(mediaType))
                        else delete("".toRequestBody(mediaType))
                    },
            )
        }
    }

    suspend fun addToPlaylist(playlistId: String, trackIds: List<String>) {
        if (trackIds.isEmpty()) return
        withContext(Dispatchers.IO) {
            val variables = buildJsonObject {
                put("playlistUri", "spotify:playlist:$playlistId")
                putJsonArray("playlistItemUris") {
                    trackIds.forEach { add("spotify:track:$it") }
                }
                putJsonObject("newPosition") {
                    put("moveType", "BOTTOM_OF_PLAYLIST")
                    put("fromUid", null as String?)
                }
                put("interactionId", UUID.randomUUID().toString())
            }
            runCatching { gql("addToPlaylist", variables) }
                .onSuccess {
                    Log.d(TAG, "addToPlaylist $playlistId tracks=${trackIds.size} via pathfinder")
                }
                .onFailure { failure ->
                    Log.w(TAG, "addToPlaylist pathfinder failed (${failure.message}); REST fallback")
                    val body = buildJsonObject {
                        putJsonArray("uris") { trackIds.forEach { add("spotify:track:$it") } }
                    }
                    execute(
                        Request.Builder()
                            .url("$API/playlists/$playlistId/tracks")
                            .post(body.toString().toRequestBody(mediaType)),
                    )
                    Log.d(TAG, "addToPlaylist $playlistId tracks=${trackIds.size} via REST")
                }
        }
    }

    suspend fun removeFromPlaylist(playlistId: String, trackId: String) {
        withContext(Dispatchers.IO) {
            // No verified Pathfinder remove operation (applyCurations needs
            // the per-account Liked Songs playlist id); REST, logged.
            val body = buildJsonObject {
                putJsonArray("tracks") {
                    add(buildJsonObject { put("uri", "spotify:track:$trackId") })
                }
            }
            execute(
                Request.Builder()
                    .url("$API/playlists/$playlistId/tracks")
                    .delete(body.toString().toRequestBody(mediaType)),
            )
            Log.d(TAG, "removeFromPlaylist $playlistId track=$trackId via REST")
        }
    }

    /** Creates a private playlist on the Spotify account; returns its id. */
    suspend fun createPlaylist(name: String): String = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("name", name)
            put("public", false)
        }
        val root = execute(
            Request.Builder()
                .url("$API/me/playlists")
                .post(body.toString().toRequestBody(mediaType)),
        )
        val id = root.str("id")
            ?: throw IllegalStateException("Spotify playlist create returned no id")
        Log.d(TAG, "createPlaylist '$name' via REST id=$id")
        id
    }

    suspend fun setAlbumSaved(albumId: String, saved: Boolean) {
        libraryWrite("spotify:album:$albumId", saved, "setAlbumSaved") {
            execute(
                Request.Builder()
                    .url("$API/me/albums?ids=$albumId")
                    .apply {
                        if (saved) put("".toRequestBody(mediaType))
                        else delete("".toRequestBody(mediaType))
                    },
            )
        }
    }

    suspend fun setArtistFollowed(artistId: String, followed: Boolean) {
        libraryWrite("spotify:artist:$artistId", followed, "setArtistFollowed") {
            execute(
                Request.Builder()
                    .url("$API/me/following?type=artist&ids=$artistId")
                    .apply {
                        if (followed) put("".toRequestBody(mediaType))
                        else delete("".toRequestBody(mediaType))
                    },
            )
        }
    }

    /**
     * addToLibrary/removeFromLibrary — the web player's own like/save/
     * follow mutations — with the REST call as logged fallback. Throws
     * with the REST HTTP code when both refuse.
     */
    private suspend fun libraryWrite(
        uri: String,
        add: Boolean,
        label: String,
        restFallback: suspend () -> Unit,
    ) {
        withContext(Dispatchers.IO) {
            val operation = if (add) "addToLibrary" else "removeFromLibrary"
            val variables = buildJsonObject {
                putJsonArray("libraryItemUris") { add(uri) }
                if (add) put("interactionId", UUID.randomUUID().toString())
            }
            runCatching { gql(operation, variables) }
                .onSuccess { Log.d(TAG, "$label $uri add=$add via $operation") }
                .onFailure { failure ->
                    Log.w(TAG, "$label $operation failed (${failure.message}); REST fallback")
                    restFallback()
                    Log.d(TAG, "$label $uri add=$add via REST")
                }
        }
    }

    // ---- Pathfinder transport + persisted-query hash self-healing ----

    /**
     * One Pathfinder operation. Tries the extracted/cached hash, then the
     * known hash; on failure refreshes hashes from the live web-player
     * bundle (at most once per ten minutes) and retries once with a
     * different hash when extraction found one.
     */
    private suspend fun gql(operation: String, variables: JsonObject): JsonObject {
        val firstHash = extractedHashes[operation] ?: knownHashes[operation]
        var firstFailure: Exception? = null
        if (firstHash != null) {
            try {
                return SpotifyLibrary.pathfinder(operation, firstHash, variables)
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                firstFailure = failure
                Log.w(
                    TAG,
                    "pathfinder $operation hash=${firstHash.take(8)} failed: ${failure.message}",
                )
            }
        }
        val refreshed = refreshHashes()
        val retryHash = refreshed[operation] ?: extractedHashes[operation]
        if (retryHash != null && retryHash != firstHash) {
            Log.d(TAG, "pathfinder $operation retrying with bundle hash=${retryHash.take(8)}")
            try {
                return SpotifyLibrary.pathfinder(operation, retryHash, variables)
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                // A mis-extracted hash must not poison the session cache.
                extractedHashes.remove(operation, retryHash)
                Log.w(TAG, "pathfinder $operation bundle-hash retry failed: ${failure.message}")
                throw failure
            }
        }
        throw firstFailure
            ?: IllegalStateException("Spotify $operation: no persisted-query hash known or extracted")
    }

    /**
     * Extracts operation -> sha256Hash from the web player's JS bundles:
     * fetch the homepage, take its script URLs, follow chunk filenames
     * named inside those bundles (search/home/browse live in route
     * chunks), and regex the Relay artifact patterns
     * (`params:{id:"<hash>",...,name:"<operation>",operationKind:...}`
     * and `sha256Hash` forms). Cached in memory; failures are logged and
     * leave the known hashes in charge.
     */
    private suspend fun refreshHashes(): Map<String, String> = hashRefreshMutex.withLock {
        val now = System.currentTimeMillis()
        if (lastHashRefreshAt != 0L && now - lastHashRefreshAt < 10 * 60 * 1000L) {
            return@withLock extractedHashes.toMap()
        }
        lastHashRefreshAt = now
        val wanted = knownHashes.keys + setOf("browsePage", "browseSection")
        runCatching {
            val homepage = fetchText(WEB_PLAYER)
                ?: throw IllegalStateException("homepage fetch failed")
            val scriptUrls = Regex("(?:src|href)\\s*=\\s*\"([^\"]+\\.js[^\"]*)\"")
                .findAll(homepage)
                .map { it.groupValues[1] }
                .map { if (it.startsWith("http")) it else WEB_PLAYER.trimEnd('/') + "/" + it.trimStart('/') }
                .distinct()
                .toMutableList()
            Log.d(TAG, "hash refresh: homepage ${homepage.length} chars, ${scriptUrls.size} scripts")
            val found = mutableMapOf<String, String>()
            val fetched = mutableSetOf<String>()
            var queue = scriptUrls.sortedBy { bundlePriority(it) }
            while (queue.isNotEmpty() && fetched.size < 14 && found.size < wanted.size) {
                val url = queue.first()
                queue = queue.drop(1)
                if (!fetched.add(url)) continue
                val bundle = fetchText(url) ?: continue
                extractHashes(bundle, wanted - found.keys, found)
                // Route chunks are named inside the main bundle, either as
                // full filenames or as a chunk-name -> hash map.
                val base = url.substringBeforeLast('/') + "/"
                val chunkNames = mutableSetOf<String>()
                Regex("""([A-Za-z0-9~._-]+\.[a-f0-9]{8,}\.js)""")
                    .findAll(bundle)
                    .forEach { chunkNames += it.groupValues[1] }
                Regex("\"([a-z0-9~_-]*(?:search|home|browse|genre|album|artist|library|profile)[a-z0-9~_-]*)\"\\s*:\\s*\"([a-f0-9]{8,})\"")
                    .findAll(bundle)
                    .forEach { chunkNames += "${it.groupValues[1]}.${it.groupValues[2]}.js" }
                val fresh = chunkNames
                    .map { base + it }
                    .filter { it !in fetched && it !in queue }
                    .sortedBy { bundlePriority(it) }
                queue = (fresh + queue).distinct()
            }
            extractedHashes.putAll(found)
            Log.d(
                TAG,
                "hash refresh: bundles=${fetched.size} extracted=${found.keys.sorted()} " +
                    "missing=${(wanted - found.keys).sorted()}",
            )
            found
        }.onFailure { Log.w(TAG, "hash refresh failed: ${it.message}") }
            .getOrDefault(emptyMap())
    }

    /** Lower is fetched sooner: route chunks that carry our operations first. */
    private fun bundlePriority(url: String): Int {
        val name = url.substringAfterLast('/').lowercase()
        return when {
            "search" in name -> 0
            "home" in name -> 1
            "browse" in name || "genre" in name -> 2
            "album" in name || "artist" in name -> 3
            "library" in name || "profile" in name -> 4
            name.startsWith("web-player") -> 5
            else -> 6
        }
    }

    private fun extractHashes(bundle: String, wanted: Set<String>, into: MutableMap<String, String>) {
        for (operation in wanted) {
            if (operation in into) continue
            if (!bundle.contains(operation)) continue
            val quoted = Regex.escape(operation)
            val patterns = listOf(
                // Relay artifact: params:{id:"<hash>",metadata:{},name:"<op>",operationKind:"query",text:null}
                Regex(
                    "\"?id\"?\\s*:\\s*\"([a-f0-9]{64})\"[^}]{0,400}?\"?name\"?\\s*:\\s*\"" +
                        quoted + "\"",
                ),
                Regex(
                    "\"?sha256Hash\"?\\s*:\\s*\"([a-f0-9]{64})\"[^}]{0,400}?\"?name\"?\\s*:\\s*\"" +
                        quoted + "\"",
                ),
                Regex(
                    "\"?name\"?\\s*:\\s*\"" + quoted +
                        "\"[^}]{0,400}?\"?sha256Hash\"?\\s*:\\s*\"([a-f0-9]{64})\"",
                ),
                Regex(
                    "\"?operationName\"?\\s*:\\s*\"" + quoted +
                        "\"[^}]{0,400}?\"?sha256Hash\"?\\s*:\\s*\"([a-f0-9]{64})\"",
                ),
            )
            val hash = patterns.firstNotNullOfOrNull { it.find(bundle)?.groupValues?.get(1) }
                ?: windowHash(bundle, operation)
            if (hash != null) into[operation] = hash
        }
    }

    /**
     * Last resort: a 64-hex string labelled id/sha256Hash near an
     * occurrence of the operation name. Only used when the exact Relay
     * patterns miss, and the retry still has to succeed against Spotify
     * before the hash is trusted for the session.
     */
    private fun windowHash(bundle: String, operation: String): String? {
        val needle = "\"$operation\""
        var index = bundle.indexOf(needle)
        while (index >= 0) {
            val from = maxOf(0, index - 1500)
            val window = bundle.substring(from, minOf(bundle.length, index + 1500))
            val match = Regex("\"?(?:id|sha256Hash)\"?\\s*:\\s*\"([a-f0-9]{64})\"").find(window)
            if (match != null) return match.groupValues[1]
            index = bundle.indexOf(needle, index + needle.length)
        }
        return null
    }

    private fun fetchText(url: String): String? {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "text/html,application/javascript,*/*")
            .get()
            .build()
        return runCatching {
            Http.client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                Log.d(TAG, "fetch $url HTTP ${response.code} bytes=${body.length}")
                if (response.isSuccessful && body.isNotBlank()) body else null
            }
        }.onFailure { Log.w(TAG, "fetch $url failed: ${it.message}") }
            .getOrNull()
    }

    // ---- Home feed ----

    private class HomeSection(val title: String, val items: JsonElement)

    /** The home feed, shared by the home shelves for a minute. */
    private suspend fun homeRoot(): JsonObject = homeMutex.withLock {
        val cached = homeCache
        if (cached != null && System.currentTimeMillis() - cached.first < 60_000L) {
            return@withLock cached.second
        }
        val variables = buildJsonObject {
            put("timeZone", TimeZone.getDefault().id)
            put("sp_t", spT)
            put("facet", "")
            put("sectionItemsLimit", 20)
            put("homeEndUserIntegration", "INTEGRATION_WEB_PLAYER")
            put("includeHomeChapterVideoCards", false)
            put("includeEpisodeContentRatingsV2", true)
        }
        val root = gql("home", variables)
        homeCache = System.currentTimeMillis() to root
        val sections = homeSectionsOf(root)
        Log.d(
            TAG,
            "home sections=${sections.size} titles=${sections.map { it.title }.take(12)}",
        )
        root
    }

    private suspend fun homeSections(): List<HomeSection> = homeSectionsOf(homeRoot())

    private fun homeSectionsOf(root: JsonObject): List<HomeSection> {
        val sections = mutableListOf<HomeSection>()
        fun visit(element: JsonElement, depth: Int) {
            if (depth > 30) return
            when (element) {
                is JsonObject -> {
                    val sectionItems = element.obj("sectionItems")
                    if (sectionItems != null) {
                        val title = element.obj("data")?.titleText()
                            ?: element.titleText()
                            ?: ""
                        sections += HomeSection(title, sectionItems)
                    }
                    element.values.forEach { visit(it, depth + 1) }
                }
                is JsonArray -> element.forEach { visit(it, depth + 1) }
                else -> Unit
            }
        }
        visit(root, 0)
        return sections
    }

    private fun JsonObject.titleText(): String? =
        obj("title")?.str("transformedLabel") ?: str("title")

    // ---- Defensive recursive parsing ----
    //
    // Entities are recognised by uri prefix / __typename wherever they
    // sit in the response (wrapper.data, item.item, sectionItems,
    // cardRepresentation, REST items...), so a moved or renamed level
    // does not empty a shelf. Subtrees that merely reference another
    // entity (a track's album/artists, a playlist's owner, a section's
    // header artist) are read directly by their parent's parser and are
    // not walked for collection, so they cannot pollute the lists.

    private class Bag {
        val tracks = linkedMapOf<String, SpotifyTrack>()
        val albums = linkedMapOf<String, SpotifyAlbum>()
        val artists = linkedMapOf<String, SpotifyArtist>()
        val playlists = linkedMapOf<String, SpotifyPlaylist>()
        val categories = linkedMapOf<String, SpotifyCategory>()

        fun results(limit: Int): SpotifySearchResults = SpotifySearchResults(
            tracks = tracks.values.take(limit),
            albums = albums.values.take(limit),
            artists = artists.values.take(limit),
            playlists = playlists.values.take(limit),
        )
    }

    private fun SpotifySearchResults.total(): Int =
        tracks.size + albums.size + artists.size + playlists.size

    private fun collect(element: JsonElement?): Bag = Bag().also { walk(element, it) }

    private fun walk(element: JsonElement?, bag: Bag, depth: Int = 0) {
        if (element == null || depth > 40) return
        when (element) {
            is JsonObject -> {
                classify(element, bag)
                val entity = isEntityNode(element)
                for ((key, value) in element) {
                    if (key == "headerEntity") continue
                    if (entity && key in REFERENCE_KEYS) continue
                    walk(value, bag, depth + 1)
                }
            }
            is JsonArray -> element.forEach { walk(it, bag, depth + 1) }
            else -> Unit
        }
    }

    private val REFERENCE_KEYS = setOf(
        "albumOfTrack", "artists", "ownerV2", "owner", "headerEntity",
        "extractedColors", "visualIdentity", "associationsV3",
    )


    /** True for a track/album/artist/playlist node or its wrapper. */
    private fun isEntityNode(node: JsonObject): Boolean {
        val uri = node.str("uri") ?: node.str("_uri") ?: node.obj("data")?.str("uri")
        if (uri != null && ENTITY_URI_PREFIXES.any { uri.startsWith(it) }) return true
        val typeName = node.str("__typename").orEmpty()
        return typeName in ENTITY_TYPENAMES || typeName.endsWith("ResponseWrapper")
    }

    private val ENTITY_URI_PREFIXES = listOf(
        "spotify:track:", "spotify:album:", "spotify:artist:", "spotify:playlist:",
    )
    private val ENTITY_TYPENAMES = setOf("Track", "Album", "Artist", "Playlist")

    private fun classify(node: JsonObject, bag: Bag) {
        val uri = node.str("uri") ?: node.str("_uri")
        val typeName = node.str("__typename").orEmpty()
        val data = node.obj("data")
        // Wrapper: {__typename:"TrackResponseWrapper", _uri:..., data:{...}}
        if (data != null && (typeName.endsWith("ResponseWrapper") || data.str("__typename") != null)) {
            classifyEntity(data, uri ?: data.str("uri") ?: data.str("_uri"), bag)
        }
        classifyEntity(node, uri, bag)
        // Browse category card: {uri:"spotify:page:...", content:{...cardRepresentation}}
        val isCardItem = node["content"] != null
        val isNamedGenre = uri?.startsWith("spotify:genre:") == true &&
            !node.str("name").isNullOrBlank()
        if (uri != null && (isCardItem || isNamedGenre) &&
            (uri.startsWith("spotify:page:") || uri.startsWith("spotify:genre:"))
        ) {
            val card = findObject(node) { it.obj("cardRepresentation") != null }
                ?.obj("cardRepresentation")
            val title = card?.titleText() ?: node.titleText() ?: node.str("name")
            if (!title.isNullOrBlank()) {
                val id = uri.removePrefix("spotify:")
                bag.categories.putIfAbsent(
                    id,
                    SpotifyCategory(id, title, card?.imageUrl() ?: node.imageUrl()),
                )
            }
        }
    }

    private fun classifyEntity(node: JsonObject, uri: String?, bag: Bag) {
        val typeName = node.str("__typename").orEmpty()
        val kind = when {
            uri?.startsWith("spotify:track:") == true || typeName == "Track" -> "track"
            uri?.startsWith("spotify:album:") == true || typeName == "Album" -> "album"
            uri?.startsWith("spotify:artist:") == true || typeName == "Artist" -> "artist"
            uri?.startsWith("spotify:playlist:") == true || typeName == "Playlist" -> "playlist"
            // REST objects carry type + id instead of a uri.
            node.str("type") in setOf("track", "album", "artist", "playlist") ->
                node.str("type")
            else -> null
        } ?: return
        val id = uri?.substringAfterLast(":")?.takeIf { it.isNotBlank() }
            ?: node.str("id")?.takeIf { it.isNotBlank() }
            ?: return
        when (kind) {
            "track" -> parseTrack(node, id)?.let { bag.tracks.putIfAbsent(id, it) }
            "album" -> parseAlbum(node, id)?.let { bag.albums.putIfAbsent(id, it) }
            "artist" -> parseArtist(node, id)?.let { bag.artists.putIfAbsent(id, it) }
            "playlist" -> parsePlaylist(node, id)?.let { bag.playlists.putIfAbsent(id, it) }
        }
    }

    private fun parseTrack(node: JsonObject, id: String): SpotifyTrack? {
        val title = node.str("name")?.takeIf { it.isNotBlank() } ?: return null
        val album = node.obj("albumOfTrack") ?: node.obj("album")
        return SpotifyTrack(
            id = id,
            title = title,
            artist = artistNames(node),
            album = album?.str("name"),
            durationMs = node.obj("duration")?.int("totalMilliseconds")
                ?: node.obj("trackDuration")?.int("totalMilliseconds")
                ?: node.int("duration_ms")
                ?: node.long("duration")?.toInt()
                ?: 0,
            imageUrl = album?.imageUrl() ?: node.imageUrl(),
        )
    }

    private fun parseAlbum(node: JsonObject, id: String): SpotifyAlbum? {
        val name = node.str("name")?.takeIf { it.isNotBlank() } ?: return null
        return SpotifyAlbum(
            id = id,
            name = name,
            artist = artistNames(node),
            imageUrl = node.imageUrl(),
        )
    }

    private fun parseArtist(node: JsonObject, id: String): SpotifyArtist? {
        val name = node.obj("profile")?.str("name")
            ?: node.str("name")?.takeIf { it.isNotBlank() }
            ?: return null
        return SpotifyArtist(id = id, name = name, imageUrl = node.imageUrl())
    }

    private fun parsePlaylist(node: JsonObject, id: String): SpotifyPlaylist? {
        val name = node.str("name")?.takeIf { it.isNotBlank() } ?: return null
        return SpotifyPlaylist(
            id = id,
            name = name,
            owner = node.obj("ownerV2")?.obj("data")?.str("name")
                ?: node.obj("owner")?.str("display_name")
                ?: node.obj("owner")?.str("name"),
            imageUrl = node.imageUrl(),
        )
    }

    /** Artist names from Pathfinder `artists.items[].profile.name` or REST `artists[].name`. */
    private fun artistNames(node: JsonObject): String {
        val artists = node["artists"]?.takeIf { it !is JsonNull } ?: return ""
        val items = runCatching { artists.jsonObject.arr("items") }.getOrNull()
            ?: runCatching { artists.jsonArray }.getOrNull()
            ?: return ""
        return items.mapNotNull { element ->
            val artist = runCatching { element.jsonObject }.getOrNull()
                ?: return@mapNotNull null
            artist.obj("profile")?.str("name") ?: artist.str("name")
        }.filter { it.isNotBlank() }.joinToString(", ")
    }

    /**
     * Widest image under any of the shapes Spotify uses: coverArt/
     * artwork/avatarImage `sources[]`, playlist `images.items[].sources[]`,
     * REST `images[]`/`icons[]`, or a plain avatar string.
     */
    private fun JsonObject.imageUrl(): String? {
        str("avatar")?.takeIf { it.startsWith("http") }?.let { return it }
        val candidates = mutableListOf<Pair<String, Int>>()
        fun addSources(sources: JsonArray?) {
            sources?.forEach { element ->
                val source = runCatching { element.jsonObject }.getOrNull()
                    ?: return@forEach
                val url = source.str("url") ?: return@forEach
                candidates += url to (source.int("width") ?: source.int("maxWidth") ?: 0)
            }
        }
        addSources(obj("coverArt")?.arr("sources"))
        addSources(obj("artwork")?.arr("sources"))
        addSources(obj("visuals")?.obj("avatarImage")?.arr("sources"))
        addSources(obj("avatarImage")?.arr("sources"))
        addSources(obj("image")?.arr("sources"))
        obj("images")?.arr("items")?.forEach { element ->
            addSources(runCatching { element.jsonObject }.getOrNull()?.arr("sources"))
        }
        arr("images")?.firstImageUrl()?.let { candidates += it to 0 }
        arr("icons")?.firstImageUrl()?.let { candidates += it to 0 }
        return candidates.maxByOrNull { it.second }?.first
    }

    private fun findObject(
        element: JsonElement?,
        depth: Int = 0,
        match: (JsonObject) -> Boolean,
    ): JsonObject? {
        if (element == null || depth > 30) return null
        return when (element) {
            is JsonObject -> {
                if (match(element)) element
                else element.values.firstNotNullOfOrNull { findObject(it, depth + 1, match) }
            }
            is JsonArray -> element.firstNotNullOfOrNull { findObject(it, depth + 1, match) }
            else -> null
        }
    }

    private fun String.containsAny(vararg needles: String): Boolean =
        needles.any { contains(it, ignoreCase = true) }

    // ---- REST (logged fallback / playlist create+remove only) ----

    private suspend fun headers(): Map<String, String> {
        val tokens = SpotifyLibrary.auth?.tokens()
            ?: throw IllegalStateException("Spotify sign-in expired")
        return buildMap {
            put("Authorization", "Bearer ${tokens.bearer}")
            put("Accept", "application/json")
            put("app-platform", "WebPlayer")
            put("Origin", "https://open.spotify.com")
            put("Referer", "https://open.spotify.com/")
            put("User-Agent", USER_AGENT)
            tokens.clientToken?.let { put("Client-Token", it) }
        }
    }

    private suspend fun get(url: String): JsonObject =
        execute(Request.Builder().url(url).get())

    private suspend fun execute(builder: Request.Builder): JsonObject {
        val request = builder
            .apply { headers().forEach { (name, value) -> header(name, value) } }
            .build()
        val endpoint = "${request.method} ${request.url.encodedPath}"
        val text = Http.client.newCall(request).execute().use { response ->
            val payload = response.body?.string().orEmpty()
            Log.d(TAG, "REST $endpoint HTTP ${response.code}")
            if (!response.isSuccessful) {
                val detail = payload.replace(Regex("\\s+"), " ").take(300)
                Log.w(TAG, "REST $endpoint failed HTTP ${response.code}: $detail")
                throw IllegalStateException(
                    if (response.code == 401) {
                        "Spotify sign-in expired (REST $endpoint HTTP 401)"
                    } else {
                        "Spotify REST $endpoint failed (HTTP ${response.code}): $detail"
                    },
                )
            }
            payload
        }
        if (text.isBlank()) return JsonObject(emptyMap())
        val element = json.parseToJsonElement(text)
        return runCatching { element.jsonObject }.getOrElse {
            // contains-checks answer a bare JSON array; wrap it for the caller.
            buildJsonObject { put("items", element) }
        }
    }

    private fun JsonArray.firstImageUrl(): String? =
        mapNotNull { element ->
            val obj = runCatching { element.jsonObject }.getOrNull() ?: return@mapNotNull null
            val url = obj.str("url") ?: return@mapNotNull null
            url to (obj.int("width") ?: 0)
        }.maxByOrNull { it.second }?.first

    private fun JsonObject.obj(key: String): JsonObject? =
        this[key]?.takeIf { it !is JsonNull }
            ?.let { runCatching { it.jsonObject }.getOrNull() }

    private fun JsonObject.arr(key: String): JsonArray? =
        this[key]?.takeIf { it !is JsonNull }
            ?.let { runCatching { it.jsonArray }.getOrNull() }

    private fun JsonObject.str(key: String): String? =
        this[key]?.takeIf { it !is JsonNull }
            ?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }

    private fun JsonObject.int(key: String): Int? =
        this[key]?.takeIf { it !is JsonNull }
            ?.let { runCatching { it.jsonPrimitive.intOrNull }.getOrNull() }

    private fun JsonObject.long(key: String): Long? =
        this[key]?.takeIf { it !is JsonNull }
            ?.let { runCatching { it.jsonPrimitive.longOrNull }.getOrNull() }

    private fun JsonObject.bool(key: String): Boolean? =
        this[key]?.takeIf { it !is JsonNull }
            ?.let { runCatching { it.jsonPrimitive.booleanOrNull }.getOrNull() }
}
