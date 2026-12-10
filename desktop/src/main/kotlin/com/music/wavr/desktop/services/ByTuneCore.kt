package com.music.wavr.desktop.services

import com.music.bitchord.data.model.Song
import com.music.wavr.desktop.storage.DesktopPaths
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.DataLine
import javax.sound.sampled.SourceDataLine

/**
 * ByTune-inspired desktop extras: pure logic + tiny file stores.
 * Everything here is local-only and lives under [DesktopPaths.dataDir],
 * in wavr's own files (no settings-schema change, so old installs and
 * backups keep loading exactly as before).
 */
object ByTuneStore {
    private fun file(name: String) = File(DesktopPaths.dataDir, name)

    // ---- simple key=value prefs (reduced motion, output device, folders) ----
    @Synchronized
    fun pref(key: String, default: String = ""): String = runCatching {
        file("bytune-prefs.txt").takeIf { it.isFile }?.readLines()
            ?.firstOrNull { it.startsWith("$key=") }?.substringAfter('=') ?: default
    }.getOrDefault(default)

    @Synchronized
    fun putPref(key: String, value: String) {
        runCatching {
            val f = file("bytune-prefs.txt"); f.parentFile?.mkdirs()
            val lines = (if (f.isFile) f.readLines() else emptyList())
                .filterNot { it.startsWith("$key=") } + "$key=$value"
            f.writeText(lines.joinToString("\n") + "\n")
        }
    }

    var reducedMotion: Boolean
        get() = pref("reducedMotion") == "1"
        set(v) = putPref("reducedMotion", if (v) "1" else "0")

    var outputDevice: String
        get() = pref("outputDevice")
        set(v) = putPref("outputDevice", v)

    var localFolders: List<String>
        get() = pref("localFolders").split('|').filter { it.isNotBlank() }
        set(v) = putPref("localFolders", v.joinToString("|"))

    // ---- per-song lyrics timing nudge (ms), persisted ----
    @Synchronized
    fun lyricsNudgeMs(videoId: String): Int = runCatching {
        file("lyrics-nudge.txt").takeIf { it.isFile }?.readLines()
            ?.firstOrNull { it.startsWith("$videoId=") }?.substringAfter('=')?.toIntOrNull() ?: 0
    }.getOrDefault(0)

    @Synchronized
    fun setLyricsNudgeMs(videoId: String, ms: Int) {
        runCatching {
            val f = file("lyrics-nudge.txt"); f.parentFile?.mkdirs()
            val lines = (if (f.isFile) f.readLines() else emptyList())
                .filterNot { it.startsWith("$videoId=") } +
                if (ms == 0) emptyList() else listOf("$videoId=${ms.coerceIn(-10_000, 10_000)}")
            f.writeText(lines.joinToString("\n") + if (lines.isEmpty()) "" else "\n")
        }
    }

    // ---- play / skip learning for Home ----
    /** kind: "play" (heard most of it) or "skip" (left early). */
    @Synchronized
    fun recordTaste(kind: String, song: Song) {
        runCatching {
            val f = file("taste-events.txt"); f.parentFile?.mkdirs()
            f.appendText("$kind\t${song.artist.replace('\t', ' ')}\t${song.title.replace('\t', ' ')}\t${song.videoId}\n")
        }
    }

    /** artist (lowercase) -> score; a full play is +2, an early skip is -3. */
    fun tasteScores(): Map<String, Int> = runCatching {
        val scores = mutableMapOf<String, Int>()
        file("taste-events.txt").takeIf { it.isFile }?.readLines()?.forEach { line ->
            val p = line.split('\t'); if (p.size < 2) return@forEach
            val delta = if (p[0] == "skip") -3 else 2
            scores[p[1].lowercase()] = (scores[p[1].lowercase()] ?: 0) + delta
        }
        scores
    }.getOrDefault(emptyMap())

    fun topArtists(limit: Int = 5): List<String> =
        tasteScores().entries.filter { it.value > 0 }.sortedByDescending { it.value }
            .take(limit).map { it.key }
}

