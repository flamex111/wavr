package com.music.wavr.data.sources

import com.music.wavr.data.model.Song
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Convert-to-video official-only gates: exact channel, evidence, lyrics. */
class TrackMatcherOfficialVideoTest {

    private fun song(
        title: String,
        artist: String,
        durationText: String? = "3:00",
        isVideo: Boolean = true,
        isOfficialVideoType: Boolean = false,
    ) = Song(
        videoId = "x-$title-$artist",
        title = title,
        artist = artist,
        thumbnailUrl = null,
        durationText = durationText,
        isVideo = isVideo,
        isOfficialVideoType = isOfficialVideoType,
    )

    private val dave = TrackMatcher.Target("Song", "Dave", 180)

    @Test
    fun exactChannelAdmitsArtistSpellingsOnly() {
        assertTrue(TrackMatcher.isExactArtistChannel("Dave", "Dave"))
        assertTrue(TrackMatcher.isExactArtistChannel("The Weeknd", "TheWeekndVEVO"))
        assertTrue(TrackMatcher.isExactArtistChannel("Sia", "Sia - Topic"))
        assertTrue(TrackMatcher.isExactArtistChannel("Halsey", "Halsey Official"))
        // One singer of a duet is the channel; extra credits are not.
        assertTrue(TrackMatcher.isExactArtistChannel("G-Eazy, Halsey", "Halsey"))
        assertFalse(TrackMatcher.isExactArtistChannel("Halsey", "Halsey, G-Eazy"))
        // Run-containment leaks: packaging channels are not the artist.
        assertFalse(TrackMatcher.isExactArtistChannel("Dave", "Dave Lyrics"))
        assertFalse(TrackMatcher.isExactArtistChannel("Dave", "Dave Music"))
        assertFalse(TrackMatcher.isExactArtistChannel("Dave", ""))
    }

    @Test
    fun packagingChannelIsVetoedByStrictGate() {
        assertTrue(TrackMatcher.isPackagingChannel("Dave", "Dave Lyrics"))
        assertFalse(TrackMatcher.isPackagingChannel("Dave", "Dave"))
        assertNull(
            TrackMatcher.strictVideoScore(
                song("Song (Official Video)", "Dave Lyrics"), dave,
            ),
        )
        assertNotNull(
            TrackMatcher.strictVideoScore(
                song("Song (Official Video)", "Dave"), dave,
            ),
        )
    }

    @Test
    fun bareMusicOrFullVideoWordingIsNotEvidence() {
        assertFalse(TrackMatcher.hasOfficialVideoEvidence(song("Song (Music Video)", "Dave")))
        assertFalse(TrackMatcher.hasOfficialVideoEvidence(song("Song Full Video", "Dave")))
        assertTrue(TrackMatcher.hasOfficialVideoEvidence(song("Song (Official Video)", "Dave")))
        assertTrue(TrackMatcher.hasOfficialVideoEvidence(song("Song", "DaveVEVO")))
        assertTrue(
            TrackMatcher.hasOfficialVideoEvidence(
                song("Song", "Dave", isOfficialVideoType = true),
            ),
        )
    }

    @Test
    fun provenEvidenceNeedsExactChannelOrLabelShape() {
        // Wording on a packaging/stranger channel proves nothing.
        assertFalse(
            TrackMatcher.hasProvenOfficialVideoEvidence(
                song("Song (Official Video)", "Dave Lyrics"), dave,
            ),
        )
        assertFalse(
            TrackMatcher.hasProvenOfficialVideoEvidence(
                song("Song (Official Video)", "Stranger"), dave,
            ),
        )
        assertTrue(
            TrackMatcher.hasProvenOfficialVideoEvidence(
                song("Song (Official Video)", "Dave"), dave,
            ),
        )
        // Bollywood label shape still proves itself (Bulleya).
        val bulleya = TrackMatcher.Target(
            "Bulleya", "Pritam, Amit Mishra, Shilpa Rao", 350,
        )
        assertTrue(
            TrackMatcher.hasProvenOfficialVideoEvidence(
                song(
                    "Bulleya Full Video | Ae Dil Hai Mushkil | Ranbir Kapoor, " +
                        "Anushka Sharma | Pritam, Amit Mishra, Shilpa Rao",
                    "SonyMusicIndiaVEVO",
                    durationText = "5:51",
                ),
                bulleya,
            ),
        )
    }

    @Test
    fun officialLyricsRequiresOfficialWordingAndKnownDrift() {
        assertNotNull(
            TrackMatcher.officialLyricsVideoScore(
                song("Song (Official Lyrics Video)", "Dave", "3:02"), dave,
            ),
        )
        // No "official": shelf/search provenance alone no longer admits.
        assertNull(
            TrackMatcher.officialLyricsVideoScore(
                song("Song (Lyrics Video)", "Dave", "3:02"), dave,
                fromArtistList = true,
            ),
        )
        // Unknown runtime: nothing to check drift against.
        assertNull(
            TrackMatcher.officialLyricsVideoScore(
                song("Song (Official Lyrics Video)", "Dave", null), dave,
                fromArtistList = true,
            ),
        )
        // Drift past the lyrics window.
        assertNull(
            TrackMatcher.officialLyricsVideoScore(
                song("Song (Official Lyrics Video)", "Dave", "5:30"), dave,
            ),
        )
        // Packaging channel, however official it calls itself.
        assertNull(
            TrackMatcher.officialLyricsVideoScore(
                song("Song (Official Lyrics Video)", "Dave Lyrics", "3:01"), dave,
            ),
        )
        // Artist-shelf provenance + official + drift still admits.
        assertNotNull(
            TrackMatcher.officialLyricsVideoScore(
                song("Song (Official Lyrics Video)", "Dave", "3:01"), dave,
                fromArtistList = true,
            ),
        )
    }

    @Test
    fun bestStrictVideoPrefersExactChannelEvidence() {
        val fake = song("Song (Official Video)", "Dave Lyrics")
        val bare = song("Song", "Dave", "3:05")
        assertEquals(bare, TrackMatcher.bestStrictVideo(listOf(fake, bare), dave))
    }
}
