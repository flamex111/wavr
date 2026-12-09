import re, os, sys
root = sys.argv[1] if len(sys.argv) > 1 else "."
A = root + "/app/src/main/java/com/music/bitchord/"
here = os.path.dirname(os.path.abspath(__file__))
n = 0
# 1. notification / lock-screen artwork loader: cache, retries, Coil fallback, next-track prefetch
K = '''package com.music.bitchord.playback

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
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
 * Cover art for the notification and lock screen. The stock loader makes one attempt and
 * has no memory, so a single failed fetch while the app is in the background left the old
 * cover up until the app was opened. This one keeps decoded covers, retries with a short
 * back-off, falls back to the app's own image loader, and can prefetch the next track.
 */
class WavrBitmapLoader(private val context: Context) : BitmapLoader {
    override fun supportsMimeType(mimeType: String): Boolean = mimeType.startsWith("image/")

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> {
        val f = SettableFuture.create<Bitmap>()
        pool.execute {
            val b = runCatching { BitmapFactory.decodeByteArray(data, 0, data.size) }.getOrNull()
            if (b != null) f.set(b) else f.setException(IllegalStateException("undecodable artwork"))
        }
        return f
    }

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> {
        val f = SettableFuture.create<Bitmap>()
        pool.execute {
            val out = fetch(context.applicationContext, uri.toString())
            if (out != null) f.set(out) else f.setException(IllegalStateException("artwork unavailable"))
        }
        return f
    }

    companion object {
        private val pool = MoreExecutors.listeningDecorator(Executors.newFixedThreadPool(3))
        private val http = OkHttpClient()
        private val cache = object : LruCache<String, Bitmap>(24) {}

        fun prefetch(context: Context, uri: Uri?) {
            val u = uri?.toString() ?: return
            if (cache.get(u) != null) return
            val app = context.applicationContext
            pool.execute { fetch(app, u) }
        }

        private fun fetch(context: Context, url: String): Bitmap? {
            cache.get(url)?.let { return it }
            var bmp: Bitmap? = null
            for (attempt in 0 until 3) {
                bmp = runCatching { viaHttp(url) }.getOrNull()
                if (bmp != null) break
                if (attempt < 2) runCatching { Thread.sleep(600L * (attempt + 1)) }
            }
            if (bmp == null) bmp = runCatching { viaCoil(context, url) }.getOrNull()
            bmp?.let { cache.put(url, it) }
            return bmp
        }

        private fun viaHttp(url: String): Bitmap? {
            val req = Request.Builder().url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124 Mobile Safari/537.36")
                .build()
            http.newCall(req).execute().use { r ->
                if (!r.isSuccessful) return null
                val bytes = r.body?.bytes() ?: return null
                return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }
        }

        private fun viaCoil(context: Context, url: String): Bitmap? {
            val loader = SingletonImageLoader.get(context)
            val request = ImageRequest.Builder(context).data(url).allowHardware(false).build()
            return kotlinx.coroutines.runBlocking { loader.execute(request).image?.toBitmap() }
        }
    }
}
'''
d = A + "playback"
os.makedirs(d, exist_ok=True)
open(d + "/WavrBitmapLoader.kt", "w").write(K)
P = d + "/PlaybackService.kt"
s = open(P).read()
if "WavrBitmapLoader(this)" not in s:
    i = s.find("MediaLibrarySession.Builder(")
    a = ".setSessionActivity(sessionActivity())"
    j = s.find(a, i)
    if i >= 0 and j > i:
        s = s[:j] + ".setBitmapLoader(com.music.bitchord.playback.WavrBitmapLoader(this))\n            " + s[j:]
        n += 1
    else:
        print("ui75 loader anchor MISS")
    b = ".setSessionExtras(transportSlotReservations())\n            .build()\n"
    k = s.find(b, i)
    if k > 0:
        add = '''
        exoPlayer.addListener(object : androidx.media3.common.Player.Listener {
            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                runCatching {
                    val next = exoPlayer.nextMediaItemIndex
                    if (next != androidx.media3.common.C.INDEX_UNSET) {
                        WavrBitmapLoader.prefetch(this@PlaybackService, exoPlayer.getMediaItemAt(next).mediaMetadata.artworkUri)
                    }
                    WavrBitmapLoader.prefetch(this@PlaybackService, mediaItem?.mediaMetadata?.artworkUri)
                }
            }
        })
'''
        s = s[:k + len(b)] + add + s[k + len(b):]
        n += 1
    else:
        print("ui75 prefetch anchor MISS")
    open(P, "w").write(s)
# 2. friendlier update failure text
U = A + "data/AppUpdateChecker.kt"
if os.path.exists(U):
    u = open(U).read()
    pat = re.compile(r'DownloadState\.Failed\((\w+)\.message \?: "Download failed"\)')
    def rep(m):
        e = m.group(1)
        return ('DownloadState.Failed(if (%s is java.io.IOException) "Can\'t reach GitHub. Check your internet connection or DNS, then tap Try Again." else (%s.message ?: "Download failed"))' % (e, e))
    u2, c = pat.subn(rep, u)
    if c:
        open(U, "w").write(u2); n += c
print("ui75 edits", n)
for nxt in ("wavr_ui76.py", "wavr_ui77.py", "wavr_ui78.py", "wavr_ui79.py", "wavr_ui80.py", "wavr_ui81.py", "wavr_ui82.py", "wavr_ui83.py", "wavr_ui84.py", "1-wavr_ui85.py", "2-wavr_ui86.py", "1-wavr_ui87.py", "2-wavr_ui88.py", "wavr_ui89.py", "wavr_ui90.py", "wavr_ui91.py", "wavr_ui92.py", "wavr_ui93.py", "wavr_ui94.py", "wavr_ui95.py", "wavr_ui96.py"):
    pth = os.path.join(here, nxt)
    if os.path.exists(pth):
        import subprocess
        subprocess.check_call(["python3", pth, root])
