package com.music.wavr.data.spotify

import com.music.wavr.data.DebugLog as Log
import com.music.wavr.data.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** A Spotify playlist's page id in the detail stack: this plus the playlist id (or [SpotifyLibrary.LIKED_ID]). */
const val SPOTIFY_PAGE_PREFIX = "spotify:playlist:"

data class SpotifyPlaylist(
    val id: String,
    val name: String,
    val owner: String?,
    val imageUrl: String?,
)

/** Spotify answered 429 (or a 429 cooldown is still running): do not retry until [retryAfterMs]. */
class SpotifyRateLimitedException(val retryAfterMs: Long, message: String) :
    IllegalStateException(message)

data class SpotifyTrack(
    val id: String,
    val title: String,
    val artist: String,
    val album: String?,
    val durationMs: Int,
    val imageUrl: String?,

    /** When Spotify says this track was played (recently-played only). */
    val playedAtMs: Long? = null,
)

object SpotifyLibrary {
    private const val TAG = "SpotifyLibrary"
    /** The web player's bearer, and its client token when there is one. */
    class Tokens(val bearer: String, val clientToken: String?)

    /**
     * Where the tokens come from: the phone mints them in a WebView, the desktop in JavaFX's.
     * Null tokens mean signed out or expired.
     */
    fun interface Auth {
        suspend fun tokens(): Tokens?
    }

    /** Installed by each application at start-up; until then every call fails as signed out. */
    @Volatile
    var auth: Auth? = null

    private const val GQL = "https://api-partner.spotify.com/pathfinder/v2/query"
    private const val LIBRARY = "973e511ca44261fda7eebac8b653155e7caee3675abb4fb110cc1b8c78b091c3"
    private const val PLAYLIST = "346811f856fb0b7e4f6c59f8ebea78dd081c6e2fb01b77c954b26259d5fc6763"
    /** The pseudo-playlist id for the Liked Songs collection, which has no playlist uri. */
    const val LIKED_ID = "liked"
    /**
     * The Liked Songs cover: wavr's own mark, not Spotify's purple heart
     * (1.11.61).
     *
     * The collection has no cover of its own, so this used to point at
     * Spotify's `liked-songs-640.png` - a violet-to-purple gradient, the one
     * thing the owner has ruled out of this app's palette. The badge is already
     * served from the project's own site (the Discord card draws it), so it
     * needs no new asset and no new host.
     */
    private const val LIKED_COVER = "https://flamex111.github.io/wavr/assets/1-wavr-badge.png"
    private const val LIKED = "087278b20b743578a6262c2b0b4bcd20d879c503cc359a2285baf083ef944240"
    /** The phone's canvas client sent this one; kept so its requests look unchanged. */
    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/122.0.0.0 Safari/537.36"
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val mediaType = "application/json; charset=utf-8".toMediaType()

    // ---- 429 backoff gate (shared by Pathfinder and REST) ----
    //
    // One gate for every Spotify call: a 429 anywhere (the Made For You /
    // home shelves were the visible victim) parks ALL further Spotify
    // network calls until the cooldown ends, instead of each shelf
    // retrying on its own and keeping the limit alive. Callers serve
    // their stale cache while parked; nothing sleeps or hammers here.
    @Volatile
    private var rateLimitedUntilMs = 0L

    @Volatile
    private var consecutive429 = 0

    /**
     * Milliseconds left in the 429 cooldown, 0 when calls may go out.
     *
     * Public so a screen can say it is rate limited instead of looking empty.
     */
    fun rateLimitRemainingMs(): Long =
        (rateLimitedUntilMs - System.currentTimeMillis()).coerceAtLeast(0L)

    /**
     * Records a 429 and returns the cooldown to honour: Spotify's
     * Retry-After when it sent one, else exponential backoff
     * (2s, 4s, 8s, ... capped at 60s) across consecutive 429s.
     */
    internal fun noteRateLimited(retryAfterMs: Long?): Long {
        val attempt = ++consecutive429
        val exponential = minOf(60_000L, 2_000L shl minOf(attempt - 1, 5))
        // Cap Retry-After too: an uncapped hour-long header parked
        // every Spotify call (Home included) dead on cold start.
        val cooldown = minOf(maxOf(retryAfterMs ?: 0L, exponential), 60_000L)
        rateLimitedUntilMs = System.currentTimeMillis() + cooldown
        Log.w(TAG, "Spotify 429 #$attempt: cooling down ${cooldown}ms (Retry-After=${retryAfterMs}ms)")
        return cooldown
    }