/** Output devices Java Sound can actually open (the FFmpeg engine's sink). */
object OutputDevices {
    fun names(): List<String> = runCatching {
        val info = DataLine.Info(SourceDataLine::class.java, null)
        AudioSystem.getMixerInfo().filter { runCatching { AudioSystem.getMixer(it).isLineSupported(info) }.getOrDefault(false) }
            .map { it.name }.distinct()
    }.getOrDefault(emptyList())
}

// ---------------------------------------------------------------- playlists

data class ImportedTrack(
    val title: String,
    val artist: String = "",
    val album: String? = null,
    val videoId: String? = null,
    val localPath: String? = null,
)

object PlaylistIO {
    fun exportM3u8(name: String, songs: List<Song>): String = buildString {
        appendLine("#EXTM3U")
        appendLine("#PLAYLIST:$name")
        songs.forEach { s ->
            appendLine("#EXTINF:-1,${s.artist} - ${s.title}")
            appendLine(s.localPath ?: s.localUri ?: "https://music.youtube.com/watch?v=${s.videoId}")
        }
    }

    fun exportJson(name: String, songs: List<Song>): String = buildString {
        append("{\"name\":").append(jsonStr(name)).append(",\"tracks\":[")
        songs.forEachIndexed { i, s ->
            if (i > 0) append(',')
            append("{\"title\":").append(jsonStr(s.title))
                .append(",\"artist\":").append(jsonStr(s.artist))
                .append(",\"album\":").append(s.albumName?.let(::jsonStr) ?: "null")
                .append(",\"videoId\":").append(jsonStr(s.videoId))
                .append(",\"localPath\":").append(s.localPath?.let(::jsonStr) ?: "null")
                .append('}')
        }
        append("]}")
    }

    private fun jsonStr(s: String): String =
        "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\""

    /**
     * One parser for everything a listener might bring: m3u/m3u8, wavr JSON,
     * CSV (title,artist[,album] with or without a header — Spotify/Apple
     * exports), Apple Music Library.xml (plist), and a plain list
     * ("Title - Artist", "Artist - Title" is NOT guessed: list lines are
     * read as Title - Artist, tabs as Title<TAB>Artist).
     */
    fun parse(text: String, fileName: String = ""): List<ImportedTrack> {
        val t = text.trim()
        return when {
            t.startsWith("#EXTM3U") || fileName.endsWith(".m3u", true) || fileName.endsWith(".m3u8", true) -> parseM3u(t)
            t.startsWith("{") || t.startsWith("[") -> parseJson(t)
            t.contains("<plist") || t.contains("<key>Tracks</key>") -> parseAppleXml(t)
            else -> parseDelimited(t)
        }.filter { it.title.isNotBlank() }
    }

    private fun parseM3u(t: String): List<ImportedTrack> {
        val out = mutableListOf<ImportedTrack>()
        var pending: ImportedTrack? = null
        t.lines().forEach { raw ->
            val line = raw.trim()
            when {
                line.startsWith("#EXTINF:") -> {
                    val meta = line.substringAfter(',').trim()
                    val parts = meta.split(" - ", limit = 2)
                    pending = if (parts.size == 2) ImportedTrack(parts[1].trim(), parts[0].trim())
                    else ImportedTrack(meta)
                }
                line.isNotBlank() && !line.startsWith("#") -> {
                    val vid = Regex("""[?&]v=([\w-]{6,})""").find(line)?.groupValues?.get(1)
                    val base = pending ?: ImportedTrack(File(line).nameWithoutExtension)
                    out += base.copy(
                        videoId = vid,
                        localPath = if (vid == null && !line.startsWith("http")) line else null,
                    )
                    pending = null
                }
            }
        }
        pending?.let { out += it }
        return out
    }

