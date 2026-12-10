package com.music.wavr.desktop.services

import com.music.bitchord.data.model.Song
import com.music.wavr.desktop.storage.DesktopPaths
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Looper + Songsta inspired desktop extras: pure logic + tiny file stores.
 *
 * Additive only, Krishna's rule: purana design/behaviour nahi badlega.
 * Every default here equals today's behaviour — privacy switches default
 * ON (services allowed, as now), queue priority defaults OFF, no song has
 * an EQ assignment until the listener picks one, and the library check is
 * a report that never deletes anything. State lives in wavr's own files
 * under [DesktopPaths.dataDir]; no settings-schema change, so old installs
 * and backups keep loading exactly as before.
 */
object LsStore {
    private fun file(name: String) = File(DesktopPaths.dataDir, name)

    @Synchronized
    fun pref(key: String, default: String = ""): String = runCatching {
        file("looper-songsta-prefs.txt").takeIf { it.isFile }?.readLines()
            ?.firstOrNull { it.startsWith("$key=") }?.substringAfter('=') ?: default
    }.getOrDefault(default)

    @Synchronized
    fun putPref(key: String, value: String) {
        runCatching {
            val f = file("looper-songsta-prefs.txt"); f.parentFile?.mkdirs()
            val lines = (if (f.isFile) f.readLines() else emptyList())
                .filterNot { it.startsWith("$key=") } + "$key=$value"
            f.writeText(lines.joinToString("\n") + "\n")
        }
    }

    private fun boolPref(key: String, default: Boolean): Boolean =
        pref(key, if (default) "1" else "0") == "1"

    // ---- privacy: external services, all default ON = current behaviour ----
    var privacyOnlineLyrics: Boolean
        get() = boolPref("privacyOnlineLyrics", true)
        set(v) = putPref("privacyOnlineLyrics", if (v) "1" else "0")

    var privacyAnimatedArtwork: Boolean
        get() = boolPref("privacyAnimatedArtwork", true)
        set(v) = putPref("privacyAnimatedArtwork", if (v) "1" else "0")

    var privacyListenTogether: Boolean
        get() = boolPref("privacyListenTogether", true)
        set(v) = putPref("privacyListenTogether", if (v) "1" else "0")

    /** Online resolve inside these extras (smart-playlist/library helpers). */
    var privacyExternalResolve: Boolean
        get() = boolPref("privacyExternalResolve", true)
        set(v) = putPref("privacyExternalResolve", if (v) "1" else "0")

    // ---- queue manual priority: opt-in, default OFF = current queue ----
    var queuePriorityEnabled: Boolean
        get() = boolPref("queuePriorityEnabled", false)
        set(v) = putPref("queuePriorityEnabled", if (v) "1" else "0")

    /** videoIds the listener explicitly marked priority, in add order. */
    @Synchronized
    fun priorityIds(): List<String> = runCatching {
        file("queue-priority.txt").takeIf { it.isFile }?.readLines()
            ?.map { it.trim() }?.filter { it.isNotBlank() }?.distinct().orEmpty()
    }.getOrDefault(emptyList())

    @Synchronized
    fun setPriorityIds(ids: List<String>) {
        runCatching {
            val f = file("queue-priority.txt"); f.parentFile?.mkdirs()
            val clean = ids.filter { it.isNotBlank() }.distinct()
            f.writeText(if (clean.isEmpty()) "" else clean.joinToString("\n") + "\n")
        }
    }

    // ---- per-song EQ preset assignments: empty until the listener picks ----
    @Synchronized
    fun perSongEq(): Map<String, String> = runCatching {
        file("per-song-eq.txt").takeIf { it.isFile }?.readLines().orEmpty()
            .mapNotNull { line ->
                val p = line.split('\t'); if (p.size >= 2 && p[0].isNotBlank()) p[0] to p[1] else null
            }.toMap()
    }.getOrDefault(emptyMap())

    @Synchronized
    fun setPerSongEq(videoId: String, preset: String?) {
        if (videoId.isBlank()) return
        runCatching {
            val f = file("per-song-eq.txt"); f.parentFile?.mkdirs()
            val lines = (if (f.isFile) f.readLines() else emptyList())
                .filterNot { it.startsWith("$videoId\t") } +
                if (preset.isNullOrBlank()) emptyList() else listOf("$videoId\t$preset")
            f.writeText(if (lines.isEmpty()) "" else lines.joinToString("\n") + "\n")
        }
    }

