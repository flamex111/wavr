package com.music.wavr.data.sources.lossless

import com.music.wavr.data.TrackLog
import com.music.wavr.data.sources.StreamFormat
import com.music.wavr.platform.HttpRequest
import com.music.wavr.platform.NetHttp
import com.music.wavr.platform.ioDispatcher
import io.ktor.http.encodeURLParameter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull

/**
 * Monochrome (tracks.monochrome.st) as a third, independent lossless source
 * beside Tidal and Qobuz.
 *
 * The endpoint shape — `GET /search/tracks?q=…` answering rows with
 * title/artistNames/duration(ms)/playable, and `GET /track/{id}` serving the
 * FLAC itself — is the one Echo Music's Monochrome source uses (GPL-3.0;
 * behaviour studied, code written fresh for Wavr). Two deliberate differences
 * from that implementation:
 *  - It never takes the first playable row blind. Search returns the full
 *    candidate list as [LosslessTrack]s and Wavr's TrackMatcher scores
 *    title/artist/duration exactly as it does for Tidal/Qobuz, so a same-title
 *    different recording is rejected instead of played.
 *  - The stream probe checks the `fLaC` magic, not just HTTP success, so an
 *    HTML error page or a lossy substitute is a miss, not a "lossless" stream.
 *
 * No account and no broker session: this source is independent of the
 * Zarz verification Tidal/Qobuz need. Its stream host does ask for one
 * quick Turnstile check per playback session (usually invisible; a rare
 * tap may be needed) — see [challengeToken]. Off by default; the listener
 * opts in on the Sources screen (phone) or in Settings → Lossless
 * Sources (desktop).
 */
object MonochromeProvider {

    const val ID = "monochrome"
    const val LABEL = "Monochrome"

    private const val TAG = "Wavr"
    private const val SERVER = "https://tracks.monochrome.st"
    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36"

    private val json = Json { ignoreUnknownKeys = true }

    val HEADERS = mapOf("User-Agent" to USER_AGENT)

    /**
     * Platform Turnstile minter: loads monochrome.st/challenge in a
     * WebView and returns the cf-turnstile-response value. The stream
     * host only serves FLAC to a playback session minted from that
     * check (search is ungated, /track/{id} without ?s= is HTTP 401
     * whatever Origin/Referer ride along — the 1.11.31 header fix
     * could never work). Null where no WebView exists (desktop for
     * now): Monochrome then stays a search-only miss there.
     */
    var challengeToken: (suspend () -> String?)? = null

    private const val SESSION_URL = "https://apiv2.monochrome.st/session"

    // A minted session is usable until a minute before its stated end.
    // The old 30-minute margin ate most of a short grant (the fallback
    // life below is 40 minutes), so the cache read as stale almost at
    // once and every probe paid -- or failed -- a fresh mint.
    private const val SESSION_MARGIN_SEC = 60L

    /**
     * How far a served FLAC's own length may sit from the runtime asked for.
     * Wide enough for a video-timed master and a catalogue that rounds
     * differently, far too narrow to let a different recording through: the
     * mismatch that started this was 228 seconds.
     */
    private const val FLAC_LENGTH_TOLERANCE_SEC = 40

    // One failed mint blocks the next attempt for a minute, stamped when
    // the failure actually lands (a token wait can take 12s, the POST
    // 8s more; stamping at the start stretched the old five-minute
    // backoff over exactly the tracks that needed the retry).
    private const val MINT_BACKOFF_SEC = 60L

    private val sessionStateLock = Any()
    @Volatile private var session: String? = null
    @Volatile private var sessionExpiresSec = 0L
    @Volatile private var lastMintFailureSec = 0L

    // Guarded by [sessionStateLock]. The mint runs detached in
    // [mintScope] and every caller joins the same deferred: a race
    // deadline cancelling one caller's await must not kill the
    // Turnstile wait the next look is about to need (that cancellation
    // is what left Monochrome sessionless track after track).
    private var inFlightMint: Deferred<String?>? = null
    private val mintScope = CoroutineScope(SupervisorJob() + ioDispatcher)