    private fun parseJson(t: String): List<ImportedTrack> {
        // Field-scanning parse: tolerant of wavr's own export and of
        // Spotify/Apple JSON dumps that use name/trackName/artistName keys.
        val objects = Regex("""\{[^{}]*\}""").findAll(t).map { it.value }.toList()
        fun field(obj: String, vararg keys: String): String? = keys.firstNotNullOfOrNull { k ->
            Regex(""""$k"\s*:\s*"((?:[^"\\]|\\.)*)"""").find(obj)?.groupValues?.get(1)
                ?.replace("\\\"", "\"")?.replace("\\\\", "\\")
        }
        return objects.mapNotNull { obj ->
            val title = field(obj, "title", "trackName", "name", "song") ?: return@mapNotNull null
            ImportedTrack(
                title = title,
                artist = field(obj, "artist", "artistName", "artists") ?: "",
                album = field(obj, "album", "albumName"),
                videoId = field(obj, "videoId"),
                localPath = field(obj, "localPath", "path"),
            )
        }
    }

    private fun parseAppleXml(t: String): List<ImportedTrack> {
        val out = mutableListOf<ImportedTrack>()
        Regex("""<key>Name</key>\s*<string>([^<]*)</string>""").findAll(t).forEach { m ->
            val tail = t.substring(m.range.last, minOf(t.length, m.range.last + 1200))
            fun key(k: String) = Regex("""<key>$k</key>\s*<string>([^<]*)</string>""")
                .find(tail)?.groupValues?.get(1)?.let(::xmlUnescape)
            out += ImportedTrack(
                title = xmlUnescape(m.groupValues[1]),
                artist = key("Artist") ?: "",
                album = key("Album"),
            )
        }
        return out
    }

    private fun xmlUnescape(s: String) = s.replace("&amp;", "&").replace("&lt;", "<")
        .replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'")

    private fun parseDelimited(t: String): List<ImportedTrack> {
        val lines = t.lines().map { it.trim() }.filter { it.isNotBlank() }
        if (lines.isEmpty()) return emptyList()
        val first = lines.first().lowercase()
        val hasHeader = first.contains("title") || first.contains("track") || first.contains("name")
        val body = if (hasHeader) lines.drop(1) else lines
        return body.map { line ->
            when {
                line.contains('\t') -> line.split('\t').let {
                    ImportedTrack(it[0].trim(), it.getOrElse(1) { "" }.trim(), it.getOrNull(2)?.trim())
                }
                line.contains(',') -> splitCsv(line).let { cols ->
                    // Spotify CSV exports are often Artist,Title,... when a
                    // header says so; without one we read Title,Artist,Album.
                    if (hasHeader && first.indexOf("artist") in 0 until first.indexOf("title").coerceAtLeast(0) + 1 && first.startsWith("artist")) {
                        ImportedTrack(cols.getOrElse(1) { "" }, cols.getOrElse(0) { "" }, cols.getOrNull(2))
                    } else {
                        ImportedTrack(cols.getOrElse(0) { "" }, cols.getOrElse(1) { "" }, cols.getOrNull(2))
                    }
                }
                line.contains(" - ") -> line.split(" - ", limit = 2).let {
                    ImportedTrack(it[0].trim(), it[1].trim())
                }
                else -> ImportedTrack(line)
            }
        }
    }

    private fun splitCsv(line: String): List<String> {
        val cols = mutableListOf<String>(); val cur = StringBuilder(); var quoted = false
        for (c in line) when {
            c == '"' -> quoted = !quoted
            c == ',' && !quoted -> { cols += cur.toString().trim(); cur.clear() }
            else -> cur.append(c)
        }
        cols += cur.toString().trim()
        return cols
    }

    private fun norm(s: String) = s.lowercase().replace(Regex("""[^a-z0-9 ]"""), " ")
        .replace(Regex("""\s+"""), " ").trim()

    /** Match imported rows against songs already in the library. */
    fun matchLocally(
        imported: List<ImportedTrack>,
        library: List<Song>,
    ): Pair<List<Song>, List<ImportedTrack>> {
        val byId = library.associateBy { it.videoId }
        val byKey = library.associateBy { norm(it.title) + "|" + norm(it.artist) }
        val byTitle = library.groupBy { norm(it.title) }
        val matched = mutableListOf<Song>(); val unmatched = mutableListOf<ImportedTrack>()
        imported.forEach { row ->
            val hit = row.videoId?.let { byId[it] }
                ?: byKey[norm(row.title) + "|" + norm(row.artist)]
                ?: byTitle[norm(row.title)]?.singleOrNull()
                ?: row.localPath?.let { p ->
                    Song(videoId = "", title = row.title, artist = row.artist,
                        thumbnailUrl = null, albumName = row.album, localPath = p, localUri = File(p).toURI().toString())
                }
            if (hit != null) matched += hit else unmatched += row
        }
        return matched to unmatched
    }
}

// ---------------------------------------------------------------- local files

object LocalLibrary {
    private val audioExt = setOf("mp3", "flac", "m4a", "aac", "ogg", "opus", "wav", "wma", "aiff")
    private val clipHints = listOf(
        "voice note", "voice-note", "voicenote", "recording", "record-", "ptt-",
        "whatsapp audio", "aud-", "clip", "ringtone", "notification",
    )