    // ---- saved .lrc overrides (card-local synced view, opt-in per song) ----
    fun lrcOverrideFile(videoId: String): File =
        File(File(DesktopPaths.dataDir, "lrc-overrides"), videoId.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".lrc")

    fun saveLrcOverride(videoId: String, text: String) {
        runCatching {
            val f = lrcOverrideFile(videoId); f.parentFile?.mkdirs(); f.writeText(text)
        }
    }

    fun loadLrcOverride(videoId: String): String? = runCatching {
        lrcOverrideFile(videoId).takeIf { it.isFile }?.readText()
    }.getOrNull()
}

// ---------------------------------------------------------------- audio info

data class AudioInfo(
    val codec: String,
    val bitrateKbps: Int? = null,
    val sampleRateHz: Int? = null,
    val channels: Int? = null,
    val bitsPerSample: Int? = null,
    /** Where the numbers came from, shown honestly in the UI. */
    val source: String,
) {
    fun lines(): List<Pair<String, String>> = buildList {
        add("Codec" to codec)
        add("Bitrate" to (bitrateKbps?.let { "$it kbps" } ?: "not exposed for this stream"))
        add("Sample rate" to (sampleRateHz?.let {
            if (it % 1000 == 0) "${it / 1000} kHz" else "%.1f kHz".format(Locale.US, it / 1000.0)
        } ?: "not exposed for this stream"))
        channels?.let { add("Channels" to if (it == 1) "Mono" else if (it == 2) "Stereo" else "$it") }
        bitsPerSample?.takeIf { it > 0 }?.let { add("Bit depth" to "$it-bit") }
        add("Source" to source)
    }
}

object AudioProbe {
    private fun codecForExt(ext: String): String = when (ext.lowercase()) {
        "flac" -> "FLAC (lossless)"
        "mp3" -> "MP3"
        "m4a", "aac" -> "AAC"
        "alac" -> "ALAC (lossless)"
        "ogg" -> "Ogg Vorbis"
        "opus" -> "Opus"
        "wav", "wave" -> "WAV (PCM)"
        "aiff", "aif" -> "AIFF (PCM)"
        "wma" -> "WMA"
        "webm" -> "WebM (Opus/Vorbis)"
        else -> ext.uppercase().ifBlank { "Unknown" }
    }

    /** Header probe of a local file; never throws, falls back to extension. */
    fun probeFile(file: File, durationMs: Long? = null): AudioInfo {
        val head = runCatching {
            file.inputStream().use { it.readNBytes(262_144) }
        }.getOrDefault(ByteArray(0))
        return probeBytes(head, file.extension, file.length(), durationMs)
    }

    fun probeBytes(
        b: ByteArray,
        ext: String,
        fileSize: Long = 0L,
        durationMs: Long? = null,
    ): AudioInfo {
        val estimate = if (fileSize > 0 && durationMs != null && durationMs > 0) {
            (fileSize * 8 / durationMs).toInt() // bytes*8 / ms == kbps
        } else null
        runCatching { probeFlac(b, estimate) }.getOrNull()?.let { return it }
        runCatching { probeWav(b, estimate) }.getOrNull()?.let { return it }
        runCatching { probeMp3(b, estimate) }.getOrNull()?.let { return it }
        runCatching { probeOgg(b, estimate) }.getOrNull()?.let { return it }
        runCatching { probeMp4(b, ext, estimate) }.getOrNull()?.let { return it }
        return AudioInfo(
            codec = codecForExt(ext),
            bitrateKbps = estimate,
            source = if (estimate != null) "file size ÷ duration (estimate)" else "file extension only",
        )
    }

    private fun u8(b: ByteArray, i: Int) = b[i].toInt() and 0xFF
    private fun be32(b: ByteArray, i: Int) =
        (u8(b, i) shl 24) or (u8(b, i + 1) shl 16) or (u8(b, i + 2) shl 8) or u8(b, i + 3)
    private fun le16(b: ByteArray, i: Int) = u8(b, i) or (u8(b, i + 1) shl 8)
    private fun le32(b: ByteArray, i: Int) =
        u8(b, i) or (u8(b, i + 1) shl 8) or (u8(b, i + 2) shl 16) or (u8(b, i + 3) shl 24)
    private fun ascii(b: ByteArray, i: Int, n: Int) =
        if (i + n <= b.size) String(b, i, n, Charsets.US_ASCII) else ""

