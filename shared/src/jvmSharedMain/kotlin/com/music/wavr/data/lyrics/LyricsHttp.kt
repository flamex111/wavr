package com.music.wavr.data.lyrics

import com.music.wavr.data.Http
import kotlinx.serialization.json.Json
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Shared plumbing for the lyric providers.
 *
 * They are all raced against each other by [LyricsRepository], so a provider
 * that hangs holds up the whole lookup. [LYRICS_TIMEOUT_SECONDS] is deliberately
 * far shorter than [Http]'s stream-oriented timeouts: a lyric that arrives
 * after the second chorus is of no use to anyone, and the fallbacks behind it
 * are the better answer.
 */
private const val LYRICS_TIMEOUT_SECONDS = 6L

internal const val LYRICS_AGENT = "Wavr (https://github.com/wavr)"

val lyricsJson = Json { ignoreUnknownKeys = true; isLenient = true }

private val client by lazy {
    // Derived from the shared client, so the connection pool and DNS stay
    // common — only the deadline differs.
    Http.client.newBuilder()
        .callTimeout(LYRICS_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .connectTimeout(3, TimeUnit.SECONDS)
        .build()
}

/**
 * Body of a successful GET, or null for a genuine miss (404/204/410).
 * Transient failures (IO/timeout, 429, 5xx) throw so [LyricsRepository]
 * marks the provider NOT_FETCHED instead of false NOT_FOUND.
 */
internal fun lyricsGet(url: String): String? {
    val request = Request.Builder().url(url)
        .header("User-Agent", LYRICS_AGENT)
        .header("Accept", "application/json")
        .build()
    client.newCall(request).execute().use { response ->
        if (response.isSuccessful) {
            return if (response.code == 204) null else response.body?.string()
        }
        if (response.code == 404 || response.code == 410) return null
        if (response.code == 429 || response.code >= 500) {
            throw java.io.IOException("lyrics HTTP ${response.code}")
        }
        return null
    }
}
