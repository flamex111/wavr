package com.music.bitchord.platform

import io.ktor.client._
import io.ktor.client.call.*
import io.ktor.client.engine.okio.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okio.ByteString

class KtorClient {
    private val client = HttpClient(CIO) {
        defaultRequest {
            accept(ContentType.Application.Json)
        }
    }

    suspend fun execute(req: HttpRequest): HttpResponse {
        val response = withContext(client.engine.coroutineContext) {
            client.request {
                url = req.url
                method = HttpMethod.valueOf(req.method.uppercase())
                headers.appendAll(req.headers)
                req.body?.let { setBody(it, ContentType.Application.Json) }
            }
        }
        return HttpResponse(
            code = response.status.value,
            isSuccessful = response.status.isSuccess,
            text = response.bodyAsText(),
        )
    }
}