    private fun probeFlac(b: ByteArray, estimate: Int?): AudioInfo? {
        if (b.size < 42 || ascii(b, 0, 4) != "fLaC") return null
        // First metadata block must be STREAMINFO (type 0, 34 bytes).
        if ((u8(b, 4) and 0x7F) != 0) return null
        val o = 8 // STREAMINFO start; sample rate at +10 (20 bits)
        val sampleRate = (u8(b, o + 10) shl 12) or (u8(b, o + 11) shl 4) or (u8(b, o + 12) shr 4)
        val channels = ((u8(b, o + 12) shr 1) and 0x7) + 1
        val bps = (((u8(b, o + 12) and 1) shl 4) or (u8(b, o + 13) shr 4)) + 1
        if (sampleRate <= 0) return null
        return AudioInfo("FLAC (lossless)", estimate, sampleRate, channels, bps, "FLAC STREAMINFO header")
    }

    private fun probeWav(b: ByteArray, estimate: Int?): AudioInfo? {
        if (b.size < 44 || ascii(b, 0, 4) != "RIFF" || ascii(b, 8, 4) != "WAVE") return null
        var i = 12
        while (i + 8 <= b.size) {
            val id = ascii(b, i, 4); val size = le32(b, i + 4)
            if (id == "fmt " && size >= 16 && i + 8 + 16 <= b.size) {
                val format = le16(b, i + 8)
                val channels = le16(b, i + 10)
                val sampleRate = le32(b, i + 12)
                val byteRate = le32(b, i + 16)
                val bits = le16(b, i + 22)
                val codec = when (format) {
                    1 -> "WAV (PCM)"; 3 -> "WAV (float)"; 0xFFFE -> "WAV (extensible)"
                    else -> "WAV (format $format)"
                }
                return AudioInfo(
                    codec,
                    if (byteRate > 0) byteRate * 8 / 1000 else estimate,
                    sampleRate.takeIf { it > 0 }, channels.takeIf { it > 0 },
                    bits.takeIf { it > 0 }, "WAV fmt chunk",
                )
            }
            if (size < 0) return null
            i += 8 + size + (size and 1)
        }
        return null
    }

