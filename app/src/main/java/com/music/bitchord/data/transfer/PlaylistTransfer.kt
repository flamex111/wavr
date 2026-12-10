package com.music.bitchord.data.transfer

/**
 * Playlist transfer formats — M3U8 and JSON out, M3U8 / JSON / CSV / plain
 * list / Apple Music page in.
 *
 * Pure text in, text out: no Android, no network, no Song. The sheet that
 * drives it resolves [TransferTrack]s to playable songs with the same matcher
 * the Spotify import uses, and anything it cannot resolve is reported back
 * rather than silently dropped. A track that already carries a [videoId]
 * (our own JSON export) needs no matching at all.
 */
data class TransferTrack(
    val title: String,
    val artist: String = "",
    val album: String? = null,
    val durationSec: Int? = null,
    /** Set only when the source knew the exact catalogue id (wavr JSON). */
    val videoId: String? = null,
    /** Local file / content URI from an M3U8 line, when there was one. */
    val uri: String? = null,
)

data class TransferPlaylist(
    val title: String,
    val tracks: List<TransferTrack>,
)

object PlaylistTransfer {

    // ---- Export ---------------------------------------------------------

    fun toM3u8(playlist: TransferPlaylist): String = buildString {
        appendLine("#EXTM3U")
        appendLine("#PLAYLIST:${playlist.title}")
        for (track in playlist.tracks) {
            val seconds = track.durationSec?.takeIf { it > 0 } ?: -1
            val label = if (track.artist.isBlank()) track.title
            else "${track.artist} - ${track.title}"
            appendLine("#EXTINF:$seconds,$label")
            // The catalogue id rides along as a comment so a wavr-to-wavr
            // round trip is exact, while other players just see a normal M3U8.
            track.videoId?.takeIf { it.isNotBlank() }?.let { appendLine("#WAVR-ID:$it") }
            appendLine(track.uri?.takeIf { it.isNotBlank() }
                ?: "https://music.youtube.com/watch?v=${track.videoId.orEmpty()}")
        }
    }

    fun toJson(playlist: TransferPlaylist): String = buildString {
        append("{\n  \"app\": \"wavr\",\n  \"version\": 1,\n")
        append("  \"title\": ${jsonString(playlist.title)},\n  \"tracks\": [\n")
        playlist.tracks.forEachIndexed { index, track ->
            append("    {\"title\": ${jsonString(track.title)}, \"artist\": ${jsonString(track.artist)}")
            track.album?.let { append(", \"album\": ${jsonString(it)}") }
            track.durationSec?.let { append(", \"durationSec\": $it") }
            track.videoId?.let { append(", \"videoId\": ${jsonString(it)}") }
            track.uri?.let { append(", \"uri\": ${jsonString(it)}") }
            append("}")
            if (index < playlist.tracks.lastIndex) append(",")
            append("\n")
        }
        append("  ]\n}\n")
    }

