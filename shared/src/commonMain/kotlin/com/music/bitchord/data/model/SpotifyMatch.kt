package com.music.bitchord.data.model

/**
 * A Spotify playlist page lists Spotify's tracks first and finds each one's
 * YouTube Music counterpart afterwards. Until then a row carries this prefix
 * on its video id; one with no counterpart carries [SPOTIFY_MISSING_PREFIX].
 * Neither can be played, and the rows say so rather than failing on tap.
 */
const val SPOTIFY_PENDING_PREFIX = "sp:"
const val SPOTIFY_MISSING_PREFIX = "sp-miss:"

/** Still looking for the YouTube Music version of this Spotify track. */
val Song.isMatchPending: Boolean get() = videoId.startsWith(SPOTIFY_PENDING_PREFIX)

/** Looked, and there is no YouTube Music version to play. */
val Song.isMatchMissing: Boolean get() = videoId.startsWith(SPOTIFY_MISSING_PREFIX)

val Song.isUnresolvedSpotify: Boolean get() = isMatchPending || isMatchMissing

/** The Spotify track id behind this row, however the row carries it. */
val Song.spotifyTrackId: String?
    get() = spotifyId?.trim()?.takeIf { it.isNotEmpty() }
        ?: videoId.removePrefix(SPOTIFY_PENDING_PREFIX)
            .takeIf { videoId.startsWith(SPOTIFY_PENDING_PREFIX) && it.isNotBlank() }
        ?: videoId.removePrefix(SPOTIFY_MISSING_PREFIX)
            .takeIf { videoId.startsWith(SPOTIFY_MISSING_PREFIX) && it.isNotBlank() }

/**
 * The link Share and Discord hand out: Spotify is the catalogue, so the
 * track's Spotify page — never a YouTube Music watch link. A row with no
 * Spotify id yet (a local file, an old YouTube-queued row) falls back to a
 * Spotify search for the same title/artist rather than to YouTube.
 */
fun Song.spotifyShareUrl(): String {
    spotifyTrackId?.let { return "https://open.spotify.com/track/$it" }
    val query = listOf(title, artist).filter { it.isNotBlank() }.joinToString(" ")
    return "https://open.spotify.com/search/" + query.spotifyUrlEncode()
}

private fun String.spotifyUrlEncode(): String = buildString {
    for (byte in this@spotifyUrlEncode.encodeToByteArray()) {
        val c = byte.toInt().toChar()
        if (c.isLetterOrDigit() && byte.toInt() in 0..127 || c in "-._~") append(c)
        else append('%').append(byte.toInt().and(0xFF).toString(16).uppercase().padStart(2, '0'))
    }
}
