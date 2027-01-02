package com.music.wavr.playback.smart

import android.content.Context
import android.media.MediaDataSource
import android.net.Uri
import android.util.Log
import androidx.media3.common.util.UnstableApi
import com.music.wavr.data.TrackLog
import com.music.wavr.data.model.Song
import com.music.wavr.data.model.VersionTimeMap
import com.music.wavr.playback.AudioCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.system.measureTimeMillis

/**
 * Analyzes audio waveforms/energy envelopes to find the exact time alignment
 * offset between two versions of the same track (e.g. YouTube music video with intro
 * skit vs studio catalogue audio release).
 */
@UnstableApi
object VersionAudioAligner {

    private const val TAG = "VersionAudioAligner"
    private const val HOP_MS = 10.0 // 100 frames per second (10ms resolution)
    private const val WIN_MS = 40.0 // 40ms analysis window
    private const val MAX_LAG_SECONDS = 75.0 // Long intros (Starboy ~40s) sit past the old ±40s edge
    private const val MIN_CONFIDENCE = 0.40 // Minimum normalized correlation

    // Cache computed offsets so subsequent switches are instantaneous:
    // (sourceVideoId, targetVideoId) -> offsetMs
    private val offsetCache = ConcurrentHashMap<Pair<String, String>, Long>()

    /**
     * Piecewise maps for edited cuts whose lag changes mid-song (Tere Liye:
     * catalogue 4:40, official video 3:37, same opening, a whole section
     * cut later). One offset cannot describe those: the opening lag is ~0
     * and the tail lag is about the duration difference, so holding the
     * opening figure put the picture a section away from the singing while
     * the lyrics — correctly on the catalogue clock — looked out of sync
     * with the video. Measured by anchor windows across the whole track,
     * in the same shape as YouTube's own segmentMap.
     */
    private val mapCache = ConcurrentHashMap<Pair<String, String>, VersionTimeMap>()

    /** How far a switch to the other cut has got; published for stats for nerds. */
    enum class CutPhase { FETCHING, MEASURING, ALIGNED, FAILED }

    /**
     * What the switch to the other cut currently knows — the three things a
     * listener actually wants confirmation of: that the other version has been
     * *fetched*, that it has been *measured*, and what shift the transition is
     * going to apply.
     *
     * Kept after the swap lands rather than cleared with it, because the shift
     * is only readable once the cut it describes is the one playing. Scoped to
     * the pair: [NowPlayingScreen] ignores a record naming a track the player
     * is nowhere near, so yesterday's measurement never describes today's song.
     */
    data class AlignmentStatus(
        /** The cut playing when the switch started. */
        val sourceId: String,
        /** The cut being switched to. */
        val targetId: String,
        val phase: CutPhase,
        /** The shift that will be — or was — applied, once it is known. */
        val offsetMs: Long? = null,
        /** True when the figure came out of the cache instead of a fresh pass. */
        val fromCache: Boolean = false,
    )

    val status = MutableStateFlow<AlignmentStatus?>(null)

    /**
     * Names one run of a switch, so the phases that follow can be told apart
     * from the next switch's.
     *
     * A switch is cancelled the moment a second one outranks it, but only at
     * its next suspension point — the statement a cancelled pass is standing on
     * when the new one takes over still runs. Without this, the pass that had
     * already lost would publish [CutPhase.MEASURING] on top of the
     * replacement's [CutPhase.FETCHING], and the status would describe two
     * switches at once.
     */
    private val attempt = AtomicLong()

    /** Opens a switch's status and reports where it starts: fetching. */
    fun beginAttempt(sourceId: String, targetId: String): Long {
        val token = attempt.incrementAndGet()
        status.value = AlignmentStatus(sourceId, targetId, CutPhase.FETCHING)
        return token
    }

    /**
     * Moves the attempt named by [token] on to [phase], and does nothing if a
     * later attempt has taken over since — see [attempt].
     *
     * Non-suspending for the same reason: this is called from a coroutine that
     * can already be cancelled, and a suspending publish would have to survive
     * that to record a phase.
     */
    fun publishPhase(
        token: Long,
        phase: CutPhase,
        offsetMs: Long? = null,
        fromCache: Boolean = false,
    ) {
        if (attempt.get() != token) return
        val current = status.value ?: return
        status.value = current.copy(phase = phase, offsetMs = offsetMs, fromCache = fromCache)
    }

    /**
     * Returns cached offset in milliseconds if already computed, or null if unknown.
     */
    fun getCachedOffsetMs(sourceVideoId: String, targetVideoId: String): Long? {
        if (sourceVideoId == targetVideoId) return 0L
        return offsetCache[sourceVideoId to targetVideoId]
    }

    /** Measured piecewise map for an edited cut, when one was built. */
    fun getCachedMap(sourceVideoId: String, targetVideoId: String): VersionTimeMap? =
        if (sourceVideoId == targetVideoId) null else mapCache[sourceVideoId to targetVideoId]

    /**
     * Drops a cached offset for one pair (both directions) so the next
     * caller re-measures instead of trusting a figure published for an
     * earlier play of the same video. Used when the same track is
     * restarted/reselected and its lyric transform is revalidated:
     * a wrong cached offset (Kabira +28s) otherwise survived every
     * restart for the whole session.
     */
    fun evictOffsetMs(sourceVideoId: String, targetVideoId: String) {
        offsetCache.remove(sourceVideoId to targetVideoId)
        offsetCache.remove(targetVideoId to sourceVideoId)
        mapCache.remove(sourceVideoId to targetVideoId)
        mapCache.remove(targetVideoId to sourceVideoId)
    }

