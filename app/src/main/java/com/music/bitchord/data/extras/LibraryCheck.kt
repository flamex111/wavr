package com.music.bitchord.data.extras

import com.music.bitchord.data.model.Song

/**
 * Library check (Songsta-style): a read-only report over songs already on
 * the device — missing cover art and likely duplicates. It changes
 * nothing; the listener decides what to fix.
 */
data class LibraryReport(
    val total: Int,
    val missingCover: List<Song>,
    /** Groups of 2+ songs that look like the same recording. */
    val duplicateGroups: List<List<Song>>,
) {
    val duplicateCount: Int get() = duplicateGroups.sumOf { it.size - 1 }
}

fun checkLibrary(songs: List<Song>): LibraryReport {
    val distinct = songs.distinctBy { BlockedSongs.keyOf(it) }
    val missingCover = distinct.filter { it.thumbnailUrl.isNullOrBlank() }
    val groups = distinct
        .groupBy { normalizeForDuplicate(it.title) + "|" + normalizeForDuplicate(it.artist) }
        .values
        .filter { it.size > 1 }
        .sortedByDescending { it.size }
    return LibraryReport(
        total = distinct.size,
        missingCover = missingCover,
        duplicateGroups = groups,
    )
}

internal fun normalizeForDuplicate(value: String): String = value
    .lowercase()
    .replace(Regex("""\(.*?\)|\[.*?]"""), " ")
    .replace(Regex("""[^a-z0-9]+"""), " ")
    .trim()
    .replace(Regex("""\s+"""), " ")
