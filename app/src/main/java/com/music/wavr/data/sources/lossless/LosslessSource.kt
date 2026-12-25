package com.music.wavr.data.sources.lossless

import com.music.wavr.data.TrackLog
import com.music.wavr.data.model.Song
import com.music.wavr.data.sources.MusicSource
import com.music.wavr.data.sources.SourceConfig
import com.music.wavr.data.sources.SourceHealth
import com.music.wavr.data.sources.SourceKind
import com.music.wavr.data.sources.SourceRegistry
import com.music.wavr.data.sources.SourceStream
import com.music.wavr.data.sources.StreamRequest
import com.music.wavr.data.sources.TrackMatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.launch

/**
 * The built-in Tidal or Qobuz source, adapted from Laya v1.9.7 for Wavr.
 *
 * Silent — no search, no stream — until the listener has passed the broker's
 * one-time check from the sources screen, so an unverified source costs the
 * resolver nothing.
 *
 * Placement, and how it differs from the test repo's port of the same file:
 *  - It lives in the app module, beside the [SourceRegistry] it implements
 *    [SourceRegistry.ConfigBacked] against — in this repo the registry is
 *    app-side, so the source is too. The broker session and the providers
 *    ([ZarzSession], [LosslessProvider]) stay in `:shared`'s
 *    `jvmSharedMain`, where the desktop target can reach them as well.
 *  - No `AppSettings` dependency: [watchExpiry] takes the "lossless is in
 *    use" flow from the caller instead of reading a settings object.
 *  - [stream] unpacks the [SourceRegistry.trackKey] a track id may arrive
 *    packed in, so a track id issued by [search] reaches the provider as
 *    the provider's own id. A YouTube video id passed in by the resolver is
 *    *not* a provider id: the provider is asked, finds nothing it
 *    recognises and this returns null, which is a miss — the resolver then
 *    falls back to YouTube.
 */
