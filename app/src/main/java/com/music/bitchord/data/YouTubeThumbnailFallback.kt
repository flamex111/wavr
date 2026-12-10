package com.music.bitchord.data

import coil3.intercept.Interceptor
import coil3.network.HttpException
import coil3.request.ErrorResult
import coil3.request.ImageResult
import com.music.bitchord.data.model.youTubeThumbnailFallback
import java.util.concurrent.ConcurrentHashMap

/**
 * Steps a YouTube cover down the rendition ladder
 * (`maxresdefault` → `hq720` → `sddefault` → `hqdefault`) until a rung the
 * video actually has answers.
 *
 * The player, a detail header, the widget and the watch ask for
 * `maxresdefault` or `sddefault`, which only videos uploaded at that
 * resolution have. An old or low-resolution upload answers 404 for both, and
 * without this its cover went blank in exactly the places it is drawn
 * largest. Stepping straight to `hqdefault` (the old behaviour) fixed the
 * blank but threw away the `hq720`/`sddefault` copy most such videos do
 * have, leaving the largest covers visibly soft.
 *
 * A URL YouTube answers 404 for is remembered for the process and skipped
 * without a request on later loads, so a cover never flashes through a
 * doomed rung again on a track change or recomposition. Every other
 * request passes through untouched.
 */
class YouTubeThumbnailFallback : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val request = chain.request
        var url = request.data as? String ?: return chain.proceed()
        if (youTubeThumbnailFallback(url) == null) return chain.proceed()
        var lastError: ImageResult? = null
        while (true) {
            if (url !in missing) {
                val result = if (url == request.data) {
                    chain.proceed()
                } else {
                    chain.withRequest(request.newBuilder().data(url).build()).proceed()
                }
                if (result !is ErrorResult) return result
                // Only YouTube saying the size doesn't exist is worth
                // remembering and stepping down from. Any other failure
                // (a dropped connection) is the request's own result:
                // stepping down would fetch a smaller cover over a
                // connection that just failed, and caching the rung as
                // missing would give up on it until a restart.
                if ((result.throwable as? HttpException)?.response?.code != 404) return result
                missing.add(url)
                lastError = result
            }
            // No rung left: hand back the floor's own error (or, when every
            // rung was already known missing, load the floor for real).
            url = youTubeThumbnailFallback(url) ?: return lastError ?: chain
                .withRequest(request.newBuilder().data(url).build()).proceed()
        }
    }

    private companion object {
        val missing: MutableSet<String> = ConcurrentHashMap.newKeySet()
    }
}
