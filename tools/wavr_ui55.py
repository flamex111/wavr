import re,sys
root=sys.argv[1] if len(sys.argv)>1 else "."
F=root+"/app/src/main/java/com/music/bitchord/data/AppUpdateChecker.kt"
s=open(F).read()
if "directDownload" in s:
    print("direct already")
else:
    a="        _download.value = DownloadState.Downloading(0f)\n"
    print("start anchor",a in s)
    s=s.replace(a,'        _download.value = DownloadState.Downloading(0f, "Starting...")\n',1)
    b="        while (true) {\n            kotlinx.coroutines.delay(500)\n"
    print("loop anchor",b in s)
    s=s.replace(b,"        val startedAt = System.currentTimeMillis()\n        var direct = false\n        while (true) {\n            kotlinx.coroutines.delay(300)\n",1)
    c="                    val note = when (status) {\n"
    print("note anchor",c in s)
    s=s.replace(c,"                    if (got == 0L && System.currentTimeMillis() - startedAt > 5000) direct = true\n"+c,1)
    d="            if (done) break\n        }\n"
    print("done anchor",d in s)
    s=s.replace(d,"            if (done || direct) break\n        }\n        if (direct) {\n            runCatching { dm.remove(id) }\n            directDownload(url, target, info)\n            if (downloadCancelled) return\n        }\n",1)
    fn = """    /**
     * The system downloader had not moved a byte after a few seconds, so fetch
     * the APK in-app instead: own OkHttp client, three tries, live progress.
     */
    private fun directDownload(url: String, target: File, info: UpdateInfo) {
        var lastError: Exception? = null
        for (attempt in 1..3) {
            try {
                if (downloadCancelled) return
                target.delete()
                _download.value = DownloadState.Downloading(
                    0f,
                    if (attempt == 1) "Downloading directly..." else "Retrying ($attempt of 3)...",
                )
                val req = Request.Builder().url(url).build()
                Http.client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("Server answered ${resp.code}")
                    val body = resp.body ?: error("Empty download")
                    val size = if (body.contentLength() > 0) body.contentLength() else (info.apkSize ?: 0L)
                    var got = 0L
                    var lastUi = 0L
                    body.byteStream().use { input ->
                        target.outputStream().use { out ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                if (downloadCancelled) return
                                val n = input.read(buf)
                                if (n == -1) break
                                out.write(buf, 0, n)
                                got += n
                                val now = System.currentTimeMillis()
                                if (now - lastUi > 250) {
                                    lastUi = now
                                    val frac = if (size > 0) (got.toFloat() / size).coerceIn(0f, 1f) else 0f
                                    val mbGot = "%.1f".format(java.util.Locale.ROOT, got / 1048576.0)
                                    val mbAll = "%.1f".format(java.util.Locale.ROOT, size / 1048576.0)
                                    val label = if (size > 0) "$mbGot of $mbAll MB (${(frac * 100).toInt()}%)" else "$mbGot MB"
                                    _download.value = DownloadState.Downloading(frac, label)
                                }
                            }
                        }
                    }
                }
                return
            } catch (e: Exception) {
                lastError = e
                Thread.sleep(1500)
            }
        }
        throw lastError ?: IllegalStateException("Download failed")
    }

"""
    e="    /** Stops an in-flight download;"
    print("fn anchor",e in s)
    s=s.replace(e,fn+e,1)
    open(F,"w").write(s); print("direct patched")
