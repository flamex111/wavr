# wavr 1.0.15: the in-app update download survives a dropped connection. It resumes from the partial file
# (Range), retries 4 times, runs outside the screen so closing the sheet or backgrounding does not cancel it,
# keeps the partial file for Try Again, and says what failed instead of one "Can't reach GitHub" for every error.
import os, sys
root = sys.argv[1] if len(sys.argv) > 1 else "."
n = 0
U = os.path.join(root, "app/src/main/java/com/music/bitchord/data/AppUpdateChecker.kt")
A = os.path.join(root, "app/src/main/java/com/music/bitchord/MainActivity.kt")
NEW = r'''    suspend fun downloadApk(context: Context): Unit = withContext(Dispatchers.IO) {
        val info = _available.value ?: return@withContext
        val url = info.apkUrl ?: return@withContext
        downloadCancelled = false
        _download.value = DownloadState.Downloading(0f)
        val dir = File(context.cacheDir, CACHE_SUBDIR).apply { mkdirs() }
        val target = File(dir, "bitchord-${info.version}.apk")
        val part = File(dir, "bitchord-${info.version}.apk.part")
        dir.listFiles()?.forEach { if (it != part) it.delete() }
        var lastError: Throwable? = null
        for (attempt in 0 until 4) {
            if (downloadCancelled) { part.delete(); _download.value = DownloadState.Idle; return@withContext }
            try {
                val have = if (part.exists()) part.length() else 0L
                val builder = Request.Builder().url(url)
                if (have > 0) builder.header("Range", "bytes=$have-")
                Http.client.newCall(builder.build()).execute().use { response ->
                    if (response.code == 416 && have > 0) return@use
                    check(response.isSuccessful) { "Download failed: HTTP ${response.code}" }
                    val body = response.body ?: error("Empty download body")
                    val resumed = response.code == 206 && have > 0
                    val start = if (resumed) have else 0L
                    val total = body.contentLength().takeIf { it > 0 }?.let { it + start }
                    var readTotal = start
                    java.io.FileOutputStream(part, resumed).use { output ->
                        body.byteStream().use { input ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                if (downloadCancelled) { part.delete(); _download.value = DownloadState.Idle; return@withContext }
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                readTotal += read
                                total?.let { _download.value = DownloadState.Downloading((readTotal.toFloat() / it).coerceIn(0f, 1f)) }
                            }
                        }
                    }
                }
                lastError = null
                break
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: java.io.IOException) {
                lastError = e
                kotlinx.coroutines.delay(1500L * (attempt + 1))
            } catch (e: Exception) {
                lastError = e
                break
            }
        }
        val err = lastError
        if (err != null) {
            _download.value = DownloadState.Failed(
                when (err) {
                    is java.net.UnknownHostException -> "Can't resolve github.com (DNS). Tap Try Again; the download resumes."
                    is java.net.SocketTimeoutException -> "The download timed out. Tap Try Again; the download resumes."
                    is java.io.IOException -> "The connection dropped (" + (err.message ?: err.javaClass.simpleName).take(60) + "). Tap Try Again; the download resumes."
                    else -> err.message ?: "Download failed"
                },
            )
            return@withContext
        }
        val digest = MessageDigest.getInstance("SHA-256")
        part.inputStream().use { input ->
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
            expectedSize != null && part.length() != expectedSize -> "Downloaded APK size does not match the release"
            info.apkSha256 != null && !info.apkSha256.equals(actual, ignoreCase = true) ->
                "Downloaded APK failed its SHA-256 check"
            else -> null
        }
        if (failure != null) {
            part.delete()
            _download.value = DownloadState.Failed(failure)
            return@withContext
        }
        target.delete()
        if (!part.renameTo(target)) {
            _download.value = DownloadState.Failed("Could not save the downloaded APK")
            return@withContext
        }
        _download.value = DownloadState.Ready(target)
    }

    /** Starts the download outside any screen, so closing the sheet or leaving the app does not cancel it. */
    fun startDownload(context: Context) {
        if (_download.value is DownloadState.Downloading) return
        val app = context.applicationContext
        Thread { kotlinx.coroutines.runBlocking { downloadApk(app) } }.start()
    }

'''
if os.path.exists(U):
    u = open(U).read()
    a = "    suspend fun downloadApk(context: Context): Unit = withContext(Dispatchers.IO) {\n"
    b = "    /** Stops an in-flight download; the next read loop sees this and bails. */\n"
    i = u.find(a); j = u.find(b)
    if i >= 0 and j > i and "startDownload" not in u:
        open(U, "w").write(u[:i] + NEW + u[j:]); n += 1
    elif "startDownload" not in u:
        print("ui88 MISS updater", i, j)
if os.path.exists(A):
    s = open(A).read()
    c = "scope.launch { AppUpdateChecker.downloadApk(context) }"
    if s.count(c) == 1:
        open(A, "w").write(s.replace(c, "AppUpdateChecker.startDownload(context)")); n += 1
    elif c in s:
        print("ui88 MISS activity", s.count(c))
print("ui88 edits", n)