    private fun jsonString(value: String): String = buildString {
        append('"')
        for (c in value) when (c) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> if (c < ' ') append("\\u%04x".format(c.code)) else append(c)
        }
        append('"')
    }

    // ---- Import: dispatch ------------------------------------------------

    /** Sniffs [text] and parses it as whichever transfer format it is. */
    fun parse(text: String, fallbackTitle: String = "Imported playlist"): TransferPlaylist {
        val trimmed = text.trim()
        return when {
            trimmed.startsWith("#EXTM3U") || trimmed.contains("#EXTINF:") -> parseM3u8(text, fallbackTitle)
            trimmed.startsWith("{") || trimmed.startsWith("[") -> parseJson(text, fallbackTitle)
            looksLikeCsv(trimmed) -> parseCsv(text, fallbackTitle)
            else -> parsePlainList(text, fallbackTitle)
        }
    }

    fun parseM3u8(text: String, fallbackTitle: String = "Imported playlist"): TransferPlaylist {
        var title = fallbackTitle
        val tracks = mutableListOf<TransferTrack>()
        var pendingLabel: String? = null
        var pendingSeconds: Int? = null
        var pendingId: String? = null
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            when {
                line.startsWith("#PLAYLIST:") ->
                    title = line.removePrefix("#PLAYLIST:").trim().ifBlank { title }
                line.startsWith("#EXTINF:") -> {
                    val rest = line.removePrefix("#EXTINF:")
                    pendingSeconds = rest.substringBefore(',').trim().toIntOrNull()
                        ?.takeIf { it > 0 }
                    pendingLabel = rest.substringAfter(',', "").trim().ifBlank { null }
                }
                line.startsWith("#WAVR-ID:") ->
                    pendingId = line.removePrefix("#WAVR-ID:").trim().ifBlank { null }
                line.isEmpty() || line.startsWith("#") -> Unit
                else -> {
                    val (artist, songTitle) = splitArtistTitle(pendingLabel ?: fileLabel(line))
                    val idFromUrl = pendingId ?: youtubeId(line)
                    tracks += TransferTrack(
                        title = songTitle,
                        artist = artist,
                        durationSec = pendingSeconds,
                        videoId = idFromUrl,
                        uri = line.takeIf { idFromUrl == null },
                    )
                    pendingLabel = null; pendingSeconds = null; pendingId = null
                }
            }
        }
        // An #EXTINF with no following URI (some exporters) still names a song.
        pendingLabel?.let {
            val (artist, songTitle) = splitArtistTitle(it)
            tracks += TransferTrack(songTitle, artist, durationSec = pendingSeconds, videoId = pendingId)
        }
        return TransferPlaylist(title, tracks)
    }

    fun parseJson(text: String, fallbackTitle: String = "Imported playlist"): TransferPlaylist {
        val head = text.substringBefore("\"tracks\"")
        val title = jsonField(head, "title") ?: jsonField(head, "name") ?: fallbackTitle
        val tracks = mutableListOf<TransferTrack>()
        // Each track object is flat in every exporter we accept; scan objects
        // that carry a title/name and read their sibling fields.
        for (obj in flatObjects(text)) {
            val songTitle = jsonField(obj, "title") ?: jsonField(obj, "name") ?: continue
            if (songTitle == title && tracks.isEmpty() && obj.contains("\"tracks\"")) continue
            tracks += TransferTrack(
                title = songTitle,
                artist = jsonField(obj, "artist") ?: jsonField(obj, "artists") ?: "",
                album = jsonField(obj, "album"),
                durationSec = jsonNumber(obj, "durationSec") ?: jsonNumber(obj, "duration"),
                videoId = jsonField(obj, "videoId") ?: jsonField(obj, "id")
                    ?.takeIf { it.length in 6..20 && it.all { c -> c.isLetterOrDigit() || c == '-' || c == '_' } },
                uri = jsonField(obj, "uri") ?: jsonField(obj, "url") ?: jsonField(obj, "path"),
            )
        }
        return TransferPlaylist(title, tracks)
    }

    fun parseCsv(text: String, fallbackTitle: String = "Imported playlist"): TransferPlaylist {
        val lines = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        if (lines.isEmpty()) return TransferPlaylist(fallbackTitle, emptyList())
        val header = splitCsvLine(lines.first()).map { it.lowercase().trim() }
        val hasHeader = header.any { it in CSV_TITLE_KEYS || it in CSV_ARTIST_KEYS }
        val titleIdx = if (hasHeader) header.indexOfFirst { it in CSV_TITLE_KEYS } else 0
        val artistIdx = if (hasHeader) header.indexOfFirst { it in CSV_ARTIST_KEYS } else 1
        val albumIdx = if (hasHeader) header.indexOfFirst { it == "album" } else -1
        val tracks = lines.drop(if (hasHeader) 1 else 0).mapNotNull { line ->
            val cells = splitCsvLine(line)
            val songTitle = cells.getOrNull(titleIdx.coerceAtLeast(0))?.trim().orEmpty()
            if (songTitle.isEmpty()) null else TransferTrack(
                title = songTitle,
                artist = cells.getOrNull(artistIdx)?.trim().orEmpty(),
                album = cells.getOrNull(albumIdx)?.trim()?.ifBlank { null },
            )
        }
        return TransferPlaylist(fallbackTitle, tracks)
    }

    /**
     * One song per line: "Artist - Title", "Title - Artist" is NOT guessed at
     * (the dash convention everywhere else is artist first), a bare title, or
     * a YouTube Music link.
     */
    fun parsePlainList(text: String, fallbackTitle: String = "Imported playlist"): TransferPlaylist {
        val tracks = text.lineSequence().map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .map { line ->
                val id = youtubeId(line)
                if (id != null && line.startsWith("http")) {
                    TransferTrack(title = line, videoId = id)
                } else {
                    val (artist, songTitle) = splitArtistTitle(line)
                    TransferTrack(title = songTitle, artist = artist)
                }
            }.toList()
        return TransferPlaylist(fallbackTitle, tracks)
    }

    // ---- Apple Music ------------------------------------------------------

    fun isAppleMusicPlaylistUrl(input: String): Boolean {
        val text = input.trim().lowercase()
        return (text.contains("music.apple.com") && text.contains("/playlist/")) ||
            text.contains("music.apple.com") && text.contains("pl.")
    }

    /**
     * Tracks out of an Apple Music playlist page's HTML. The page embeds its
     * catalogue as JSON; song entries carry "name" beside "artistName". Best
     * effort by design — if Apple reshapes the page this returns no tracks and
     * the sheet says so instead of importing garbage.
     */
    fun parseAppleMusicPage(html: String): TransferPlaylist {
        val title = Regex("""<meta property="og:title" content="([^"]+)"""")
            .find(html)?.groupValues?.get(1)?.let(::unescapeHtml)
            ?.substringBefore(" by ")?.trim()?.ifBlank { null }
            ?: "Apple Music playlist"
        val tracks = mutableListOf<TransferTrack>()
        val seen = mutableSetOf<String>()
        // JSON-embedded entries: "name":"…","artistName":"…" in either order,
        // within a small window so unrelated fields never pair up.
        val nameThenArtist = Regex(
            """"name"\s*:\s*"((?:[^"\\]|\\.)*)"\s*,\s*"(?:artistName|artist)"\s*:\s*"((?:[^"\\]|\\.)*)"""",
        )
        val artistThenName = Regex(
            """"(?:artistName|artist)"\s*:\s*"((?:[^"\\]|\\.)*)"\s*,\s*"name"\s*:\s*"((?:[^"\\]|\\.)*)"""",
        )
        for (match in nameThenArtist.findAll(html)) {
            addAppleTrack(tracks, seen, match.groupValues[1], match.groupValues[2])
        }
        if (tracks.isEmpty()) for (match in artistThenName.findAll(html)) {
            addAppleTrack(tracks, seen, match.groupValues[2], match.groupValues[1])
        }
        return TransferPlaylist(title, tracks)
    }

    private fun addAppleTrack(
        tracks: MutableList<TransferTrack>,
        seen: MutableSet<String>,
        rawTitle: String,
        rawArtist: String,
    ) {
        val songTitle = unescapeJson(rawTitle).trim()
        val artist = unescapeJson(rawArtist).trim()
        if (songTitle.isEmpty() || artist.isEmpty()) return
        if (!seen.add("${songTitle.lowercase()}|${artist.lowercase()}")) return
        tracks += TransferTrack(title = songTitle, artist = artist)
    }

    // ---- Helpers -----------------------------------------------------------

    private val CSV_TITLE_KEYS = setOf("title", "track", "track name", "song", "name")
    private val CSV_ARTIST_KEYS = setOf("artist", "artists", "artist name", "singer")

    private fun looksLikeCsv(text: String): Boolean {
        val first = text.lineSequence().firstOrNull { it.isNotBlank() } ?: return false
        if (!first.contains(',')) return false
        val cells = splitCsvLine(first).map { it.lowercase().trim() }
        return cells.any { it in CSV_TITLE_KEYS || it in CSV_ARTIST_KEYS } ||
            text.lineSequence().count { it.contains(',') } >= 2
    }

    internal fun splitCsvLine(line: String): List<String> {
        val cells = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                quoted && c == '"' && line.getOrNull(i + 1) == '"' -> { cell.append('"'); i++ }
                c == '"' -> quoted = !quoted
                c == ',' && !quoted -> { cells += cell.toString(); cell.clear() }
                else -> cell.append(c)
            }
            i++
        }
        cells += cell.toString()
        return cells
    }

    /** "Artist - Title" → artist to title; no dash → "" to the whole label. */
    internal fun splitArtistTitle(label: String): Pair<String, String> {
        val dash = label.indexOf(" - ")
        return if (dash > 0) {
            label.substring(0, dash).trim() to label.substring(dash + 3).trim()
        } else {
            "" to label.trim()
        }
    }

    private fun fileLabel(uri: String): String =
        uri.substringAfterLast('/').substringBeforeLast('.')
            .replace('_', ' ').replace("%20", " ").trim()
            .ifBlank { uri }

    private fun youtubeId(value: String): String? {
        val patterns = listOf(
            Regex("""[?&]v=([A-Za-z0-9_-]{6,20})"""),
            Regex("""youtu\.be/([A-Za-z0-9_-]{6,20})"""),
        )
        for (pattern in patterns) pattern.find(value)?.let { return it.groupValues[1] }
        return null
    }

    /** Flat `{…}` objects (no nested braces) in [text] — the track rows. */
    private fun flatObjects(text: String): List<String> =
        Regex("""\{[^{}]*\}""").findAll(text).map { it.value }.toList()

    private fun jsonField(obj: String, key: String): String? =
        Regex(""""$key"\s*:\s*"((?:[^"\\]|\\.)*)"""").find(obj)
            ?.groupValues?.get(1)?.let(::unescapeJson)?.trim()?.ifBlank { null }

    private fun jsonNumber(obj: String, key: String): Int? =
        Regex(""""$key"\s*:\s*(\d+)""").find(obj)?.groupValues?.get(1)?.toIntOrNull()

    private fun unescapeJson(value: String): String = value
        .replace("\\\"", "\"").replace("\\/", "/")
        .replace("\\n", " ").replace("\\t", " ")
        .replace(Regex("""\\u([0-9a-fA-F]{4})""")) {
            it.groupValues[1].toInt(16).toChar().toString()
        }
        .replace("\\\\", "\\")

    private fun unescapeHtml(value: String): String = value
        .replace("&amp;", "&").replace("&quot;", "\"")
        .replace("&#39;", "'").replace("&apos;", "'")
        .replace("&lt;", "<").replace("&gt;", ">")
}
