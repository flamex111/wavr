package com.music.wavr.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.wavr.data.AppleCatalogue
import com.music.wavr.data.YtMusicRepository
import com.music.wavr.data.canvas.AppleArtistArtRepository
import com.music.wavr.data.canvas.CanvasArtwork
import com.music.wavr.data.canvas.CanvasRepository
import com.music.wavr.data.LikeState
import com.music.wavr.data.OfflinePlaylists
import com.music.wavr.data.model.LikeStatus
import com.music.wavr.data.model.Song
import com.music.wavr.data.settings.AppSettings
import com.music.wavr.download.Downloads

/** The shared pages' settings and downloads, answered from the phone's own stores. */
object AndroidAppUiHost : AppUiHost {
    override val swipeToPlayNext = AppSettings.swipeToPlayNext
    override val pinnedPlaylists = AppSettings.pinnedPlaylists
    override val librarySort = AppSettings.librarySort
    override val layoutMode = AppSettings.layoutMode

    @Composable
    override fun downloadedIds(): Set<String> {
        val saved by Downloads.saved.collectAsStateWithLifecycle()
        return saved.keys
    }

    /**
     * Registered by MainActivity, which owns the view model that writes the
     * like to the Spotify account (or the device Liked playlist for local
     * files) and splices it into Liked Songs at once.
     */
    @Volatile
    var likeHandler: ((Song) -> Unit)? = null

    @Composable
    override fun likeEnabled(song: Song): Boolean {
        val spotifyToken by AppSettings.spotifySpdcToken.collectAsStateWithLifecycle()
        return likeHandler != null &&
            (song.localUri != null || spotifyToken.isNotBlank())
    }

    @Composable
    override fun likeStatus(song: Song): LikeStatus {
        val overrides by LikeState.overrides.collectAsStateWithLifecycle()
        val offlineLiked by OfflinePlaylists.liked.collectAsStateWithLifecycle()
        val uri = song.localUri
        return when {
            uri != null ->
                if (uri in offlineLiked) LikeStatus.LIKE else LikeStatus.INDIFFERENT
            else -> overrides[song.videoId] ?: LikeStatus.INDIFFERENT
        }
    }

    override fun toggleLike(song: Song) {
        likeHandler?.invoke(song)
    }

    override suspend fun releaseMotion(album: String, artist: String): CanvasArtwork? {
        if (!AppSettings.animatedCanvas.value || album.isBlank() || artist.isBlank()) return null
        return CanvasRepository.canvasForAlbum(album, artist)
    }

    /**
     * The clip the artist page plays, off the same proven Apple lookup — so
     * opening the artist from the card costs nothing more, and a card never
     * moves with somebody else's face. The YouTube page it is proved against is
     * fetched only when that lookup hasn't settled already.
     */
    override suspend fun artistMotion(browseId: String, artistName: String): CanvasArtwork? {
        if (!AppSettings.animatedCanvas.value) return null
        val art = AppleArtistArtRepository.artFor(browseId, artistName) {
            YtMusicRepository.artistLanding(browseId).getOrNull()?.let(AppleCatalogue::titlesOf).orEmpty()
        }
        return art?.videoUrl?.let { CanvasArtwork(url = it) }
    }
}