    /**
     * Calculates or retrieves the time offset (in milliseconds) from [sourceSong] to [targetSong].
     * Target timestamp = (source timestamp + offsetMs).
     *
     * **null means it could not be measured** — no bytes on disk, a container
     * the decoder would not open, a correlation too weak to believe. Callers
     * must not fold that into `0`, which is a real answer meaning the two cuts
     * open on the same second; a silent zero is how a thirty-second difference
     * ends up as a swap that lands exactly where the other version left it,
     * with nothing on screen to say the measurement never happened.
     */
    suspend fun findOffsetMs(
        context: Context,
        sourceSong: Song,
        targetSong: Song,
        currentPosMs: Long = 0L,
    ): Long? = withContext(Dispatchers.IO) {
        if (sourceSong.videoId == targetSong.videoId) return@withContext 0L
        val cached = offsetCache[sourceSong.videoId to targetSong.videoId]
        if (cached != null) return@withContext cached

        // Bytes may still be arriving via read-ahead when convert is tapped
        // (Ashke: source head on disk, target head short). One instant
        // check gave up with null and the picture ran unshifted. Retry a
        // few times so the measurement gets its bytes instead of failing.
        var sourceDs = openDataSource(context, sourceSong)
        var targetDs = openDataSource(context, targetSong)
        var byteWait = 0
        while ((sourceDs == null || targetDs == null) && byteWait < 6) {
            safeClose(sourceDs)
            safeClose(targetDs)
            kotlinx.coroutines.delay(1_500L)
            sourceDs = openDataSource(context, sourceSong)
            targetDs = openDataSource(context, targetSong)
            byteWait++
        }

        if (sourceDs == null || targetDs == null) {
            safeClose(sourceDs)
            safeClose(targetDs)
            TrackLog.w(
                TAG,
                "Alignment for '${sourceSong.title}': no bytes on disk to measure against",
                sourceSong.videoId,
            )
            return@withContext null
        }

        try {
            // Both decodes at once rather than one after the other, and every
            // phase timed: the measurement runs against a deadline (see
            // [PlaybackService]'s ALIGNMENT_MEASURE_TIMEOUT_MS), and a result
            // arriving past it is discarded as if it had never happened — the
            // swap then goes out with no shift even though the offset was
            // computed. The field log caught exactly that race, with the
            // correlation succeeding 10 ms over a tighter budget.
            // Duration-diff prior: a video 43s longer than the catalogue
            // cut (Starboy 4:34 vs 3:51) carries its extra time as an
            // intro/outro, so the true lag sits near the difference or
            // near zero — and the longer side must be decoded far enough
            // that the overlap at that lag is tens of seconds, not the
            // 5s sliver the old fixed 45s/45s windows left at a 40s lag
            // (conf 0.256, rejected, convert landed unshifted).
            val sourceDurSec = durationSeconds(sourceSong)
                ?: AudioDecoder.containerDurationSeconds(sourceDs)
            val targetDurSec = durationSeconds(targetSong)
                ?: AudioDecoder.containerDurationSeconds(targetDs)
            val durationDiffSec = if (sourceDurSec != null && targetDurSec != null) {
                targetDurSec - sourceDurSec
            } else {
                null
            }
            val sourceEndSec = decodeEndSec(durationDiffSec?.let { -it })
            val targetEndSec = decodeEndSec(durationDiffSec)
            TrackLog.d(
                TAG,
                "Alignment prior for '${sourceSong.title}': sourceDur=${sourceDurSec}s " +
                    "targetDur=${targetDurSec}s diff=${durationDiffSec}s " +
                    "windows=0..${sourceEndSec}s/0..${targetEndSec}s",
                sourceSong.videoId,
            )
            var decodes: Pair<Pair<AudioDecoder.Pcm, Double>?, Pair<AudioDecoder.Pcm, Double>?> =
                null to null
            val decodeMs = measureTimeMillis {
                decodes = coroutineScope {
                    val source = async(Dispatchers.IO) {
                        AudioDecoder.decodeRegion(sourceDs, 0.0, sourceEndSec)
                    }
                    val target = async(Dispatchers.IO) {
                        AudioDecoder.decodeRegion(targetDs, 0.0, targetEndSec)
                    }
                    source.await() to target.await()
                }
            }
            val (sourceDecode, targetDecode) = decodes

            if (sourceDecode == null || targetDecode == null) {
                return@withContext null
            }

            val (pcmSource, startSourceSec) = sourceDecode
            val (pcmTarget, startTargetSec) = targetDecode

            if (pcmSource.samples.isEmpty() || pcmTarget.samples.isEmpty()) {
                return@withContext null
            }

            var envelopes: Pair<FloatArray, FloatArray> = FloatArray(0) to FloatArray(0)
            val envelopeMs = measureTimeMillis {
                envelopes = computeEnergyEnvelope(pcmSource.samples, pcmSource.sampleRate) to
                    computeEnergyEnvelope(pcmTarget.samples, pcmTarget.sampleRate)
            }

            // Plausible lag range from the prior: extra time can only sit
            // before the song (lag near the diff) or after it (lag near
            // zero), so a lag far outside [min(0,diff), max(0,diff)] is a
            // periodic-beat alias, not an intro. ±12s of slack for edits.
            val lagLoSec = durationDiffSec?.let { min(0.0, it) - 12.0 } ?: -MAX_LAG_SECONDS
            val lagHiSec = durationDiffSec?.let { max(0.0, it) + 12.0 } ?: MAX_LAG_SECONDS
            var correlation: Correlation = Correlation(0, 0.0, 0, 0)
            var onsetCorrelation: Correlation = Correlation(0, 0.0, 0, 0)
            val correlateMs = measureTimeMillis {
                correlation = crossCorrelate(
                    envelopes.first, envelopes.second,
                    minLagSec = lagLoSec, maxLagSec = lagHiSec,
                )
                onsetCorrelation = crossCorrelate(
                    onsetEnvelope(envelopes.first), onsetEnvelope(envelopes.second),
                    minLagSec = lagLoSec, maxLagSec = lagHiSec,
                )
            }
            TrackLog.d(
                TAG,
                "Alignment timings for '${sourceSong.title}': decode=${decodeMs}ms, " +
                    "envelope=${envelopeMs}ms, correlate=${correlateMs}ms",
                sourceSong.videoId,
            )
            var bestLagFrames = correlation.lagFrames
            var confidence = correlation.confidence
            var corrFloor = correlation.floor
            var corrCeiling = correlation.ceiling
            TrackLog.d(
                TAG,
                "Alignment for '${sourceSong.title}' -> '${targetSong.title}': lagFrames=$bestLagFrames, conf=$confidence, range=${correlation.floor}..${correlation.ceiling}",
                sourceSong.videoId,
            )

            // Onset-flux second opinion: RMS envelope correlation can
            // drown in a loud, steady mix (Starboy conf=0.255). Positive
            // log-energy diff keeps only attacks. Neither method alone
            // lowers the gate; agreement between them, or a peak where
            // the duration prior says the intro must be, is the evidence.
            TrackLog.d(TAG, "Alignment onset retry for '${sourceSong.title}': lagFrames=${onsetCorrelation.lagFrames} conf=${onsetCorrelation.confidence}", sourceSong.videoId)
            // A strong envelope peak (52 Bars conf 0.99) is never displaced
            // by an onset alias on a different feature scale.
            if (onsetCorrelation.confidence > confidence && confidence < 0.70) {
                bestLagFrames = onsetCorrelation.lagFrames
                confidence = onsetCorrelation.confidence
                corrFloor = onsetCorrelation.floor
                corrCeiling = onsetCorrelation.ceiling
            }
            var methodsAgree = kotlin.math.abs(
                correlation.lagFrames - onsetCorrelation.lagFrames,
            ) <= 30 && correlation.confidence >= 0.35 &&
                onsetCorrelation.confidence >= 0.35
            // Same-opening proof (Kabira: video 4:12 vs catalogue 3:43,
            // extra ~29s sits after the song, not before it). The
            // duration prior below assumes extra time is an intro and
            // manufactured a +28s offset from a repetitive chorus
            // alias; lyrics then ran a whole outro behind the singing
            // and the cached figure survived every restart. If the
            // first seconds of both cuts correlate strongly at a
            // near-zero lag on both envelope and onset, the cuts open
            // together whatever their total lengths say, and no
            // duration-prior candidate may displace that. A real
            // intro (Starboy, exes, Tu Chahiye) opens on dialogue/
            // skit against the catalogue opening, so this proof does
            // not fire there and the prior still works.
            var sameOpeningProven = false
            if (durationDiffSec != null && kotlin.math.abs(durationDiffSec) > 8.0 &&
                kotlin.math.abs(startTargetSec - startSourceSec) < 0.5 &&
                envelopes.first.size >= 800 && envelopes.second.size >= 800
            ) {
                val openingSource = envelopes.first.copyOfRange(
                    0, min(1_200, envelopes.first.size),
                )
                val openingTarget = envelopes.second.copyOfRange(
                    0, min(1_450, envelopes.second.size),
                )
                val openingEnv = crossCorrelate(
                    openingSource, openingTarget,
                    minLagSec = -2.5, maxLagSec = 2.5,
                )
                val openingOnset = crossCorrelate(
                    onsetEnvelope(openingSource), onsetEnvelope(openingTarget),
                    minLagSec = -2.5, maxLagSec = 2.5,
                )
                var openingBest = openingEnv
                if (openingOnset.confidence > openingEnv.confidence &&
                    openingEnv.confidence < 0.70
                ) {
                    openingBest = openingOnset
                }
                val openingAgree = kotlin.math.abs(
                    openingEnv.lagFrames - openingOnset.lagFrames,
                ) <= 30 && openingEnv.confidence >= 0.35 &&
                    openingOnset.confidence >= 0.35
                sameOpeningProven = openingAgree &&
                    openingBest.confidence >= 0.75 &&
                    kotlin.math.abs(openingBest.lagFrames * HOP_MS) <= 2_500.0
                TrackLog.d(
                    TAG,
                    "Alignment opening check for '${sourceSong.title}': " +
                        "lag=${openingBest.lagFrames * HOP_MS / 1000.0}s " +
                        "conf=${openingBest.confidence} agree=$openingAgree " +
                        "proven=$sameOpeningProven globalLag=" +
                        "${bestLagFrames * HOP_MS / 1000.0}s conf=$confidence",
                    sourceSong.videoId,
                )
                if (sameOpeningProven) {
                    if (kotlin.math.abs(bestLagFrames * HOP_MS) > 2_500.0) {
                        TrackLog.w(
                            TAG,
                            "Alignment for '${sourceSong.title}': same opening " +
                                "proven, rejecting far lag " +
                                "${bestLagFrames * HOP_MS / 1000.0}s " +
                                "(extra duration is not an intro)",
                            sourceSong.videoId,
                        )
                        bestLagFrames = openingBest.lagFrames
                        corrFloor = openingBest.floor
                        corrCeiling = openingBest.ceiling
                    }
                    confidence = max(confidence, openingBest.confidence)
                    methodsAgree = true
                }
            }
            // Duration-prior candidate (exes: video 3:08 vs audio 2:39,
            // measured offset -160ms, lyrics a whole intro out): the
            // global peak can be a repetitive-beat alias near zero while
            // the true intro lag sits near the duration difference with
            // a slightly lower peak. Score that window explicitly and
            // prefer it when it is anywhere near as strong — a peak
            // where the extra time must be beats an alias where it
            // cannot be explained.
            if (!sameOpeningProven &&
                durationDiffSec != null && kotlin.math.abs(durationDiffSec) > 8.0 &&
                kotlin.math.abs(bestLagFrames * HOP_MS / 1000.0 - durationDiffSec) > 8.0
            ) {
                val priorEnv = crossCorrelate(
                    envelopes.first, envelopes.second,
                    minLagSec = durationDiffSec - 8.0,
                    maxLagSec = durationDiffSec + 8.0,
                )
                val priorOnset = crossCorrelate(
                    onsetEnvelope(envelopes.first), onsetEnvelope(envelopes.second),
                    minLagSec = durationDiffSec - 8.0,
                    maxLagSec = durationDiffSec + 8.0,
                )
                var priorBest = priorEnv
                if (priorOnset.confidence > priorEnv.confidence &&
                    priorEnv.confidence < 0.70
                ) {
                    priorBest = priorOnset
                }
                TrackLog.d(
                    TAG,
                    "Alignment prior candidate for '${sourceSong.title}': " +
                        "lag=${priorBest.lagFrames * HOP_MS / 1000.0}s " +
                        "conf=${priorBest.confidence} vs global " +
                        "lag=${bestLagFrames * HOP_MS / 1000.0}s conf=$confidence",
                    sourceSong.videoId,
                )
                if (priorBest.confidence >= MIN_CONFIDENCE &&
                    priorBest.confidence >= confidence - 0.10
                ) {
                    bestLagFrames = priorBest.lagFrames
                    confidence = priorBest.confidence
                    corrFloor = priorBest.floor
                    corrCeiling = priorBest.ceiling
                    methodsAgree = kotlin.math.abs(
                        priorEnv.lagFrames - priorOnset.lagFrames,
                    ) <= 30 && priorEnv.confidence >= 0.35 &&
                        priorOnset.confidence >= 0.35
                }
            }
            val overlapSec = overlapSeconds(
                envelopes.first.size, envelopes.second.size, bestLagFrames,
            )
            val lagSec = bestLagFrames * HOP_MS / 1000.0
            val priorConsistent = durationDiffSec != null &&
                kotlin.math.abs(lagSec - durationDiffSec) <= 8.0
            val lagMsGate = kotlin.math.abs(bestLagFrames * HOP_MS)
            val requiredConf = when {
                lagMsGate <= 2_000 -> MIN_CONFIDENCE
                lagMsGate <= 5_000 -> 0.70
                else -> 0.85
            }
            // Extra time the lag does not explain: a near-zero lag on a
            // video 29s longer than the catalogue cut is either an
            // outro-only edit (correlation ~0.99, both methods agreeing)
            // or a beat alias. The old gate gave near-zero lags the
            // lowest bar (0.40) exactly when they were most suspicious.
            val unexplainedSec = durationDiffSec?.let {
                kotlin.math.abs(it - lagSec)
            } ?: 0.0
            val acceptReason = when {
                // Same opening proven above: the unexplained extra
                // duration sits after the song (outro/dialogue), so a
                // near-zero lag is the measured answer, not an alias.
                // Accepting it also stops the duration-diff provisional
                // lyric offset from re-inventing the intro (Kabira).
                sameOpeningProven && lagMsGate <= 2_500 -> "same opening proven"
                unexplainedSec > 10.0 ->
                    if (confidence >= 0.85 && methodsAgree) {
                        "unexplained duration, strong agreement"
                    } else if (confidence >= 0.92 && overlapSec >= 20.0 &&
                        lagMsGate <= 5_000
                    ) {
                        // Barbaad: lag -2.43s at conf 0.945 was rejected
                        // only because onset disagreed, then the
                        // duration-diff provisional invented a large
                        // intro and video lyrics ran out of sync. A
                        // near-zero lag this strong over a long overlap
                        // is measured evidence the extra duration is
                        // not an intro; accepting it also suppresses
                        // that provisional. Correct small-diff sync and
                        // real-intro prior paths are untouched.
                        "unexplained duration, very strong near-zero lag"
                    } else {
                        null
                    }
                confidence >= requiredConf -> "confidence"
                methodsAgree && overlapSec >= 12.0 &&
                    (priorConsistent || lagMsGate <= 5_000 ||
                        (durationDiffSec != null &&
                            kotlin.math.abs(durationDiffSec) <= 10.0)) ->
                    "envelope+onset agree"
                priorConsistent && confidence >= MIN_CONFIDENCE &&
                    overlapSec >= 15.0 -> "duration prior"
                else -> null
            }
            TrackLog.d(
                TAG,
                "Alignment gate for '${sourceSong.title}': lag=${lagSec}s conf=$confidence " +
                    "required=$requiredConf agree=$methodsAgree overlap=${overlapSec}s " +
                    "prior=$priorConsistent unexplained=${unexplainedSec}s accept=$acceptReason",
                sourceSong.videoId,
            )
            if (acceptReason != null) {
                // A peak sitting on the edge of what the window could search
                // means the true lag is further out than these bytes reach —
                // which is what a truncated head looks like from here. The
                // eight-second head that a half-finished fetch leaves decodes
                // to a five-second range, finds its best match pinned to it,
                // and would report that as measured: a swap landing a handful
                // of seconds off while claiming thirty. Refuse instead.
                val floor = corrFloor
                val ceiling = corrCeiling
                if (bestLagFrames == floor || bestLagFrames == ceiling) {
                    TrackLog.w(
                        TAG,
                        "Alignment for '${sourceSong.title}' -> '${targetSong.title}': peak pinned to the searchable edge ($bestLagFrames of $floor..$ceiling) — window too short to trust",
                        sourceSong.videoId,
                    )
                    return@withContext null
                }

                val lagMs = (bestLagFrames * HOP_MS).toLong()
                val startDiffMs = ((startTargetSec - startSourceSec) * 1000.0).toLong()
                val totalOffsetMs = lagMs + startDiffMs

                // Unexplained duration with a proven opening is not
                // automatically an outro: an edited video cut (Tere
                // Liye) opens identically and drops a section later, so
                // the lag changes mid-song and no single offset syncs
                // picture and lyrics. Measure anchor lags across the
                // whole track and cache a piecewise map when they move.
                if (unexplainedSec > 10.0 && sourceDurSec != null &&
                    targetDurSec != null && durationDiffSec != null
                ) {
                    runCatching {
                        measurePiecewiseMap(
                            sourceDs, targetDs,
                            sourceDurSec, targetDurSec, durationDiffSec,
                            sourceSong,
                        )
                    }.onFailure {
                        TrackLog.w(
                            TAG,
                            "Alignment piecewise map failed for " +
                                "'${sourceSong.title}': ${it.javaClass.simpleName}",
                            sourceSong.videoId,
                        )
                    }.getOrNull()?.let { map ->
                        mapCache[sourceSong.videoId to targetSong.videoId] = map
                        mapCache[targetSong.videoId to sourceSong.videoId] = map.inverted()
                        TrackLog.d(
                            TAG,
                            "Alignment piecewise map for '${sourceSong.title}': " +
                                map.segments.joinToString(" ") {
                                    "[${it.fromStartMs / 1000}s->${it.toStartMs / 1000}s" +
                                        " +${it.durationMs / 1000}s]"
                                },
                            sourceSong.videoId,
                        )
                    }
                }

                offsetCache[sourceSong.videoId to targetSong.videoId] = totalOffsetMs
                offsetCache[targetSong.videoId to sourceSong.videoId] = -totalOffsetMs
                return@withContext totalOffsetMs
            }

            TrackLog.w(
                TAG,
                "Alignment for '${sourceSong.title}' -> '${targetSong.title}': confidence $confidence below required $requiredConf (agree=$methodsAgree overlap=${overlapSec}s prior=$priorConsistent) — no shift measured",
                sourceSong.videoId,
            )
        } catch (e: Exception) {
            Log.w(TAG, "Failed to compute audio alignment for ${sourceSong.videoId} -> ${targetSong.videoId}", e)
        } finally {
            safeClose(sourceDs)
            safeClose(targetDs)
        }

        null
    }



