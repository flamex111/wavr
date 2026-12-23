package com.music.wavr.data.sources

import com.music.wavr.data.TrackLog
import com.music.wavr.data.innertube.StreamResolver
import com.music.wavr.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.exceptions.SoundCloudGoPlusContentException
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfoItem

private const val TAG = "Wavr"

/**
 * Built-in SoundCloud, through the NewPipe extractor already in the APK —
 * no account, no server link, nothing to paste. Search rows come from
 * Search, Sources; a row the listener taps plays from here at up to
 * 128 kbps MP3.
 *
 * Ranked below the official-video fallback (see [SourceKind.SOUNDCLOUD])
 * so it never substitutes for a Spotify track: 128 kbps winning a race
 * against FLAC would be a downgrade dressed as coverage. Its job is the
 * catalogue Spotify does not have.
 */
class SoundCloudSource(
    override val config: SourceConfig,
) : MusicSource, SourceRegistry.ConfigBacked {

    override val configId: String get() = config.id
    override val kind: SourceKind get() = SourceKind.SOUNDCLOUD
    override val displayName: String get() = config.label.ifBlank { SourceKind.SOUNDCLOUD.label }

    /** No account or credentials: reachable is all there is to ask. */
    override suspend fun health(): SourceHealth = SourceHealth.Ok()

    override suspend fun search(
        query: String,
        limit: Int,
        waitForAll: Boolean,
        request: StreamRequest?,
        target: TrackMatcher.Target?,
    ): List<Song> = withContext(Dispatchers.IO) {
        StreamResolver.ensureExtractorInit()
        val extractor = ServiceList.SoundCloud.getSearchExtractor(
            query,
            listOf("tracks"),
            null,
        )
        extractor.fetchPage()
        val items = extractor.initialPage.items
            .filterIsInstance<StreamInfoItem>()
            .filter { !it.url.isNullOrBlank() && !it.name.isNullOrBlank() }
        TrackLog.d(TAG, "SoundCloud search \"$query\" -> ${items.size} tracks")
        items.take(limit).map { item ->
            Song(
                // The permalink is this source's own id for the track;
                // parseTrackKey splits on the first separator, so a URL
                // behind it is safe.
                videoId = SourceRegistry.trackKey(config.id, item.url),
                title = item.name,
                artist = item.uploaderName?.takeIf { it.isNotBlank() } ?: "Unknown Artist",
                thumbnailUrl = item.thumbnails.maxByOrNull { it.width }?.url,
                durationText = item.duration.takeIf { it > 0 }?.let { seconds ->
                    String.format("%d:%02d", seconds / 60, seconds % 60)
                },
                // 128 kbps MP3 is not HIGH; saying so keeps the quality
                // ceiling honest about these rows.
                sourceQuality = "LOW",
            )
        }
    }

    override suspend fun stream(trackId: String, request: StreamRequest): SourceStream? =
        withContext(Dispatchers.IO) {
            StreamResolver.ensureExtractorInit()
            val extractor = try {
                ServiceList.SoundCloud.getStreamExtractor(trackId).also { it.fetchPage() }
            } catch (e: SoundCloudGoPlusContentException) {
                // Paid catalogue: a miss, not an error — the resolver steps
                // over this source like any other that has not got the track.
                TrackLog.d(TAG, "SoundCloud Go+ track, no stream: $trackId")
                return@withContext null
            }
            val candidates = extractor.audioStreams.filter {
                !it.content.isNullOrBlank() &&
                    it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP
            }
            if (candidates.isEmpty()) {
                TrackLog.w(TAG, "SoundCloud had no progressive stream for $trackId")
                return@withContext null
            }
            val cap = (request as? StreamRequest.Capped)?.maxKbps
            val picked = candidates
                .filter { cap == null || it.averageBitrate <= cap }
                .maxByOrNull { it.averageBitrate }
                ?: candidates.minByOrNull { it.averageBitrate }
                ?: return@withContext null
            TrackLog.d(
                TAG,
                "SoundCloud stream ${picked.averageBitrate}kbps for $trackId",
            )
            SourceStream(
                url = picked.content,
                format = StreamFormat(
                    codec = picked.format?.name?.lowercase() ?: "mp3",
                    kbps = picked.averageBitrate.takeIf { it > 0 },
                ),
                durationSec = extractor.length.takeIf { it > 0 }?.toInt(),
            )
        }
}