    private fun noteSuccess() {
        if (consecutive429 != 0) consecutive429 = 0
    }

    /** Throws [SpotifyRateLimitedException] without touching the network while cooling down. */
    internal fun throwIfRateLimited(operation: String) {
        val remaining = rateLimitRemainingMs()
        if (remaining > 0) {
            throw SpotifyRateLimitedException(
                remaining,
                "Spotify $operation rate-limited (HTTP 429); retry in ${remaining / 1000}s",
            )
        }
    }

    /** Retry-After as delta-seconds or HTTP-date, in milliseconds. */
    internal fun retryAfterMs(header: String?): Long? {
        val value = header?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        value.toLongOrNull()?.let { return it.coerceAtLeast(0L) * 1000L }
        return runCatching {
            val at = java.time.ZonedDateTime.parse(
                value,
                java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME,
            ).toInstant().toEpochMilli()
            (at - System.currentTimeMillis()).coerceAtLeast(0L)
        }.getOrNull()
    }

    // Playlists cache (1.11.67): Home, Library and the Spotify screen all
    // ask for the same list at launch; without this each ask was its own
    // libraryV3 walk and the burst tripped the shared 429 gate, leaving
    // the Spotify screen busy/empty for the whole cooldown (30-40s).
    // Fresh copy answers with no network; a failed refresh serves stale.
    private class PlaylistSnapshot {
        @Volatile var value: Pair<Long, List<SpotifyPlaylist>>? = null
    }
    @Volatile private var snapshot = PlaylistSnapshot()

    internal fun retirePlaylistSnapshot() { snapshot = PlaylistSnapshot() }

    private val playlistsMutex = kotlinx.coroutines.sync.Mutex()

    /** Every playlist in the library, however many pages it takes. */
    suspend fun playlists(): List<SpotifyPlaylist> {
        val cache = snapshot
        cache.value?.let { (at, cached) ->
            if (System.currentTimeMillis() - at < 5 * 60 * 1000L) return cached
        }
        return playlistsMutex.lock().let {
            try {
                cache.value?.let { (at, cached) ->
                    if (System.currentTimeMillis() - at < 5 * 60 * 1000L) return cached
                }
                try {
                    fetchPlaylists().also { cache.value = System.currentTimeMillis() to it }
                } catch (failure: Exception) {
                    cache.value?.second?.let { stale ->
                        Log.w(TAG, "playlists refresh failed, serving stale: ${failure.message}")
                        return stale
                    }
                    throw failure
                }
            } finally {
                playlistsMutex.unlock()
            }
        }
    }

    private suspend fun fetchPlaylists(): List<SpotifyPlaylist> = withContext(Dispatchers.IO) {
        val headers = authHeaders()
        val collected = mutableListOf<SpotifyPlaylist>()
        var offset = 0
        while (true) {
            val (items, total, raw) = playlistPage(headers, offset)
            collected += items
            offset += raw
            if (raw == 0 || offset >= total) break
        }
        // Liked Songs is not a playlist to Spotify's library query, so it is
        // appended as an ordinary last row of the playlists list rather than
        // depending on it turning up there. It must not lead the list: Home
        // and Library rendered a first row as a hero, which Krishna rejected
        // ("playlist wale mein rahe, sabse pehle nahi", AUDIT-147 §5).
        val result = collected.filterNot { it.id == LIKED_ID } +
            SpotifyPlaylist(id = LIKED_ID, name = "Liked Songs", owner = null, imageUrl = LIKED_COVER)
        Log.d(TAG, "playlists via libraryV3 count=${result.size} (liked appended last)")
        result
    }

