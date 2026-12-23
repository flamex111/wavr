# wavr 1.0.8: lyrics prefetch for the next track, AutoPlay failure message.
import os, re, sys
root = sys.argv[1] if len(sys.argv) > 1 else "."
n = 0
# 1. LyricsRepository: small prefetch store
R = os.path.join(root, "shared/src/jvmSharedMain/kotlin/com/music/wavr/data/lyrics/LyricsRepository.kt")
if os.path.exists(R):
    s = open(R).read()
    if "takePrefetched" not in s:
        a = "data class Result(val source: LyricsSource, val lines: List<LyricLine>)"
        i = s.find(a)
        if i >= 0:
            add = '''

    private val prefetched = java.util.concurrent.ConcurrentHashMap<String, Result>()

    private fun prefetchKey(videoId: String, sources: Set<LyricsSource>, order: List<LyricsSource>, syllable: Boolean): String =
        videoId + "|" + sources.map { it.name }.sorted().joinToString(",") + "|" + order.joinToString(",") { it.name } + "|" + syllable

    /** Looks lyrics up ahead of the track's turn so they are there when it starts. Failures are silent. */
    suspend fun prefetch(
        videoId: String, title: String, artist: String, durationMs: Long, album: String?,
        sources: Set<LyricsSource>, order: List<LyricsSource>, syllable: Boolean,
    ) {
        if (sources.isEmpty() || durationMs <= 0L) return
        val key = prefetchKey(videoId, sources, order, syllable)
        if (prefetched.containsKey(key)) return
        val found = runCatching { lyrics(videoId, title, artist, durationMs, album, sources, order, syllable) }.getOrNull() ?: return
        if (prefetched.size > 6) prefetched.clear()
        prefetched[key] = found
    }

    /** The prefetched lyrics for this lookup, if any; handed out once. */
    fun takePrefetched(videoId: String, sources: Set<LyricsSource>, order: List<LyricsSource>, syllable: Boolean): Result? =
        prefetched.remove(prefetchKey(videoId, sources, order, syllable))'''
            s = s[:i + len(a)] + add + s[i + len(a):]
            open(R, "w").write(s); n += 1
        else:
            print("ui79 lyrics anchor MISS")
# 2. MainViewModel: use it
A = os.path.join(root, "app/src/main/java/com/music/wavr/")
M = A + "ui/MainViewModel.kt"
if os.path.exists(M):
    s = open(M).read()
    pat = re.compile(r'val found = LyricsRepository\.lyrics\(\s*\n(\s+)videoId, title, artist, durationMs, album, sources,')
    if "takePrefetched" not in s:
        s2, c = pat.subn(lambda m: 'val found = LyricsRepository.takePrefetched(videoId, sources, AppSettings.lyricsSourceOrder.value, AppSettings.prioritizeSyllableSync.value)\n            ?: LyricsRepository.lyrics(\n' + m.group(1) + 'videoId, title, artist, durationMs, album, sources,', s, count=1)
        if c:
            open(M, "w").write(s2); n += 1
        else:
            print("ui79 vm anchor MISS")
# 3. PlaybackService
P = A + "playback/PlaybackService.kt"
s = open(P).read()
if "wavrLyricsPrefetch" not in s:
    a = "private var autoplayAheadSeen = 0"
    i = s.find(a)
    if i >= 0:
        s = s[:i] + "private var wavrLyricsPrefetch: kotlinx.coroutines.Job? = null\n    private var wavrAutoplayToastAt = 0L\n    " + s[i:]
        n += 1
    else:
        print("ui79 member anchor MISS")
    b = ".build()\n        refreshCustomLayouts()\n"
    ms = s.find("MediaLibrarySession.Builder(")
    k = s.find(b, ms) if ms >= 0 else -1
    if k > 0:
        add = '''
        exoPlayer.addListener(object : androidx.media3.common.Player.Listener {
            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                runCatching {
                    val nextIdx = exoPlayer.nextMediaItemIndex
                    if (nextIdx != androidx.media3.common.C.INDEX_UNSET) {
                        val nextItem = exoPlayer.getMediaItemAt(nextIdx)
                        com.music.wavr.playback.WavrBitmapLoader.prefetch(this@PlaybackService, nextItem.mediaMetadata.artworkUri)
                        wavrLyricsPrefetch?.cancel()
                        if (AppSettings.syncedLyrics.value) {
                            val nextSong = nextItem.toSong()
                            val parts = (nextSong.durationText ?: "").split(":").mapNotNull { it.trim().toLongOrNull() }
                            val durMs = parts.fold(0L) { acc, v -> acc * 60L + v } * 1000L
                            wavrLyricsPrefetch = scope.launch(Dispatchers.IO) {
                                kotlinx.coroutines.delay(12_000L)
                                LyricsRepository.prefetch(
                                    nextSong.videoId, nextSong.title, nextSong.artist, durMs, nextSong.albumName,
                                    AppSettings.lyricsSources.value, AppSettings.lyricsSourceOrder.value,
                                    AppSettings.prioritizeSyllableSync.value,
                                )
                            }
                        }
                    }
                }
            }
        })
'''
        k2 = k + len(b)
        s = s[:k2] + add + s[k2:]
        n += 1
    else:
        print("ui79 listener anchor MISS")
    pat = re.compile(r'("notification autoplay failed: \$\{it\.message\}",\s*about = current\.videoId,\s*\))')
    def rep(m):
        return m.group(1) + '''
                    if (System.currentTimeMillis() - wavrAutoplayToastAt > 60_000L) {
                        wavrAutoplayToastAt = System.currentTimeMillis()
                        android.os.Handler(android.os.Looper.getMainLooper()).post {
                            Toast.makeText(applicationContext, "AutoPlay could not load more songs: " + (it.message ?: "no reason given"), Toast.LENGTH_LONG).show()
                        }
                    }'''
    s, c = pat.subn(rep, s, count=1)
    if c: n += 1
    else: print("ui79 autoplay anchor MISS")
    open(P, "w").write(s)
print("ui79 edits", n)