    private fun probeMp3(b: ByteArray, estimate: Int?): AudioInfo? {
        var i = 0
        if (b.size > 10 && ascii(b, 0, 3) == "ID3") {
            val size = ((u8(b, 6) and 0x7F) shl 21) or ((u8(b, 7) and 0x7F) shl 14) or
                ((u8(b, 8) and 0x7F) shl 7) or (u8(b, 9) and 0x7F)
            i = 10 + size
        }
        val bitratesV1L3 = intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320)
        val bitratesV2L3 = intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160)
        val rates = mapOf(
            3 to intArrayOf(44100, 48000, 32000), // MPEG-1
            2 to intArrayOf(22050, 24000, 16000), // MPEG-2
            0 to intArrayOf(11025, 12000, 8000),  // MPEG-2.5
        )
        while (i + 4 <= b.size && i < 200_000) {
            if (u8(b, i) == 0xFF && (u8(b, i + 1) and 0xE0) == 0xE0) {
                val version = (u8(b, i + 1) shr 3) and 0x3
                val layer = (u8(b, i + 1) shr 1) and 0x3
                val brIdx = (u8(b, i + 2) shr 4) and 0xF
                val srIdx = (u8(b, i + 2) shr 2) and 0x3
                val channelMode = (u8(b, i + 3) shr 6) and 0x3
                if (version != 1 && layer == 1 && brIdx in 1..14 && srIdx in 0..2) {
                    val table = if (version == 3) bitratesV1L3 else bitratesV2L3
                    return AudioInfo(
                        "MP3", table[brIdx], rates[version]?.get(srIdx),
                        if (channelMode == 3) 1 else 2, null, "MP3 frame header",
                    )
                }
            }
            i++
        }
        return null
    }

    private fun probeOgg(b: ByteArray, estimate: Int?): AudioInfo? {
        if (b.size < 64 || ascii(b, 0, 4) != "OggS") return null
        val text = String(b, Charsets.ISO_8859_1)
        val vorbis = text.indexOf("\u0001vorbis")
        if (vorbis >= 0 && vorbis + 16 <= b.size) {
            val channels = u8(b, vorbis + 11)
            val sampleRate = le32(b, vorbis + 12)
            return AudioInfo("Ogg Vorbis", estimate, sampleRate.takeIf { it > 0 },
                channels.takeIf { it > 0 }, null, "Vorbis identification header")
        }
        val opus = text.indexOf("OpusHead")
        if (opus >= 0 && opus + 16 <= b.size) {
            val channels = u8(b, opus + 9)
            val sampleRate = le32(b, opus + 12)
            return AudioInfo("Opus", estimate, sampleRate.takeIf { it > 0 },
                channels.takeIf { it > 0 }, null, "OpusHead header")
        }
        return AudioInfo("Ogg", estimate, null, null, null, "Ogg container")
    }

    private fun probeMp4(b: ByteArray, ext: String, estimate: Int?): AudioInfo? {
        if (b.size < 16 || ascii(b, 4, 4) != "ftyp") return null
        val text = String(b, Charsets.ISO_8859_1)
        val mp4a = text.indexOf("mp4a")
        if (mp4a >= 0 && mp4a + 28 <= b.size) {
            // QuickTime sound sample entry v0: channels at +20, sample size
            // +22, sample rate (16.16 fixed) at +24, relative to 'mp4a'.
            val channels = (u8(b, mp4a + 20) shl 8) or u8(b, mp4a + 21)
            val bits = (u8(b, mp4a + 22) shl 8) or u8(b, mp4a + 23)
            val sampleRate = be32(b, mp4a + 24) shr 16
            val alac = text.contains("alac")
            return AudioInfo(
                if (alac) "ALAC (lossless)" else "AAC (M4A)", estimate,
                sampleRate.takeIf { it in 4000..384000 },
                channels.takeIf { it in 1..8 }, bits.takeIf { it in 8..32 },
                "MP4 sample entry",
            )
        }
        if (ext.lowercase() in setOf("m4a", "aac", "alac", "mp4")) {
            return AudioInfo(codecForExt(ext), estimate, null, null, null, "MP4 container")
        }
        return null
    }
}

// ---------------------------------------------------------------- lyrics/.lrc

data class LrcLine(val timeMs: Long, val text: String)

object Lrc {
    private val stamp = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val offsetTag = Regex("""(?i)\[offset:\s*([+-]?\d+)\s*]""")

    /** Parses .lrc text: [mm:ss.xx] stamps (several per line), [offset:], metadata skipped. */
    fun parse(text: String): List<LrcLine> {
        val offset = offsetTag.find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val out = mutableListOf<LrcLine>()
        text.lines().forEach { raw ->
            val stamps = stamp.findAll(raw).toList()
            if (stamps.isEmpty()) return@forEach
            val lyric = raw.replace(stamp, "").trim()
            if (lyric.isEmpty()) return@forEach
            stamps.forEach { m ->
                val min = m.groupValues[1].toLong()
                val sec = m.groupValues[2].toLong()
                val frac = m.groupValues[3]
                val fracMs = when (frac.length) {
                    0 -> 0L; 1 -> frac.toLong() * 100; 2 -> frac.toLong() * 10; else -> frac.take(3).toLong()
                }
                out += LrcLine((min * 60 + sec) * 1000 + fracMs + offset, lyric)
            }
        }
        return out.sortedBy { it.timeMs }
    }

    fun normalize(s: String): String = s.lowercase(Locale.ROOT)
        .replace(Regex("[^\\p{L}\\p{N} ]"), " ").replace(Regex("\\s+"), " ").trim()

    /** Lyrics-line search: every line containing the query (normalized). */
    fun search(lines: List<LrcLine>, query: String): List<LrcLine> {
        val q = normalize(query)
        if (q.isBlank()) return emptyList()
        return lines.filter { normalize(it.text).contains(q) }
    }

    fun formatTime(ms: Long): String {
        val total = (ms.coerceAtLeast(0) / 1000)
        return "%d:%02d".format(Locale.US, total / 60, total % 60)
    }
}

// ---------------------------------------------------------------- wrapped

data class WrappedGenreDay(
    val topGenres: List<Pair<String, Int>>,
    val busiestDayLabel: String?,
    val busiestDayPlays: Int,
    val busiestWeekday: String?,
    val busiestWeekdayPlays: Int,
    val plays: Int,
)