    /**
     * Every track of a playlist, however long. [onPage] gets the running list
     * after each page, so a thousand-song playlist fills in as it loads
     * rather than appearing all at once at the end.
     */
    suspend fun tracks(
        playlistId: String,
        onPage: (List<SpotifyTrack>) -> Unit = {},
    ): List<SpotifyTrack> = withContext(Dispatchers.IO) {
        val headers = authHeaders()
        val collected = mutableListOf<SpotifyTrack>()
        var offset = 0
        while (true) {
            val (items, total, raw) = if (playlistId == LIKED_ID) {
                likedPage(headers, offset)
            } else {
                trackPage(headers, playlistId, offset)
            }
            collected += items
            offset += raw
            onPage(collected.toList())
            if (raw == 0 || offset >= total) break
        }
        Log.d(TAG, "tracks $playlistId count=${collected.size}")
        collected
    }

    private fun playlistPage(headers: Map<String, String>, offset: Int): Triple<List<SpotifyPlaylist>, Int, Int> {
        val variables = buildJsonObject {
            putJsonArray("filters") { add("Playlists") }
            put("order", null as String?)
            put("textFilter", "")
            putJsonArray("features") {
                add("LIKED_SONGS")
                add("YOUR_EPISODES_V2")
                add("PRERELEASES")
                add("EVENTS")
            }
            put("limit", 50)
            put("offset", offset)
            put("flatten", true)
            putJsonArray("expandedFolders") {}
            put("folderUri", null as String?)
            put("includeFoldersWhenFlattening", false)
        }
        return parsePlaylistPage(gql("libraryV3", LIBRARY, variables, headers))
    }

    private fun trackPage(
        headers: Map<String, String>,
        playlistId: String,
        offset: Int,
    ): Triple<List<SpotifyTrack>, Int, Int> {
        val variables = buildJsonObject {
            put("uri", "spotify:playlist:$playlistId")
            put("offset", offset)
            put("limit", 100)
            put("enableWatchFeedEntrypoint", false)
        }
        return parseTrackPage(gql("fetchPlaylist", PLAYLIST, variables, headers))
    }

    /**
     * The playlist's cover at its largest. The library list only carries a
     * thumbnail, which looks soft once it fills a playlist page's header, so
     * the page asks for the real image after it opens.
     */
    suspend fun cover(playlistId: String): String? = withContext(Dispatchers.IO) {
        if (playlistId == LIKED_ID) return@withContext LIKED_COVER
        val variables = buildJsonObject {
            put("uri", "spotify:playlist:$playlistId")
            put("offset", 0)
            put("limit", 1)
            put("enableWatchFeedEntrypoint", false)
        }
        val root = gql("fetchPlaylist", PLAYLIST, variables, authHeaders())
        largestSource(root.obj("data")?.obj("playlistV2")?.obj("images"))
    }

    private fun likedPage(headers: Map<String, String>, offset: Int): Triple<List<SpotifyTrack>, Int, Int> {
        val variables = buildJsonObject {
            put("offset", offset)
            put("limit", 100)
        }
        return parseLikedPage(gql("fetchLibraryTracks", LIKED, variables, headers))
    }

    /**
     * One pathfinder persisted query with this session's headers, for
     * [SpotifyCatalog]'s search/home/browse operations. Same endpoint and
     * auth as the library queries above, which are the ones proven on
     * device; failures carry the operation and HTTP code (see [gql]).
     */
    internal suspend fun pathfinder(
        operation: String,
        hash: String,
        variables: JsonObject,
        urgent: Boolean = false,
    ): JsonObject = gql(operation, hash, variables, authHeaders(), urgent)

    /**
     * One libraryV3 page for a single filter ("Albums", "Artists"), for
     * [SpotifyCatalog]'s saved-albums / followed-artists shelves. Same
     * variables shape as the proven playlists page; the caller walks the
     * response defensively, so wrapper shape drift does not empty it.
     */
    internal suspend fun libraryItems(filter: String, limit: Int): JsonObject {
        val variables = buildJsonObject {
            putJsonArray("filters") { add(filter) }
            put("order", null as String?)
            put("textFilter", "")
            putJsonArray("features") {
                add("LIKED_SONGS")
                add("YOUR_EPISODES_V2")
                add("PRERELEASES")
                add("EVENTS")
            }
            put("limit", limit.coerceIn(1, 50))
            put("offset", 0)
            put("flatten", true)
            putJsonArray("expandedFolders") {}
            put("folderUri", null as String?)
            put("includeFoldersWhenFlattening", false)
        }
        return gql("libraryV3", LIBRARY, variables, authHeaders())
            .also { Log.d(TAG, "libraryItems filter=$filter limit=$limit ok") }
    }

