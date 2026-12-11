package com.music.bitchord.data.canvas

import java.text.Normalizer
import java.util.Locale

/**
 * Which provider a clip came from — read in one place, by
 * [CanvasArtworkPlayer][com.music.bitchord.ui.player.CanvasArtworkPlayer]'s
 * caller, to decide whether the backdrop should keep re-tinting itself off
 * the clip as it loops rather than settling on its first frame. See that
 * call site for why Spotify's Canvas gets the periodic re-tint and the other
 * three don't.
 */
enum class CanvasSource { SPOTIFY, APPLE, OTHER, VIDEO }

/**
 * A looping video that stands in for a track's cover art — what Spotify calls
 * a Canvas and Apple calls motion artwork.
 *
 * [url] is what the player mounts; [fallbackUrl] is tried once if that errors,
 * which is how the Apple provider hands over a second rendition of the same
 * clip when the preferred one won't decode. The three metadata fields are not
 * decoration: providers search by free text and will happily return the wrong
 * album's clip, so [matches] re-checks the answer against what's playing.
 */
data class CanvasArtwork(
    val url: String,
    val fallbackUrl: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val source: CanvasSource = CanvasSource.OTHER,
    /**
     * The same clip framed 3:4, when the provider has one. Only the phone
     * player takes it (it runs the clip under the whole screen); everywhere
     * else keeps the square [url].
     */
    val portraitUrl: String? = null,
    /**
     * Request headers [url]'s fetch must wear — only the official-video
     * fallback sets these (a googlevideo URL is minted for one client
     * identity and refused without it). Empty for every published clip.
     */
    val headers: Map<String, String> = emptyMap(),
    /** Container mime of [url] when the URL itself doesn't say (googlevideo). */
    val mimeType: String? = null,
    /**
     * Where the loop window starts inside [url]. Zero for a published clip;
     * the official-video fallback points it past the video's intro, and the
     * player loops [loopStartMs, loopStartMs + loopWindowMs) instead of
     * the opening seconds.
     */
    val loopStartMs: Long = 0L,
) {
    /**
     * Whether this clip really belongs to the track we asked about.
     *
     * Title and artists must match exactly once punctuation, case and accents
     * are stripped — a near miss here is a different song by the same artist,
     * which is the one failure mode users notice. The album is only held to
     * that standard when both sides know it: BitChord resolves a track's album
     * asynchronously after the player opens, and a track queued from search
     * may never get one, so requiring it outright would mean no canvas at all
     * for most of a session.
     */
    fun matches(wantTitle: String, wantArtist: String, wantAlbum: String?): Boolean {
        // Core titles: catalogue services credit the feature in the title
        // ("Starboy (feat. Daft Punk)") where YouTube Music puts it in the
        // artist line or nowhere, and editions ride along as suffixes.
        // Exact equality rejected most real clips — "No animated clip
        // found" on songs whose clip Apple/Tidal had just returned.
        // A clip carrying no metadata at all cannot be checked against
        // this song; trusting it pinned the previous song's clip (Starboy)
        // over the next (Die For You). Spotify clips are fetched by exact
        // track id, so theirs may stay metadata-less.
        if (title == null && artist == null && source != CanvasSource.SPOTIFY) return false
        val titleOk = title == null || wantTitle.isBlank() ||
            coreTitleForMatch(title) == coreTitleForMatch(wantTitle)

        val titleArtists = splitArtists(wantArtist)
        val ourArtists = splitArtists(artist.orEmpty())
        // Primary-artist overlap, not every credit: services disagree on
        // featuring credits, and requiring all of them rejected hits where
        // one side lists a guest the other folds into the title.
        val artistOk = artist == null || wantArtist.isBlank() ||
            (titleArtists.isNotEmpty() && ourArtists.isNotEmpty() &&
                titleArtists.any { want -> ourArtists.any { it == want } })

        // Album never vetoes a title+artist match: services file the same
        // song under single/deluxe/compilation names, and the veto was
        // "No animated clip found" on songs whose 5-6s Spotify/Apple clip
        // had just been returned. Title+primary-artist is the identity.
        return titleOk && artistOk
    }
}

/**
 * Case, accents and punctuation all differ between YouTube Music, Apple and
 * Tidal for the same release — "Beyoncé - CRAZY IN LOVE (feat. JAY-Z)" against
 * "Beyonce Crazy in Love feat Jay Z". Fold all three away before comparing.
 */
fun String.normalizeForMatch(): String =
    Normalizer.normalize(this, Normalizer.Form.NFD)
        .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
        .lowercase(Locale.ROOT)
        .replace(Regex("[^a-z0-9\\s]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

/**
 * One credit string into its individual artists. Every service picks its own
 * separator — commas, ampersands, "feat.", a bare "x" between collaborators —
 * so comparing the joined strings would fail on formatting alone.
 */
fun splitArtists(raw: String): List<String> =
    raw.split(ARTIST_SEPARATORS)
        .map { it.normalizeForMatch() }
        .filter { it.isNotBlank() }

private val ARTIST_SEPARATORS = Regex(
    "(?:\\s*,\\s*|\\s*&\\s*|\\s+×\\s+|\\s+x\\s+|\\bfeat\\.?\\b|\\bft\\.?\\b|\\bfeaturing\\b|\\bwith\\b)",
    RegexOption.IGNORE_CASE,
)

/**
 * A title/album reduced to its core for matching: featuring credits and
 * edition packaging ("(feat. X)", "[Deluxe]", "- Single", "Remastered")
 * removed, then [normalizeForMatch]. The clip belongs to the song, not to
 * the packaging one service wrapped it in.
 */
fun coreTitleForMatch(raw: String): String = raw
    .replace(Regex("""\((?:feat\.?|ft\.?|featuring|with)[^)]*\)""", RegexOption.IGNORE_CASE), " ")
    .replace(Regex("""\[[^]]*]"""), " ")
    .replace(
        Regex(
            """\b(?:feat\.?|ft\.?|featuring)\b.*$""",
            RegexOption.IGNORE_CASE,
        ),
        " ",
    )
    .replace(
        Regex(
            """\b(?:deluxe|expanded|remastered|remaster|single|ep|version|edit|explicit|clean)\b""",
            RegexOption.IGNORE_CASE,
        ),
        " ",
    )
    .normalizeForMatch()
