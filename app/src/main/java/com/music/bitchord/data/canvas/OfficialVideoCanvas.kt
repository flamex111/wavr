package com.music.bitchord.data.canvas

import com.metrolist.innertubex.extraction.StreamResolveException
import com.music.bitchord.data.DebugLog as Log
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
 * would show for that video, capped lower: it plays cropped behind the
 * controls, silent, five seconds at a time.
 */
object OfficialVideoCanvas {

    private const val TAG = "OfficialVideoCanvas"

    /** Background art, not the video surface: 720p is plenty cropped. */
    private const val MAX_HEIGHT = 720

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
            // forceRetry: the silent warm-up at track start remembers a
            // transient miss for 10 minutes, and plain resolveVideo would
            // hand that miss straight back without searching — while
            // Convert to video, which forces, finds the video fine.
            // CanvasRepository's own miss cache bounds how often this runs.
            YtMusicRepository.cachedVideoVersion(song.videoId)
                ?: YtMusicRepository.resolveVideo(song, forceRetry = true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(TAG, "video pairing failed: ${e.message}")
            null
        } ?: return null

        val stream = try {
            InnerTubeXResolver.extractVideo(video.videoId, MAX_HEIGHT)
                ?: InnerTubeXResolver.extractVideo(video.videoId, MAX_HEIGHT, ageRestricted = true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: StreamResolveException) {
            // Age-gated: ask again the way MusicVideoEngine does.
            try {
                InnerTubeXResolver.extractVideo(video.videoId, MAX_HEIGHT, ageRestricted = true)
            } catch (e2: CancellationException) {
                throw e2
            } catch (e2: Exception) {
                Log.d(TAG, "video stream failed: ${e2.message}")
                null
            }
        } catch (e: Exception) {
            Log.d(TAG, "video stream failed: ${e.message}")
            null
        } ?: return null

        if (stream.aspect < MIN_VIDEO_ASPECT) return null
        Log.d(TAG, "looping official video ${video.videoId} for '${song.title}'")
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
