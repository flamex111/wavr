package com.music.bitchord.data.extras

import android.content.Context
import android.content.SharedPreferences
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/**
 * Rule-based smart playlists (Songsta-style). A rule is evaluated live
 * against the listening record every time it is opened or played, so the
 * playlist is never a stale copy: play a song more and it walks in.
 * Rules are the only thing stored.
 */
data class SmartRule(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    /** Artist contains (case-insensitive); blank = any. */
    val artist: String = "",
    /** Genre contains (case-insensitive); blank = any. */
    val genre: String = "",
    /** Minimum recorded plays; 0 = any. */
    val minPlays: Int = 0,
    /** Only liked songs (device Liked playlist). */
    val likedOnly: Boolean = false,
) {
    fun describe(): String = listOfNotNull(
        artist.takeIf { it.isNotBlank() }?.let { "Artist: $it" },
        genre.takeIf { it.isNotBlank() }?.let { "Genre: $it" },
        minPlays.takeIf { it > 0 }?.let { "Played $it+ times" },
        if (likedOnly) "Liked only" else null,
    ).joinToString(" · ").ifBlank { "Everything you've played" }
}

/** One song with everything a rule can ask about it. */
data class SmartCandidate(
    val song: Song,
    val plays: Int,
    val liked: Boolean,
    val genres: List<String>,
)

/** Pure rule evaluation, most-played first. */
fun evaluateSmartRule(rule: SmartRule, candidates: List<SmartCandidate>): List<Song> =
    candidates.filter { candidate ->
        (rule.artist.isBlank() ||
            candidate.song.artist.contains(rule.artist.trim(), ignoreCase = true)) &&
            (rule.genre.isBlank() ||
                candidate.genres.any { it.contains(rule.genre.trim(), ignoreCase = true) }) &&
            candidate.plays >= rule.minPlays &&
            (!rule.likedOnly || candidate.liked)
    }.sortedByDescending { it.plays }.map { it.song }

object SmartPlaylists {
    private var prefs: SharedPreferences? = null
    private val _rules = MutableStateFlow<List<SmartRule>>(emptyList())
    val rules: StateFlow<List<SmartRule>> = _rules.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        prefs = context.getSharedPreferences("wavr_smart_playlists", Context.MODE_PRIVATE)
        _rules.value = prefs?.getString(KEY, null)?.let { decode(it) } ?: emptyList()
    }

    fun add(rule: SmartRule) {
        _rules.value = _rules.value + rule
        persist()
    }

    fun delete(id: String) {
        _rules.value = _rules.value.filterNot { it.id == id }
        persist()
    }

    private fun persist() {
        prefs?.edit()?.putString(KEY, encode(_rules.value))?.apply()
    }

    // Tab-separated fields, newline-separated rules; tabs/newlines are
    // stripped from user text on the way in so framing cannot break.
    private fun clean(value: String) = value.replace('\t', ' ').replace('\n', ' ').trim()

    internal fun encode(rules: List<SmartRule>): String = rules.joinToString("\n") { rule ->
        listOf(
            rule.id, clean(rule.name), clean(rule.artist), clean(rule.genre),
            rule.minPlays.toString(), if (rule.likedOnly) "1" else "0",
        ).joinToString("\t")
    }

    internal fun decode(raw: String): List<SmartRule> = raw.lineSequence()
        .mapNotNull { line ->
            val parts = line.split("\t")
            if (parts.size < 6) return@mapNotNull null
            SmartRule(
                id = parts[0],
                name = parts[1],
                artist = parts[2],
                genre = parts[3],
                minPlays = parts[4].toIntOrNull() ?: 0,
                likedOnly = parts[5] == "1",
            )
        }.toList()

    private const val KEY = "rules"
}
