package com.music.wavr.data.spotify

import com.music.wavr.data.DebugLog as Log
import com.music.wavr.data.model.HomeShelf
import com.music.wavr.data.model.SPOTIFY_PENDING_PREFIX
import com.music.wavr.data.model.ShelfItem
import com.music.wavr.data.Http
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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
const val SPOTIFY_SHOW_PREFIX = "spotify:show:"

data class SpotifyAlbum(
    val id: String,
    val name: String,
    val artist: String,
    val imageUrl: String?,
    /** ALBUM / SINGLE / EP / COMPILATION when Spotify says so (1.11.54). */
    val releaseType: String? = null,
)

data class SpotifyArtist(
    val id: String,
    val name: String,
    val imageUrl: String?,
)

data class SpotifyShow(
    val id: String,
    val name: String,
    val publisher: String?,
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

/** One Spotify artist page: top tracks, full discography songs, releases. */
data class SpotifyArtistPage(
    val topTracks: List<SpotifyTrack>,
    /** Top tracks first, then every discography album's tracks, deduped. */
    val allTracks: List<SpotifyTrack>,
    val albums: List<SpotifyAlbum>,
    /** Spotify artist sections (1.11.55): pick, popular, featuring, about. */
    val artistPick: SpotifyAlbum? = null,
    val popularReleases: List<SpotifyAlbum> = emptyList(),
    val featuring: List<SpotifyPlaylist> = emptyList(),
    val about: String? = null,
    val playCounts: Map<String, Long> = emptyMap(),
)

data class SpotifyAccount(
    val id: String,
    val name: String?,
    val imageUrl: String?,
    /**
     * The counts Spotify's own profile page puts under the name. Null when the
     * endpoint that carries one did not answer, so the screen can leave that
     * count out rather than print a zero it does not know.
     */
    val followers: Int? = null,
    val following: Int? = null,
)

/**
 * Spotify as wavr's primary catalogue.
 *
 * 1.11.47: search/home/explore go through the web player's Pathfinder
 * GraphQL (`api-partner.spotify.com/pathfinder/v2/query`, the same endpoint
 * and bearer [SpotifyLibrary] uses for libraryV3, which is proven on
 * device) instead of `api.spotify.com/v1` REST, which answered empty on
 * device and whose browse endpoints Spotify has deprecated/removed.
 * REST remains only as a logged, backoff-gated fallback for the few reads
 * Pathfinder has no verified operation for (top tracks / recently played
 * when the home feed carries no such section) and for playlist
 * create/remove. Home shelves (Made For You, Charts, New releases,
 * categories, saved/followed) are Pathfinder-only: their old REST
 * fallbacks (deprecated browse endpoints, /me/ endpoints with the web-player
 * bearer) are what answered HTTP 429 and emptied the shelves.
 *
 * 429 discipline: every shelf is cached (fresh TTL per shelf, stale copy
 * kept indefinitely); a failed/429 refresh serves the stale copy instead
 * of an empty shelf, and [SpotifyLibrary]'s shared cooldown gate parks
 * all Spotify calls after a 429 (Retry-After honoured, exponential
 * backoff otherwise) so parallel shelves cannot hammer the limit.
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
    private const val SHELF_TTL_MS = 5 * 60 * 1000L

    /** How many browse-page chunks a category page will ask for before it gives up. */
    private const val BROWSE_PAGE_LIMIT = 4
    private const val RECENT_TTL_MS = 2 * 60 * 1000L
    private const val ARTIST_TTL_MS = 30 * 60 * 1000L
    private const val API = "https://api.spotify.com/v1"
    private const val WEB_PLAYER = "https://open.spotify.com/"
    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/138.0.212.0 Safari/537.36"
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val mediaType = "application/json; charset=utf-8".toMediaType()

    /**
     * Last verified persisted-query hashes (web player 1.3.6.x, late
     * 2026). Only a starting point: [gql] refreshes them from the live
     * bundle when one stops working.
     */
    private val knownHashes = mapOf(
        "searchDesktop" to "4801118d4a100f756e833d33984436a3899cff359c532f8fd3aaf174b60b3b49",
        "searchSuggestions" to "f244254b94c0e824d458ac216e0f8406a73f2f69a9ff52831a2f78fa774ff6ce",
        "searchTracks" to "b02683192a98dde7966b5e6655a79eeb62713eab703eda9902c932818dd52751",
        "searchAlbums" to "202cb3305e31e5a0767ba7925f28bd728cf8f8b0217e6da43909056071cd70e9",
        "searchArtists" to "7bf95d754fdbe32c8b161fbbe54d1ae50974900df4dce4c8f1afcbcad153224d",
        "searchPlaylists" to "d520014e748f9ea44f7707d8df1819867ac1205e8b7f3e28f22fe5fc858921b1",
        "home" to "23e37f2e58d82d567f27080101d36609009d8c3676457b1086cb0acc55b72a5d",
        "browseAll" to "dbd8b55e09a58afc52eab438bc228ba28fd72ac2f2148c6c26354980e4579001",
        // browsePage has no verified hash yet; it is extracted at runtime
        // from the bundle, and categoryPlaylists falls back to
        // browseSection/REST when extraction finds nothing.
        "getAlbum" to "b9bfabef66ed756e5e13f68a942deb60bd4125ec1f1be8cc42769dc0259b4b10",
        "queryArtistOverview" to "5b9e64f43843fa3a9b6a98543600299b0a2cbbbccfdcdcef2402eb9c1017ca4c",
        "queryArtistDiscographyAll" to "5e07d323febb57b4a56a42abbf781490e58764aa45feb6e3dc0591564fc56599",
        "profileAttributes" to "53bcb064f6cd18c23f752bc324a791194d20df612d8e1239c735144ab0399ced",
        "isCurated" to "e4ed1f91a2cc5415befedb85acf8671dc1a4bf3ca1a5b945a6386101a22e28a6",
        "addToLibrary" to "7c5a69420e2bfae3da5cc4e14cbc8bb3f6090f80afc00ffc179177f19be3f33d",
        "removeFromLibrary" to "7c5a69420e2bfae3da5cc4e14cbc8bb3f6090f80afc00ffc179177f19be3f33d",
        "addToPlaylist" to "47b2a1234b17748d332dd0431534f22450e9ecbb3d5ddcdacbd83368636a0990",
    )

    /** Previous verified hashes tried automatically if a primary hash fails (non-429). */
    private val fallbackHashes = mapOf(
        "home" to "5fb7da7a03ee2776c0670856609cb85a189a3cecc36cc160b91cde79063b9cf1",
        "getAlbum" to "11c9cad9cb24c4f9e25ef9456f68621cfd6006a90f679e729c1d2f2fd70dfe16",
        "queryArtistOverview" to "9f8134ef565e78621f1e1793555bd6633c5ac144ae0f89604ed3ae3f80b3c8e6",
        "profileAttributes" to "08ffb4730af3746e04a8301396f20875dbbce10c75243803091a9274eacc8ac0",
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

    // Replace the whole local snapshot on account change. A finishing read can
    // write only into the retired snapshot it captured before suspending.
    private class FeedMemory {
        @Volatile var homeCache: Pair<Long, JsonObject>? = null
        @Volatile var homeFailureAt = 0L
        val shelves = ConcurrentHashMap<String, ShelfEntry>()
    }
    @Volatile private var feed = FeedMemory()

    fun retireFeed() {
        feed = FeedMemory()
        SpotifyLibrary.retirePlaylistSnapshot()
    }

    /** Keep all music rows the catalogue returned, including its untitled collections. */
    fun cachedHomeSections(): List<Pair<String, SpotifySearchResults>> {
        val root = feed.homeCache?.second ?: return emptyList()
        return homeSectionsOf(root).mapNotNull { section ->
            val row = collect(section.items).results(50)
            if (row.total() == 0) null else section.title.ifBlank { "More music" } to row
        }
    }

    // ---- Shelf cache: fresh TTL + stale-on-error ----
    //
    // Keyed by shelf name (plus id/limit where they change the answer).
    // A fresh entry answers with no network at all; an expired entry is
    // refreshed, but if that refresh fails (429 above all) the stale
    // entry is served and logged rather than emptying the shelf — a
    // transient rate limit must never make Recently played / Made For
    // You silently vanish from Home.
    private class ShelfEntry(val atMs: Long, val value: Any)

    private val shelfMutexes = ConcurrentHashMap<String, Mutex>()

    /**
     * Pull-to-refresh: mark every shelf (and the home feed) expired so
     * the next load refetches, but keep the stale copies servable if
     * that refetch is refused.
     */
    /**
     * 429 retry (1.11.52): a rate-limited read waits out the shared
     * cooldown (capped, so a page never hangs a minute) and retries
     * instead of returning empty — the artist page opening right after
     * Home/Search bursts was exactly this. Spotishit-style backoff,
     * credited; reimplemented.
     */
    private suspend fun <T> retryOn429(
        operation: String,
        maxWaitMs: Long = 15_000L,
        maxAttempts: Int = 2,
        block: suspend () -> T,
    ): T {
        var attempt = 0
        while (true) {
            try {
                return block()
            } catch (limited: SpotifyRateLimitedException) {
                attempt++
                if (attempt > minOf(1, maxAttempts)) throw limited
                // Never retry inside the window Spotify just named (1.11.63).
                // The wait used to be clamped to [maxWaitMs], so a 40-second
                // cooldown was retried after 15 - inside the cooldown, which
                // answers 429 again and extends it. That is the loop the
                // listener sees as "Spotify is busy" that never clears: every
                // screen that retries adds to the window instead of waiting it
                // out. Callers all have a stale copy to serve, so failing here
                // is the cheaper answer.
                if (limited.retryAfterMs > minOf(1500L, maxWaitMs)) {
                    Log.w(
                        TAG,
                        "$operation 429 for ${limited.retryAfterMs}ms; not retrying inside it, serving what we have",
                    )
                    throw limited
                }
                val wait = limited.retryAfterMs.coerceIn(500L, maxWaitMs) + 250L
                Log.w(TAG, "$operation 429; waiting ${wait}ms then retry $attempt")
                delay(wait)
            }
        }
    }

    fun expireShelfCaches() {
        val snapshot = feed
        val shelfCache = snapshot.shelves
        // Refreshing Home must not invalidate artist pages and the entire Library.
        shelfCache.keys.filter { key ->
            listOf("recentlyPlayed", "madeForYou", "newReleases", "featured", "radio", "homeArtists")
                .any { key.startsWith(it) }
        }.forEach { key -> shelfCache.computeIfPresent(key) { _, old -> ShelfEntry(0L, old.value) } }
        snapshot.homeCache = snapshot.homeCache?.let { 0L to it.second }
        Log.d(TAG, "shelf caches expired for refresh (stale copies kept)")
    }

    @Suppress("UNCHECKED_CAST")
    private suspend fun <T : Any> cachedShelf(
        key: String,
        ttlMs: Long,
        loader: suspend () -> T,
    ): T {
        val shelfCache = feed.shelves
        shelfCache[key]?.let { entry ->
            val rlOp = when { key.startsWith("search:") -> "searchDesktop"; key.startsWith("albumTracks:") || key.startsWith("album:") -> "getAlbum"; key.startsWith("releases:") || key.startsWith("artist:") -> "queryArtistOverview"; else -> "background" }
            if (System.currentTimeMillis() - entry.atMs < ttlMs || SpotifyLibrary.rateLimitRemainingMs(rlOp) > 0L) return entry.value as T
        }
        // Single-flight per shelf: eight Home shelves loading at once
        // must not turn into eight copies of the same request.
        return shelfMutexes.getOrPut(key) { Mutex() }.withLock {
            shelfCache[key]?.let { entry ->
                if (System.currentTimeMillis() - entry.atMs < ttlMs) {
                    return@withLock entry.value as T
                }
            }
            try {
                val fresh = loader()
                // An empty answer is cached only briefly: it is as often
                // a refused/partial read as a genuinely empty shelf, and
                // must not pin the shelf empty for the full TTL. A stale
                // non-empty copy always wins over a fresh empty one.
                val stale = shelfCache[key]?.value as T?
                val freshEmpty = (fresh as? List<*>)?.isEmpty() == true ||
                    (fresh as? SpotifyArtistPage)?.allTracks?.isEmpty() == true ||
                    (fresh as? SpotifySearchResults)?.total() == 0
                val staleEmpty = ((stale as? List<*>)?.isEmpty() != false) &&
                    (stale as? SpotifyArtistPage)?.allTracks?.isEmpty() != false &&
                    ((stale as? SpotifySearchResults)?.total()?.let { it == 0 } != false)
                if (freshEmpty && !staleEmpty) {
                    Log.w(TAG, "shelf '$key' refreshed empty; serving stale cache")
                    stale!!
                } else {
                    shelfCache[key] = ShelfEntry(
                        if (freshEmpty) System.currentTimeMillis() - ttlMs + 30_000L
                        else System.currentTimeMillis(),
                        fresh,
                    )
                    fresh
                }
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                val stale = shelfCache[key]?.value as T?
                if (stale != null) {
                    Log.w(
                        TAG,
                        "shelf '$key' refresh failed (${failure.message}); serving stale cache",
                    )
                    stale
                } else {
                    throw failure
                }
            }
        }
    }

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
                imageUrl = profile.imageUrl() ?: restAvatar(),
                followers = profile.int("followersCount") ?: profile.int("followers"),
                following = profile.int("followingCount"),
            ).also { Log.d(TAG, "account via profileAttributes id=${it.id} name=${it.name} avatar=${it.imageUrl != null}") }
        }.getOrElse { failure ->
            Log.w(TAG, "account profileAttributes failed (${failure.message}); REST /me fallback")
            val root = get("$API/me")
            SpotifyAccount(
                id = root.str("id").orEmpty(),
                name = root.str("display_name"),
                imageUrl = root.arr("images")?.firstImageUrl(),
                followers = root.obj("followers")?.int("total"),
                // /me carries no following count; the followed-artists page
                // reports one in its own envelope. One request, and a failure
                // leaves the count out rather than showing a zero.
                following = runCatching {
                    get("$API/me/following?type=artist&limit=1").obj("artists")?.int("total")
                }.getOrNull(),
            ).also { Log.d(TAG, "account via REST /me id=${it.id}") }
        }
    }

    /**
     * The avatar from REST /me, for a profileAttributes answer that carries none.
     *
     * The GraphQL profile answers with the username and the display name and no
     * image at all — for this account in none of the shapes [imageUrl] knows —
     * which is why the screen had a name and no face. REST /me states the photo
     * outright as `images[]`, so the image alone is read from there rather than
     * the whole profile being fetched twice. One request, once per session
     * ([SpotifyProfile] caches), and none inside Spotify's own cooldown.
     */
    private suspend fun restAvatar(): String? {
        if (SpotifyLibrary.rateLimitRemainingMs() > 0) return null
        return runCatching { get("$API/me").arr("images")?.firstImageUrl() }
            .onFailure { Log.w(TAG, "REST /me avatar read failed (${it.message})") }
            .getOrNull()
    }

    /**
     * Search, single-flight + cached per query: typing search and typeahead
     * both ask for the same text, and two full fan-outs per keystroke is
     * what tripped Spotify's 429 gate and turned "52" into No results.
     * A rate limit throws (stale cache served by [cachedShelf] when there
     * is one) instead of masquerading as an empty catalogue.
     */
    suspend fun search(query: String, limit: Int = 20, fast: Boolean = false): SpotifySearchResults =
        cachedShelf("search:${query.trim().lowercase()}:$limit:$fast", 180_000L) {
            // Directly mirror Spotishit: one clean searchDesktop call with verified variables.
            searchUncached(query, limit, fast)
        }

    /** Warm token + Pathfinder connection before the first letter. */
    suspend fun warmSearch() = SpotifyLibrary.warmSearch()

    @Volatile
    private var suggestBroken = false

    /**
     * Typing search, the Spotishit way (credit to Spotishit by
     * obeliskbots, with permission; mechanism reimplemented): the light
     * searchSuggestions operation answers top results only, instead of
     * the full searchDesktop page (tracks/albums/artists/playlists/
     * audiobooks) on every keystroke. If Spotify ever rejects that
     * operation's hash, fall back to a small full search, as Spotishit
     * does, and stop asking the broken operation this session.
     */
    private suspend fun searchSuggest(query: String): SpotifySearchResults =
        withContext(Dispatchers.IO) {
            if (!suggestBroken) {
                val variables = buildJsonObject {
                    put("query", query.trim())
                    put("limit", 20)
                    put("numberOfTopResults", 20)
                    put("offset", 0)
                    put("includeAuthors", false)
                    put("includeAlbumPreReleases", false)
                    put("includeEpisodeContentRatingsV2", false)
                }
                val answer = runCatching {
                    withTimeoutOrNull(4_000L) { gql("searchSuggestions", variables, urgent = true) }
                }
                val results = answer.getOrNull()?.let { collect(it).results(20) }
                if (results != null && results.total() > 0) {
                    Log.d(
                        TAG,
                        "search '$query' via searchSuggestions tracks=${results.tracks.size} " +
                            "albums=${results.albums.size} artists=${results.artists.size} " +
                            "playlists=${results.playlists.size}",
                    )
                    return@withContext results
                }
                val failure = answer.exceptionOrNull()
                if (failure is SpotifyRateLimitedException) throw failure
                if (failure != null) {
                    // Spotishit flips to the heavy fallback ONLY when
                    // Spotify rejects the persisted-query hash (412 /
                    // PersistedQueryNotFound). Wavr used to flip on ANY
                    // failure, so one slow moment demoted every later
                    // keystroke to paced, 429-gated searchDesktop for the
                    // whole session - the busy search coming back.
                    val message = failure.message.orEmpty()
                    if (message.contains("412") ||
                        message.contains("PersistedQueryNotFound", ignoreCase = true)
                    ) {
                        suggestBroken = true
                        Log.w(TAG, "searchSuggestions hash rejected; full-search fallback")
                    } else {
                        throw failure
                    }
                } else if (results == null) {
                    // Timed out (withTimeoutOrNull): a failure, not an
                    // empty catalogue. Throw so the rows already on
                    // screen stay and the caller retries once quietly,
                    // instead of a heavy fallback per keystroke.
                    throw IllegalStateException("searchSuggestions timed out")
                }
                // Answered but no entities (query-only hits): the small
                // urgent fallback below is the one case that earns it.
            }
            searchUncached(query, limit = 10, fast = true)
        }

    private suspend fun searchUncached(query: String, limit: Int = 20, fast: Boolean = false): SpotifySearchResults =
        withContext(Dispatchers.IO) {
            val capped = limit.coerceIn(1, 50)
            val variables = buildJsonObject {
                put("searchTerm", query)
                put("offset", 0)
                put("limit", capped)
                put("numberOfTopResults", 5)
                put("includeAudiobooks", true)
                put("includeArtistHasConcertsField", false)
                put("includePreReleases", false)
                put("includeLocalConcertsField", false)
                put("includeAuthors", false)
            }
            var rateLimited = false
            // Typing must answer in about a second or not at all: a 65s
            // 429 wait inside search was the long skeleton in the video.
            // Fast (typeahead) never waits out a cooldown; committed
            // search waits at most ~8s. Cached/prefix rows cover the gap.
            val primary = runCatching {
                val answer = if (fast) {
                    withTimeoutOrNull(5_000L) {
                        gql("searchDesktop", variables, urgent = true)
                    } ?: throw IllegalStateException("searchDesktop fast timeout")
                } else {
                    retryOn429("searchDesktop", maxWaitMs = 8_000L, maxAttempts = 2) {
                        gql("searchDesktop", variables)
                    }
                }
                collect(answer).results(capped)
            }
                .onFailure {
                    rateLimited = it is SpotifyRateLimitedException
                    Log.w(TAG, "searchDesktop failed (${it.message}); tab-search fallback")
                }
                .getOrNull()
            // Local results stay visible while the shared cooldown is active.
            if (rateLimited) throw SpotifyRateLimitedException(
                SpotifyLibrary.rateLimitRemainingMs("searchDesktop").coerceAtLeast(500L),
                "Spotify search rate-limited (HTTP 429)",
            )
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
            if (fast) return@withContext primary ?: SpotifySearchResults(emptyList(), emptyList(), emptyList(), emptyList())
            val bag = Bag()
            if (primary == null && SpotifyLibrary.rateLimitRemainingMs("searchDesktop") == 0L) {
                runCatching { walk(gql("searchTracks", variables, urgent = true), bag) }
                    .onFailure { Log.w(TAG, "searchTracks fallback failed: ${it.message}") }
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

    suspend fun topTracks(limit: Int = 20): List<SpotifyTrack> =
        cachedShelf("topTracks:$limit", SHELF_TTL_MS) {
            withContext(Dispatchers.IO) {
                val fromHome = runCatching {
                    homeSections()
                        .filter {
                            it.title.containsAny(
                                "top", "favourite", "favorite", "on repeat", "repeat rewind",
                            )
                        }
                        .flatMap { collect(it.items).tracks.values }
                        .distinctBy { it.id }
                }.onFailure { Log.w(TAG, "topTracks home read failed: ${it.message}") }
                    .getOrDefault(emptyList())
                if (fromHome.isNotEmpty()) {
                    Log.d(TAG, "topTracks via home sections count=${fromHome.size}")
                    return@withContext fromHome.take(limit.coerceIn(1, 50))
                }
                // Pathfinder has no verified top-tracks operation; REST is
                // the gated last resort (shared 429 cooldown + this
                // shelf's cache), never a per-refresh hammer.
                val tracks = get("$API/me/top/tracks?limit=${limit.coerceIn(1, 50)}&time_range=short_term")
                    .let { collect(it).tracks.values.toList() }
                Log.d(TAG, "topTracks via REST count=${tracks.size}")
                tracks
            }
        }

    /**
     * Recently played — Home's FIRST shelf when Spotify is connected.
     * Pathfinder home feed first (its recents/jump-back-in sections);
     * REST only as the gated last resort. Cached, and a 429 refresh
     * serves the stale shelf instead of hiding it.
     */
    suspend fun recentlyPlayed(limit: Int = 20): List<SpotifyTrack> =
        cachedShelf("recentlyPlayed:$limit", RECENT_TTL_MS) {
            withContext(Dispatchers.IO) {
                val capped = limit.coerceIn(1, 50)
                // 1.11.54: REST recents FIRST. Home "jump back in"
                // sections carry playlists/albums, not tracks, so the
                // old home-first order collected nothing and then hit
                // the 429 gate the Home burst had just tripped — the
                // empty Recently played box Krishna kept seeing.
                val fromRest = runCatching {
                    retryOn429("recentlyPlayed", maxWaitMs = 8_000L) {
                        get("$API/me/player/recently-played?limit=$capped")
                    }.arr("items").orEmpty().mapNotNull { element ->
                        val item = element.jsonObject
                        val playedAt = item.str("played_at")?.let { stamp ->
                            runCatching { java.time.Instant.parse(stamp).toEpochMilli() }.getOrNull()
                        }
                        item.obj("track")
                            ?.let { collect(it).tracks.values.firstOrNull() }
                            ?.copy(playedAtMs = playedAt)
                    }
                }.onFailure { Log.w(TAG, "recentlyPlayed REST failed: ${it.message}") }
                    .getOrDefault(emptyList())
                if (fromRest.isNotEmpty()) {
                    Log.d(TAG, "recentlyPlayed via REST count=${fromRest.size}")
                    return@withContext fromRest.take(capped)
                }
                val fromHome = runCatching {
                    homeSections()
                        .filter {
                            it.title.containsAny(
                                "recent", "recents", "jump back", "listen again",
                                "continue listening", "back in",
                            )
                        }
                        .flatMap { collect(it.items).tracks.values }
                        .distinctBy { it.id }
                }.onFailure { Log.w(TAG, "recentlyPlayed home read failed: ${it.message}") }
                    .getOrDefault(emptyList())
                if (fromHome.isNotEmpty()) {
                    Log.d(TAG, "recentlyPlayed via home sections count=${fromHome.size}")
                    return@withContext fromHome.take(capped)
                }
                // Last resort so the box/Home shelf is never blank when
                // Spotify has not registered mirrored plays yet.
                val top = runCatching { topTracks(capped) }
                    .onFailure { Log.w(TAG, "recentlyPlayed top fallback failed: ${it.message}") }
                    .getOrDefault(emptyList())
                Log.d(TAG, "recentlyPlayed via top fallback count=${top.size}")
                top
            }
        }

    /** New releases (albums) for Home, from the Pathfinder home feed. */
    suspend fun newReleases(limit: Int = 20): List<SpotifyAlbum> =
        cachedShelf("newReleases:$limit", SHELF_TTL_MS) {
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
        }

    /**
     * Made For You (Daily Mix / Discover Weekly / Release Radar / …),
     * from the Pathfinder home feed ONLY. This shelf used to be fed by
     * REST browse/featured calls with the web-player bearer, which
     * Spotify rate-limits (HTTP 429) — and every Home load re-asked, so
     * the limit never cleared. Now: one shared cached home feed, this
     * shelf cached on top of it, stale copy served on a 429 refresh.
     */
    suspend fun madeForYou(limit: Int = 20): List<SpotifyPlaylist> =
        cachedShelf("madeForYou:$limit", SHELF_TTL_MS) {
            withContext(Dispatchers.IO) {
                val sections = homeSections()
                fun List<SpotifyPlaylist>.usable() =
                    filterNot { it.name.equals("Liked Songs", ignoreCase = true) }
                val titled = sections
                    .filter {
                        it.title.containsAny(
                            "made for you", "made for", "your mixes", "daily mix",
                            "discover weekly", "release radar", "for you",
                        )
                    }
                    .flatMap { collect(it.items).playlists.values }
                    .distinctBy { it.id }
                    .usable()
                // No titled section this load: the personalised mixes are
                // still in the feed, named as playlists (Daily Mix 01…).
                val named = titled.ifEmpty {
                    sections.flatMap { collect(it.items).playlists.values }
                        .filter {
                            it.name.containsAny(
                                "daily mix", "discover weekly", "release radar",
                                "on repeat", "repeat rewind", "your top songs",
                            )
                        }
                        .distinctBy { it.id }
                        .usable()
                }
                Log.d(TAG, "madeForYou via home count=${named.size} titled=${titled.size}")
                named.take(limit.coerceIn(1, 50))
            }
        }

    /** Trending/featured playlists for Home, from the Pathfinder home feed. */
    suspend fun featuredPlaylists(limit: Int = 20): List<SpotifyPlaylist> =
        cachedShelf("featuredPlaylists:$limit", SHELF_TTL_MS) {
            withContext(Dispatchers.IO) {
                val sections = homeSections()
                fun List<SpotifyPlaylist>.usable() =
                    filterNot { it.name.equals("Liked Songs", ignoreCase = true) }
                val titled = sections
                    .filter {
                        it.title.containsAny(
                            "chart", "trending", "featured", "popular",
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
        }

    /** Podcasts/shows from the Pathfinder home feed (was parsed and discarded). */
    suspend fun podcasts(limit: Int = 20): List<SpotifyShow> =
        cachedShelf("podcasts:$limit", SHELF_TTL_MS) {
            withContext(Dispatchers.IO) {
                val sections = homeSections()
                val titled = sections
                    .filter { it.title.containsAny("podcast", "episode", "shows", "audiobook") }
                    .flatMap { collect(it.items).shows.values }
                    .distinctBy { it.id }
                val shows = titled.ifEmpty {
                    sections.flatMap { collect(it.items).shows.values }.distinctBy { it.id }
                }
                Log.d(TAG, "podcasts via home count=${shows.size} titled=${titled.size}")
                shows.take(limit.coerceIn(1, 50))
            }
        }

    /** Radio playlists from the Pathfinder home feed. */
    suspend fun radioPlaylists(limit: Int = 20): List<SpotifyPlaylist> =
        cachedShelf("radioPlaylists:$limit", SHELF_TTL_MS) {
            withContext(Dispatchers.IO) {
                val sections = homeSections()
                val titled = sections
                    .filter { it.title.containsAny("radio") }
                    .flatMap { collect(it.items).playlists.values }
                    .distinctBy { it.id }
                val playlists = (titled + sections.flatMap { collect(it.items).playlists.values }
                    .filter { it.name.containsAny("radio") }).distinctBy { it.id }
                Log.d(TAG, "radio via home count=${playlists.size} titled=${titled.size}")
                playlists.take(limit.coerceIn(1, 50))
            }
        }

    /** Artists from the Pathfinder home feed (followed-artists is separate). */
    suspend fun homeArtists(limit: Int = 20): List<SpotifyArtist> =
        cachedShelf("homeArtists:$limit", SHELF_TTL_MS) {
            withContext(Dispatchers.IO) {
                val sections = homeSections()
                val titled = sections
                    .filter { it.title.containsAny("artist") }
                    .flatMap { collect(it.items).artists.values }
                    .distinctBy { it.id }
                val artists = titled.ifEmpty {
                    sections.flatMap { collect(it.items).artists.values }.distinctBy { it.id }
                }
                Log.d(TAG, "homeArtists via home count=${artists.size} titled=${titled.size}")
                artists.take(limit.coerceIn(1, 50))
            }
        }

    /** Explore categories (Music, Mood, Workout, ...) from browseAll. Pathfinder-only. */
    suspend fun categories(limit: Int = 50): List<SpotifyCategory> =
        cachedShelf("categories:$limit", SHELF_TTL_MS) {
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
                // No REST fallback: /browse/categories is deprecated and
                // was a 429 source. A refused browseAll serves the stale
                // shelf (cachedShelf) or throws with its real message.
                val fromBrowse = collect(gql("browseAll", variables)).categories.values.toList()
                Log.d(TAG, "categories via browseAll count=${fromBrowse.size}")
                fromBrowse.take(limit.coerceIn(1, 50))
            }
        }

    /**
     * Playlists inside one Explore category. [categoryId] is either a
     * browse page id (`page:<id>` / `genre:<id>`, as [categories] stores
     * it) or a legacy REST category slug.
     */
    suspend fun categoryPlaylists(categoryId: String, limit: Int = 30, categoryName: String? = null): List<SpotifyPlaylist> =
        cachedShelf("categoryPlaylists:$categoryId:$limit", SHELF_TTL_MS) {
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
                    .onFailure {
                        if (it is SpotifyRateLimitedException) throw it
                        Log.w(TAG, "categoryPlaylists browsePage $uri failed: ${it.message}")
                    }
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
                // browseSection hash may be unknown (Podcasts/
                // Audiobooks, 1.11.54 screenshot): never surface that
                // raw error. Fall back to working Spotify search /
                // home shelves so the category still populates.
                val fromSection = runCatching {
                    collect(gql("browseSection", sectionVariables)).playlists.values.toList()
                }.onFailure {
                    if (it is SpotifyRateLimitedException) throw it
                    Log.w(TAG, "categoryPlaylists browseSection $uri failed: ${it.message}; search fallback")
                }.getOrDefault(emptyList())
                if (fromSection.isNotEmpty()) {
                    Log.d(TAG, "categoryPlaylists $uri via browseSection count=${fromSection.size}")
                    return@withContext fromSection.take(capped)
                }
                val query = categoryName?.takeIf { it.isNotBlank() }
                    ?: categoryId.substringAfterLast(':').replace('-', ' ')
                val lower = query.lowercase()
                if (lower.contains("podcast") || lower.contains("audiobook")) {
                    val shows = runCatching { podcasts(capped) }.getOrDefault(emptyList())
                    if (shows.isNotEmpty()) {
                        Log.d(TAG, "categoryPlaylists '$query' via podcasts home count=${shows.size}")
                        return@withContext shows.map {
                            SpotifyPlaylist(it.id, it.name, it.publisher, it.imageUrl)
                        }.take(capped)
                    }
                }
                val found = runCatching { search(query, capped).playlists }
                    .onFailure { Log.w(TAG, "categoryPlaylists search '$query' failed: ${it.message}") }
                    .getOrDefault(emptyList())
                Log.d(TAG, "categoryPlaylists '$query' via search count=${found.size}")
                found.take(capped)
            }
        }

    /**
     * A category page as the sections Spotify actually sent, in order.
     *
     * The page used to be built from [categoryPlaylists], which flattens every
     * section into one list of playlists. A page whose response carries a "Top
     * Podcasts" row, a playlist row and a categories list rendered the first row
     * and nothing else, and the shows, albums and episodes in the same response
     * were dropped on the floor. This keeps the sections, their headings and
     * their order.
     */
    suspend fun categoryShelves(
        categoryId: String,
        categoryName: String? = null,
        limit: Int = 30,
    ): List<HomeShelf> = cachedShelf("categoryShelves:$categoryId:$limit", SHELF_TTL_MS) {
        withContext(Dispatchers.IO) {
            val capped = limit.coerceIn(1, 50)
            val uri = when {
                categoryId.startsWith("spotify:") -> categoryId
                categoryId.contains(":") -> "spotify:$categoryId"
                else -> "spotify:page:$categoryId"
            }
            val variables = buildJsonObject {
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
            val roots = mutableListOf<JsonObject>()
            run {
                var offset = 0
                repeat(BROWSE_PAGE_LIMIT) {
                    val pageVariables = buildJsonObject {
                        variables.forEach { (key, value) -> put(key, value) }
                        putJsonObject("sectionPagination") {
                            put("offset", offset)
                            put("limit", capped)
                        }
                    }
                    val root = runCatching { gql("browsePage", pageVariables) }
                        .onFailure {
                            if (it is SpotifyRateLimitedException) throw it
                            Log.w(TAG, "categoryShelves browsePage $uri failed: ${it.message}")
                        }
                        .getOrNull() ?: return@run
                    roots += root
                    val found = homeSectionsOf(root).size
                    // Spotify pages a category's sections the same way it pages
                    // anything else, and one page is not the whole page: the
                    // "Happy Holidays" browse came back with its first section
                    // and the rest of the page was black. Ask for the next
                    // chunk while the response says there is one.
                    val total = runCatching {
                        findObject(root) { it.obj("items") != null && it.int("totalCount") != null }
                            ?.int("totalCount")
                    }.getOrNull() ?: found
                    if (found == 0 || offset + found >= total) return@run
                    offset += found
                }
            }
            val shelves = mutableListOf<HomeShelf>()
            roots.forEach { root ->
                homeSectionsOf(root).forEach { section ->
                    val bag = collect(section.items)
                    val items = buildList {
                        bag.shows.values.forEach { show ->
                            add(
                                ShelfItem(
                                    title = show.name,
                                    subtitle = show.publisher.orEmpty(),
                                    thumbnailUrl = show.imageUrl,
                                    videoId = null,
                                    browseId = SPOTIFY_SHOW_PREFIX + show.id,
                                ),
                            )
                        }
                        bag.playlists.values.forEach { playlist ->
                            add(
                                ShelfItem(
                                    title = playlist.name,
                                    subtitle = playlist.owner.orEmpty(),
                                    thumbnailUrl = playlist.imageUrl,
                                    videoId = null,
                                    browseId = SPOTIFY_PAGE_PREFIX + playlist.id,
                                ),
                            )
                        }
                        bag.albums.values.forEach { album ->
                            add(
                                ShelfItem(
                                    title = album.name,
                                    subtitle = album.artist,
                                    thumbnailUrl = album.imageUrl,
                                    videoId = null,
                                    browseId = SPOTIFY_ALBUM_PREFIX + album.id,
                                ),
                            )
                        }
                        bag.tracks.values.forEach { track ->
                            add(
                                ShelfItem(
                                    title = track.title,
                                    subtitle = track.artist,
                                    thumbnailUrl = track.imageUrl,
                                    videoId = SPOTIFY_PENDING_PREFIX + track.id,
                                    browseId = null,
                                    durationText = track.durationMs.takeIf { it > 0 }?.let { ms ->
                                        "%d:%02d".format(ms / 60000, ms / 1000 % 60)
                                    },
                                    spotifyId = track.id,
                                ),
                            )
                        }
                        bag.categories.values.forEach { category ->
                            add(
                                ShelfItem(
                                    title = category.name,
                                    subtitle = "",
                                    thumbnailUrl = category.imageUrl,
                                    videoId = null,
                                    browseId = SPOTIFY_CATEGORY_PREFIX + category.id,
                                ),
                            )
                        }
                    }
                        .distinctBy { it.browseId ?: it.videoId ?: it.title }
                        .take(capped)
                    if (items.isNotEmpty()) {
                        shelves += HomeShelf(
                            title = section.title.ifBlank { categoryName.orEmpty() },
                            items = items,
                        )
                    } else {
                        // Named rather than dropped in silence: a section the
                        // page carried but whose cards produced nothing is a
                        // parse gap, not an empty shelf, and the two looked
                        // identical on screen.
                        Log.w(
                            TAG,
                            "categoryShelves $uri section '${section.title}' carried " +
                                "items but none parsed",
                        )
                    }
                }
            }
            Log.d(
                TAG,
                "categoryShelves $uri sections=${shelves.size} pages=${roots.size} " +
                    "rawSections=${roots.sumOf { homeSectionsOf(it).size }}",
            )
            if (shelves.isNotEmpty()) return@withContext shelves
            // The page response had nothing usable. The older path still knows
            // how to find something (browseSection, then search); one row beats
            // an empty page.
            val fallback = runCatching { categoryPlaylists(categoryId, capped, categoryName) }
                .getOrDefault(emptyList())
            if (fallback.isEmpty()) {
                emptyList()
            } else {
                listOf(
                    HomeShelf(
                        title = categoryName.orEmpty(),
                        items = fallback.map { playlist ->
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
        }
    }

    suspend fun savedAlbums(limit: Int = 30): List<SpotifyAlbum> =
        cachedShelf("savedAlbums:$limit", SHELF_TTL_MS) {
            withContext(Dispatchers.IO) {
                val capped = limit.coerceIn(1, 50)
                // libraryV3 only — the old /me/albums REST fallback fired
                // on every genuinely-empty library and fed the 429s.
                val albums = collect(SpotifyLibrary.libraryItems("Albums", capped))
                    .albums.values.toList()
                Log.d(TAG, "savedAlbums via libraryV3 count=${albums.size}")
                albums.take(capped)
            }
        }

    suspend fun followedArtists(limit: Int = 30): List<SpotifyArtist> =
        cachedShelf("followedArtists:$limit", SHELF_TTL_MS) {
            withContext(Dispatchers.IO) {
                val capped = limit.coerceIn(1, 50)
                val artists = collect(SpotifyLibrary.libraryItems("Artists", capped))
                    .artists.values.toList()
                Log.d(TAG, "followedArtists via libraryV3 count=${artists.size}")
                artists.take(capped)
            }
        }

    /** Every track of an album; album tracks carry no cover of their own. */
    suspend fun albumTracks(
        albumId: String,
        albumName: String? = null,
        imageUrl: String? = null,
    ): List<SpotifyTrack> = cachedShelf("albumTracks:$albumId", ARTIST_TTL_MS) {
        albumTracksUncached(albumId, albumName, imageUrl)
    }

    private suspend fun albumTracksUncached(
        albumId: String,
        albumName: String?,
        imageUrl: String?,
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
            // Spotishit-style 429 patience on the album read itself
            // (1.11.68): wait what Spotify named (capped) and ask again
            // instead of failing the tap with a timeout error.
            val page = runCatching {
                val root = retryOn429("getAlbum", maxWaitMs = 8_000L) { gql("getAlbum", variables) }
                val walked = collect(root).tracks.values.toList()
                if (walked.isNotEmpty()) walked else {
                    val items = root.obj("data")?.obj("albumUnion")?.obj("tracksV2")?.arr("items").orEmpty()
                    items.mapNotNull { el ->
                        val trackObj = el.jsonObject.obj("track") ?: el.jsonObject
                        collect(trackObj).tracks.values.firstOrNull()
                    }
                }
            }
                .onFailure {
                    if (it is SpotifyRateLimitedException) throw it
                    Log.w(TAG, "albumTracks getAlbum $albumId offset=$offset failed: ${it.message}")
                    pathfinderFailed = true
                }
                .getOrDefault(emptyList())
            if (pathfinderFailed) break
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
        // Pathfinder refused/empty: gated REST last resort (429 cooldown
        // in execute()), stale cache in cachedShelf covers a refusal.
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

    /**
     * Episodes for a Spotify podcast/show (`spotify:show:<id>`).
     * Tries Pathfinder `queryPodcastEpisodes` / `queryShowMetadataV2` if a hash
     * is available, then falls back cleanly to REST `/v1/shows/{id}/episodes`
     * (capped at 100 episodes so show pages stay fast and light on RAM).
     */
    suspend fun showEpisodes(
        showId: String,
        showName: String? = null,
        imageUrl: String? = null,
    ): List<SpotifyTrack> = cachedShelf("showEpisodes:$showId", ARTIST_TTL_MS) {
        withContext(Dispatchers.IO) {
            val cleanId = showId.removePrefix(SPOTIFY_SHOW_PREFIX).removePrefix("spotify:show:").trim()
            if (cleanId.isBlank()) return@withContext emptyList()
            val episodes = mutableListOf<SpotifyTrack>()
            val seenIds = mutableSetOf<String>()

            fun parseEpisodeNode(node: JsonObject?): SpotifyTrack? {
                if (node == null) return null
                val data = node.obj("entity")?.obj("data")
                    ?: node.obj("data")
                    ?: node
                val rawUri = data.str("uri") ?: node.str("uri")
                val id = data.str("id")
                    ?: rawUri?.substringAfterLast(':')?.takeIf { it.isNotBlank() }
                    ?: return null
                val title = data.str("name")?.takeIf { it.isNotBlank() } ?: return null
                val durationMs = data.obj("duration")?.int("totalMilliseconds")
                    ?: data.int("duration_ms")
                    ?: data.obj("durationMs")?.int("value")
                    ?: 0
                val artist = showName?.takeIf { it.isNotBlank() }
                    ?: data.obj("podcastV2")?.obj("data")?.str("name")
                    ?: data.obj("show")?.str("name")
                    ?: data.str("publisher")
                    ?: "Podcast"
                val img = data.imageUrl() ?: imageUrl
                return SpotifyTrack(
                    id = id,
                    title = title,
                    artist = artist,
                    album = showName ?: artist,
                    durationMs = durationMs,
                    imageUrl = img,
                )
            }

            // 1. REST `/v1/shows/{id}/episodes` (works reliably with bearer token, up to 100 episodes).
            var next: String? = "$API/shows/$cleanId/episodes?limit=50"
            while (next != null && episodes.size < 100) {
                val root = runCatching { get(next!!) }.onFailure { err ->
                    if (err is SpotifyRateLimitedException) throw err
                    Log.w(TAG, "showEpisodes REST $cleanId failed: ${err.message}")
                }.getOrNull() ?: break
                val items = root.arr("items").orEmpty()
                for (el in items) {
                    val ep = parseEpisodeNode(el as? JsonObject) ?: continue
                    if (seenIds.add(ep.id)) episodes += ep
                }
                next = root.str("next")?.takeIf { it.startsWith("https://") && episodes.size < 100 }
            }
            if (episodes.isNotEmpty()) {
                Log.d(TAG, "showEpisodes $cleanId via REST count=${episodes.size}")
                return@withContext episodes
            }

            // 2. Fallback: Pathfinder `queryPodcastEpisodes` (auto-extracted hash if Spotify rotates it).
            val vars = buildJsonObject {
                put("uri", "spotify:show:$cleanId")
                put("offset", 0)
                put("limit", 50)
            }
            runCatching {
                val root = retryOn429("queryPodcastEpisodes", maxWaitMs = 8_000L) {
                    gql("queryPodcastEpisodes", vars)
                }
                val items = root.obj("data")?.obj("podcastUnionV2")?.obj("episodesV2")?.arr("items")
                    ?: root.obj("data")?.obj("podcast")?.obj("episodesV2")?.arr("items")
                    ?: root.obj("data")?.obj("show")?.obj("episodes")?.arr("items")
                    ?: JsonArray(emptyList())
                for (el in items) {
                    val ep = parseEpisodeNode(el as? JsonObject) ?: continue
                    if (seenIds.add(ep.id)) episodes += ep
                }
            }.onFailure { err ->
                if (err is SpotifyRateLimitedException) throw err
                Log.w(TAG, "showEpisodes pathfinder $cleanId failed: ${err.message}")
            }

            Log.d(TAG, "showEpisodes $cleanId total=${episodes.size}")
            episodes
        }
    }

    /** Each page is cacheable independently. Never discard an earlier page on a refusal. */
    suspend fun artistReleases(artistId: String, offset: Int): Pair<List<SpotifyAlbum>, Int?> {
        require(offset >= 0 && artistId.matches(Regex("[A-Za-z0-9]{22}")))
        return cachedShelf("releases:$artistId:$offset", ARTIST_TTL_MS) {
            withContext(Dispatchers.IO) {
                val root = get("$API/artists/$artistId/albums?include_groups=album,single,compilation,appears_on&limit=50&offset=$offset")
                val items = root.arr("items") ?: error("Missing releases")
                val albums = items.mapNotNull { item ->
                    val obj = item as? JsonObject ?: return@mapNotNull null
                    val id = obj.str("id") ?: return@mapNotNull null
                    val parsed = parseAlbum(obj, id) ?: return@mapNotNull null
                    if (obj.str("album_group") == "appears_on") parsed.copy(releaseType = "APPEARS_ON") else parsed
                }.distinctBy { it.id }
                val next = (offset + items.size).takeIf { end ->
                    end > offset && (root.str("next")?.startsWith("https://") == true || end < (root.int("total") ?: 0))
                }
                albums to next
            }
        }
    }

    /** Paint the overview immediately. Album paging belongs to the visible artist screen. */
    suspend fun artistPage(artistId: String, artistName: String? = null): SpotifyArtistPage =
        cachedShelf("artistPage:$artistId", ARTIST_TTL_MS) {
            withContext(Dispatchers.IO) {
                val variables = buildJsonObject {
                    put("uri", "spotify:artist:$artistId")
                    put("locale", "")
                    put("preReleaseV2", true)
                    put("includePrerelease", true)
                }
                // Fail fast, deliberately. When Spotify is rate-limiting, the
                // page has nothing to show and a long wait only turns "this
                // artist isn't loading" into twenty seconds of skeletons with
                // the same answer at the end. A short single retry covers the
                // blip; anything longer belongs to the caller, which has a
                // retry action and a cache to fall back on.
                val root = retryOn429(
                    "queryArtistOverview",
                    maxWaitMs = 1_500L,
                    maxAttempts = 1,
                ) {
                    gql("queryArtistOverview", variables)
                }
                val topNode = findObject(root) { it.obj("topTracks")?.arr("items") != null }
                    ?.obj("topTracks")
                val top = collect(topNode ?: root).tracks.values.toList()
                val discography = findObject(root) { it.obj("discography") != null }
                    ?.obj("discography")
                var albums = discographyAlbums(discography)
                if (albums.isEmpty() && !artistName.isNullOrBlank()) {
                    albums = collect(root).albums.values
                        .filter { it.artist.contains(artistName, ignoreCase = true) }
                        .toList()
                }
                albums = albums.distinctBy { it.id }
                val all = LinkedHashMap<String, SpotifyTrack>()
                top.forEach { all.putIfAbsent(it.id, it) }
                // No timed fan-out here. Keep every track returned with the artist.
                collect(discography).tracks.values.forEach { all.putIfAbsent(it.id, it) }
                // Spotify artist sections from the same overview
                // payload (1.11.55): Artist Pick, Popular releases,
                // Featuring playlists, About, Popular play counts.
                val bag = collect(root)
                val pickNode = findObject(root) {
                    it.obj("artistPick") != null || it.obj("pinnedItem") != null
                }
                val artistPick = pickNode?.let {
                    collect(it.obj("artistPick") ?: it.obj("pinnedItem")).albums.values.firstOrNull()
                }
                val popularReleases = albums.take(6)
                val relatedFeaturing = findObject(root) {
                    it.obj("relatedContent")?.obj("featuringV2") != null
                }?.obj("relatedContent")?.obj("featuringV2")?.let { collect(it).playlists.values }.orEmpty()
                val featuring = (relatedFeaturing + bag.playlists.values.filter { playlist ->
                    val name = playlist.name.lowercase()
                    (!artistName.isNullOrBlank() && name.contains(artistName.lowercase())) ||
                        name.contains("this is") || name.contains("radio") ||
                        name.contains("mix")
                }).distinctBy { it.id }.take(16)
                val about = findObject(root) {
                    it.str("biography") != null || it.obj("biography")?.str("text") != null
                }?.let { it.str("biography") ?: it.obj("biography")?.str("text") }
                val playCounts = HashMap<String, Long>()
                fun scanCounts(element: JsonElement?, depth: Int) {
                    if (element == null || depth > 30) return
                    when (element) {
                        is JsonObject -> {
                            val uri = element.str("uri")
                            val count = element.long("playcount") ?: element.long("playCount")
                                ?: element.str("playcount")?.toLongOrNull()
                            if (uri != null && count != null && uri.startsWith("spotify:track:")) {
                                playCounts[uri.substringAfterLast(':')] = count
                            }
                            element.values.forEach { scanCounts(it, depth + 1) }
                        }
                        is JsonArray -> element.forEach { scanCounts(it, depth + 1) }
                        else -> Unit
                    }
                }
                scanCounts(root, 0)
                Log.d(TAG, "artistPage sections pick=${artistPick?.name} popular=${popularReleases.size} featuring=${featuring.size} about=${about != null} playCounts=${playCounts.size}")
                SpotifyArtistPage(
                    top, all.values.toList(), albums,
                    artistPick = artistPick,
                    popularReleases = popularReleases,
                    featuring = featuring,
                    about = about,
                    playCounts = playCounts,
                )
            }
        }

    /**
     * Discography releases with their group (Albums / Singles / EPs /
     * Compilations) kept, so the artist page can shelf them the way
     * Spotify does instead of one undifferentiated Albums row.
     */
    private fun discographyAlbums(discography: JsonObject?): List<SpotifyAlbum> {
        if (discography == null) return emptyList()
        val byId = LinkedHashMap<String, SpotifyAlbum>()
        fun visit(element: JsonElement?, group: String?, depth: Int) {
            if (element == null || depth > 30) return
            when (element) {
                is JsonObject -> {
                    for ((key, value) in element) {
                        val nextGroup = when (key.lowercase()) {
                            "albums", "album" -> "ALBUM"
                            "singles", "single" -> "SINGLE"
                            "eps", "ep" -> "EP"
                            "compilations", "compilation" -> "COMPILATION"
                            "popularreleases", "latestrelease", "releases" -> group
                            else -> group
                        }
                        if (nextGroup != group || key.lowercase() in setOf(
                                "albums", "singles", "eps", "compilations",
                                "popularreleases", "latestrelease",
                            )
                        ) {
                            collect(value).albums.values.forEach { album ->
                                val typed = if (album.releaseType == null && nextGroup != null) {
                                    album.copy(releaseType = nextGroup)
                                } else album
                                val old = byId[typed.id]
                                if (old == null || (old.releaseType == null && typed.releaseType != null)) {
                                    byId[typed.id] = typed
                                }
                            }
                        }
                        visit(value, nextGroup, depth + 1)
                    }
                }
                is JsonArray -> element.forEach { visit(it, group, depth + 1) }
                else -> Unit
            }
        }
        visit(discography, null, 0)
        if (byId.isEmpty()) return collect(discography).albums.values.toList()
        // Albums first, then Singles & EPs, then the rest — Spotify order.
        fun rank(album: SpotifyAlbum) = when (album.releaseType) {
            "ALBUM" -> 0
            "SINGLE", "EP" -> 1
            "COMPILATION" -> 2
            else -> 3
        }
        return byId.values.sortedBy { rank(it) }
    }

    /**
     * The Spotify track id for a song that arrived without one (radio /
     * YouTube queue rows): exact title+artist match from search, cached.
     * Discord's Listen on Spotify and Share use this instead of landing
     * on a Spotify search for the artist name.
     */
    suspend fun findTrackId(title: String, artist: String): String? {
        val key = "findTrack:${title.lowercase()}|${artist.lowercase()}"
        return runCatching {
            cachedShelf(key, ARTIST_TTL_MS) {
                val results = search("$title $artist", limit = 10)
                fun norm(value: String) = value.lowercase()
                    .replace(Regex("[^a-z0-9]+"), " ").trim()
                val wantedTitle = norm(title)
                val wantedArtist = norm(artist.substringBefore(","))
                val match = results.tracks.firstOrNull {
                    norm(it.title) == wantedTitle &&
                        (wantedArtist.isBlank() || norm(it.artist).contains(wantedArtist) ||
                            wantedArtist.contains(norm(it.artist.substringBefore(","))))
                } ?: results.tracks.firstOrNull { norm(it.title) == wantedTitle }
                Log.d(TAG, "findTrackId '$title' / '$artist' -> ${match?.id}")
                match?.id ?: ""
            }.takeIf { it.isNotBlank() }
        }.onFailure { Log.w(TAG, "findTrackId failed: ${it.message}") }.getOrNull()
    }

    suspend fun artistTopTracks(artistId: String): List<SpotifyTrack> =
        artistPage(artistId).topTracks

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
    private suspend fun gql(operation: String, variables: JsonObject, urgent: Boolean = false): JsonObject {
        val firstHash = extractedHashes[operation] ?: knownHashes[operation]
        var firstFailure: Exception? = null
        if (firstHash != null) {
            try {
                return SpotifyLibrary.pathfinder(operation, firstHash, variables, urgent)
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: SpotifyRateLimitedException) {
                // Rate-limited: refreshing hashes (up to 14 bundle
                // fetches) and retrying is exactly the hammering that
                // keeps a 429 alive. Surface it; callers serve stale.
                throw failure
            } catch (failure: Exception) {
                firstFailure = failure
                Log.w(
                    TAG,
                    "pathfinder $operation hash=${firstHash.take(8)} failed: ${failure.message}",
                )
            }
        }
        val altHash = fallbackHashes[operation]?.takeIf { it != firstHash }
        if (altHash != null) {
            try {
                return SpotifyLibrary.pathfinder(operation, altHash, variables, urgent)
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: SpotifyRateLimitedException) {
                throw failure
            } catch (failure: Exception) {
                Log.w(TAG, "pathfinder $operation fallback hash=${altHash.take(8)} failed: ${failure.message}")
            }
        }
        if (urgent) {
            // Typing never pays a bundle-hash refresh; the caller falls
            // back to the full search operation instead.
            throw firstFailure
                ?: IllegalStateException("Spotify $operation: no persisted-query hash known")
        }
        val refreshed = refreshHashes()
        val retryHash = refreshed[operation] ?: extractedHashes[operation]
        if (retryHash != null && retryHash != firstHash) {
            Log.d(TAG, "pathfinder $operation retrying with bundle hash=${retryHash.take(8)}")
            try {
                return SpotifyLibrary.pathfinder(operation, retryHash, variables, urgent)
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                // A mis-extracted hash must not poison the session cache.
                extractedHashes.remove(operation, retryHash)
                Log.w(TAG, "pathfinder $operation bundle-hash retry failed: ${failure.message}")
                throw failure
            }
        }
        // Browse is the one place where a missing hash is a page of empty
        // shelves, not a broken app: the hash for a browse section rotates with
        // every web-player build and Spotify publishes no list of them. A page
        // that cannot resolve its own hash degrades to "nothing here" (and the
        // callers that have a fallback, like the Podcasts/Audiobooks category,
        // take it), instead of putting "no persisted-query hash known or
        // extracted" on screen.
        if (operation == "browsePage" || operation == "browseSection") {
            Log.w(
                TAG,
                "pathfinder $operation has no usable hash after a refresh; degrading to an empty section",
            )
            return JsonObject(emptyMap())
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
        val wanted = knownHashes.keys + setOf("browsePage", "browseSection", "queryPodcastEpisodes", "queryShowMetadataV2")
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
                Regex("\"([a-z0-9~_-]*(?:search|home|browse|genre|album|artist|library|profile|show|podcast|episode)[a-z0-9~_-]*)\"\\s*:\\s*\"([a-f0-9]{8,})\"")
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
            .header("Accept", "text/html,application/javascript")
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

    /**
     * The home feed, shared by every home shelf. Fresh for five
     * minutes; after that a refresh is attempted, but a refusal (429
     * above all) serves the stale feed instead of failing every shelf,
     * and a failed refresh with nothing cached parks re-asks for 30s
     * so eight parallel shelves cannot stampede a dead endpoint.
     */
    private suspend fun homeRoot(): JsonObject = homeMutex.withLock {
        val snapshot = feed
        val cached = snapshot.homeCache
        val now = System.currentTimeMillis()
        if (cached != null && cached.first != 0L && now - cached.first < SHELF_TTL_MS) {
            return@withLock cached.second
        }
        if (snapshot.homeFailureAt != 0L && now - snapshot.homeFailureAt < 30_000L) {
            if (cached != null) return@withLock cached.second
            throw IllegalStateException(
                "Spotify home feed recently failed; not re-asking yet",
            )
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
        try {
            val root = gql("home", variables)
            if (homeSectionsOf(root).isEmpty() && cached != null) return@withLock cached.second
            snapshot.homeCache = System.currentTimeMillis() to root
            snapshot.homeFailureAt = 0L
            val sections = homeSectionsOf(root)
            Log.d(
                TAG,
                "home sections=${sections.size} titles=${sections.map { it.title }.take(12)}",
            )
            root
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: Exception) {
            // The shared limiter already holds the server deadline. An extra 30s
            // negative cache swallowed the first recovery after a short cooldown.
            snapshot.homeFailureAt = if (failure is SpotifyRateLimitedException) 0L else System.currentTimeMillis()
            if (cached != null) {
                Log.w(TAG, "home refresh failed (${failure.message}); serving stale home feed")
                cached.second
            } else {
                throw failure
            }
        }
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
        val shows = linkedMapOf<String, SpotifyShow>()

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
        "spotify:show:", "spotify:episode:",
    )
    private val ENTITY_TYPENAMES = setOf("Track", "Album", "Artist", "Playlist", "Show", "Episode")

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
            uri?.startsWith("spotify:show:") == true || uri?.startsWith("spotify:episode:") == true ||
                typeName == "Show" || typeName == "Episode" -> "show"
            // REST objects carry type + id instead of a uri.
            node.str("type") in setOf("track", "album", "artist", "playlist", "show", "episode") ->
                node.str("type")
            else -> null
        } ?: return
        val id = uri?.substringAfterLast(":")?.takeIf { it.isNotBlank() }
            ?: node.str("id")?.takeIf { it.isNotBlank() }
            ?: return
        // The same entity can appear first as a lightweight reference
        // with no artwork (a radio/chart playlist in a header or an
        // association) and later as the full card that carries its
        // cover. First-wins dedupe kept the blank copy, which is why
        // Home's Radio/Charts cards drew empty while Podcasts (whose
        // first copy already has coverArt) showed. Merge instead: a
        // later copy fills whatever the first one was missing.
        when (kind) {
            "track" -> parseTrack(node, id)?.let { parsed ->
                val existing = bag.tracks[id]
                bag.tracks[id] = if (existing == null) parsed else existing.copy(
                    artist = existing.artist.ifBlank { parsed.artist },
                    album = existing.album ?: parsed.album,
                    durationMs = existing.durationMs.takeIf { it > 0 } ?: parsed.durationMs,
                    imageUrl = existing.imageUrl ?: parsed.imageUrl,
                )
            }
            "album" -> parseAlbum(node, id)?.let { parsed ->
                val existing = bag.albums[id]
                bag.albums[id] = if (existing == null) parsed else existing.copy(
                    artist = existing.artist.ifBlank { parsed.artist },
                    imageUrl = existing.imageUrl ?: parsed.imageUrl,
                    releaseType = existing.releaseType ?: parsed.releaseType,
                )
            }
            "artist" -> parseArtist(node, id)?.let { parsed ->
                val existing = bag.artists[id]
                bag.artists[id] = if (existing == null) parsed else existing.copy(
                    imageUrl = existing.imageUrl ?: parsed.imageUrl,
                )
            }
            "playlist" -> parsePlaylist(node, id)?.let { parsed ->
                val existing = bag.playlists[id]
                bag.playlists[id] = if (existing == null) parsed else existing.copy(
                    owner = existing.owner ?: parsed.owner,
                    imageUrl = existing.imageUrl ?: parsed.imageUrl,
                )
            }
            "show", "episode" -> parseShow(node, id)?.let { parsed ->
                val existing = bag.shows[id]
                bag.shows[id] = if (existing == null) parsed else existing.copy(
                    publisher = existing.publisher ?: parsed.publisher,
                    imageUrl = existing.imageUrl ?: parsed.imageUrl,
                )
            }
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
        val name = node.str("name")?.takeIf { it.isNotBlank() }
            // A card in a browse or home shelf states the title on the card,
            // not on the album node inside it. Reading only the node dropped
            // every card that did that, which is why a section could arrive
            // with twenty items and render one.
            ?: node.obj("cardRepresentation")?.titleText()?.takeIf { it.isNotBlank() }
            ?: node.titleText()?.takeIf { it.isNotBlank() }
            ?: return null
        return SpotifyAlbum(
            id = id,
            name = name,
            artist = artistNames(node),
            imageUrl = node.imageUrl(),
            releaseType = (node.str("albumType") ?: node.str("album_type")
                ?: node.str("type")?.takeIf { it.uppercase() in setOf("ALBUM", "SINGLE", "EP", "COMPILATION") })
                ?.uppercase(),
        )
    }

    private fun parseArtist(node: JsonObject, id: String): SpotifyArtist? {
        val name = node.obj("profile")?.str("name")
            ?: node.str("name")?.takeIf { it.isNotBlank() }
            ?: return null
        return SpotifyArtist(id = id, name = name, imageUrl = node.imageUrl())
    }

    private fun parsePlaylist(node: JsonObject, id: String): SpotifyPlaylist? {
        val name = node.str("name")?.takeIf { it.isNotBlank() }
            ?: node.obj("cardRepresentation")?.titleText()?.takeIf { it.isNotBlank() }
            ?: node.titleText()?.takeIf { it.isNotBlank() }
            ?: return null
        return SpotifyPlaylist(
            id = id,
            name = name,
            owner = node.obj("ownerV2")?.obj("data")?.str("name")
                ?: node.obj("owner")?.str("display_name")
                ?: node.obj("owner")?.str("name"),
            imageUrl = node.imageUrl(),
        )
    }

    private fun parseShow(node: JsonObject, id: String): SpotifyShow? {
        val name = node.str("name")?.takeIf { it.isNotBlank() } ?: return null
        return SpotifyShow(
            id = id,
            name = name,
            publisher = node.obj("publisher")?.str("name")
                ?: node.str("publisher")
                ?: node.obj("show")?.str("name"),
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
        fun coverUrl(raw: String?): String? {
            val value = raw?.trim() ?: return null
            if (value.startsWith("https://") || value.startsWith("http://")) return value
            if (value.startsWith("spotify:image:")) {
                val id = value.removePrefix("spotify:image:")
                if (id.length == 40 && id.all { it.digitToIntOrNull(16) != null }) return "https://i.scdn.co/image/$id"
            }
            return null
        }
        fun addSources(sources: JsonArray?) {
            sources?.forEach { element ->
                val source = runCatching { element.jsonObject }.getOrNull()
                    ?: return@forEach
                val url = coverUrl(source.str("url")) ?: coverUrl(source.str("uri")) ?: return@forEach
                candidates += url to (source.int("width") ?: source.int("maxWidth") ?: 0)
            }
        }
        // One image container in any of Spotify's shapes: `sources[]`
        // directly, ImageV2's `data.sources[]`, or a bare `url`.
        fun addContainer(container: JsonObject?) {
            if (container == null) return
            addSources(container.arr("sources"))
            addSources(container.obj("data")?.arr("sources"))
            (coverUrl(container.str("url")) ?: coverUrl(container.str("uri"))
                ?: coverUrl(container.obj("data")?.str("url")) ?: coverUrl(container.obj("data")?.str("uri")))
                ?.takeIf { it.startsWith("http") }
                ?.let { candidates += it to 0 }
        }
        addSources(arr("images"))
        addContainer(obj("albumOfTrack")?.obj("coverArt"))
        addContainer(obj("visualIdentity")?.obj("image"))
        addContainer(obj("picture"))
        addContainer(obj("coverArt"))
        addContainer(obj("artwork"))
        addContainer(obj("visuals")?.obj("avatarImage"))
        addContainer(obj("avatarImage"))
        addContainer(obj("image"))
        // `avatar` as an object rather than the bare string handled above: the
        // profileAttributes answer carries it this way, and reading only the
        // string shape is why a signed-in account drew no photo.
        addContainer(obj("avatar"))
        // Home-feed playlist cards (Radio/Charts especially) often carry
        // no `images` at all: the cover lives under visualIdentity's
        // squareCoverImage (ImageV2), or on the cardRepresentation that
        // wraps the entity. Reading only coverArt/images left those
        // cards blank while podcast shows, which do send coverArt,
        // rendered fine.
        addContainer(obj("visualIdentity")?.obj("squareCoverImage"))
        addContainer(obj("visualIdentity")?.obj("coverImage"))
        addContainer(obj("squareCoverImage"))
        addContainer(obj("coverImage"))
        addContainer(obj("headerImage"))
        obj("cardRepresentation")?.let { card ->
            addContainer(card.obj("coverArt"))
            addContainer(card.obj("artwork"))
            addContainer(card.obj("image"))
            addContainer(card.obj("avatarImage"))
            addContainer(card.obj("visualIdentity")?.obj("squareCoverImage"))
            addContainer(card)
        }
        obj("images")?.arr("items")?.forEach { element ->
            addContainer(runCatching { element.jsonObject }.getOrNull())
        }
        addContainer(obj("images"))
        arr("images")?.firstImageUrl()?.let { candidates += it to 0 }
        arr("icons")?.firstImageUrl()?.let { candidates += it to 0 }
        return candidates.filter { it.second in 300..720 }.minByOrNull { kotlin.math.abs(it.second - 480) }?.first ?: candidates.maxByOrNull { it.second }?.first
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
        val tokens = SpotifyLibrary.tokensOrAnonymous()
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
        // Same shared 429 gate as Pathfinder: a REST call during the
        // cooldown never reaches the network.
        SpotifyLibrary.throwIfRateLimited("REST")
        val request = builder
            .apply { headers().forEach { (name, value) -> header(name, value) } }
            .build()
        SpotifyLibrary.pace("REST")
        val endpoint = "${request.method} ${request.url.encodedPath}"
        val text = Http.client.newCall(request).execute().use { response ->
            val payload = response.body?.string().orEmpty()
            Log.d(TAG, "REST $endpoint HTTP ${response.code}")
            if (response.code == 429) {
                val cooldown = SpotifyLibrary.noteRateLimited(
                    SpotifyLibrary.retryAfterMs(response.header("Retry-After")),
                    "REST",
                )
                throw SpotifyRateLimitedException(
                    cooldown,
                    "Spotify REST $endpoint rate-limited (HTTP 429); " +
                        "retry in ${cooldown / 1000}s",
                )
            }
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
