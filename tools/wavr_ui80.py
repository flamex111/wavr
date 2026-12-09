# wavr 1.0.8: lyrics requests tolerate slow networks (longer connect/call time, one retry) and
# report why they failed, so an empty lyrics panel can say what went wrong instead of just "not found".
import os, re, sys
root = sys.argv[1] if len(sys.argv) > 1 else "."
n = 0
H = os.path.join(root, "shared/src/jvmSharedMain/kotlin/com/music/bitchord/data/lyrics/LyricsHttp.kt")
if os.path.exists(H):
    s = open(H).read()
    if "lyricsFailures" not in s:
        s = s.replace("private const val LYRICS_TIMEOUT_SECONDS = 6L", "private const val LYRICS_TIMEOUT_SECONDS = 12L")
        s = s.replace(".connectTimeout(3, TimeUnit.SECONDS)", ".connectTimeout(8, TimeUnit.SECONDS)")
        i = s.find("/** Body of a successful GET")
        if i >= 0:
            new = '''/** Why recent lyric requests failed, by host. Cleared at the start of each lookup. */
val lyricsFailures = java.util.concurrent.ConcurrentHashMap<String, String>()

fun lyricsFailureSummary(): String =
    lyricsFailures.entries.take(3).joinToString("; ") { it.key + ": " + it.value }

/** Body of a successful GET, or null for any failure at all. One retry on a network error. */
internal fun lyricsGet(url: String): String? {
    val request = Request.Builder().url(url)
        .header("User-Agent", LYRICS_AGENT)
        .header("Accept", "application/json")
        .build()
    val host = request.url.host
    for (attempt in 0..1) {
        try {
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) return response.body?.string()
                lyricsFailures[host] = "HTTP " + response.code
                if (response.code in 400..499) return null
            }
        } catch (e: java.io.IOException) {
            lyricsFailures[host] = e.javaClass.simpleName
        } catch (e: Exception) {
            lyricsFailures[host] = e.javaClass.simpleName
            return null
        }
    }
    return null
}
'''
            s = s[:i] + new
            open(H, "w").write(s); n += 1
        else:
            print("ui80 http anchor MISS")
M = os.path.join(root, "app/src/main/java/com/music/bitchord/ui/MainViewModel.kt")
if os.path.exists(M):
    s = open(M).read()
    if "lyricsFailureSummary" not in s:
        a = "val found = LyricsRepository.takePrefetched("
        i = s.find(a)
        b = "val picked = selectedLyricsSource?.let(lyricsProviderResults::get)"
        j = s.find(b, i)
        if i >= 0 and j > i:
            s = s[:j] + '''if (found == null) {
                val why = com.music.bitchord.data.lyrics.lyricsFailureSummary()
                if (why.isNotEmpty()) {
                    android.widget.Toast.makeText(getApplication<android.app.Application>(), "Lyrics: nothing found. Why: " + why, android.widget.Toast.LENGTH_LONG).show()
                }
            }
            ''' + s[j:]
            s = s[:i] + "com.music.bitchord.data.lyrics.lyricsFailures.clear()\n            " + s[i:]
            open(M, "w").write(s); n += 1
        else:
            print("ui80 vm anchor MISS (needs ui79)")
print("ui80 edits", n)