    /**
     * Anchor lags every five seconds across the whole source cut, grouped
     * into shared stretches. Full-track envelopes are streamed to RMS
     * frames (never whole PCM), then each 8s source window is correlated
     * against the target span the duration prior allows. Returns null
     * unless most anchors land and the lag genuinely moves — a constant
     * lag is the single offset's job, and a thin anchor set is not a map.
     */
    private fun measurePiecewiseMap(
        sourceDs: MediaDataSource,
        targetDs: MediaDataSource,
        sourceDurSec: Double,
        targetDurSec: Double,
        durationDiffSec: Double,
        sourceSong: Song,
    ): VersionTimeMap? {
        val sourceEnv = streamEnvelope(sourceDs, sourceDurSec) ?: return null
        val targetEnv = streamEnvelope(targetDs, targetDurSec) ?: return null
        if (sourceEnv.size < 2_000 || targetEnv.size < 2_000) return null
        val lagLoSec = min(0.0, durationDiffSec) - 5.0
        val lagHiSec = max(0.0, durationDiffSec) + 5.0
        val windowFrames = 800 // 8s at 10ms hop
        data class Anchor(val atSec: Double, val lagMs: Long)
        val anchors = ArrayList<Anchor>()
        var total = 0
        var atSec = 0.0
        while (atSec + 8.0 <= sourceDurSec) {
            total++
            val srcStart = (atSec * 100).toInt()
            val tgtStartSec = max(0.0, atSec + lagLoSec - 2.0)
            val tgtStart = (tgtStartSec * 100).toInt()
            val tgtEnd = min(
                targetEnv.size,
                ((atSec + lagHiSec + 10.0) * 100).toInt(),
            )
            if (srcStart + windowFrames <= sourceEnv.size &&
                tgtEnd - tgtStart > windowFrames
            ) {
                val src = sourceEnv.copyOfRange(srcStart, srcStart + windowFrames)
                val tgt = targetEnv.copyOfRange(tgtStart, tgtEnd)
                // crossCorrelate lag is slice-relative: absolute lag =
                // (tgtStartSec + lag) - atSec.
                val relLo = lagLoSec - (tgtStartSec - atSec)
                val relHi = lagHiSec - (tgtStartSec - atSec)
                val env = crossCorrelate(src, tgt, minLagSec = relLo, maxLagSec = relHi)
                val onset = crossCorrelate(
                    onsetEnvelope(src), onsetEnvelope(tgt),
                    minLagSec = relLo, maxLagSec = relHi,
                )
                val agree = kotlin.math.abs(env.lagFrames - onset.lagFrames) <= 50 &&
                    env.confidence >= 0.35 && onset.confidence >= 0.35
                val best = if (onset.confidence > env.confidence &&
                    env.confidence < 0.70
                ) onset else env
                if (best.confidence >= 0.55 && (agree || best.confidence >= 0.80)) {
                    val lagMs = ((tgtStartSec - atSec) * 1000.0 +
                        best.lagFrames * HOP_MS).toLong()
                    anchors += Anchor(atSec, lagMs)
                }
            }
            atSec += 5.0
        }
        TrackLog.d(
            TAG,
            "Alignment anchors for '${sourceSong.title}': " +
                "${anchors.size}/$total landed " +
                anchors.joinToString(" ") { "${it.atSec.toInt()}s:${it.lagMs / 1000}s" },
            sourceSong.videoId,
        )
        if (total == 0 || anchors.size < 8 ||
            anchors.size * 5 < total * 3
        ) return null
        // Group consecutive anchors whose lag holds within 750ms; a new
        // group is where the edit sits (within one 5s step).
        val groups = ArrayList<MutableList<Anchor>>()
        for (anchor in anchors) {
            val group = groups.lastOrNull()
            val groupLag = group?.map { it.lagMs }?.sorted()
                ?.let { it[it.size / 2] }
            if (group == null || groupLag == null ||
                kotlin.math.abs(anchor.lagMs - groupLag) > 750L
            ) {
                groups += mutableListOf(anchor)
            } else {
                group += anchor
            }
        }
        if (groups.size < 2) return null
        val lags = groups.map { group ->
            group.map { it.lagMs }.sorted().let { it[it.size / 2] }
        }
        if ((lags.max() - lags.min()) < 3_000L) return null
        val segments = ArrayList<VersionTimeMap.Segment>()
        for (i in groups.indices) {
            val fromMs = if (i == 0) 0L else (groups[i].first().atSec * 1000).toLong()
            val untilMs = if (i + 1 < groups.size) {
                (groups[i + 1].first().atSec * 1000).toLong()
            } else {
                (sourceDurSec * 1000).toLong()
            }
            val toMs = (fromMs + lags[i]).coerceAtLeast(0L)
            if (segments.isNotEmpty() && toMs < segments.last().toStartMs) return null
            if (untilMs > fromMs) {
                segments += VersionTimeMap.Segment(
                    fromStartMs = fromMs,
                    toStartMs = toMs,
                    durationMs = untilMs - fromMs,
                )
            }
        }
        return if (segments.size >= 2) VersionTimeMap(segments) else null
    }

