# wavr 1.0.18: say in the log which video twin the Song-to-Video switch picked, and how long each step took.
import os, sys
root = sys.argv[1] if len(sys.argv) > 1 else "."
J = os.path.join(root, "app/src/main/java/com/music/bitchord/")
p = J + "MainActivity.kt"
s = open(p).read()
a = "            val video = runCatching { YtMusicRepository.resolveVideo(song) }.getOrNull()\n"
n = 0
if s.count(a) == 1:
    b = ("            val wavrT0 = System.currentTimeMillis()\n"
         "            val video = runCatching { YtMusicRepository.resolveVideo(song) }.getOrNull()\n"
         "            TrackLog.d(\"Player\", \"video switch: twin=\" + (video?.videoId ?: \"none\") + \" (song \" + song.videoId + \", isVideo=\" + song.isVideo + \") in \" + (System.currentTimeMillis() - wavrT0) + \"ms\", song.videoId)\n")
    open(p, "w").write(s.replace(a, b)); n += 1
else:
    print("ui91 MISS")
print("ui91 edits", n)