object WrappedGenre {
    // The play log carries no genre field (Replay says so too), so genre is
    // estimated from title/artist/album keywords and labelled as an estimate.
    private val rules: List<Pair<String, List<String>>> = listOf(
        "Punjabi" to listOf("punjabi", "bhangra", "diljit", "ap dhillon", "sidhu", "karan aujla", "shubh"),
        "Bollywood" to listOf("bollywood", "arijit", "shreya", "atif", "jubin", "armaan malik", "neha kakkar", "sonu nigam", "lata", "kishore", "film", "ost"),
        "Hip-hop / Rap" to listOf("rap", "hip hop", "hip-hop", "divine", "emiway", "mc stan", "raftaar", "badshah", "honey singh", "drake", "eminem"),
        "Rock" to listOf("rock", "metal", "linkin", "coldplay", "imagine dragons", "arctic monkeys", "queen", "nirvana"),
        "Classical" to listOf("classical", "raga", "instrumental", "piano", "violin", "beethoven", "mozart", "sitar", "flute"),
        "Electronic" to listOf("edm", "electronic", "dj ", "remix", "techno", "house mix", "alan walker", "marshmello", "avicii"),
        "Indie / Lo-fi" to listOf("indie", "lofi", "lo-fi", "chill", "acoustic", "anuv jain", "prateek kuhad", "local train"),
        "Pop" to listOf("pop", "taylor swift", "ed sheeran", "dua lipa", "justin bieber", "the weeknd", "billie eilish"),
        "Devotional" to listOf("bhajan", "aarti", "mantra", "devotional", "krishna", "shiv", "hanuman"),
        "Romantic" to listOf("romantic", "love song", "ishq", "mohabbat", "pyaar"),
    )

    fun genreOf(title: String, artist: String, album: String?): String {
        val hay = " ${title.lowercase(Locale.ROOT)} ${artist.lowercase(Locale.ROOT)} ${album.orEmpty().lowercase(Locale.ROOT)} "
        return rules.firstOrNull { (_, keys) -> keys.any { hay.contains(it) } }?.first ?: "Other"
    }

    fun from(entries: List<PlayEntry>, zone: ZoneId = ZoneId.systemDefault()): WrappedGenreDay {
        if (entries.isEmpty()) return WrappedGenreDay(emptyList(), null, 0, null, 0, 0)
        val genres = entries.groupingBy { genreOf(it.title, it.artist, it.album) }.eachCount()
            .entries.sortedByDescending { it.value }.take(5).map { it.key to it.value }
        val days = HashMap<java.time.LocalDate, Int>()
        val weekdays = HashMap<java.time.DayOfWeek, Int>()
        entries.forEach { e ->
            val date = Instant.ofEpochSecond(e.at).atZone(zone).toLocalDate()
            days[date] = (days[date] ?: 0) + 1
            weekdays[date.dayOfWeek] = (weekdays[date.dayOfWeek] ?: 0) + 1
        }
        val busiest = days.entries.maxByOrNull { it.value }
        val weekday = weekdays.entries.maxByOrNull { it.value }
        val fmt = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.US)
        return WrappedGenreDay(
            topGenres = genres,
            busiestDayLabel = busiest?.key?.format(fmt),
            busiestDayPlays = busiest?.value ?: 0,
            busiestWeekday = weekday?.key?.getDisplayName(java.time.format.TextStyle.FULL, Locale.US),
            busiestWeekdayPlays = weekday?.value ?: 0,
            plays = entries.size,
        )
    }
}

// ---------------------------------------------------------------- per-song EQ