    /**
     * Whole-track RMS envelope at [HOP_MS], streamed chunk by chunk so a
     * five-minute cut never sits in memory as PCM. Frame zero is the
     * track's first decoded sample.
     */
    private fun streamEnvelope(ds: MediaDataSource, durationSec: Double): FloatArray? {
        val frames = ArrayList<Float>()
        var sumSq = 0.0
        var count = 0
        var frameSamples = 0
        val decoded = AudioDecoder.streamRegion(ds, 0.0, durationSec + 2.0) {
                samples, _, sampleRate ->
            if (frameSamples == 0) {
                frameSamples = max(1, (sampleRate * HOP_MS / 1000.0).toInt())
            }
            for (sample in samples) {
                sumSq += sample.toDouble() * sample
                count++
                if (count >= frameSamples) {
                    frames += sqrt(sumSq / count).toFloat()
                    sumSq = 0.0
                    count = 0
                }
            }
        } ?: return null
        if (decoded.second > 0.5) return null // did not start at the top
        return FloatArray(frames.size) { frames[it] }
    }

    /** "4:34" / "1:02:03" row text to seconds; null when the row never said. */
    private fun durationSeconds(song: Song): Double? {
        val parts = song.durationText?.trim()?.split(":") ?: return null
        if (parts.isEmpty() || parts.size > 3) return null
        var total = 0.0
        for (part in parts) {
            val value = part.toDoubleOrNull() ?: return null
            total = total * 60.0 + value
        }
        return total.takeIf { it > 0 }
    }

