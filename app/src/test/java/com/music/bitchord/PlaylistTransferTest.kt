package com.music.bitchord

import com.music.bitchord.data.home.HomeSignalStore
import com.music.bitchord.data.stats.listeningStreaks
import com.music.bitchord.data.transfer.PlaylistTransfer
import com.music.bitchord.data.transfer.TransferPlaylist
import com.music.bitchord.data.transfer.TransferTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PlaylistTransferTest {

    private val sample = TransferPlaylist(
        "Road Trip",
        listOf(
            TransferTrack("Song One", "Artist A", "Album X", 214, videoId = "abc123XYZ09"),
            TransferTrack("Song, Two", "Artist B", durationSec = 180),
        ),
    )

    @Test
    fun m3u8RoundTripKeepsIdAndNames() {
        val parsed = PlaylistTransfer.parse(PlaylistTransfer.toM3u8(sample))
        assertEquals("Road Trip", parsed.title)
        assertEquals(2, parsed.tracks.size)
        assertEquals("abc123XYZ09", parsed.tracks[0].videoId)
        assertEquals("Song One", parsed.tracks[0].title)
        assertEquals("Artist A", parsed.tracks[0].artist)
        assertEquals(214, parsed.tracks[0].durationSec)
        assertEquals("Song, Two", parsed.tracks[1].title)
    }

    @Test
    fun jsonRoundTrip() {
        val parsed = PlaylistTransfer.parse(PlaylistTransfer.toJson(sample))
        assertEquals("Road Trip", parsed.title)
        assertEquals(2, parsed.tracks.size)
        assertEquals("abc123XYZ09", parsed.tracks[0].videoId)
        assertEquals("Song, Two", parsed.tracks[1].title)
        assertEquals("Artist B", parsed.tracks[1].artist)
    }

    @Test
    fun csvWithHeaderAndQuotedComma() {
        val parsed = PlaylistTransfer.parse(
            "Track Name,Artist Name,Album\n\"Hello, World\",Someone,Record\nSecond,Other,\n",
        )
        assertEquals(2, parsed.tracks.size)
        assertEquals("Hello, World", parsed.tracks[0].title)
        assertEquals("Someone", parsed.tracks[0].artist)
        assertEquals("Record", parsed.tracks[0].album)
    }

    @Test
    fun plainListArtistDashTitle() {
        val parsed = PlaylistTransfer.parse("Artist A - Song One\nJust A Title\n")
        assertEquals("Artist A", parsed.tracks[0].artist)
        assertEquals("Song One", parsed.tracks[0].title)
        assertEquals("", parsed.tracks[1].artist)
        assertEquals("Just A Title", parsed.tracks[1].title)
    }

    @Test
    fun appleMusicPageTracks() {
        val html = """
            <meta property="og:title" content="Chill Mix by Apple Music">
            {"name":"Song One","artistName":"Artist A"}
            {"name":"Song Two","artistName":"Artist B"}
            {"name":"Song One","artistName":"Artist A"}
        """.trimIndent()
        val parsed = PlaylistTransfer.parseAppleMusicPage(html)
        assertEquals("Chill Mix", parsed.title)
        assertEquals(2, parsed.tracks.size)
        assertTrue(PlaylistTransfer.isAppleMusicPlaylistUrl(
            "https://music.apple.com/in/playlist/chill/pl.123456",
        ))
    }

    @Test
    fun streaksCurrentAndLongest() {
        val today = LocalDate.of(2026, 12, 11)
        val days = setOf(
            today, today.minusDays(1), today.minusDays(2),
            today.minusDays(5), today.minusDays(6), today.minusDays(7), today.minusDays(8),
        )
        assertEquals(3 to 4, listeningStreaks(days, today))
        // Yesterday still counts as a live streak; two days ago does not.
        assertEquals(1, listeningStreaks(setOf(today.minusDays(1)), today).first)
        assertEquals(0, listeningStreaks(setOf(today.minusDays(2)), today).first)
        assertEquals(0 to 0, listeningStreaks(emptySet(), today))
    }

    @Test
    fun homeSignalClassification() {
        assertEquals(1.0, HomeSignalStore.classify(200_000, 220_000)!!, 0.001)
        assertEquals(-0.7, HomeSignalStore.classify(10_000, 220_000)!!, 0.001)
        assertNull(HomeSignalStore.classify(90_000, 220_000))
        assertNull(HomeSignalStore.classify(1_000, 220_000))
        assertTrue(HomeSignalStore.decayFactor(21) in 0.49..0.51)
    }
}
