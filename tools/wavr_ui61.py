import sys,re
root=sys.argv[1] if len(sys.argv)>1 else "."
P=root+"/app/src/main/java/com/music/bitchord/playback/PlaybackService.kt"
import os
if not os.path.exists(P): print("no service file"); sys.exit(0)
s=open(P).read()
i=s.find(".setBitmapLoader(")
j=s.find(".setSessionActivity(", i)
print("loader",i,j)
if i>=0 and j>i:
    s=s[:i]+".setBitmapLoader(com.music.bitchord.playback.WavrBitmapLoader(this))\n            "+s[j:]
    open(P,"w").write(s)
else:
    print("loader patch not found"); sys.exit(0)
K='''package com.music.bitchord.playback

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.media3.common.util.BitmapLoader
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import com.google.common.util.concurrent.SettableFuture
import java.util.concurrent.Executors
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Notification and lock-screen artwork. Tries a plain download first, then the app's
 * own image loader (the one that already drew the cover in the player), and retries once.
 */
class WavrBitmapLoader(private val context: Context) : BitmapLoader {
    private val http = OkHttpClient()
    private val pool = MoreExecutors.listeningDecorator(Executors.newFixedThreadPool(2))

    override fun supportsMimeType(mimeType: String): Boolean = mimeType.startsWith("image/")

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> {
        val f = SettableFuture.create<Bitmap>()
        pool.execute {
            val b = BitmapFactory.decodeByteArray(data, 0, data.size)
            if (b != null) f.set(b) else f.setException(IllegalStateException("undecodable artwork"))
        }
        return f
    }

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> {
        val f = SettableFuture.create<Bitmap>()
        pool.execute {
            var bmp: Bitmap? = null
            repeat(2) {
                if (bmp == null) bmp = runCatching { viaHttp(uri) }.getOrNull()
            }
            if (bmp == null) bmp = runCatching { viaCoil(uri) }.getOrNull()
            val out = bmp
            if (out != null) f.set(out) else f.setException(IllegalStateException("artwork unavailable"))
        }
        return f
    }

    private fun viaHttp(uri: Uri): Bitmap? {
        val req = Request.Builder().url(uri.toString())
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124 Mobile Safari/537.36")
            .build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) return null
            val bytes = r.body?.bytes() ?: return null
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }
    }

    private fun viaCoil(uri: Uri): Bitmap? {
        val loader = SingletonImageLoader.get(context)
        val request = ImageRequest.Builder(context).data(uri.toString()).allowHardware(false).build()
        return kotlinx.coroutines.runBlocking { loader.execute(request).image?.toBitmap() }
    }
}
'''
open("/tmp/WavrBitmapLoader.kt.txt","w").write(K)
import os
d=root+"/app/src/main/java/com/music/bitchord/playback"
os.makedirs(d,exist_ok=True)
open(d+"/WavrBitmapLoader.kt","w").write(K)
print("ui61 ok")