object PerSongEq {
    /** 10-band gains (31.25 Hz … 16 kHz), same band layout as the app EQ. */
    val presets: Map<String, List<Float>> = linkedMapOf(
        "Flat" to listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
        "Bass Boost" to listOf(5f, 4.5f, 4f, 2.5f, 1f, 0f, 0f, 0f, 0.5f, 0.5f),
        "Vocal" to listOf(-2f, -1.5f, -1f, 0.5f, 2.5f, 3.5f, 3f, 2f, 1f, 0f),
        "Treble" to listOf(0f, 0f, 0f, 0f, 0.5f, 1f, 2f, 3.5f, 4.5f, 5f),
        "Warm" to listOf(3f, 2.5f, 2f, 1.5f, 0.5f, 0f, -0.5f, -1f, -1.5f, -2f),
        "Bright" to listOf(-1f, -0.5f, 0f, 0f, 0.5f, 1f, 1.5f, 2.5f, 3f, 3.5f),
        "Lo-fi" to listOf(2f, 2f, 1f, 0f, -1f, -2f, -3f, -4f, -5f, -6f),
        "Dance" to listOf(4f, 3.5f, 2f, 0f, -1f, 0f, 1f, 2f, 3f, 3.5f),
        "Acoustic" to listOf(2f, 1.5f, 1f, 0.5f, 1f, 1.5f, 2f, 2.5f, 2f, 1.5f),
        "Podcast" to listOf(-4f, -3f, -2f, 0f, 2f, 3.5f, 3f, 1.5f, 0f, -1f),
    )

    /**
     * What the track-change hook should do. [savedGlobal] is the listener's
     * own EQ captured before the first per-song override; a song with no
     * assignment restores it, so unassigned songs sound exactly as before.
     */
    sealed interface Decision {
        data class Apply(val preset: String, val gains: List<Float>) : Decision
        data class Restore(val preset: String, val gains: List<Float>, val enabled: Boolean) : Decision
        object None : Decision
    }

    fun decide(
        videoId: String?,
        assignments: Map<String, String>,
        savedGlobal: Triple<String, List<Float>, Boolean>?,
        overrideActive: Boolean,
    ): Decision {
        val preset = videoId?.let { assignments[it] }
        val gains = preset?.let { presets[it] }
        return when {
            preset != null && gains != null -> Decision.Apply(preset, gains)
            overrideActive && savedGlobal != null ->
                Decision.Restore(savedGlobal.first, savedGlobal.second, savedGlobal.third)
            else -> Decision.None
        }
    }
}

// ---------------------------------------------------------------- smart playlists

enum class SmartField { ARTIST, TITLE, ALBUM, LIKED, LOCAL, MIN_PLAYS, LONG, RECENT }
data class SmartCondition(val field: SmartField, val value: String = "")
data class SmartRule(
    val name: String,
    val conditions: List<SmartCondition>,
    val matchAll: Boolean = true,
    val limit: Int = 50,
    val sortByPlays: Boolean = false,
)

object SmartPlaylists {
    fun durationSeconds(text: String?): Long {
        if (text.isNullOrBlank()) return 0L
        val parts = text.trim().split(":").map { it.toLongOrNull() ?: return 0L }
        return when (parts.size) {
            2 -> parts[0] * 60 + parts[1]
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            else -> 0L
        }
    }

    fun evaluate(
        songs: List<Song>,
        rule: SmartRule,
        playCounts: Map<String, Int> = emptyMap(),
        likedIds: Set<String> = emptySet(),
        recentIds: Set<String> = emptySet(),
    ): List<Song> {
        fun matches(song: Song, c: SmartCondition): Boolean = when (c.field) {
            SmartField.ARTIST -> song.artist.contains(c.value, ignoreCase = true)
            SmartField.TITLE -> song.title.contains(c.value, ignoreCase = true)
            SmartField.ALBUM -> song.albumName.orEmpty().contains(c.value, ignoreCase = true)
            SmartField.LIKED -> song.videoId in likedIds
            SmartField.LOCAL -> !song.localPath.isNullOrBlank()
            SmartField.MIN_PLAYS -> (playCounts[song.videoId] ?: 0) >= (c.value.toIntOrNull() ?: 1)
            SmartField.LONG -> durationSeconds(song.durationText) >= (c.value.toLongOrNull() ?: 240L)
            SmartField.RECENT -> song.videoId in recentIds
        }
        val pool = songs.distinctBy { it.videoId.ifBlank { it.localPath ?: it.title } }
        val picked = pool.filter { song ->
            if (rule.conditions.isEmpty()) true
            else if (rule.matchAll) rule.conditions.all { matches(song, it) }
            else rule.conditions.any { matches(song, it) }
        }
        val sorted = if (rule.sortByPlays) {
            picked.sortedByDescending { playCounts[it.videoId] ?: 0 }
        } else picked
        return sorted.take(rule.limit.coerceIn(1, 500))
    }

