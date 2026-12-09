import re,sys,os
root=sys.argv[1] if len(sys.argv)>1 else "."
A=root+"/app/src/main/java/com/music/bitchord/"
U=A+"data/AppUpdateChecker.kt"
s=open(U).read()
if "runDownload" in s:
    print("already")
else:
    m=re.search(r"    /\*\*\n     \* Streams the current update's APK.*?(?=    /\*\* Stops an in-flight download)",s,re.S)
    print("download fn found",bool(m))
    new='''    private val dlScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + Dispatchers.IO,
    )
    private var dlJob: kotlinx.coroutines.Job? = null
    private var dmId: Long? = null
    private var appCtx: Context? = null

    /**
     * Hands the APK to the system DownloadManager, which keeps going with the
     * screen off or the app in the background, resumes after a network drop and
     * shows its own progress notification (tap it when done to install). The
     * app only watches it, so closing the sheet or the app does not abort it.
     */
    suspend fun downloadApk(context: Context) {
        val info = _available.value ?: return
        val url = info.apkUrl ?: return
        val app = context.applicationContext
        appCtx = app
        dlJob?.cancel()
        downloadCancelled = false
        _download.value = DownloadState.Downloading(0f)
        dlJob = dlScope.launch {
            runCatching { runDownload(app, info, url) }.onFailure { e ->
                _download.value = if (downloadCancelled) {
                    DownloadState.Idle
                } else {
                    DownloadState.Failed(e.message ?: "Download failed")
                }
            }
        }
    }

    private suspend fun runDownload(ctx: Context, info: UpdateInfo, url: String) {
        val dm = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as android.app.DownloadManager
        val dir = ctx.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS)
            ?: error("No storage available for the download")
        dir.mkdirs()
        dir.listFiles()?.forEach { it.delete() }
        val target = File(dir, "wavr-${info.version}.apk")
        val request = android.app.DownloadManager.Request(Uri.parse(url))
            .setTitle("wavr ${info.version}")
            .setDescription("Downloading update")
            .setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationUri(Uri.fromFile(target))
        val id = dm.enqueue(request)
        dmId = id
        while (true) {
            kotlinx.coroutines.delay(500)
            if (downloadCancelled) return
            val cursor = dm.query(android.app.DownloadManager.Query().setFilterById(id))
            var done = false
            cursor.use { c ->
                if (!c.moveToFirst()) error("The download was removed")
                val status = c.getInt(c.getColumnIndexOrThrow(android.app.DownloadManager.COLUMN_STATUS))
                val got = c.getLong(c.getColumnIndexOrThrow(android.app.DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                val total = c.getLong(c.getColumnIndexOrThrow(android.app.DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                if (status == android.app.DownloadManager.STATUS_SUCCESSFUL) {
                    done = true
                } else if (status == android.app.DownloadManager.STATUS_FAILED) {
                    val reason = c.getInt(c.getColumnIndexOrThrow(android.app.DownloadManager.COLUMN_REASON))
                    error("Download failed (code $reason). Tap Try Again.")
                } else if (total > 0) {
                    _download.value = DownloadState.Downloading((got.toFloat() / total).coerceIn(0f, 1f))
                }
            }
            if (done) break
        }
        val digest = MessageDigest.getInstance("SHA-256")
        target.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                digest.update(buffer, 0, read)
            }
        }
        val actual = digest.digest().joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }
        val expectedSize = info.apkSize
        val failure = when {
            expectedSize != null && target.length() != expectedSize -> "Downloaded APK size does not match the release"
            info.apkSha256 != null && !info.apkSha256.equals(actual, ignoreCase = true) ->
                "Downloaded APK failed its SHA-256 check"
            else -> null
        }
        if (failure != null) {
            target.delete()
            error(failure)
        }
        _download.value = DownloadState.Ready(target)
    }

'''
    if m:
        s=s[:m.start()]+new+s[m.end():]
    c=re.search(r"    fun cancelDownload\(\) \{\n        downloadCancelled = true\n    \}",s)
    print("cancel found",bool(c))
    if c:
        s=s[:c.start()]+'''    fun cancelDownload() {
        downloadCancelled = true
        val ctx = appCtx
        val id = dmId
        if (ctx != null && id != null) {
            runCatching {
                (ctx.getSystemService(Context.DOWNLOAD_SERVICE) as android.app.DownloadManager).remove(id)
            }
        }
        _download.value = DownloadState.Idle
    }'''+s[c.end():]
    if "import kotlinx.coroutines.launch" not in s:
        s=s.replace("import kotlinx.coroutines.Dispatchers","import kotlinx.coroutines.Dispatchers\nimport kotlinx.coroutines.launch",1)
    open(U,"w").write(s)
    print("checker patched")
X=root+"/app/src/main/res/xml/file_paths.xml"
x=open(X).read()
if "updates_dl" in x:
    print("paths already")
else:
    x=x.replace("</paths>",'    <external-files-path name="updates_dl" path="Download/" />\n</paths>',1)
    open(X,"w").write(x); print("paths patched")
