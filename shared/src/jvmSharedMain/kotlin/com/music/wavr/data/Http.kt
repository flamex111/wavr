package com.music.wavr.data

import okhttp3.ConnectionPool
import okhttp3.Dns
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.ForwardingSource
import okio.Source
import okio.buffer
import java.net.Inet4Address
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * One shared OkHttp transport for the whole app, with a WebDAV-authenticated
 * wrapper for the configured WebDAV server. Both clients share the dispatcher,
 * connection pool and DNS. Callers talking to third-party source endpoints use
 * [transportClient], so a hostname match cannot attach the WebDAV credential.
 *
 * Sharing matters: googlevideo binds a stream URL to the connection context of
 * the `player` request that minted it. If Innertube and ExoPlayer used
 * separate HTTP stacks they could resolve to different addresses (v4 vs v6)
 * and the media fetch would come back 403. Sharing the transport keeps DNS,
 * address family and connection pooling identical for both.
 *
 * That sharing has a cost the defaults don't budget for. Every request the
 * app makes — [Innertube]'s player/browse calls, NewPipe's own signature and
 * `next`-endpoint fetches, [ChunkedDataSource][com.music.wavr.playback.ChunkedDataSource]
 * and [AudioCache][com.music.wavr.playback.AudioCache]'s multi-megabyte
 * chunk downloads, and every [StreamResolver] probe — funnels through this
 * transport, and OkHttp's stock [Dispatcher] allows only 5 requests in
 * flight to a single host at a time. A track streaming while its successor
 * pre-caches is two or three of those requests already; a resolve running
 * alongside them queues behind whichever is occupying the rest — invisibly,
 * since a request stuck in OkHttp's queue and a slow server both just look
 * like a request that took several extra seconds. Sized well past anything
 * this app actually drives concurrently, so the queue is never the reason a
 * request was slow.
 */
object Http {

    // ---- Temporary data-usage instrumentation --------------------------
    //
    // Added to answer, with real numbers instead of code-reading, which of
    // this app's network callers actually account for the reported data
    // usage (issue #48): every request funnels through this one client, so
    // a network interceptor here sees every byte the app receives,
    // regardless of which subsystem asked for it. Categorised by host —
    // googlevideo.com is YouTube's own audio bytes (and StreamResolver's
    // probes, distinguishable by their small actual read against a 2MB
    // Range ask), a canvas provider's CDN is motion artwork, youtube.com /
    // youtubei is API/extraction traffic. Grep logcat for "BCDataUsage"
    // during a play session; each line is one response with its actual
    // transferred bytes and the running total for its host.
    //
    // Left in place rather than deleted — the investigation this served is
    // not the last one this app will need — but off by default: flip to
    // true only while actively measuring. Wrapping every response body in a
    // counting source and writing a log line per request is not free, and
    // paying that on every install for a question already answered is the
    // wrong trade.
    private const val USAGE_LOGGING_ENABLED = false
    private const val USAGE_TAG = "BCDataUsage"
    private val usageTotals = ConcurrentHashMap<String, AtomicLong>()

    private class CountingSource(source: Source, private val onClose: (Long) -> Unit) :
        ForwardingSource(source) {
        private var bytes = 0L
        override fun read(sink: Buffer, byteCount: Long): Long {
            val read = super.read(sink, byteCount)
            if (read > 0) bytes += read
            return read
        }
        override fun close() {
            super.close()
            onClose(bytes)
        }
    }

    private class CountedBody(
        private val delegate: ResponseBody,
        private val counted: BufferedSource,
    ) : ResponseBody() {
        override fun contentType() = delegate.contentType()
        override fun contentLength() = delegate.contentLength()
        override fun source() = counted
    }

    private val usageInterceptor = okhttp3.Interceptor { chain ->
        val request = chain.request()
        val response = chain.proceed(request)
        val body = response.body
        if (body == null) {
            response
        } else {
            val host = request.url.host
            val range = request.header("Range")
            val counting = CountingSource(body.source()) { bytes ->
                val total = usageTotals.computeIfAbsent(host) { AtomicLong() }.addAndGet(bytes)
                DebugLog.d(
                    USAGE_TAG,
                    "$host ${request.method} ${request.url.encodedPath} " +
                        "range=$range status=${response.code} bytes=$bytes total[$host]=$total",
                )
            }.buffer()
            response.newBuilder().body(CountedBody(body, counting)).build()
        }
    }
    // ---- End temporary instrumentation ----------------------------------