    /**
     * How far into the longer cut to decode: the 45s base plus the extra
     * time it carries over the other cut, so the overlap at the prior lag
     * stays a full window. Unknown durations decode 60s both sides.
     */
    private fun decodeEndSec(extraSec: Double?): Double = when {
        extraSec == null -> 60.0
        extraSec <= 8.0 -> 45.0
        else -> min(105.0, 45.0 + extraSec + 10.0)
    }

    /** Positive log-energy diff: attacks only, steady mix removed. */
    private fun onsetEnvelope(env: FloatArray): FloatArray {
        val out = FloatArray(env.size)
        var prev = kotlin.math.ln(env.firstOrNull()?.toDouble()?.coerceAtLeast(1e-6) ?: 1e-6)
        for (i in env.indices) {
            val cur = kotlin.math.ln(env[i].toDouble().coerceAtLeast(1e-6))
            out[i] = max(0.0, cur - prev).toFloat()
            prev = cur
        }
        return out
    }

    private fun overlapSeconds(sourceFrames: Int, targetFrames: Int, lagFrames: Int): Double {
        val overlap = min(
            sourceFrames - max(0, -lagFrames),
            targetFrames - max(0, lagFrames),
        )
        return max(0, overlap) * HOP_MS / 1000.0
    }

    /**
     * Opens the copy of [song] worth measuring: the largest same-source
     * opening on disk, and only a substitute (`#alt`) when nothing else is
     * there at all.
     *
     * Ordered by bytes rather than by whichever URI answers first, because
     * neither URI names a particular copy — the live one resolves to whatever
     * rendition the player is streaming *now*, and the analysis copy under the
     * plain id can be a stale stub while a sibling key holds the whole
     * opening. A stub hands the decoder a second of audio, and a second of
     * audio can only correlate to garbage, which is how every switch measured
     * against one came out "failed". [AudioCache] asks the same question in
     * the same order when it declares the head ready, so what the wait calls
     * ready is what gets opened here.
     */
    private fun openDataSource(context: Context, song: Song): MediaDataSource? {
        song.localUri?.let { local ->
            val uri = Uri.parse(local)
            if (LocalAudioSource.isLocal(uri)) {
                return LocalAudioSource.open(context.contentResolver, uri)
            }
        }
        val watch = Uri.parse("wavr://watch?v=${song.videoId}")
        val onDisk = AudioCache.renditionsOf(watch)
        val sameSource = onDisk
            .filter { !it.key.endsWith("#alt") }
            .maxByOrNull { it.cachedPrefix }
        val pick = if (sameSource != null &&
            sameSource.cachedPrefix >= AudioCache.MIN_ALIGNMENT_PREFIX_BYTES
        ) {
            sameSource
        } else if (song.isVideo) {
            // #alt is the catalogue/lossless substitute cached under
            // this id, not the video cut: correlating it against the
            // catalogue twin measures lag~0 at high confidence and
            // poisons the offset cache. No video bytes, no measurement.
            TrackLog.w(
                TAG,
                "Alignment for '${song.title}': only #alt substitute on disk " +
                    "for the video cut — refusing to measure the wrong cut",
                song.videoId,
            )
            return null
        } else {
            onDisk.maxByOrNull { it.cachedPrefix }
        } ?: return null
        return AudioCache.renditionDataSource(watch, pick)
    }