    @Volatile
    private var warmedAtMs = 0L

    /**
     * Spotishit warms search when its overlay opens: mint/read the token
     * and open the Pathfinder connection before the first letter, so the
     * first keystroke does not pay token + TLS + DNS. Once a minute.
     */
    internal suspend fun warmSearch() {
        val now = System.currentTimeMillis()
        if (now - warmedAtMs < 60_000L) return
        warmedAtMs = now
        withContext(Dispatchers.IO) {
            runCatching {
                val headers = authHeaders()
                val request = Request.Builder().url(GQL).get()
                    .apply { headers.forEach { (name, value) -> header(name, value) } }
                    .build()
                Http.client.newCall(request).execute().use { it.body?.string() }
            }.onFailure { Log.w(TAG, "search warm failed: ${it.message}") }
        }
    }

    // ---- Anonymous (signed-out / Skip) catalogue token ----
    // Skip sign-in must not mean an empty Home/Search: the web player
    // itself browses signed-out with an anonymous bearer from
    // open.spotify.com/get_access_token. Personal reads (library,
    // recently played) still fail honestly with it; public shelves,
    // categories and search answer.
    @Volatile
    private var anonymousCache: Pair<Long, Tokens>? = null

    internal suspend fun tokensOrAnonymous(): Tokens? =
        auth?.tokens() ?: anonymousTokens()