    /**
     * Adds the WebDAV Basic credential to requests aimed at the configured
     * server, so both PROPFIND listings and ExoPlayer's media fetches (which
     * share this client via OkHttpDataSource) authenticate the same way.
     *
     * Read off [com.music.wavr.data.webdav.WebDavAuth] rather than prefs
     * so the network layer never touches storage: AppSettings publishes here.
     */
    private val webDavInterceptor = okhttp3.Interceptor { chain ->
        val request = chain.request()
        if (request.header("Authorization") == null &&
            com.music.wavr.data.webdav.WebDavAuth.shouldAuthorize(request.url.host)
        ) {
            val header = com.music.wavr.data.webdav.WebDavAuth.authHeader
            if (!header.isNullOrBlank()) {
                return@Interceptor chain.proceed(
                    request.newBuilder().header("Authorization", header).build(),
                )
            }
        }
        chain.proceed(request)
    }

    /**
     * Some networks get every googlevideo stream refused over IPv6 while the
     * same request over IPv4 plays (Wavr v1.11.1 hotfix idea, reimplemented).
     * Once a playing stream is refused, prefer IPv4 for the rest of the
     * session: mint and media fetch share this transport, so both move
     * together and the URL's connection binding still matches. Sorting only —
     * IPv6 stays as fallback when no IPv4 answer exists or it fails.
     */
    @Volatile
    private var preferIpv4 = false

    fun noteStreamRefused() {
        if (!preferIpv4) {
            preferIpv4 = true
            DebugLog.d(USAGE_TAG, "stream refused; preferring IPv4 for this session")
        }
    }

    private val dns = Dns { hostname ->
        val addresses = Dns.SYSTEM.lookup(hostname)
        if (!preferIpv4) addresses
        else addresses.sortedByDescending { it is Inet4Address }
    }

    private val baseClient: OkHttpClient = OkHttpClient.Builder()
        .dns(dns)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .dispatcher(Dispatcher().apply { maxRequestsPerHost = 16 })
        .connectionPool(ConnectionPool(16, 5, TimeUnit.MINUTES))
        .apply { if (USAGE_LOGGING_ENABLED) addNetworkInterceptor(usageInterceptor) }
        .build()

    /**
     * Shared transport without ambient WebDAV credentials.
     *
     * Untrusted and third-party endpoints must use this client. A hostname that
     * happens to match the configured WebDAV server must not receive its Basic
     * credential just because another subsystem is making the request.
     */
    val transportClient: OkHttpClient = baseClient

    /**
     * For short API calls only — never media streaming, whose bodies are
     * legitimately long-lived. The shared clients set no callTimeout (a
     * stream must not be cut mid-song), so a slow API server could hold a
     * dispatcher slot indefinitely; this bounds the whole call.
     */
    val apiClient: OkHttpClient = baseClient.newBuilder()
        .callTimeout(30, TimeUnit.SECONDS)
        .build()

    /**
     * The shared client plus the WebDAV credential for requests aimed at the
     * configured server. WebDAV listings, its media fetches and WebDAV cover
     * loads use this client; addon and module endpoints use [transportClient].
     */
    val client: OkHttpClient = baseClient.newBuilder()
        .addInterceptor(webDavInterceptor)
        .build()

    /**
     * A client to hand to a library that closes what it is given.
     *
     * Ktor's OkHttp engine does not merely close its own engine: when its
     * [HttpClient][io.ktor.client.HttpClient] closes it walks the clients it was
     * built on and calls `dispatcher.executorService.shutdown()` and
     * `connectionPool.evictAll()` on each. Built on [transportClient] — as the
     * Discord presence client was — one teardown therefore shut down the
     * dispatcher this whole app shares, permanently and for the rest of the
     * process. Everything asynchronous died with it: media3 1.11's
     * `OkHttpDataSource` enqueues its requests and waits on a future, so every
     * range fetch from then on failed as
     * `IOException(ExecutionException(InterruptedIOException("executor rejected")))`
     * and no track could open.
     *
     * This client keeps the shared DNS, which is what stream URLs are bound to,
     * and owns its dispatcher and connection pool, so a library that closes it
     * costs only itself. Use it for every client whose lifetime belongs to
     * someone else.
     */
    fun soloClient(): OkHttpClient = baseClient.newBuilder()
        .dispatcher(Dispatcher().apply { maxRequestsPerHost = 16 })
        .connectionPool(ConnectionPool(4, 5, TimeUnit.MINUTES))
        .build()
}