    private fun safeClose(ds: MediaDataSource?) {
        if (ds != null) {
            runCatching { ds.close() }
        }
    }

    /**
     * Computes RMS energy envelope over sliding windows.
     */
    private fun computeEnergyEnvelope(
        samples: FloatArray,
        sampleRate: Double,
        hopMs: Double = HOP_MS,
        winMs: Double = WIN_MS,
    ): FloatArray {
        val hopSamples = max(1, (sampleRate * (hopMs / 1000.0)).toInt())
        val winSamples = max(hopSamples, (sampleRate * (winMs / 1000.0)).toInt())
        val numFrames = max(0, (samples.size - winSamples) / hopSamples)
        if (numFrames <= 0) return FloatArray(0)

        val env = FloatArray(numFrames)
        for (i in 0 until numFrames) {
            val start = i * hopSamples
            val end = min(samples.size, start + winSamples)
            var sumSq = 0.0
            for (j in start until end) {
                val s = samples[j]
                sumSq += s * s
            }
            env[i] = sqrt(sumSq / (end - start)).toFloat()
        }
        return env
    }

    /**
     * A peak found by [crossCorrelate], together with the range it was found in.
     *
     * [floor] and [ceiling] are carried out of the search rather than left
     * there because they are the only way to tell a measured lag from a lag the
     * window was too small to move past — see [findOffsetMs].
     */
    data class Correlation(val lagFrames: Int, val confidence: Double, val floor: Int, val ceiling: Int)

