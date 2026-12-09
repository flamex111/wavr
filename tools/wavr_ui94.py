# wavr 1.0.21: say in the log what the video twin search saw: each query, how many results, and the first few.
import os, sys
root = sys.argv[1] if len(sys.argv) > 1 else "."
p = os.path.join(root, "shared/src/jvmSharedMain/kotlin/com/music/bitchord/data/YtMusicRepository.kt")
s = open(p).read()
a = ("                ?.map { it.song }\n"
     "                .orEmpty()\n"
     "                TrackMatcher.best(candidates, target)?.let { match ->\n"
     "                  Log.d(TAG, \"video switch: '${song.title}' -> '${match.title}' ($query)\")\n")
if s.count(a) == 1:
    b = ("                ?.map { it.song }\n"
         "                .orEmpty()\n"
         "            com.music.bitchord.data.TrackLog.d(TAG, \"video twin: query '$query' gave ${candidates.size} results: \" + candidates.take(4).joinToString(\" | \") { it.title + \" / \" + it.artist + \" / \" + it.videoId + \" / isVideo=\" + it.isVideo }, about = song.videoId)\n"
         "            TrackMatcher.best(candidates, target)?.let { match ->\n"
         "                Log.d(TAG, \"video switch: '${song.title}' -> '${match.title}' ($query)\")\n")
    open(p, "w").write(s.replace(a, b))
    print("ui94 edits 1")
else:
    print("ui94 MISS")