    private suspend fun anonymousTokens(): Tokens? {
        anonymousCache?.let { (expiresAt, tokens) ->
            if (System.currentTimeMillis() < expiresAt - 60_000L) return tokens
        }
        return runCatching {
            val request = Request.Builder()
                .url("https://open.spotify.com/get_access_token?reason=transport&productType=web_player")
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .get()
                .build()
            Http.client.newCall(request).execute().use { response ->
                val payload = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    Log.w(TAG, "anonymous token HTTP ${response.code}")
                    return@use null
                }
                val root = json.parseToJsonElement(payload).jsonObject
                val bearer = root["accessToken"]?.jsonPrimitive?.contentOrNull
                    ?.takeIf { it.isNotBlank() } ?: return@use null
                val expiresAt = root["accessTokenExpirationTimestampMs"]
                    ?.jsonPrimitive?.contentOrNull?.toLongOrNull()
                    ?: (System.currentTimeMillis() + 30 * 60 * 1000L)
                Tokens(bearer, null).also {
                    anonymousCache = expiresAt to it
                    Log.d(TAG, "anonymous Spotify token minted (signed-out catalogue)")
                }
            }
        }.onFailure { Log.w(TAG, "anonymous token failed: ${it.message}") }
            .getOrNull()
    }

    private suspend fun authHeaders(): Map<String, String> {
        val tokens = tokensOrAnonymous()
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

    // 1.11.54 pacing: Home fires a dozen shelves at once; back-to-back
    // Pathfinder starts tripped Spotify's 429 (libraryV3 screenshot).
    // Reserve start slots 250ms apart; calls still overlap in flight.
    private val paceLock = Any()
    private var nextSlotMs = 0L

    private fun pace() {
        val wait = synchronized(paceLock) {
            val now = System.currentTimeMillis()
            val start = maxOf(now, nextSlotMs)
            nextSlotMs = start + 250L
            start - now
        }
        if (wait > 0) Thread.sleep(wait)
    }

    private fun gql(operation: String, hash: String, variables: JsonObject, headers: Map<String, String>, urgent: Boolean = false): JsonObject {
        // One in-place 429 retry: wait out a short cooldown and ask
        // again instead of surfacing "rate-limited; retry in 6s" raw.
        var retried = false
        while (true) {
            try {
                return gqlOnce(operation, hash, variables, headers, urgent)
            } catch (limited: SpotifyRateLimitedException) {
                if (urgent || retried || limited.retryAfterMs > 10_000L) throw limited
                retried = true
                Log.w(TAG, "$operation 429; waiting ${limited.retryAfterMs}ms, one retry")
                Thread.sleep(limited.retryAfterMs + 250L)
            }
        }
    }

    private fun gqlOnce(operation: String, hash: String, variables: JsonObject, headers: Map<String, String>, urgent: Boolean = false): JsonObject {
        // Urgent = typing suggestions, the Spotishit way: no 250ms pace
        // slot and no shared-cooldown gate. A keystroke answer that waits
        // behind Home shelves or a cooldown is the slow search Krishna
        // sees; a refused suggestion just leaves the prefix rows up.
        if (!urgent) {
            throwIfRateLimited(operation)
            pace()
        }
        val body = buildJsonObject {
            put("variables", variables)
            put("operationName", operation)
            putJsonObject("extensions") {
                putJsonObject("persistedQuery") {
                    put("version", 1)
                    put("sha256Hash", hash)
                }
            }
        }
        val request = Request.Builder()
            .url(GQL)
            .post(body.toString().toRequestBody(mediaType))
            .apply { headers.forEach { (name, value) -> header(name, value) } }
            .build()
        val text = Http.client.newCall(request).execute().use { response ->
            val payload = response.body?.string().orEmpty()
            if (response.code == 429) {
                if (urgent) {
                    // A refused suggestion must not park the whole app.
                    throw SpotifyRateLimitedException(
                        retryAfterMs(response.header("Retry-After")) ?: 2_000L,
                        "Spotify $operation rate-limited (HTTP 429)",
                    )
                }
                val cooldown = noteRateLimited(retryAfterMs(response.header("Retry-After")))
                throw SpotifyRateLimitedException(
                    cooldown,
                    "Spotify $operation rate-limited (HTTP 429); retry in ${cooldown / 1000}s",
                )
            }
            if (!response.isSuccessful) {
                if (response.code == 401) anonymousCache = null
                // Never silent: a rotated persisted-query hash, an expired
                // session and a rate limit all used to read as "empty".
                Log.w(
                    TAG,
                    "pathfinder $operation HTTP ${response.code}: " +
                        payload.replace(Regex("\\s+"), " ").take(300),
                )
                throw IllegalStateException(
                    "Spotify $operation failed (HTTP ${response.code})",
                )
            }
            payload
        }
        noteSuccess()
        val root = json.parseToJsonElement(text).jsonObject
        val error = root.arr("errors")?.firstOrNull()?.jsonObject?.str("message")
        if (!error.isNullOrBlank()) {
            Log.w(TAG, "pathfinder $operation GraphQL error: $error")
            throw IllegalStateException("Spotify $operation failed: $error")
        }
        return root
    }
}

/** The playlists kept, the library's total, and how many entries the page held before filtering. */
internal fun parsePlaylistPage(root: JsonObject): Triple<List<SpotifyPlaylist>, Int, Int> {
    val library = root.obj("data")?.obj("me")?.obj("libraryV3")
        ?: throw IllegalStateException("Spotify library response was empty")
    val rawItems = library.arr("items").orEmpty()
    val items = rawItems.mapNotNull { element ->
        val wrapper = element.jsonObject.obj("item") ?: return@mapNotNull null
        val typeName = wrapper.str("__typename").orEmpty()
        if (!typeName.contains("Playlist", ignoreCase = true)) return@mapNotNull null
        val data = wrapper.obj("data") ?: return@mapNotNull null
        if (data.str("__typename") != "Playlist") return@mapNotNull null
        val uri = wrapper.str("_uri") ?: return@mapNotNull null
        val name = data.str("name").orEmpty()
        if (name.isBlank()) return@mapNotNull null
        SpotifyPlaylist(
            id = uri.substringAfterLast(":"),
            name = name,
            owner = data.obj("ownerV2")?.obj("data")?.str("name"),
            imageUrl = coverUrl(data.obj("images")),
        )
    }
    return Triple(items, library.int("totalCount") ?: rawItems.size, rawItems.size)
}

