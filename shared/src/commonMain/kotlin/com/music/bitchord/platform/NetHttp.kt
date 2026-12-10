package com.music.bitchord.platform

import kotlinx.coroutines.CoroutineDispatcher

/**
 * A single HTTP request for [NetHttp]. Ported from Laya v1.9.7.
 *
 * [NetHttp] is an expect object, and the response carries the raw body,
 * because the Zarz broker code reads raw bodies, headers and status codes.
 * Only the seams the lossless core (`data/sources/lossless`) uses are
 * declared here; the crypto/URL helpers that file also lists in Laya come
 * from okio's `ByteString` and Ktor's `io.ktor.http` extensions in this
 * tree, so they need no platform seam of their own.
 */
class HttpRequest(
    val url: String,
    val method: String = "GET",
    val headers: Map<String, String> = emptyMap(),
    val body: ByteArray? = null,
    val contentType: String? = null,
    val callTimeoutMs: Long? = null,
    val connectTimeoutMs: Long? = null,
)

class HttpResponse(
    val code: Int,
    val headers: Map<String, List<String>>,
    val body: ByteArray,
    val finalUrl: String,
) {
    val isSuccessful get() = code in 200..299
    fun text(): String = body.decodeToString()
    fun header(name: String): String? =
        headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value?.firstOrNull()
}

class HttpException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Blocking HTTP. Throws [HttpException] on transport failure; non-2xx is a normal response. */
expect object NetHttp {
    fun execute(request: HttpRequest): HttpResponse
}

/** Dispatcher for blocking network work; actual in `jvmSharedMain`. */
expect val ioDispatcher: CoroutineDispatcher

/**
 * The User-Agent the Tidal/Qobuz broker calls send. Pinned in the
 * jvmSharedMain actual; Laya generates the equivalent constant at build
 * time from a `LOSSLESS_USER_AGENT` build property.
 */
expect val LOSSLESS_USER_AGENT: String