    /**
     * Normalized cross-correlation between source envelope and target envelope.
     * Returns the best lag in frames, its confidence, and the lag range searched.
     * Positive lag means target event occurs later than source event (target = source + lag).
     *
     * Same numbers as the brute-force double loop this replaced — per-lag
     * means and variances from prefix sums, cross terms from one FFT pass —
     * but the cost drops from ~70M multiply-adds per pair of 45 s windows
     * (which on a cold device ran long enough for the measurement to blow its
     * whole deadline *after* finding the answer) to two O(n log n) transforms
     * and a linear scan over the lags.
     */
    fun crossCorrelate(
        sourceEnv: FloatArray,
        targetEnv: FloatArray,
        hopMs: Double = HOP_MS,
        maxLagSec: Double = MAX_LAG_SECONDS,
        minLagSec: Double = -MAX_LAG_SECONDS,
    ): Correlation {
        if (sourceEnv.isEmpty() || targetEnv.isEmpty()) return Correlation(0, 0.0, 0, 0)

        val minOverlapFrames = (3.0 * 1000.0 / hopMs).toInt() // At least 3 seconds overlap

        var bestLag = 0
        var bestCorrelation = -1.0

        // lag d means targetEnv[i + d] corresponds to sourceEnv[i]
        val minLag = max(
            (minLagSec * 1000.0 / hopMs).toInt(),
            -(sourceEnv.size - minOverlapFrames),
        )
        val maxLag = min(
            (maxLagSec * 1000.0 / hopMs).toInt(),
            targetEnv.size - minOverlapFrames,
        )
        if (minLag > maxLag) return Correlation(0, 0.0, minLag, maxLag)

        val crossTerms = crossTermsByLag(sourceEnv, targetEnv)

        val srcPrefix = DoubleArray(sourceEnv.size + 1)
        val srcSqPrefix = DoubleArray(sourceEnv.size + 1)
        for (i in sourceEnv.indices) {
            val v = sourceEnv[i].toDouble()
            srcPrefix[i + 1] = srcPrefix[i] + v
            srcSqPrefix[i + 1] = srcSqPrefix[i] + v * v
        }
        val tgtPrefix = DoubleArray(targetEnv.size + 1)
        val tgtSqPrefix = DoubleArray(targetEnv.size + 1)
        for (i in targetEnv.indices) {
            val v = targetEnv[i].toDouble()
            tgtPrefix[i + 1] = tgtPrefix[i] + v
            tgtSqPrefix[i + 1] = tgtSqPrefix[i] + v * v
        }

        for (lag in minLag..maxLag) {
            val srcStart = max(0, -lag)
            val tgtStart = max(0, lag)
            val overlapLen = min(sourceEnv.size - srcStart, targetEnv.size - tgtStart)
            if (overlapLen < minOverlapFrames) continue

            val sumSrc = srcPrefix[srcStart + overlapLen] - srcPrefix[srcStart]
            val sumTgt = tgtPrefix[tgtStart + overlapLen] - tgtPrefix[tgtStart]
            val sumSrcSq = srcSqPrefix[srcStart + overlapLen] - srcSqPrefix[srcStart]
            val sumTgtSq = tgtSqPrefix[tgtStart + overlapLen] - tgtSqPrefix[tgtStart]

            // The FFT hands back the raw Σx·y; the numerator the denominator's
            // variances expect is the centered one:
            // Σ(x−x̄)(y−ȳ) = Σxy − (Σx)(Σy)/n. Without this the confidence is
            // uncentered and can exceed 1 — a meaningless threshold.
            val num = crossTerms[lag + sourceEnv.size - 1] - sumSrc * sumTgt / overlapLen
            val denSrc = sumSrcSq - sumSrc * sumSrc / overlapLen
            val denTgt = sumTgtSq - sumTgt * sumTgt / overlapLen

            val denom = sqrt(denSrc * denTgt)
            if (denom > 1e-6) {
                val r = num / denom
                if (r > bestCorrelation) {
                    bestCorrelation = r
                    bestLag = lag
                }
            }
        }

        return Correlation(bestLag, bestCorrelation, minLag, maxLag)
    }