    val presets: List<SmartRule> = listOf(
        SmartRule("Most played", listOf(SmartCondition(SmartField.MIN_PLAYS, "2")), limit = 50, sortByPlays = true),
        SmartRule("Liked & long", listOf(SmartCondition(SmartField.LIKED), SmartCondition(SmartField.LONG, "240"))),
        SmartRule("Recently played", listOf(SmartCondition(SmartField.RECENT)), limit = 50),
        SmartRule("Local files only", listOf(SmartCondition(SmartField.LOCAL))),
        SmartRule("Long songs (4 min+)", listOf(SmartCondition(SmartField.LONG, "240"))),
        SmartRule("Liked songs", listOf(SmartCondition(SmartField.LIKED))),
    )
}

// ---------------------------------------------------------------- library check

data class LibraryReport(
    val totalSongs: Int,
    val duplicateIds: List<Pair<String, Int>>,
    val duplicateTitleArtist: List<Pair<String, Int>>,
    val missingArtist: Int,
    val missingAlbum: Int,
    val missingDuration: Int,
    val missingArtwork: Int,
    val missingLocalFiles: List<String>,
) {
    fun render(): String = buildString {
        appendLine("wavr library check (report only — nothing was changed or deleted)")
        appendLine("Songs checked: $totalSongs")
        appendLine("Duplicate track IDs: ${duplicateIds.size}")
        duplicateIds.take(30).forEach { appendLine("  ${it.first} × ${it.second}") }
        appendLine("Same title + artist, different IDs: ${duplicateTitleArtist.size}")
        duplicateTitleArtist.take(30).forEach { appendLine("  ${it.first} × ${it.second}") }
        appendLine("Missing artist: $missingArtist · album: $missingAlbum · duration: $missingDuration · artwork: $missingArtwork")
        appendLine("Local files no longer on disk: ${missingLocalFiles.size}")
        missingLocalFiles.take(30).forEach { appendLine("  $it") }
    }

    fun summary(): String =
        "$totalSongs songs · ${duplicateIds.size} duplicate IDs · " +
            "${duplicateTitleArtist.size} title/artist repeats · " +
            "${missingLocalFiles.size} missing local files · " +
            "$missingArtist missing artist, $missingAlbum missing album"
}

object LibraryCheck {
    fun analyze(
        songs: List<Song>,
        localFileExists: (String) -> Boolean = { File(it).isFile },
    ): LibraryReport {
        val byId = songs.filter { it.videoId.isNotBlank() }
            .groupingBy { it.videoId }.eachCount().filter { it.value > 1 }
        val byTitleArtist = songs
            .groupBy { Lrc.normalize(it.title) + " — " + Lrc.normalize(it.artist) }
            .filter { (_, group) -> group.map { it.videoId }.distinct().size > 1 }
            .mapValues { it.value.size }
        return LibraryReport(
            totalSongs = songs.size,
            duplicateIds = byId.entries.sortedByDescending { it.value }.map { it.key to it.value },
            duplicateTitleArtist = byTitleArtist.entries.sortedByDescending { it.value }
                .map { it.key to it.value },
            missingArtist = songs.count { it.artist.isBlank() },
            missingAlbum = songs.count { it.albumName.isNullOrBlank() },
            missingDuration = songs.count { it.durationText.isNullOrBlank() },
            missingArtwork = songs.count { it.thumbnailUrl.isNullOrBlank() && it.localPath.isNullOrBlank() },
            missingLocalFiles = songs.mapNotNull { it.localPath }
                .filter { it.isNotBlank() && !localFileExists(it) }.distinct(),
        )
    }
}

// ---------------------------------------------------------------- queue priority

object QueuePriority {
    /**
     * Target upcoming order when priority is ON: explicitly marked songs
     * first (in the order they were marked), everything else keeps its
     * current relative order. Current/past tracks are never touched.
     */
    fun upcomingOrder(queueIds: List<String>, queueIndex: Int, priorityIds: List<String>): List<String> {
        val upcoming = queueIds.drop(queueIndex + 1)
        val priority = priorityIds.filter { it in upcoming }
        val rest = upcoming.toMutableList()
        priority.forEach { rest.remove(it) }
        return priority + rest
    }

    /** Index a newly marked song should land at (end of the priority block). */
    fun insertIndex(queueIds: List<String>, queueIndex: Int, priorityIds: List<String>): Int {
        val upcoming = queueIds.drop(queueIndex + 1)
        val block = priorityIds.count { it in upcoming }
        return queueIndex + 1 + block
    }
}
