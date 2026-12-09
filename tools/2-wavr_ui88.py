# wavr 1.0.15: update download diagnostics + resume. The real updater uses the system DownloadManager with an in-app
# fallback. Fixes: (1) say what failed instead of one "Can't reach GitHub / DNS" for every IOException, (2) wait 20 s
# (not 5 s) before giving up on the system downloader, (3) the in-app fallback resumes from the partial file (Range).
import os, sys
root = sys.argv[1] if len(sys.argv) > 1 else "."
n = 0
U = os.path.join(root, "app/src/main/java/com/music/bitchord/data/AppUpdateChecker.kt")
if os.path.exists(U):
    u = open(U).read()
    if "UnknownHostException -> \"Can't resolve" in u:
        print("ui88 already applied")
    else:
        pairs = [
            ('if (e is java.io.IOException) "Can\'t reach GitHub. Check your internet connection or DNS, then tap Try Again." else (e.message ?: "Download failed")',
             'when (e) { is java.net.UnknownHostException -> "Can\'t resolve github.com (DNS). Tap Try Again."; is java.net.SocketTimeoutException -> "The download timed out. Tap Try Again."; is java.io.IOException -> "The connection dropped (" + (e.message ?: e.javaClass.simpleName).take(60) + "). Tap Try Again."; else -> e.message ?: "Download failed" }'),
            ('System.currentTimeMillis() - startedAt > 5000', 'System.currentTimeMillis() - startedAt > 20000'),
            ('                target.delete()\n                _download.value = DownloadState.Downloading(\n                    0f,',
             '                val have = if (attempt > 1 && target.exists()) target.length() else 0L\n                if (have == 0L) target.delete()\n                _download.value = DownloadState.Downloading(\n                    0f,'),
            ('val req = Request.Builder().url(url).build()',
             'val rb = Request.Builder().url(url)\n                if (have > 0) rb.header("Range", "bytes=$have-")\n                val req = rb.build()'),
            ('val size = if (body.contentLength() > 0) body.contentLength() else (info.apkSize ?: 0L)\n                    var got = 0L',
             'val resumed = resp.code == 206 && have > 0\n                    val size = if (body.contentLength() > 0) body.contentLength() + (if (resumed) have else 0L) else (info.apkSize ?: 0L)\n                    var got = if (resumed) have else 0L'),
            ('target.outputStream().use { out ->', 'java.io.FileOutputStream(target, resumed).use { out ->'),
        ]
        for a, b in pairs:
            if u.count(a) == 1:
                u = u.replace(a, b); n += 1
            else:
                print("ui88 MISS", u.count(a), a[:60])
        open(U, "w").write(u)
print("ui88 edits", n)
