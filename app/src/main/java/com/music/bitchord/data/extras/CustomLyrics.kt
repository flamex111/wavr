package com.music.bitchord.data.extras

import android.content.Context
import android.content.SharedPreferences
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.model.Song

/**
 * The listener's own .lrc file for a song (Looper-style). Stored per song
 * and handed to LyricsRepository ahead of every provider, so the player,
 * lock screen and lyric strip all show it. Nothing stored = providers
 * answer exactly as before.
 */
object CustomLyrics {
    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs != null) return
        prefs = context.getSharedPreferences("wavr_custom_lyrics", Context.MODE_PRIVATE)
    }

    private fun key(title: String, artist: String): String =
        (title.trim().lowercase() + "|" + artist.trim().lowercase())

    fun save(song: Song, lrcText: String): Int {
        val lines = parseLrc(lrcText)
        if (lines.isEmpty()) return 0
        prefs?.edit()?.putString(key(song.title, song.artist), lrcText)?.apply()
        return lines.size
    }

    fun clear(song: Song) {
        prefs?.edit()?.remove(key(song.title, song.artist))?.apply()
    }

    fun has(song: Song): Boolean = prefs?.contains(key(song.title, song.artist)) == true

    /** LyricsRepository hook: title/artist in, parsed lines or null out. */
    fun linesFor(title: String, artist: String): List<LyricLine>? =
        prefs?.getString(key(title, artist), null)?.let { parseLrc(it) }
            ?.takeIf { it.isNotEmpty() }
}

/**
 * Plain .lrc parsing: `[mm:ss.xx]text`, several stamps on one line, an
 * `[offset:]` tag honoured, metadata tags ignored. Untimed text lines are
 * kept in order at time 0 only when the file has no stamps at all.
 */
fun parseLrc(text: String): List<LyricLine> {
    val stamp = Regex("""\[(\d+):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    var offsetMs = 0L
    val timed = ArrayList<LyricLine>()
    val untimed = ArrayList<String>()
    for (raw in text.lineSequence()) {
        val line = raw.trim()
        if (line.isEmpty()) continue
        val offsetMatch = Regex("""\[offset:\s*([+-]?\d+)\s*]""", RegexOption.IGNORE_CASE)
            .find(line)
        if (offsetMatch != null) {
            offsetMs = offsetMatch.groupValues[1].toLongOrNull() ?: 0L
            continue
        }
        val stamps = stamp.findAll(line).toList()
        if (stamps.isEmpty()) {
            if (!line.startsWith("[")) untimed += line
            continue
        }
        val words = line.replace(stamp, "").trim()
        for (match in stamps) {
            val minutes = match.groupValues[1].toLongOrNull() ?: continue
            val seconds = match.groupValues[2].toLongOrNull() ?: continue
            val fraction = match.groupValues[3]
            val fractionMs = when (fraction.length) {
                0 -> 0L
                1 -> fraction.toLong() * 100
                2 -> fraction.toLong() * 10
                else -> fraction.take(3).toLong()
            }
            val at = (minutes * 60 + seconds) * 1000 + fractionMs - offsetMs
            timed += LyricLine(timeMs = at.coerceAtLeast(0L), text = words)
        }
    }
    if (timed.isNotEmpty()) return timed.sortedBy { it.timeMs }
    return untimed.map { LyricLine(timeMs = 0L, text = it) }
}

/** Lines in [lines] containing [query] (case-insensitive), in song order. */
fun searchLyricLines(lines: List<LyricLine>, query: String): List<LyricLine> {
    val needle = query.trim().lowercase()
    if (needle.isEmpty()) return emptyList()
    return lines.filter { it.text.lowercase().contains(needle) }
}

fun lyricTimestamp(timeMs: Long): String {
    val totalSeconds = (timeMs / 1000).coerceAtLeast(0L)
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}