    private fun nowSec(): Long = System.currentTimeMillis() / 1000

    // The minted session survives an app restart (same store the broker
    // sessions use), so a still-valid grant does not pay a fresh Turnstile
    // mint — which can need a tap the hidden attempt cannot give — on
    // every cold start. A refused persisted session is dropped on the
    // stream probe's 401 exactly like an in-memory one.
    private const val SESSION_STORE_KEY = "monochrome_session_v1"
    @Volatile private var persistedLoaded = false

    private fun loadPersistedSession() {
        if (persistedLoaded) return
        persistedLoaded = true
        val raw = runCatching { LosslessStore.read(SESSION_STORE_KEY) }.getOrNull() ?: return
        val expires = raw.substringBefore('\t').toLongOrNull() ?: return
        val value = raw.substringAfter('\t', "").trim().ifBlank { return }
        if (expires - SESSION_MARGIN_SEC > nowSec()) {
            session = value
            sessionExpiresSec = expires
            TrackLog.d(TAG, "Monochrome session restored, expires=$expires")
        }
    }

    private fun persistSession() {
        val current = session ?: return
        runCatching {
            LosslessStore.write(SESSION_STORE_KEY, "$sessionExpiresSec\t$current")
        }
    }

    private fun dropPersistedSession() {
        runCatching { LosslessStore.write(SESSION_STORE_KEY, null) }
    }

    private fun cachedSession(): String? {
        if (session == null) loadPersistedSession()
        val current = session ?: return null
        return if (sessionExpiresSec - SESSION_MARGIN_SEC > nowSec()) current else null
    }

    private fun stampMintFailure() {
        lastMintFailureSec = nowSec()
    }

    /**
     * When a session-blocked caller may usefully retry, in epoch ms, or
     * null when Monochrome is not session-blocked (a live session, no
     * minter on this platform, or no recent failure). QualityUpgrade
     * reads this so a second look that only failed because the mint was
     * in backoff is deferred once instead of burned for the track.
     */
    fun sessionRetryAtMs(): Long? {
        if (challengeToken == null) return null
        if (cachedSession() != null) return null
        val minting = synchronized(sessionStateLock) { inFlightMint?.isActive == true }
        if (minting) return System.currentTimeMillis() + 30_000L
        val retryAtMs = (lastMintFailureSec + MINT_BACKOFF_SEC) * 1000L
        return retryAtMs.takeIf { lastMintFailureSec > 0 && it > System.currentTimeMillis() }
    }

    private suspend fun ensureSession(force: Boolean = false): String? {
        if (!force) cachedSession()?.let { return it }
        val minter = challengeToken ?: run {
            TrackLog.w(TAG, "Monochrome session null: no challenge minter on this platform")
            return null
        }
        var mint: Deferred<String?>? = null
        synchronized(sessionStateLock) {
            if (!force) cachedSession()?.let { return it }
            val existing = inFlightMint
            if (existing != null && existing.isActive) {
                mint = existing
            } else {
                val now = nowSec()
                if (!force && lastMintFailureSec > 0 && now - lastMintFailureSec < MINT_BACKOFF_SEC) {
                    TrackLog.w(
                        TAG,
                        "Monochrome session null: mint backoff, " +
                            "retry in ${MINT_BACKOFF_SEC - (now - lastMintFailureSec)}s",
                    )
                    return null
                }
                val created = mintScope.async { mintSession(minter) }
                inFlightMint = created
                created.invokeOnCompletion {
                    synchronized(sessionStateLock) {
                        if (inFlightMint === created) inFlightMint = null
                    }
                }
                mint = created
            }
        }
        val shared = mint ?: run {
            TrackLog.w(TAG, "Monochrome session null: no mint was started")
            return null
        }
        return try {
            shared.await()
        } catch (e: CancellationException) {
            // Only this wait is cancelled; the shared mint keeps running
            // detached and its session lands in the cache for the next
            // look. A cancelled wait is not a failed mint, so no backoff
            // is stamped here.
            TrackLog.d(TAG, "Monochrome session wait cancelled state=${sessionState()}; mint continues in background")
            throw e
        }
    }

