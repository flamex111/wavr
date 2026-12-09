# wavr 1.0.17: warm the video PICTURE (not only the audio of the twin) ahead of a Song-to-Video switch.
import os, sys
root = sys.argv[1] if len(sys.argv) > 1 else "."
J = os.path.join(root, "app/src/main/java/com/music/bitchord/")
n = 0
p = J + "ui/player/MusicVideoPlayer.kt"
s = open(p).read()
a = "    private fun cachedStream(videoId: String, cap: Int): InnerTubeXResolver.VideoStream? {\n"
if "fun warm(videoId: String)" not in s and s.count(a) == 1:
    add = ('    /** Resolves [videoId]\'s picture ahead of a switch to it, so the first frame does not wait on the resolver. */\n'
           '    fun warm(videoId: String) {\n'
           '        scope.launch {\n'
           '            val cap = capFor(videoId)\n'
           '            if (videoId in noPicture || cachedStream(videoId, cap) != null) return@launch\n'
           '            try {\n'
           '                val t0 = System.currentTimeMillis()\n'
           '                resolve(videoId, cap)?.let {\n'
           '                    streams[videoId] = Triple(it, cap, System.currentTimeMillis())\n'
           '                    TrackLog.d(TAG, "video: picture warmed in " + (System.currentTimeMillis() - t0) + "ms", about = videoId)\n'
           '                }\n'
           '            } catch (e: CancellationException) {\n'
           '                throw e\n'
           '            } catch (e: Exception) {\n'
           '                TrackLog.d(TAG, "video: warm failed: " + (e.message ?: e.javaClass.simpleName), about = videoId)\n'
           '            }\n'
           '        }\n'
           '    }\n\n')
    open(p, "w").write(s.replace(a, add + a)); n += 1
else:
    print("ui90 MISS player")
p = J + "ui/MainViewModel.kt"
s = open(p).read()
b = "if (twin != null && twin.videoId != song.videoId) StreamResolver.resolve(twin.videoId)"
if s.count(b) == 1:
    open(p, "w").write(s.replace(b, "if (twin != null && twin.videoId != song.videoId) {\n                    com.music.bitchord.ui.player.MusicVideoEngine.warm(twin.videoId)\n                    StreamResolver.resolve(twin.videoId)\n                }")); n += 1
else:
    print("ui90 MISS vm")
print("ui90 edits", n)