    fun isClipOrVoiceNote(file: File): Boolean {
        val n = file.name.lowercase()
        return clipHints.any { n.contains(it) }
    }

    /** Recursive scan of every chosen folder; album = parent folder name. */
    fun scan(folders: List<String>, hideClips: Boolean = true): List<Song> {
        val out = mutableListOf<Song>()
        folders.forEach { path ->
            val root = File(path); if (!root.isDirectory) return@forEach
            root.walkTopDown().maxDepth(6).filter { it.isFile && it.extension.lowercase() in audioExt }
                .forEach { f ->
                    if (hideClips && isClipOrVoiceNote(f)) return@forEach
                    val base = f.nameWithoutExtension.replace('_', ' ').trim()
                    val parts = base.split(" - ", limit = 2)
                    val (artist, title) = if (parts.size == 2) parts[0].trim() to parts[1].trim()
                    else (f.parentFile?.parentFile?.name ?: "Unknown artist") to base
                    out += Song(
                        videoId = "", title = title, artist = artist, thumbnailUrl = null,
                        albumName = f.parentFile?.name, localPath = f.absolutePath,
                        localUri = f.toURI().toString(),
                    )
                }
        }
        return out.distinctBy { it.localPath }.sortedWith(compareBy({ it.artist.lowercase() }, { it.title.lowercase() }))
    }

    fun byAlbum(songs: List<Song>): Map<String, List<Song>> =
        songs.groupBy { it.albumName ?: "Unknown album" }.toSortedMap(String.CASE_INSENSITIVE_ORDER)

    fun byArtist(songs: List<Song>): Map<String, List<Song>> =
        songs.groupBy { it.artist }.toSortedMap(String.CASE_INSENSITIVE_ORDER)
}

// ---------------------------------------------------------------- wrapped

data class WrappedExtras(val currentStreakDays: Int, val longestStreakDays: Int, val topHour: Int?)

object WrappedStats {
    fun from(entries: List<PlayEntry>, zone: ZoneId = ZoneId.systemDefault()): WrappedExtras {
        if (entries.isEmpty()) return WrappedExtras(0, 0, null)
        val days = entries.map {
            Instant.ofEpochSecond(it.at).atZone(zone).toLocalDate()
        }.toSortedSet()
        var longest = 1; var run = 1
        val list = days.toList()
        for (i in 1 until list.size) {
            run = if (list[i] == list[i - 1].plusDays(1)) run + 1 else 1
            longest = maxOf(longest, run)
        }
        val today = LocalDate.now(zone)
        var current = 0; var cursor = if (today in days) today else today.minusDays(1)
        while (cursor in days) { current++; cursor = cursor.minusDays(1) }
        val hours = IntArray(24)
        entries.forEach { hours[Instant.ofEpochSecond(it.at).atZone(zone).hour]++ }
        val top = hours.withIndex().filter { it.value > 0 }.maxByOrNull { it.value }?.index
        return WrappedExtras(current, longest, top)
    }
}

/** Explore shelves: moods + genres, seeded with what Home learned. */
object Explore {
    val moods = listOf(
        "Chill" to "chill lofi songs", "Focus" to "focus instrumental music",
        "Workout" to "workout energy songs", "Night drive" to "night drive songs",
        "Romantic" to "romantic songs", "Sad" to "sad songs",
        "Party" to "party hits", "Morning" to "morning acoustic songs",
    )
    val genres = listOf(
        "Bollywood" to "bollywood hits", "Punjabi" to "punjabi hits",
        "Pop" to "pop hits", "Hip-hop" to "hip hop hits",
        "Rock" to "rock classics", "Indie" to "indie songs",
        "Classical" to "indian classical", "Electronic" to "electronic dance music",
    )
}
