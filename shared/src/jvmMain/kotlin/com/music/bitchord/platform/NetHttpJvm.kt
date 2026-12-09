package com.music.bitchord.platform

import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.engine.okio.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import okio.ByteString

actual fun NetHttp.execute(request: HttpRequest): HttpResponse {
    val client = HttpClient(CIO) {
        defaultRequest {
            accept(ContentType.Application.Json)
        }
    }
    return client.request {
        url = request.url
        method = HttpMethod.valueOf(request.method.uppercase())
        headers.appendAll(request.headers)
        request.body?.let { setBody(it, ContentType.Application.Json) }
    }.let { response ->
        HttpResponse(
            code = response.status.value,
            isSuccessful = response.status.isSuccess,
            text = response.bodyAsText(),
        )
    }
}

actual val ioDispatcher: kotlin.coroutines.CoroutineDispatcher =
    kotlinx.coroutines.Dispatchers.IO

actual fun ByteArray.sha256(): ByteArray =
    java.security.MessageDigest.getInstance("SHA-256").digest(this)

actual fun ByteArray.hmacSha256(key: ByteArray): ByteArray {
    val mac = javax.crypto.Mac.getInstance("HmacSHA256")
    mac.init(javax.crypto.spec.SecretKeySpec(key, "HmacSHA256"))
    return mac.doFinal(this)
}

actual fun ByteArray.base64Url(): String =
    java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(this)

actual fun String.encodeURLParameter(): String = io.ktor.http.encodeURLParameter(this)

actual fun String.decodeURLQueryComponent(): String = io.ktor.http.decodeURLQueryComponent(this)

actual const val LOSSLESS_USER_AGENT: String = "wavr/1.0"
