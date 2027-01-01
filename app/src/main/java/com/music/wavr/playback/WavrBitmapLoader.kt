package com.music.wavr.playback

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.music.wavr.data.model.NOTIFICATION_ART_PX
import com.music.wavr.data.model.artworkAt
import com.music.wavr.data.model.youTubeThumbnailFallback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Coil-backed Media3 [BitmapLoader] for the notification panel, lock screen,
 * Android Auto, and One UI Now Bar.
 *
 * Media3's default DataSourceBitmapLoader bypasses Coil's memory/disk cache,
 * custom WebDAV/SMB/header fetchers, and YouTube thumbnail size fallbacks —
 * causing background track changes to silently drop to the placeholder "W" icon
 * even when the home-screen widget (which uses Coil) shows the cover cleanly.
 *
 * Also downsamples embedded cover art bytes to [NOTIFICATION_ART_PX] so large
 * FLAC artwork cannot spike RAM or trigger OOMs in the foreground service.
 */
@UnstableApi
internal class WavrBitmapLoader(context: Context) : BitmapLoader {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun supportsMimeType(mimeType: String): Boolean =
        mimeType.startsWith("image/", ignoreCase = true)

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> {
        val future = SettableFuture.create<Bitmap>()
        scope.launch {
            try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
                var sample = 1
                val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
                if (maxDim > NOTIFICATION_ART_PX) {
                    while (maxDim / (sample * 2) >= NOTIFICATION_ART_PX) {
                        sample *= 2
                    }
                }
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val bmp = BitmapFactory.decodeByteArray(data, 0, data.size, opts)
                if (bmp != null) future.set(bmp)
                else future.setException(IllegalArgumentException("Could not decode artwork bytes"))
            } catch (t: Throwable) {
                future.setException(t)
            }
        }
        return future
    }

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> {
        val future = SettableFuture.create<Bitmap>()
        val raw = uri.toString()
        if (raw.isBlank()) {
            future.setException(IllegalArgumentException("Empty artwork URI"))
            return future
        }
        scope.launch {
            try {
                val candidates = buildList {
                    raw.artworkAt(NOTIFICATION_ART_PX)?.let(::add)
                    add(raw)
                    youTubeThumbnailFallback(raw)?.let(::add)
                }.distinct()
                val loader = SingletonImageLoader.get(appContext)
                for (url in candidates) {
                    val req = ImageRequest.Builder(appContext)
                        .data(url)
                        .size(NOTIFICATION_ART_PX)
                        .allowHardware(false)
                        .build()
                    val result = runCatching { loader.execute(req) }.getOrNull()
                    val rawBmp = (result as? SuccessResult)?.image?.toBitmap()
                    if (rawBmp != null) {
                        val safeBmp = runCatching {
                            rawBmp.copy(Bitmap.Config.ARGB_8888, false)
                        }.getOrNull() ?: rawBmp
                        future.set(safeBmp)
                        return@launch
                    }
                }
                future.setException(IllegalStateException("Failed to load artwork for $raw"))
            } catch (t: Throwable) {
                future.setException(t)
            }
        }
        return future
    }
}
