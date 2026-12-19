package com.music.bitchord.data.spotify

import com.music.bitchord.data.Http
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
import okhttp3.HttpUrl.Companion.toHttpUrl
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
 * Spotify as wavr's primary catalogue (1.11.44): search, home shelves and
 * library collections come from the signed-in account through the same web
 * player bearer [SpotifyLibrary] already mints from the `sp_dc` cookie.
 * YouTube Music is no longer the catalogue behind Home/Search/Library when
 * Spotify is connected; it remains the audio-match target and the only
 * source of the official music/lyrics video on convert-to-video.
 *
 * Idea credited to Spotishit (obeliskbots, AGPL-3.0) — reimplemented here
 * against Spotify's public Web API shapes, no Spotishit code copied.
 */
object SpotifyCatalog {
    private const val API = "https://api.spotify.com/v1"
    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/122.0.0.0 Safari/537.36"
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val mediaType = "application/json; charset=utf-8".toMediaType()

    /** True once a Spotify session cookie is stored and tokens can be minted. */
    suspend fun connected(): Boolean = SpotifyLibrary.auth?.tokens() != null

    suspend fun account(): SpotifyAccount = withContext(Dispatchers.IO) {
        val root = get("$API/me")
        SpotifyAccount(
            id = root.str("id").orEmpty(),
            name = root.str("display_name"),
            imageUrl = root.arr("images")?.firstImageUrl(),
        )
    }

    suspend fun search(query: String, limit: Int = 20): SpotifySearchResults =
        withContext(Dispatchers.IO) {
            val url = "$API/search".toHttpUrl().newBuilder()
                .addQueryParameter("q", query)
                .addQueryParameter("type", "track,album,artist,playlist")
                .addQueryParameter("limit", limit.coerceIn(1, 50).toString())
                .build()
            val root = get(url.toString())
            SpotifySearchResults(
                tracks = root.obj("tracks")?.arr("items").orEmpty()
                    .mapNotNull { parseTrack(it.jsonObject) },
                albums = root.obj("albums")?.arr("items").orEmpty()
                    .mapNotNull { parseAlbum(it.jsonObject) },
                artists = root.obj("artists")?.arr("items").orEmpty()
                    .mapNotNull { parseArtist(it.jsonObject) },
                playlists = root.obj("playlists")?.arr("items").orEmpty()
                    .mapNotNull { element ->
                        val item = element.jsonObject
                        val id = item.str("id") ?: return@mapNotNull null
                        val name = item.str("name")?.takeIf { it.isNotBlank() }
                            ?: return@mapNotNull null
                        SpotifyPlaylist(
                            id = id,
                            name = name,
                            owner = item.obj("owner")?.str("display_name"),
                            imageUrl = item.arr("images")?.firstImageUrl(),
                        )
                    },
            )
        }

    suspend fun topTracks(limit: Int = 20): List<SpotifyTrack> = withContext(Dispatchers.IO) {
        get("$API/me/top/tracks?limit=${limit.coerceIn(1, 50)}&time_range=short_term")
            .arr("items").orEmpty().mapNotNull { parseTrack(it.jsonObject) }
    }

    suspend fun recentlyPlayed(limit: Int = 20): List<SpotifyTrack> =
        withContext(Dispatchers.IO) {
            val items = get("$API/me/player/recently-played?limit=${limit.coerceIn(1, 50)}")
                .arr("items").orEmpty()
            // The same track played twice is one card, not two.
            items.mapNotNull { it.jsonObject.obj("track")?.let(::parseTrack) }
                .distinctBy { it.id }
        }

/** New releases (albums) for Home — Spotify browse, market from token. */
    suspend fun newReleases(limit: Int = 20): List<SpotifyAlbum> =
        withContext(Dispatchers.IO) {
            get("$API/browse/new-releases?limit=${limit.coerceIn(1, 50)}")
                .obj("albums")?.arr("items").orEmpty()
                .mapNotNull { parseAlbum(it.jsonObject) }
        }