    /**
     * Σ source[i]·target[i+lag] for every lag the search may ask about,
     * indexed as `result[lag + source.size - 1]`.
     *
     * One zero-padded FFT pair does what the inner loop used to: the
     * cross-correlation theorem turns the per-lag sums into
     * `IFFT(conj(FFT(source)) · FFT(target))`, and padding to at least
     * source + target samples keeps the circular wrap out of the linear range
     * −(n−1)…(m−1), which covers any windowed lag with overlap.
     */
    private fun crossTermsByLag(source: FloatArray, target: FloatArray): DoubleArray {
        val n = source.size
        val m = target.size
        var fftLen = 1
        while (fftLen < n + m) fftLen = fftLen shl 1

        val srcRe = DoubleArray(fftLen)
        val srcIm = DoubleArray(fftLen)
        for (i in 0 until n) srcRe[i] = source[i].toDouble()
        val tgtRe = DoubleArray(fftLen)
        val tgtIm = DoubleArray(fftLen)
        for (i in 0 until m) tgtRe[i] = target[i].toDouble()

        fft(srcRe, srcIm)
        fft(tgtRe, tgtIm)

        // conj(X) · Y — the transform of the cross-correlation rather than the
        // convolution: the conjugate is what keeps the lag sign as written.
        for (i in 0 until fftLen) {
            val a = srcRe[i]
            val b = -srcIm[i]
            val c = tgtRe[i]
            val d = tgtIm[i]
            srcRe[i] = a * c - b * d
            srcIm[i] = a * d + b * c
        }
        fft(srcRe, srcIm, inverse = true)

        val result = DoubleArray(n + m - 1)
        for (lag in -(n - 1) until m) {
            val bin = ((lag % fftLen) + fftLen) % fftLen
            result[lag + n - 1] = srcRe[bin]
        }
        return result
    }

    /**
     * In-place iterative radix-2 FFT; the arrays' length must be a power of
     * two. [inverse] divides by the length on the way out.
     */
    private fun fft(re: DoubleArray, im: DoubleArray, inverse: Boolean = false) {
        val n = re.size

        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j or bit
            if (i < j) {
                var t = re[i]; re[i] = re[j]; re[j] = t
                t = im[i]; im[i] = im[j]; im[j] = t
            }
        }

        var len = 2
        while (len <= n) {
            val angle = 2.0 * PI / len * (if (inverse) 1.0 else -1.0)
            val stepRe = cos(angle)
            val stepIm = sin(angle)
            for (start in 0 until n step len) {
                var twiddleRe = 1.0
                var twiddleIm = 0.0
                for (k in 0 until len / 2) {
                    val evenRe = re[start + k]
                    val evenIm = im[start + k]
                    val oddRe =
                        re[start + k + len / 2] * twiddleRe - im[start + k + len / 2] * twiddleIm
                    val oddIm =
                        re[start + k + len / 2] * twiddleIm + im[start + k + len / 2] * twiddleRe
                    re[start + k] = evenRe + oddRe
                    im[start + k] = evenIm + oddIm
                    re[start + k + len / 2] = evenRe - oddRe
                    im[start + k + len / 2] = evenIm - oddIm
                    val nextRe = twiddleRe * stepRe - twiddleIm * stepIm
                    twiddleIm = twiddleRe * stepIm + twiddleIm * stepRe
                    twiddleRe = nextRe
                }
            }
            len = len shl 1
        }

        if (inverse) {
            for (i in 0 until n) {
                re[i] /= n
                im[i] /= n
            }
        }
    }
}
