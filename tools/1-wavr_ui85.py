# wavr 1.0.13: stream lookup is visible and warmed ahead.
# 1) While the playing song's stream is still being looked up (4 s+), a toast says so; a failed or
#    timed-out lookup toasts the reason. Same lookup, same timeouts, nothing else changes.
# 2) The top 2 Search results and the top 2 Home "Recents" songs get their stream looked up in the
#    background (StreamResolver caches the URL and shares an in-flight lookup), so a tap starts faster.
import os, sys
root = sys.argv[1] if len(sys.argv) > 1 else "."
n = 0

P = os.path.join(root, "app/src/main/java/com/music/bitchord/playback/PlaybackService.kt")
if os.path.exists(P):
    s = open(P).read()
    if "wavrSlowToast" not in s:
        a = ('                val streamUrl = try {\n'
             '                    runBlocking(about) {\n'
             '                        withTimeout(RESOLVE_TIMEOUT_MS) { StreamResolver.resolve(videoId) }\n'
             '                    }\n'
             '                } catch (e: TimeoutCancellationException) {\n'
             '                    throw java.io.IOException("Stream resolution timed out for $videoId", e)\n'
             '                }\n')
        b = ('                val wavrSlowToast = WavrSlowToast(applicationContext, { wavrIsCurrent(mediaIdIn(dataSpec.uri), videoId) })\n'
             '                val streamUrl = try {\n'
             '                    runBlocking(about) {\n'
             '                        withTimeout(RESOLVE_TIMEOUT_MS) { StreamResolver.resolve(videoId) }\n'
             '                    }\n'
             '                } catch (e: TimeoutCancellationException) {\n'
             '                    wavrSlowToast.cancel()\n'
             '                    wavrSlowToast.say("Stream lookup timed out")\n'
             '                    throw java.io.IOException("Stream resolution timed out for $videoId", e)\n'
             '                } catch (e: Exception) {\n'
             '                    wavrSlowToast.cancel()\n'
             '                    if (e !is kotlinx.coroutines.CancellationException && e !is InterruptedException && e !is java.io.InterruptedIOException) {\n'
             '                        wavrSlowToast.say("Stream lookup failed: " + (e.message ?: e.javaClass.simpleName).take(90))\n'
             '                    }\n'
             '                    throw e\n'
             '                }\n'
             '                wavrSlowToast.cancel()\n')
        if s.count(a) == 2:
            s = s.replace(a, b)
            # the lambda needs the service's player: expose a tiny member next to streamResolver's declaration
            m = "    private var streamResolver: ResolvingDataSource.Resolver? = null\n"
            if s.count(m) == 1:
                s = s.replace(m, m + "    private fun wavrIsCurrent(a: String?, b: String): Boolean {\n"
                              "        val cur = player?.currentMediaItem?.mediaId ?: return false\n"
                              "        return cur == a || cur == b\n"
                              "    }\n", 1)
                s += ('\n\n/** Toast helper for slow or failed stream lookups. [current] runs on the main thread. */\n'
                      'internal class WavrSlowToast(private val ctx: android.content.Context, private val current: () -> Boolean) {\n'
                      '    private val h = android.os.Handler(android.os.Looper.getMainLooper())\n'
                      '    private val r = Runnable { show("Finding stream... still working") }\n'
                      '    init { h.postDelayed(r, 4000L) }\n'
                      '    fun cancel() { h.removeCallbacks(r) }\n'
                      '    fun say(msg: String) { h.post { show(msg) } }\n'
                      '    private fun show(msg: String) {\n'
                      '        try { if (current()) android.widget.Toast.makeText(ctx, msg, android.widget.Toast.LENGTH_SHORT).show() } catch (_: Throwable) {}\n'
                      '    }\n'
                      '}\n')
                open(P, "w").write(s); n += 1
            else:
                print("ui85 MISS member anchor", s.count(m))
        else:
            print("ui85 MISS resolver anchor", s.count(a))

V = os.path.join(root, "app/src/main/java/com/music/bitchord/ui/MainViewModel.kt")
if os.path.exists(V):
    s = open(V).read()
    if "wavrWarmStreams" not in s:
        a = ('                _results.value = result.fold(\n'
             '                    onSuccess = { page -> published(page, key, request.requestId) },\n')
        b = ('                result.getOrNull()?.rows?.let { rows ->\n'
             '                    wavrWarmStreams(rows.mapNotNull { r ->\n'
             '                        when (r) {\n'
             '                            is SearchResult.TopTrack -> r.song.videoId\n'
             '                            is SearchResult.Track -> r.song.videoId\n'
             '                            else -> null\n'
             '                        }\n'
             '                    })\n'
             '                }\n') + a
        c = ('        recent?.await()?.onSuccess { shelf ->\n'
             '            if (identity == listenerKey()) shelf?.let { publishHomeShelves(listOf(it), prepend = true) }\n')
        d = ('        recent?.await()?.onSuccess { shelf ->\n'
             '            shelf?.let { sh -> wavrWarmStreams(sh.items.mapNotNull { it.videoId }) }\n'
             '            if (identity == listenerKey()) shelf?.let { publishHomeShelves(listOf(it), prepend = true) }\n')
        f = "    private fun runSearch(refresh: Boolean = false) {\n"
        g = ('    private val wavrWarmed = java.util.Collections.synchronizedSet(HashSet<String>())\n\n'
             '    /** Looks up the stream of up to 2 songs ahead of a tap. StreamResolver caches the URL and shares an in-flight lookup. */\n'
             '    private fun wavrWarmStreams(ids: List<String>) {\n'
             '        val fresh = ids.filter { it.isNotBlank() }.distinct().take(2).filter { wavrWarmed.add(it) }\n'
             '        if (fresh.isEmpty()) return\n'
             '        viewModelScope.launch(Dispatchers.IO) {\n'
             '            for (id in fresh) {\n'
             '                val t0 = System.currentTimeMillis()\n'
             '                try {\n'
             '                    StreamResolver.resolve(id)\n'
             '                    com.music.bitchord.data.TrackLog.d("BitChord", "warm: stream ready in " + (System.currentTimeMillis() - t0) + "ms", about = id)\n'
             '                } catch (e: kotlinx.coroutines.CancellationException) {\n'
             '                    throw e\n'
             '                } catch (e: Exception) {\n'
             '                    wavrWarmed.remove(id)\n'
             '                    com.music.bitchord.data.TrackLog.d("BitChord", "warm: lookup failed after " + (System.currentTimeMillis() - t0) + "ms: " + (e.message ?: e.javaClass.simpleName), about = id)\n'
             '                }\n'
             '            }\n'
             '        }\n'
             '    }\n\n') + f
        if s.count(a) == 1 and s.count(c) == 1 and s.count(f) == 1:
            s = s.replace(a, b, 1).replace(c, d, 1).replace(f, g, 1)
            open(V, "w").write(s); n += 1
        else:
            print("ui85 MISS vm anchors", s.count(a), s.count(c), s.count(f))
print("ui85 edits", n)