    /** Trending/featured playlists for Home. Empty when Spotify refuses. */
    suspend fun featuredPlaylists(limit: Int = 20): List<SpotifyPlaylist> =
        withContext(Dispatchers.IO) {
            get("$API/browse/featured-playlists?limit=${limit.coerceIn(1, 50)}")
                .obj("playlists")?.arr("items").orEmpty()
                .mapNotNull { parsePlaylist(it.jsonObject) }
        }

    /** Explore categories (Mood, Workout, Party, ...). */
    suspend fun categories(limit: Int = 50): List<SpotifyCategory> =
        withContext(Dispatchers.IO) {
            get("$API/browse/categories?limit=${limit.coerceIn(1, 50)}")
                .obj("categories")?.arr("items").orEmpty()
                .mapNotNull { element ->
                    val item = element.jsonObject
                    val id = item.str("id") ?: return@mapNotNull null
                    val name = item.str("name")?.takeIf { it.isNotBlank() }
                        ?: return@mapNotNull null
                    SpotifyCategory(id, name, item.arr("icons")?.firstImageUrl())
                }
        }

    /** Playlists inside one Explore category. */
    suspend fun categoryPlaylists(categoryId: String, limit: Int = 30): List<SpotifyPlaylist> =
        withContext(Dispatchers.IO) {
            get("$API/browse/categories/$categoryId/playlists?limit=${limit.coerceIn(1, 50)}")
                .obj("playlists")?.arr("items").orEmpty()
                .mapNotNull { parsePlaylist(it.jsonObject) }
        }

    private fun parsePlaylist(item: JsonObject): SpotifyPlaylist? {
        val id = item.str("id") ?: return null
        val name = item.str("name")?.takeIf { it.isNotBlank() } ?: return null
        return SpotifyPlaylist(
            id = id,
            name = name,
            owner = item.obj("owner")?.str("display_name"),
            imageUrl = item.arr("images")?.firstImageUrl(),
        )
    }

    suspend fun savedAlbums(limit: Int = 30): List<SpotifyAlbum> =
        withContext(Dispatchers.IO) {
            get("$API/me/albums?limit=${limit.coerceIn(1, 50)}")
                .arr("items").orEmpty()
                .mapNotNull { it.jsonObject.obj("album")?.let(::parseAlbum) }
        }

    suspend fun followedArtists(limit: Int = 30): List<SpotifyArtist> =
        withContext(Dispatchers.IO) {
            get("$API/me/following?type=artist&limit=${limit.coerceIn(1, 50)}")
                .obj("artists")?.arr("items").orEmpty()
                .mapNotNull { parseArtist(it.jsonObject) }
        }

    /** Every track of an album; simplified track objects carry no cover of their own. */
    suspend fun albumTracks(
        albumId: String,
        albumName: String? = null,
        imageUrl: String? = null,
    ): List<SpotifyTrack> = withContext(Dispatchers.IO) {
        val collected = mutableListOf<SpotifyTrack>()
        var next: String? = "$API/albums/$albumId/tracks?limit=50"
        while (next != null) {
            val root = get(next)
            collected += root.arr("items").orEmpty().mapNotNull { element ->
                parseTrack(element.jsonObject)?.copy(
                    album = albumName,
                    imageUrl = imageUrl,
                )
            }
            next = root.str("next")
        }
        collected
    }

    suspend fun artistTopTracks(artistId: String): List<SpotifyTrack> =
        withContext(Dispatchers.IO) {
            get("$API/artists/$artistId/top-tracks?market=from_token")
                .arr("tracks").orEmpty().mapNotNull { parseTrack(it.jsonObject) }
        }

    suspend fun isLiked(trackId: String): Boolean = withContext(Dispatchers.IO) {
        val root = get("$API/me/tracks/contains?ids=$trackId")
        root.toString().contains("true")
    }