class LosslessSource(
    override val config: SourceConfig,
) : MusicSource, SourceRegistry.ConfigBacked {

    val provider: LosslessProvider = providerFor(config.kind)

    override val configId: String get() = config.id
    override val kind: SourceKind get() = config.kind
    override val displayName: String get() = config.label.ifBlank { kind.label }

    override suspend fun health(): SourceHealth =
        SourceHealth.Ok("Hi-Res · Lossless")

    override suspend fun search(
        query: String,
        limit: Int,
        waitForAll: Boolean,
        request: StreamRequest?,
        target: TrackMatcher.Target?,
    ): List<Song> {
        // No verification gate (1.11.49): ask provider directly, session renews silently.
        // The same track is asked about up to three times in one play — the
        // live race, the second look, a manual upgrade — and each ask was a
        // fresh catalogue search. A short-lived cache makes the repeats
        // free; a miss is cached only briefly, so a catalogue that was
        // briefly unreachable is retried soon after.
        val cacheKey = "${provider.id}|$limit|${query.lowercase()}"
        if (verificationBackedOff(provider)) {
            TrackLog.d(TAG, "${provider.label}: bootstrap backoff, skipping search (other sources serve)")
            return emptyList()
        }
        cachedSearch(cacheKey)?.let { return it }
        val searchStartedAt = System.currentTimeMillis()
        val found = try {
            provider.search(query, limit)
        } catch (e: VerificationRequired) {
            // No verify, ever (1.11.52): silently renew the session and
            // retry this same search once instead of giving up — the
            // "Qobuz verification refused" log with no FLAC after it.
            TrackLog.w(TAG, "${provider.label}: verification refused; silent renew + retry")
            runCatching { provider.session.renewOrCheck() }
            try {
                provider.search(query, limit)
            } catch (retryFailure: Exception) {
                if (retryFailure is kotlinx.coroutines.CancellationException) throw retryFailure
                noteVerificationFailure(provider)
                TrackLog.w(TAG, "${provider.label}: search after silent bootstrap failed: ${retryFailure.message}; backoff 60m")
                return emptyList()
            }
        } catch (e: ZarzException) {
            // A broker/catalogue failure (a refused ticket, a dead host)
            // is this search falling back, not a crash and not a miss to
            // cache: the next track asks again straight away.
            TrackLog.w(TAG, "${provider.label}: search failed: ${e.message}")
            return emptyList()
        }.map { track ->
            Song(
                videoId = SourceRegistry.trackKey(config.id, track.id),
                title = track.title,
                artist = track.artist.ifBlank { "Unknown Artist" },
                albumName = track.album,
                thumbnailUrl = track.coverUrl,
                durationText = track.durationSec?.let {
                    "${it / 60}:${(it % 60).toString().padStart(2, '0')}"
                },
                sourceQuality = "LOSSLESS",
                isExplicit = track.explicit,
            )
        }
        // Same gate as MonochromeSource: with a target in hand this is a
        // playback lookup, and the rows have to be judged here rather than left
        // to each caller. Tidal and Qobuz answer a query with their own order,
        // and a caller that shows rows without ranking (the search screen) would
        // otherwise list a different recording under the query that asked for
        // this one.
        val kept = if (target == null) found else TrackMatcher.ranked(found, target)
        if (target != null && kept.size != found.size) {
            TrackLog.d(
                TAG,
                "$displayName search '${query.take(40)}': dropped ${found.size - kept.size} row(s) that are not " +
                    "'${target.title}': " + found.filter { it !in kept }.joinToString { "'${it.title}' ${it.durationText ?: "?"}" },
            )
        }
        rememberSearch(cacheKey, found)
        TrackLog.d(TAG, "$displayName search '${query.take(48)}' -> ${kept.size} in ${System.currentTimeMillis() - searchStartedAt}ms")
        return kept
    }

    override suspend fun stream(trackId: String, request: StreamRequest): SourceStream? {
        if (verificationBackedOff(provider)) {
            TrackLog.d(TAG, "${provider.label}: bootstrap backoff, skipping stream (other sources serve)")
            return null
        }
        val streamStartedAt = System.currentTimeMillis()
        val providerTrackId = SourceRegistry.parseTrackKey(trackId)?.second
            ?: trackId.removePrefix("${config.id}:")
        val stream = try {
            provider.stream(providerTrackId)
        } catch (e: VerificationRequired) {
            // No verify, ever (1.11.52): silent renew + one retry of the
            // same stream, instead of "verify needed; skipping" leaving
            // Tidal FLAC unplayed.
            TrackLog.w(TAG, "${provider.label}: verification refused on stream; silent renew + retry")
            runCatching { provider.session.renewOrCheck() }
            try {
                provider.stream(providerTrackId)
            } catch (retryFailure: Exception) {
                if (retryFailure is kotlinx.coroutines.CancellationException) throw retryFailure
                noteVerificationFailure(provider)
                TrackLog.w(TAG, "${provider.label}: stream after silent bootstrap failed: ${retryFailure.message}; backoff 60m")
                return null
            }
        } catch (e: ZarzException) {
            TrackLog.w(TAG, "${provider.label}: stream failed: ${e.message}")
            return null
        } ?: return null
        // This registry has no transport host to veto a DASH manifest (the
        // test repo's port consults one when present); the Android and
        // desktop players open DASH themselves, so the stream goes through.
        TrackLog.d(TAG, "  ✓ ${provider.label} ${stream.format.summary} in ${System.currentTimeMillis() - streamStartedAt}ms ${stream.url.take(96)}")
        return SourceStream(url = stream.url, format = stream.format)
    }

    companion object {
        private const val TAG = "Wavr"

        private class CachedSearch(val atMs: Long, val songs: List<Song>)

        private val searchCache = object : LinkedHashMap<String, CachedSearch>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedSearch>) =
                size > 64
        }

        private fun cachedSearch(key: String): List<Song>? = synchronized(searchCache) {
            val hit = searchCache[key] ?: return null
            val ttl = if (hit.songs.isEmpty()) EMPTY_SEARCH_TTL_MS else SEARCH_TTL_MS
            if (System.currentTimeMillis() - hit.atMs > ttl) {
                searchCache.remove(key)
                null
            } else {
                hit.songs
            }
        }

        private fun rememberSearch(key: String, songs: List<Song>) {
            synchronized(searchCache) {
                searchCache[key] = CachedSearch(System.currentTimeMillis(), songs)
            }
        }

        // One verification failure backs this provider off for 10m
        // (1.11.55): Tension logged Qobuz/Tidal verification-refused
        // in direct AND upgrade lookups in the same play. A verified
        // session (silent bootstrap landed meanwhile) bypasses it.
        private val verificationBackoffUntil = HashMap<String, Long>()
        private fun verificationBackedOff(provider: LosslessProvider): Boolean {
            if (provider.session.verified.value) return false
            val until = synchronized(verificationBackoffUntil) {
                verificationBackoffUntil[provider.id] ?: 0L
            }
            return System.currentTimeMillis() < until
        }
        private fun noteVerificationFailure(provider: LosslessProvider) {
            if (provider.session.verified.value) return
            synchronized(verificationBackoffUntil) {
                verificationBackoffUntil[provider.id] =
                    System.currentTimeMillis() + 60 * 60_000L
            }
        }

        private const val SEARCH_TTL_MS = 10 * 60_000L
        private const val EMPTY_SEARCH_TTL_MS = 60_000L

        fun providerFor(kind: SourceKind): LosslessProvider = when (kind) {
            SourceKind.QOBUZ -> LosslessProvider.Qobuz
            else -> LosslessProvider.Tidal
        }

        /**
         * The switch is the only control, and the check is one-time:
         * turning it on verifies only when no usable session is held, and
         * turning it off keeps the session, so switching back on does not
         * demand the captcha again. Returns the provider to verify, or null.
         */
        fun toggled(on: Boolean, provider: LosslessProvider): LosslessProvider? {
            // The one-time broker check is real and cannot be skipped by
            // wishing: when /bootstrap answers with a captcha instead of a
            // session, the silent path has nothing it may follow, so it
            // backed off for 10 minutes and retried forever while the
            // switch read ON and opus played (1.11.75 test). Laya/Spotishit
            // show that check once, then refresh silently for ~a day.
            // Turning a broker source on with no usable session therefore
            // returns the provider to verify; with a session held (or
            // turning off) there is nothing to show. The session is kept
            // when switched off, so switching back on does not re-verify.
            if (!on || provider.session.verified.value) return null
            // A manual verify is the listener acting now: the silent
            // backoff must not make the first search after it skip.
            synchronized(verificationBackoffUntil) {
                verificationBackoffUntil.remove(provider.id)
            }
            return provider
        }

        /** [provider]'s session losses, starting with one already standing when collection begins. */
        fun lossesOf(provider: LosslessProvider): Flow<Unit> =
            provider.session.lost.onSubscription { if (provider.session.expired.value) emit(Unit) }

        fun kindOf(provider: LosslessProvider): SourceKind =
            if (provider == LosslessProvider.Qobuz) SourceKind.QOBUZ else SourceKind.TIDAL

        /** Switches every [provider] row off in [SourceRegistry]; true when one was on. */
        private fun switchOffInRegistry(provider: LosslessProvider): Boolean {
            val on = SourceRegistry.configs.value.filter { it.kind == kindOf(provider) && it.enabled }
            on.forEach { SourceRegistry.setEnabled(it.id, false) }
            return on.isNotEmpty()
        }

        /** How often a held session's end date is compared with the clock. */
        const val CHECK_EVERY_MS = 5 * 60_000L

        /**
         * A lost session switches its source off at once, so the switch and
         * its status are never wrong. The notice ([notify], once) waits until
         * lossless is in use ([inUse], supplied by the app because Wavr's
         * quality settings do not live in `:shared`). Call once at startup,
         * after the sources are loaded.
         */
        fun watchExpiry(
            scope: CoroutineScope,
            inUse: Flow<Boolean>,
            switchOff: (LosslessProvider) -> Boolean = ::switchOffInRegistry,
            notify: suspend (LosslessProvider) -> Unit,
            notifyCaptcha: suspend (LosslessProvider) -> Unit = {},
        ) {
            LosslessProvider.all.forEach { provider ->
                val owed = MutableStateFlow(false)
                var lastNotifiedFor: Long? = null
                scope.launch {
                    provider.session.verified.collect { if (it) { owed.value = false; lastNotifiedFor = null } }
                }
                // Broker demands its one-time captcha and no session is held:
                // silent bootstrap will keep backing off forever, so say so
                // once per process instead of opus with no explanation
                // (wgft, 1.12.3). One manual verify, then silent renewal.
                var captchaNotified = false
                scope.launch {
                    provider.session.captchaRequired.collect { needed ->
                        if (needed && !captchaNotified &&
                            SourceRegistry.configs.value.any {
                                it.kind == kindOf(provider) && it.enabled
                            }
                        ) {
                            captchaNotified = true
                            notifyCaptcha(provider)
                        }
                        if (!needed) captchaNotified = false
                    }
                }
                scope.launch { lossesOf(provider).collect { if (switchOff(provider)) owed.value = true } }
                // No switch-off merely for being unverified: that collector
                // also fired on its first emission at startup (and after a
                // manual toggle), turning an enabled source off and sending
                // the listener back through verification. A genuinely lost
                // session is reported through lossesOf above.
                scope.launch {
                    while (true) {
                        provider.session.renewOrCheck()
                        // Wake before the stated end, not on a fixed 5-minute
                        // tick: a short-lived session verified just after a
                        // tick was found expired at the next one, renewal
                        // never attempted in between — the "Qobuz expires in
                        // 5 minutes" report. Long sessions keep the 5-minute
                        // cadence; short ones renew ~a minute before the end.
                        val untilEnd = provider.session.expiresAtMs.value
                            ?.minus(System.currentTimeMillis())
                        // Half-remaining wakes: a ~5-minute grant gets
                        // several silent renewal attempts before its
                        // end, not one shot 60s before the buzzer.
                        // Long sessions keep the 5-minute cadence.
                        delay(
                            if (untilEnd == null) CHECK_EVERY_MS
                            else (untilEnd / 2).coerceIn(15_000L, CHECK_EVERY_MS),
                        )
                    }
                }
                scope.launch {
                    combine(owed, inUse) { due, wanted -> due && wanted }
                        .distinctUntilChanged().collect { due ->
                            if (!due) return@collect
                            owed.value = false
                            val key = provider.session.expiresAtMs.value ?: -1L
                            if (provider.session.expired.value && lastNotifiedFor != key) {
                                lastNotifiedFor = key
                                notify(provider)
                            }
                        }
                }
            }
        }
    }
}