    /** The detached mint itself. Every null path logs its reason. */
    private suspend fun mintSession(minter: suspend () -> String?): String? {
        val token = try {
            minter()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            stampMintFailure()
            TrackLog.w(
                TAG,
                "Monochrome session null: challenge token failed " +
                    "(${e.javaClass.simpleName}: ${e.message})",
            )
            return null
        }
        if (token.isNullOrBlank()) {
            stampMintFailure()
            TrackLog.w(TAG, "Monochrome session null: challenge token came back empty")
            return null
        }
        val r = try {
            NetHttp.execute(
                HttpRequest(
                    url = SESSION_URL, method = "POST",
                    headers = HEADERS + ("Accept" to "application/json"),
                    body = "{\"token\":\"$token\"}".encodeToByteArray(),
                    contentType = "application/json", callTimeoutMs = 8_000L,
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            stampMintFailure()
            TrackLog.w(
                TAG,
                "Monochrome session null: session request failed " +
                    "(${e.javaClass.simpleName}: ${e.message})",
            )
            return null
        }
        if (!r.isSuccessful) {
            stampMintFailure()
            TrackLog.w(
                TAG,
                "Monochrome session null: HTTP ${r.code}, " +
                    "body=${runCatching { r.text().take(160) }.getOrDefault("")}",
            )
            return null
        }
        val root = runCatching { json.parseToJsonElement(r.text()).jsonObject }
            .getOrNull() ?: run {
            stampMintFailure()
            TrackLog.w(
                TAG,
                "Monochrome session null: unparseable session response, " +
                    "body=${runCatching { r.text().take(160) }.getOrDefault("")}",
            )
            return null
        }
        val minted = (root["session"] as? JsonPrimitive)?.contentOrNull?.ifBlank { null }
        if (minted == null) {
            stampMintFailure()
            TrackLog.w(
                TAG,
                "Monochrome session null: response carried no session, " +
                    "body=${runCatching { r.text().take(160) }.getOrDefault("")}",
            )
            return null
        }
        val now = nowSec()
        session = minted
        sessionExpiresSec = (root["expires"] as? JsonPrimitive)?.longOrNull
            ?.takeIf { it > now } ?: (now + 40 * 60)
        lastMintFailureSec = 0L
        persistSession()
        TrackLog.d(TAG, "Monochrome session minted, expires=$sessionExpiresSec")
        return minted
    }

    /** Reachability for the sources screen; one tiny search, no stream probe. */
    suspend fun reachable(): Boolean = runCatching {
        search("test", limit = 1).isNotEmpty()
    }.getOrDefault(false)

    /** Warm the playback session while a search is still running, so
     *  the stream probe is not paying the Turnstile mint inside the
     *  resolver's race deadline (it was cancelled there: "Monochrome
     *  stream failed: DeferredCoroutine was cancelled"). */
    /** Session state for logs: ready, minting, backoff, or none. */
    fun sessionState(): String = when {
        cachedSession() != null -> "ready"
        synchronized(sessionStateLock) { inFlightMint?.isActive == true } -> "minting"
        sessionRetryAtMs() != null -> "backoff"
        challengeToken == null -> "no-minter"
        else -> "none"
    }

    suspend fun prewarmSession() {
        try {
            TrackLog.d(TAG, "Monochrome prewarm: session state=${sessionState()}")
            if (ensureSession() == null) {
                TrackLog.d(TAG, "Monochrome prewarm: no session yet state=${sessionState()} (reason logged above)")
            } else {
                TrackLog.d(TAG, "Monochrome prewarm: session ready")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            TrackLog.w(
                TAG,
                "Monochrome prewarm failed (${e.javaClass.simpleName}: ${e.message})",
            )
        }
    }

    suspend fun search(query: String, limit: Int): List<LosslessTrack> = withContext(ioDispatcher) {
        val url = "$SERVER/search/tracks?q=${query.encodeURLParameter()}&limit=${limit.coerceIn(1, 25)}"
        val response = NetHttp.execute(
            HttpRequest(
                url = url,
                headers = HEADERS + ("Accept" to "application/json"),
                callTimeoutMs = 15_000L,
            ),
        )
        if (!response.isSuccessful) {
            TrackLog.w(TAG, "Monochrome search failed (HTTP ${response.code})")
            return@withContext emptyList()
        }
        val root = runCatching { json.parseToJsonElement(response.text()).jsonObject }
            .getOrNull() ?: run {
            TrackLog.w(TAG, "Monochrome search: unparseable response, treating as no results")
            return@withContext emptyList()
        }
        val tracks = root["tracks"] as? JsonArray ?: run {
            TrackLog.w(TAG, "Monochrome search: response carried no tracks array")
            return@withContext emptyList()
        }
        tracks.mapNotNull { element ->
            val track = element as? JsonObject ?: return@mapNotNull null
            if ((track["playable"] as? JsonPrimitive)?.booleanOrNull == false) {
                return@mapNotNull null
            }
            val id = track.str("trackId").ifBlank { track.str("id") }
            val title = track.str("title")
            if (id.isBlank() || title.isBlank()) return@mapNotNull null
            val artists = (track["artistNames"] as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                ?.filter { it.isNotBlank() }
                .orEmpty()
            LosslessTrack(
                id = id,
                title = title,
                artist = artists.joinToString(", "),
                album = null,
                // The catalogue states duration in milliseconds.
                durationSec = (track["duration"] as? JsonPrimitive)?.longOrNull
                    ?.let { (it / 1000L).toInt() }?.takeIf { it > 0 },
                coverUrl = track.str("artwork").ifBlank { null },
                explicit = (track["explicit"] as? JsonPrimitive)?.booleanOrNull == true,
            )
        }
    }

    /**
     * The FLAC stream for [trackId], or null when the server will not serve
     * one. A 42-byte range probe (the FLAC header is 4 bytes of magic plus
     * the STREAMINFO block) confirms the bytes really are FLAC before the
     * player is handed the URL; the probe is short-timeout so a dead server
     * costs the resolver a moment, not a stall.
     */
    suspend fun stream(trackId: String, expectedSeconds: Int? = null): LosslessStream? = withContext(ioDispatcher) {
        // Session rides the URL, so probe and player fetch both carry
        // it. A 401 means the session went stale: drop it, re-check
        // once, retry — never loop.
        // No minter is not by itself a miss: a restored/cached session can
        // still serve. ensureSession logs the no-minter reason when a mint
        // is actually needed and none is wired.
        repeat(2) { attempt ->
            // Paisa: a blocked/empty-challenge mint must not hold the
            // source race (and the other lossless sources' fallback)
            // hostage. Wait briefly for a session; the mint keeps
            // running detached and QualityUpgrade re-asks every source
            // when it lands. Cached session returns at once.
            val s = withTimeoutOrNull(12_000L) { ensureSession(force = attempt == 1) }
            // No session, no probe: an unauthenticated probe is a
            // known 401 and the forced second mint duplicated a full
            // Turnstile wait inside the race deadline.
            if (s == null) {
                TrackLog.w(
                    TAG,
                    "Monochrome stream null for $trackId: no playback session " +
                        "(attempt ${attempt + 1}, reason logged above)",
                )
                return@withContext null
            }
            val url = "$SERVER/track/${trackId.encodeURLParameter()}?s=${s.encodeURLParameter()}"
            val probe = try {
                NetHttp.execute(
                    HttpRequest(
                        url = url,
                        headers = HEADERS + ("Range" to "bytes=0-41"),
                        callTimeoutMs = if (attempt == 0) 8_000L else 12_000L,
                    ),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                TrackLog.w(
                    TAG,
                    "Monochrome stream null for $trackId: probe failed " +
                        "(${e.javaClass.simpleName}: ${e.message})",
                )
                null
            }
            if (probe == null) {
                // Barbaad: search took 11.9s, then the single 6s probe timed
                // out under video/canvas contention and the found FLAC was
                // dropped to opus; manual retry hit the same single probe.
                // One slower retry, same session, before giving up.
                if (attempt == 0) {
                    TrackLog.w(TAG, "Monochrome track $trackId probe timed out; retrying once slower")
                    return@repeat
                }
                return@withContext null
            }
            if (probe.code == 401 && attempt == 0) {
                TrackLog.w(TAG, "Monochrome track $trackId probe: HTTP 401, re-minting session once")
                // Drop only the session that was refused; a fresher one
                // minted beside this probe is not ours to invalidate.
                if (session == s) {
                    session = null
                    sessionExpiresSec = 0
                    dropPersistedSession()
                }
                return@repeat
            }
            val magic = probe.body.take(4).toByteArray().decodeToString()
            if (probe.isSuccessful && magic == "fLaC" && expectedSeconds != null) {
                // The bytes are the only witness that cannot lie about which
                // recording this is. A catalogue row can carry one title and
                // point at another recording's id — the search row said 1:26,
                // the file is 5:14 — and the title/artist/duration gate upstream
                // can only judge the row it was given. So the FLAC's own
                // STREAMINFO is read here, and a stream whose real length is not
                // the length asked for is refused rather than filed and played
                // under the wrong name.
                val actualSeconds = flacSeconds(probe.body)
                if (actualSeconds != null &&
                    kotlin.math.abs(actualSeconds - expectedSeconds) > FLAC_LENGTH_TOLERANCE_SEC
                ) {
                    TrackLog.w(
                        TAG,
                        "Monochrome track $trackId is ${actualSeconds}s but ${expectedSeconds}s was " +
                            "asked for; refusing it (tolerance ${FLAC_LENGTH_TOLERANCE_SEC}s)",
                    )
                    return@withContext null
                }
            }
            if (!probe.isSuccessful || magic != "fLaC") {
                TrackLog.w(
                    TAG,
                    "Monochrome track $trackId probe: HTTP ${probe.code}, " +
                        "body=${probe.text().take(160)}",
                )
                return@withContext null
            }
            return@withContext LosslessStream(
                url = url, format = StreamFormat(codec = "flac"), headers = HEADERS,
            )
        }
        TrackLog.w(TAG, "Monochrome stream null for $trackId: no attempt produced a FLAC stream")
        null
    }

    private fun JsonObject.str(name: String): String =
        (this[name] as? JsonPrimitive)?.contentOrNull.orEmpty()

    /**
     * The real length of a FLAC stream, from the STREAMINFO block the probe
     * already read: sample rate and total samples live in the first 34 bytes
     * after the `fLaC` marker and its 4-byte block header. Null when the header
     * did not carry them, which is not a refusal — only a length that is
     * actually known and actually wrong is.
     */
    private fun flacSeconds(body: ByteArray): Int? {
        if (body.size < 26) return null
        val sampleRate = ((body[18].toInt() and 0xFF) shl 12) or
            ((body[19].toInt() and 0xFF) shl 4) or
            ((body[20].toInt() and 0xF0) ushr 4)
        if (sampleRate <= 0) return null
        val totalSamples = ((body[21].toLong() and 0x0F) shl 32) or
            ((body[22].toLong() and 0xFF) shl 24) or
            ((body[23].toLong() and 0xFF) shl 16) or
            ((body[24].toLong() and 0xFF) shl 8) or
            (body[25].toLong() and 0xFF)
        if (totalSamples <= 0) return null
        return (totalSamples / sampleRate).toInt()
    }
}
