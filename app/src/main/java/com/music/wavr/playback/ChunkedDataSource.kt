package com.music.wavr.playback

import android.net.Uri
import android.util.Log
import com.music.wavr.data.TrackLog
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import com.music.wavr.data.innertube.PlayerClient
import com.music.wavr.data.innertube.StreamResolver
import java.io.InterruptedIOException

/**
 * Fetches a stream as a run of bounded ranges instead of one open-ended read.
 *
 * googlevideo paces a continuous response down to roughly playback speed:
 * ask for a whole track in one request and it arrives at about 15kB/s, barely
 * ahead of the rate it is being consumed at. Ask for the same bytes as bounded
 * ranges and each one is served at line rate — measured on the same track,
 * over the same connection, seconds apart:
 *
 * ```
 *   GET (unbounded)               15.5 kB/s
 *   Range: bytes=0-2097151         5.7 MB/s
 * ```
 *
 * That is the difference between a player that can build a buffer and one that
 * can only just keep up, and it is why a stall never recovers into a cushion:
 * there is no spare bandwidth to catch up with.
 *
 * [AudioCache] already fetches this way — it is why read-ahead can put a whole
 * track on disk in the time between songs. This puts the player's own reads on
 * the same footing, which matters for the track being listened to right now:
 * read-ahead deliberately never touches it (Media3 locks a cache entry to one
 * writer), so without this it is the one track that always streams throttled.
 *
 * Transparent to everything above it. [CacheDataSource][androidx.media3.datasource.cache.CacheDataSource]
 * sees one continuous stream of the length it asked for. Bounded requests are
 * split too, so no caller can exceed [PlayerClient.rangeBytesFor].
 */