    /** Like/unlike on Spotify itself (Liked Songs), not on YouTube Music. */
    suspend fun setLiked(trackId: String, liked: Boolean) {
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url("$API/me/tracks?ids=$trackId")
                .apply {
                    if (liked) put("".toRequestBody(mediaType))
                    else delete("".toRequestBody(mediaType))
                }
            execute(request)
        }
    }

    suspend fun addToPlaylist(playlistId: String, trackIds: List<String>) {
        if (trackIds.isEmpty()) return
        withContext(Dispatchers.IO) {
            val body = buildJsonObject {
                putJsonArray("uris") { trackIds.forEach { add("spotify:track:$it") } }
            }
            execute(
                Request.Builder()
                    .url("$API/playlists/$playlistId/tracks")
                    .post(body.toString().toRequestBody(mediaType)),
            )
        }
    }

    suspend fun removeFromPlaylist(playlistId: String, trackId: String) {
        withContext(Dispatchers.IO) {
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
        root.str("id") ?: throw IllegalStateException("Spotify playlist create returned no id")
    }

    suspend fun setAlbumSaved(albumId: String, saved: Boolean) {
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url("$API/me/albums?ids=$albumId")
                .apply {
                    if (saved) put("".toRequestBody(mediaType))
                    else delete("".toRequestBody(mediaType))
                }
            execute(request)
        }
    }

    suspend fun setArtistFollowed(artistId: String, followed: Boolean) {
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url("$API/me/following?type=artist&ids=$artistId")
                .apply {
                    if (followed) put("".toRequestBody(mediaType))
                    else delete("".toRequestBody(mediaType))
                }
            execute(request)
        }
    }

    private fun parseTrack(item: JsonObject): SpotifyTrack? {
        val id = item.str("id") ?: return null
        val title = item.str("name")?.takeIf { it.isNotBlank() } ?: return null
        val album = item.obj("album")
        return SpotifyTrack(
            id = id,
            title = title,
            artist = item.arr("artists").orEmpty()
                .mapNotNull { it.jsonObject.str("name")?.takeIf { name -> name.isNotBlank() } }
                .joinToString(", "),
            album = album?.str("name"),
            durationMs = item.int("duration_ms") ?: 0,
            imageUrl = album?.arr("images")?.firstImageUrl(),
        )
    }

    private fun parseAlbum(item: JsonObject): SpotifyAlbum? {
        val id = item.str("id") ?: return null
        val name = item.str("name")?.takeIf { it.isNotBlank() } ?: return null
        return SpotifyAlbum(
            id = id,
            name = name,
            artist = item.arr("artists").orEmpty()
                .mapNotNull { it.jsonObject.str("name")?.takeIf { n -> n.isNotBlank() } }
                .joinToString(", "),
            imageUrl = item.arr("images")?.firstImageUrl(),
        )
    }

    private fun parseArtist(item: JsonObject): SpotifyArtist? {
        val id = item.str("id") ?: return null
        val name = item.str("name")?.takeIf { it.isNotBlank() } ?: return null
        return SpotifyArtist(
            id = id,
            name = name,
            imageUrl = item.arr("images")?.firstImageUrl(),
        )
    }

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
        val text = Http.client.newCall(request).execute().use { response ->
            val payload = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException(
                    if (response.code == 401) "Spotify sign-in expired"
                    else "Spotify request failed (${response.code})",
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
        this[key]?.takeIf { it !is JsonNull }?.let { runCatching { it.jsonObject }.getOrNull() }

    private fun JsonObject.arr(key: String): JsonArray? =
        this[key]?.takeIf { it !is JsonNull }?.let { runCatching { it.jsonArray }.getOrNull() }

    private fun JsonObject.str(key: String): String? =
        this[key]?.takeIf { it !is JsonNull }?.jsonPrimitive?.contentOrNull

    private fun JsonObject.int(key: String): Int? =
        this[key]?.takeIf { it !is JsonNull }?.jsonPrimitive?.intOrNull
}
