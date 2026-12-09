# wavr 1.0.14: opening a song's menu looks up its video twin and the twin's stream in the background,
# so "Convert to video" starts sooner. Same lookups as the switch does; they just run earlier.
import os, sys
root = sys.argv[1] if len(sys.argv) > 1 else "."
n = 0
V = os.path.join(root, "app/src/main/java/com/music/bitchord/ui/MainViewModel.kt")
A = os.path.join(root, "app/src/main/java/com/music/bitchord/MainActivity.kt")
if os.path.exists(V) and os.path.exists(A):
    v = open(V).read(); a = open(A).read()
    if "wavrWarmVideoTwin" not in v:
        f = "    fun loadSongMenu(videoId: String?) {\n"
        g = ('    private val wavrTwinWarmed = java.util.Collections.synchronizedSet(HashSet<String>())\n\n'
             '    /** Finds the video twin of [song] and its stream ahead of a Song-to-Video switch. */\n'
             '    fun wavrWarmVideoTwin(song: Song) {\n'
             '        if (song.isVideo || !wavrTwinWarmed.add(song.videoId)) return\n'
             '        viewModelScope.launch(Dispatchers.IO) {\n'
             '            val t0 = System.currentTimeMillis()\n'
             '            try {\n'
             '                val twin = YtMusicRepository.resolveVideo(song)\n'
             '                if (twin != null && twin.videoId != song.videoId) StreamResolver.resolve(twin.videoId)\n'
             '                com.music.bitchord.data.TrackLog.d("BitChord", "warm: video twin ready in " + (System.currentTimeMillis() - t0) + "ms", about = song.videoId)\n'
             '            } catch (e: kotlinx.coroutines.CancellationException) {\n'
             '                throw e\n'
             '            } catch (e: Exception) {\n'
             '                wavrTwinWarmed.remove(song.videoId)\n'
             '                com.music.bitchord.data.TrackLog.d("BitChord", "warm: video twin failed after " + (System.currentTimeMillis() - t0) + "ms: " + (e.message ?: e.javaClass.simpleName), about = song.videoId)\n'
             '            }\n'
             '        }\n'
             '    }\n\n') + f
        c = "            LaunchedEffect(song.videoId) { viewModel.loadSongMenu(song.videoId) }\n"
        d = c + "            LaunchedEffect(song.videoId) { viewModel.wavrWarmVideoTwin(song) }\n"
        if v.count(f) == 1 and a.count(c) == 1:
            open(V, "w").write(v.replace(f, g, 1)); open(A, "w").write(a.replace(c, d, 1)); n += 1
        else:
            print("ui87 MISS", v.count(f), a.count(c))
print("ui87 edits", n)