@UnstableApi
class ChunkedDataSource(
    private val upstream: DataSource,
    private val chunkBytes: Long,
) : DataSource {

    private var baseSpec: DataSpec? = null
    private var position = 0L
    private var bytesRemaining = 0L
    private var chunkRemaining = 0L
    private var chunkOpen = false
    private var rangeBytes = chunkBytes

    /** Set when the request can't be improved on, and is simply forwarded. */
    private var passthrough = false
    private var unknownTotal = false

    override fun addTransferListener(transferListener: TransferListener) {
        upstream.addTransferListener(transferListener)
    }

    /**
     * The total size has to be known up front, or there is no way to say where
     * the last range ends. Every progressive googlevideo URL carries it as
     * `clen`, which costs nothing to read; anything else is forwarded as-is.
     */
    override fun open(dataSpec: DataSpec): Long {
        baseSpec = dataSpec
        position = dataSpec.position

        val total = dataSpec.uri.getQueryParameter("clen")?.toLongOrNull()
        // Monochrome FLAC carries no clen, so it took the passthrough
        // open-ended read — and tracks.monochrome.st paces that like
        // googlevideo: bounded ranges arrived at line rate (header
        // warm), the open-ended audition read at 1MiB trickled and
        // the upgrade never proved (bloodline, 71s). Chunk it with an
        // unknown total: bounded ranges until the server says 416/EOF.
        if (total == null && dataSpec.uri.host?.contains("monochrome") == true) {
            passthrough = false
            unknownTotal = true
            bytesRemaining = if (dataSpec.length == C.LENGTH_UNSET.toLong()) {
                Long.MAX_VALUE / 4
            } else dataSpec.length
            // 256kB ranges: a 1MB Monochrome range on a slow/contended
            // link sat uncompleted until read-timeout (Janiye range
            // 1114112-2162687 refused), so buffered never advanced.
            rangeBytes = minOf(chunkBytes, 256L * 1024)
            if (bytesRemaining > 0) openChunk()
            return if (dataSpec.length == C.LENGTH_UNSET.toLong()) {
                C.LENGTH_UNSET.toLong()
            } else bytesRemaining
        }
        if (total == null) {
            passthrough = true
            chunkOpen = true
            // Reported, not just thrown. Nothing but googlevideo carries `clen`,
            // so every module stream comes through this branch — and this was
            // the one open in the app whose refusal was neither logged nor
            // handed anywhere. A dead Tidal URL surfaced as a bare
            // ExoPlaybackException with not one line naming the server that
            // produced it or the status it produced.
            try {
                return upstream.open(dataSpec)
            } catch (e: Exception) {
                if (interruptedCause(e) == null) {
                    // `host` is null exactly when the URL was too broken to
                    // parse, which is the case most in need of naming — so fall
                    // back to the string itself rather than logging "null".
                    val who = dataSpec.uri.host ?: dataSpec.uri.toString().take(120)
                    TrackLog.w(TAG, "$who refused the stream: ${e.message}")
                    report(dataSpec, e)
                }
                throw e
            }
        }

        passthrough = false
        val end = if (dataSpec.length == C.LENGTH_UNSET.toLong()) {
            total
        } else {
            minOf(total, position + dataSpec.length)
        }
        bytesRemaining = (end - position).coerceAtLeast(0L)
        rangeBytes = minOf(chunkBytes, PlayerClient.rangeBytesFor(dataSpec.uri.toString()))
        if (bytesRemaining > 0) openChunk()
        return bytesRemaining
    }

    private fun openChunk() {
        val length = minOf(rangeBytes, bytesRemaining)
        val spec = requireNotNull(baseSpec).buildUpon()
            .setPosition(position)
            .setLength(length)
            .build()
        var attempt = 0
        while (true) {
          try {
            upstream.open(spec)
            break
          } catch (e: Exception) {
            // A range interrupted mid-flight (the repeated VISIONOS refusals,
            // and the ones in the 1.11.60 log) is retried in place instead of
            // surfacing as a stall; a genuinely cancelled read (thread
            // interrupted, e.g. read-ahead dropped) still throws at once.
            //
            // The interruption is looked for in the cause chain, not just at
            // the top (1.11.61). media3's OkHttpDataSource wraps every
            // IOException in a HttpDataSourceException whose message is the
            // cause's toString, so catching InterruptedIOException directly
            // never matched a real range fetch: the retry was dead code for the
            // whole player path, and one interrupted 256kB range was thrown
            // straight out. Five of them in one log, five dead ranges.
            val interrupted = interruptedCause(e)
            if (interrupted != null) {
              if (Thread.currentThread().isInterrupted || ++attempt > MAX_RANGE_RETRIES) throw e
              TrackLog.w(
                TAG,
                "range $position-${position + length - 1} interrupted " +
                    "(${interrupted.message ?: interrupted.javaClass.simpleName}), " +
                    "retry $attempt of $MAX_RANGE_RETRIES",
              )
              runCatching { upstream.close() }
              Thread.sleep(RANGE_RETRY_MS * attempt)
              continue
            }
            if (e is HttpDataSource.InvalidResponseCodeException) {
              if (unknownTotal && e.responseCode == 416) {
                // Past the end of an unknown-length stream: real EOF.
                bytesRemaining = 0L
                chunkRemaining = 0L
                chunkOpen = false
                return
              }
              throw e
            }
            // Which host and which client minted the URL is the first thing
            // worth knowing when a range is refused, and neither is recoverable
            // from anywhere else by the time this surfaces as a playback error.
            // The old line printed the `c` parameter alone, which is absent on
            // anything but a googlevideo URL - so the one refusal worth reading
            // said "refused for null" and named no server (1.11.61).
            val who = spec.uri.host ?: spec.uri.toString().take(120)
            TrackLog.w(
              TAG,
              "range $position-${position + length - 1} refused by $who " +
                  "client=${spec.uri.getQueryParameter("c") ?: "untagged"} " +
                  "interrupted=${Thread.currentThread().isInterrupted}: ${e.message}",
            )
            // This is the only place a refusal of the *real* fetch is seen.
            // Left here it is just a failed track; handed back, it is the
            // one piece of evidence that retiring the client rests on.
            report(spec, e)
            throw e
          }
        }
        chunkRemaining = length
        chunkOpen = true
    }

    /**
     * The interruption inside [e], if there is one.
     *
     * media3's OkHttpDataSource wraps every IOException in a
     * HttpDataSourceException, so the type worth testing for sits at the end of
     * a short cause chain rather than at the top. Bounded: a library that
     * wrapped its own exception in a loop must not hang the loading thread.
     */
    private fun interruptedCause(e: Throwable): InterruptedIOException? {
        var cause: Throwable? = e
        var depth = 0
        while (cause != null && depth++ < 6) {
            if (cause is InterruptedIOException) return cause
            cause = cause.cause
        }
        return null
    }

    /**
     * Hands a refusal back to whoever minted the URL that was refused.
     *
     * [StreamResolver] sorts out whether the URL was one of its own — see
     * [StreamResolver.onPlaybackRefused]. Anything that isn't a refusal, or
     * isn't from a client it models, costs nothing here.
     */
    private fun report(spec: DataSpec, e: Exception) {
        if (e is HttpDataSource.InvalidResponseCodeException) {
            StreamResolver.onPlaybackRefused(spec.uri.toString(), e.responseCode)
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (passthrough) return upstream.read(buffer, offset, length)
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT

        // A range that ends early is re-opened for the part that didn't
        // arrive, which is also how the step to the next range happens. The
        // attempt limit is what stops a server that has decided to send
        // nothing from spinning here forever.
        var interruptedRetries = 0
        repeat(MAX_EMPTY_RANGES) {
            if (chunkRemaining == 0L) {
                closeChunk()
                openChunk()
                if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
            }
            val read = try {
                upstream.read(buffer, offset, minOf(length.toLong(), chunkRemaining).toInt())
            } catch (e: Exception) {
                // A read interrupted mid-range (socket timeout wrapped
                // by OkHttpDataSource) used to surface at once and kill
                // the picture, while an interrupted OPEN was retried.
                // Position only advances on a successful return, so
                // reopening the range at [position] cannot duplicate
                // bytes. Bounded, and a genuinely cancelled thread
                // (interrupt flag set) still throws immediately.
                val interrupted = interruptedCause(e)
                if (interrupted == null || Thread.currentThread().isInterrupted ||
                    ++interruptedRetries > MAX_RANGE_RETRIES
                ) throw e
                TrackLog.w(
                    TAG,
                    "range read at $position interrupted " +
                        "(${interrupted.message ?: interrupted.javaClass.simpleName}), " +
                        "retry $interruptedRetries of $MAX_RANGE_RETRIES",
                )
                closeChunk()
                try {
                    Thread.sleep(RANGE_RETRY_MS * interruptedRetries)
                } catch (sleepInterrupted: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw e
                }
                openChunk()
                if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
                return@repeat
            }
            if (read != C.RESULT_END_OF_INPUT) {
                position += read
                chunkRemaining -= read
                bytesRemaining -= read
                return read
            }
            chunkRemaining = 0L
        }
        return C.RESULT_END_OF_INPUT
    }

    private fun closeChunk() {
        if (chunkOpen) {
            upstream.close()
            chunkOpen = false
        }
    }

    override fun getUri(): Uri? = upstream.uri ?: baseSpec?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() {
        unknownTotal = false
        closeChunk()
        baseSpec = null
        bytesRemaining = 0L
        chunkRemaining = 0L
    }

    private companion object {
        const val TAG = "Wavr"

        /** Enough to ride out a truncated range, not enough to hang on a dead one. */
        const val MAX_EMPTY_RANGES = 3
        const val MAX_RANGE_RETRIES = 3
        const val RANGE_RETRY_MS = 80L
    }

    /** Wraps [upstream]'s sources so everything opened through it is ranged. */
    class Factory(
        private val upstream: DataSource.Factory,
        private val chunkBytes: Long,
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource =
            ChunkedDataSource(upstream.createDataSource(), chunkBytes)
    }
}
