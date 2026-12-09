package com.music.bitchord.platform

data class HttpRequest(
    val url: String,
    val method: String = "GET",
    val headers: Map<String, String> = emptyMap(),
    val body: ByteArray? = null,
    val contentType: String? = null,
    val callTimeoutMs: Long = 30_000,
)

data class HttpResponse(
    val code: Int,
    val isSuccessful: Boolean,
    val text: String,
)

expect fun NetHttp.execute(request: HttpRequest): HttpResponse
expect val ioDispatcher: kotlin.coroutines.CoroutineDispatcher

expect fun ByteArray.sha256(): ByteArray
expect fun ByteArray.hmacSha256(key: ByteArray): ByteArray
expect fun ByteArray.base64Url(): String
expect fun String.encodeURLParameter(): String
expect fun String.decodeURLQueryComponent(): String

expect const val LOSSLESS_USER_AGENT: String
