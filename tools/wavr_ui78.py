# wavr 1.0.8: Spotify search handling. Same endpoint as before, no new Spotify endpoints.
# Real Retry-After, a shared cooldown, a per-query cache, and one request at a time.
import os, re, sys
root = sys.argv[1] if len(sys.argv) > 1 else "."
L = os.path.join(root, "shared/src/jvmSharedMain/kotlin/com/music/bitchord/data/spotify/SpotifyLibrary.kt")
if not os.path.exists(L):
    print("ui78 MISS file"); sys.exit(0)
s = open(L).read()
n = 0

head = 'suspend fun search(query: String): List<SpotifyTrack> = withContext(Dispatchers.IO) {'
if head in s and "searchUncached" not in s:
    new_head = '''private val searchCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, List<SpotifyTrack>>>()
    private val searchLock = kotlinx.coroutines.sync.Mutex()
    @Volatile private var searchBlockedUntil = 0L

    private fun busyText(ms: Long): String {
        val sec = (ms + 999L) / 1000L
        return if (sec < 90L) "Spotify limited search. Try again in " + sec + " s"
        else "Spotify limited search. Try again in about " + ((sec + 59L) / 60L) + " min"
    }

    /** One search at a time; the same query within 5 minutes comes from memory, and while Spotify's limit is active no request is sent. */
    suspend fun search(query: String): List<SpotifyTrack> {
        val key = query.trim().lowercase()
        return searchLock.withLock {
            val now = System.currentTimeMillis()
            searchCache[key]?.let { if (now - it.first < 300_000L) return@withLock it.second }
            if (now < searchBlockedUntil) throw IllegalStateException(busyText(searchBlockedUntil - now))
            val found = searchUncached(query)
            if (searchCache.size > 40) searchCache.clear()
            searchCache[key] = System.currentTimeMillis() to found
            found
        }
    }

    private suspend fun searchUncached(query: String): List<SpotifyTrack> = withContext(Dispatchers.IO) {'''
    s = s.replace(head, new_head, 1); n += 1
    if "import kotlinx.coroutines.sync.withLock" not in s:
        s = re.sub(r"(\nimport kotlinx\.coroutines\.withContext)", r"\nimport kotlinx.coroutines.sync.withLock\1", s, 1)
else:
    print("ui78 head MISS")

pat = re.compile(r'\n[ \t]*var text = ""\n.*?\n([ \t]*)val items = json\.parseToJsonElement\(text\)', re.S)
m = pat.search(s)
if m:
    ind = m.group(1)
    blk = '''
        var text = ""
        var attempt = 0
        while (true) {
            var wait = 0L
            var done = false
            Http.client.newCall(request).execute().use { r ->
                val p = r.body?.string().orEmpty()
                if (r.isSuccessful) { text = p; done = true }
                else if (r.code == 429) {
                    val ra = (r.header("Retry-After")?.trim()?.toLongOrNull() ?: 30L).coerceIn(1L, 3600L)
                    if (ra <= 3L && attempt < 2) wait = ra * 1000L
                    else {
                        searchBlockedUntil = System.currentTimeMillis() + ra * 1000L
                        throw IllegalStateException(busyText(ra * 1000L))
                    }
                } else if (r.code == 401 || r.code == 403) {
                    throw IllegalStateException("Spotify sign-in expired, connect again")
                } else {
                    throw IllegalStateException("Spotify search failed (" + r.code + ")")
                }
            }
            if (done) break
            attempt++
            kotlinx.coroutines.delay(wait)
        }
''' + ind + 'val items = json.parseToJsonElement(text)'
    s = s[:m.start()] + blk + s[m.end():]; n += 1
else:
    print("ui78 loop MISS")
open(L, "w").write(s)
print("ui78 edits", n)
