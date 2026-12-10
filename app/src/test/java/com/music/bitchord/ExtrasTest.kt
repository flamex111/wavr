package com.music.bitchord

import com.music.bitchord.data.extras.SmartCandidate
import com.music.bitchord.data.extras.SmartPlaylists
import com.music.bitchord.data.extras.SmartRule
import com.music.bitchord.data.extras.checkLibrary
import com.music.bitchord.data.extras.evaluateSmartRule
import com.music.bitchord.data.extras.lyricTimestamp
import com.music.bitchord.data.extras.parseLrc
import com.music.bitchord.data.extras.searchLyricLines
import com.music.bitchord.data.model.Song
import com.music.bitchord.playback.LastPlayed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtrasTest {

    private fun song(id: String, title: String, artist: String, cover: String? = "x") =
        Song(videoId = id, title = title, artist = artist, thumbnailUrl = cover)

    @Test
    fun lrcParsesStampsOffsetAndMultiStamp() {
        val lines = parseLrc(
            """
            [ti:Song]
            [offset:+500]
            [00:10.50]first line
            [00:20.00][00:30.25]repeated
            plain tail
            """.trimIndent(),
        )
        assertEquals(3, lines.size)
        assertEquals(10_000L, lines[0].timeMs)
        assertEquals("first line", lines[0].text)
        assertEquals(19_500L, lines[1].timeMs)
        assertEquals(29_750L, lines[2].timeMs)
        assertEquals("repeated", lines[2].text)
    }

    @Test
    fun lrcUntimedOnlyKeepsOrder() {
        val lines = parseLrc("one\ntwo\n")
        assertEquals(listOf("one", "two"), lines.map { it.text })
    }

    @Test
    fun lyricSearchIsCaseInsensitive() {
        val lines = parseLrc("[00:01.00]Hello World\n[00:02.00]other\n")
        assertEquals(1, searchLyricLines(lines, "hello").size)
        assertTrue(searchLyricLines(lines, "  ").isEmpty())
        assertEquals("1:05", lyricTimestamp(65_000L))
    }

    @Test
    fun smartRuleFiltersAndSortsByPlays() {
        val candidates = listOf(
            SmartCandidate(song("1", "A", "Arijit Singh"), plays = 3, liked = true, genres = listOf("Bollywood")),
            SmartCandidate(song("2", "B", "Arijit Singh"), plays = 9, liked = false, genres = listOf("Bollywood")),
            SmartCandidate(song("3", "C", "Someone Else"), plays = 20, liked = true, genres = listOf("Rock")),
        )
        val rule = SmartRule(name = "x", artist = "arijit", genre = "bolly", minPlays = 2)
        assertEquals(listOf("2", "1"), evaluateSmartRule(rule, candidates).map { it.videoId })
        val liked = SmartRule(name = "y", likedOnly = true)
        assertEquals(listOf("3", "1"), evaluateSmartRule(liked, candidates).map { it.videoId })
    }

    @Test
    fun smartRuleRoundTrips() {
        val rules = listOf(
            SmartRule(id = "a", name = "Top", artist = "X", genre = "Rock", minPlays = 5, likedOnly = true),
        )
        assertEquals(rules, SmartPlaylists.decode(SmartPlaylists.encode(rules)))
    }

    @Test
    fun libraryCheckFindsMissingCoverAndDuplicates() {
        val report = checkLibrary(
            listOf(
                song("1", "Tum Hi Ho (Official Video)", "Arijit Singh"),
                song("2", "Tum Hi Ho", "Arijit Singh", cover = null),
                song("3", "Other", "Artist", cover = ""),
            ),
        )
        assertEquals(3, report.total)
        assertEquals(2, report.missingCover.size)
        assertEquals(1, report.duplicateGroups.size)
        assertEquals(1, report.duplicateCount)
    }

    @Test
    fun queueRestoreWindowIsBounded() {
        // Existing LastPlayed restore: 25 behind, current, 50 ahead.
        assertEquals(0 until 76, LastPlayed.window(200, 25))
        assertEquals(74 until 150, LastPlayed.window(200, 99))
        assertTrue(LastPlayed.window(0, 0).isEmpty())
    }
}