/** The tracks kept, the playlist's total, and how many entries the page held before filtering. */
internal fun parseTrackPage(root: JsonObject): Triple<List<SpotifyTrack>, Int, Int> {
    val content = root.obj("data")?.obj("playlistV2")?.obj("content")
        ?: throw IllegalStateException("Spotify playlist response was empty")
    val rawItems = content.arr("items").orEmpty()
    val items = rawItems.mapNotNull { element ->
        val data = element.jsonObject.obj("itemV2")?.obj("data") ?: return@mapNotNull null
        val title = data.str("name").orEmpty()
        if (title.isBlank()) return@mapNotNull null
        val uri = data.str("uri") ?: data.str("_uri") ?: return@mapNotNull null
        val artist = data.obj("artists")?.arr("items").orEmpty().mapNotNull { artist ->
            artist.jsonObject.obj("profile")?.str("name")?.takeIf { it.isNotBlank() }
        }.joinToString(", ")
        val album = data.obj("albumOfTrack")
        SpotifyTrack(
            id = uri.substringAfterLast(":"),
            title = title,
            artist = artist,
            album = album?.str("name"),
            durationMs = data.obj("duration")?.int("totalMilliseconds") ?: 0,
            imageUrl = album?.obj("coverArt")?.arr("sources")?.lastUrl(),
        )
    }
    return Triple(items, content.int("totalCount") ?: rawItems.size, rawItems.size)
}

/** The Liked Songs page: `me.library.tracks`, each entry wrapping the track under `track`. */
internal fun parseLikedPage(root: JsonObject): Triple<List<SpotifyTrack>, Int, Int> {
    val tracks = root.obj("data")?.obj("me")?.obj("library")?.obj("tracks")
        ?: throw IllegalStateException("Spotify liked songs response was empty")
    val rawItems = tracks.arr("items").orEmpty()
    val items = rawItems.mapNotNull { element ->
        val wrapper = element.jsonObject.obj("track") ?: return@mapNotNull null
        val data = wrapper.obj("data") ?: return@mapNotNull null
        val title = data.str("name").orEmpty()
        if (title.isBlank()) return@mapNotNull null
        val uri = wrapper.str("_uri") ?: data.str("uri") ?: return@mapNotNull null
        val album = data.obj("albumOfTrack")
        SpotifyTrack(
            id = uri.substringAfterLast(":"),
            title = title,
            artist = data.obj("artists")?.arr("items").orEmpty().mapNotNull { artist ->
                artist.jsonObject.obj("profile")?.str("name")?.takeIf { it.isNotBlank() }
            }.joinToString(", "),
            album = album?.str("name"),
            durationMs = (data.obj("trackDuration") ?: data.obj("duration"))?.int("totalMilliseconds") ?: 0,
            imageUrl = album?.obj("coverArt")?.arr("sources")?.lastUrl(),
        )
    }
    return Triple(items, tracks.int("totalCount") ?: rawItems.size, rawItems.size)
}

/**
 * The widest source of an image's first entry. Spotify lists a playlist's
 * sizes in no fixed order — a 60px thumbnail can come last — so the list is
 * read by width rather than by position.
 */
private fun largestSource(images: JsonObject?): String? =
    images?.arr("items")?.firstOrNull()?.jsonObject?.arr("sources")
        ?.mapNotNull { source ->
            val url = source.jsonObject.str("url") ?: return@mapNotNull null
            url to (source.jsonObject.int("width") ?: 0)
        }
        ?.maxByOrNull { it.second }
        ?.first

private fun coverUrl(images: JsonObject?): String? = largestSource(images)

private fun JsonArray.lastUrl(): String? =
    mapNotNull { it.jsonObject.str("url") }.lastOrNull()

private fun JsonObject.obj(key: String): JsonObject? =
    this[key]?.takeIf { it !is JsonNull }?.let { runCatching { it.jsonObject }.getOrNull() }

private fun JsonObject.arr(key: String): JsonArray? =
    this[key]?.takeIf { it !is JsonNull }?.let { runCatching { it.jsonArray }.getOrNull() }

private fun JsonObject.str(key: String): String? =
    this[key]?.takeIf { it !is JsonNull }
        ?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }

private fun JsonObject.int(key: String): Int? =
    this[key]?.takeIf { it !is JsonNull }
        ?.let { runCatching { it.jsonPrimitive.intOrNull }.getOrNull() }
