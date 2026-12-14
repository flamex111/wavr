package com.music.bitchord.data.canvas

import com.metrolist.innertubex.extraction.StreamResolveException
import com.music.bitchord.data.DebugLog as Log
import com.music.bitchord.data.TrackLog
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.innertube.InnerTubeXResolver
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.CancellationException

/**
 * The last canvas source: no label published animated art for this track,
 * so loop a few seconds of the song's own official video instead — the
 * Spotify-style clip the player shows when there is no Canvas.
 *
 * Identity is not re-judged here. [YtMusicRepository.resolveVideo] is the
 * convert-to-video pairing: YouTube's own pairing first, else the strict
 * official-video search (exact title/version, shared artist or VEVO/Topic
 * channel, cover/3D/8D reuploads vetoed). A miss is a normal answer and
 * the still art stays up; a stranger's upload is never looped.
 *
 * The stream is the same picture [com.music.bitchord.ui.player.MusicVideoEngine]
 * would show for that video: it plays cropped behind the controls,
 * silent, five seconds at a time, so it is asked at full HD — the
 * crop throws away the sides and a lower rung reads blurry.
 */
object OfficialVideoCanvas {

    private const val TAG = "OfficialVideoCanvas"

    /**
     * Cropped to a square/portrait cover, a 720p landscape stream
     * leaves ~720px across a 1080px+ screen and reads blurry; ask
     * 1080p first. It is a silent 5-6s loop, cached after one fetch.
     */
    private const val MAX_HEIGHT = 1080

    /** Same still-cover guard as the video surface: below this it is a sleeve held still. */
    private const val MIN_VIDEO_ASPECT = 1.2f

    /**
     * Skip the video's opening (black frames, logos, dialogue intros) and
     * loop from here. The player falls back to 0 for a video too short
     * to hold the window.
     */
    private const val LOOP_START_MS = 30_000L

    suspend fun search(song: Song): CanvasArtwork? {
        // A video track already shows its full picture in video mode;
        // resolveVideo also refuses it. Local files have no pairing.
        if (song.isVideo || song.videoId.isBlank()) return null
        val video = try {
            // Plain resolve, as before: forcing a fresh search here raced
            // Convert to video's own pairing/extraction and broke the
            // video surface. A video Convert already proved is reused
            // from cache; otherwise the warm-up's answer stands.
            YtMusicRepository.cachedVideoVersion(song.videoId)
                ?: YtMusicRepository.resolveVideo(song)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(TAG, "video pairing failed: ${e.message}")
            null
        } ?: run {
            TrackLog.w(TAG, "canvas loop: no official video twin for '${song.title}'", song.videoId)
            return null
        }

        // Attempt ladder, each rung caught: a throw used to skip 360p
        // entirely and the 360 rung was plain-only (useless age-gated).
        var stream: InnerTubeXResolver.VideoStream? = null
        for ((height, age) in listOf(MAX_HEIGHT to false, MAX_HEIGHT to true, 720 to false, 720 to true, 480 to true, 360 to true, 360 to false)) {
            stream = try {
                InnerTubeXResolver.extractVideo(video.videoId, height, ageRestricted = age)
            } catch (e: CancellationException) { throw e
            } catch (e: StreamResolveException) {
                TrackLog.w(TAG, "canvas loop: ${height}p age=$age failed (${e.reason}) for '${song.title}'", song.videoId); null
            } catch (e: Exception) {
                TrackLog.w(TAG, "canvas loop: ${height}p age=$age failed: ${e.message} for '${song.title}'", song.videoId); null
            }
            if (stream != null) break
        }
        if (stream == null) {
            TrackLog.w(TAG, "canvas loop: twin ${video.videoId} stream extraction failed for '${song.title}'", song.videoId)
            return null
        }

        // No aspect veto: a square/vertical official video still moves,
        // and refusing it broke the floor — every song with a proved
        // official video gets the 5-6s loop, whatever its shape.
        if (stream.aspect < MIN_VIDEO_ASPECT) {
            TrackLog.d(TAG, "canvas loop: twin ${video.videoId} aspect ${stream.aspect} square, looping anyway for '${song.title}'", song.videoId)
        }
        TrackLog.d(TAG, "canvas loop: looping official video ${video.videoId} for '${song.title}'", song.videoId)
        return CanvasArtwork(
            url = stream.url,
            // The song's own metadata, so CanvasArtwork.matches() — which
            // every caller re-checks — passes by construction. Identity
            // was established by resolveVideo, not by this label.
            title = song.title,
            artist = song.artist,
            album = song.albumName,
            source = CanvasSource.VIDEO,
            headers = stream.headers,
            mimeType = stream.mimeType.substringBefore(';').trim()
                .takeIf { it.isNotBlank() },
            loopStartMs = LOOP_START_MS,
        )
    }
}
