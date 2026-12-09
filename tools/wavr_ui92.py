# wavr 1.0.19: a music video whose picture YouTube will not give (UNAVAILABLE etc.) no longer leaves the player on a black
# square with a spinner forever; the player drops to the artwork, like a song.
import os, sys
root = sys.argv[1] if len(sys.argv) > 1 else "."
J = os.path.join(root, "app/src/main/java/com/music/bitchord/")
n = 0
p = J + "playback/MusicOnlyPlayback.kt"
s = open(p).read()
a = "    fun showsPicture(videoId: String): Boolean = videoId !in audioOnly.value && (!isActive() || videoId in kept.value)\n"
if s.count(a) == 1 and "hideUnplayablePicture" not in s:
    b = ('    fun showsPicture(videoId: String): Boolean {\n'
         '        pictureTick.intValue // read in composition, so the player recomposes when a picture is given up on\n'
         '        return videoId !in audioOnly.value && videoId !in unplayable.value && (!isActive() || videoId in kept.value)\n'
         '    }\n\n'
         '    private val pictureTick = androidx.compose.runtime.mutableIntStateOf(0)\n\n'
         '    /** Videos whose picture the resolver could not get this session: they show their artwork instead of a black square. */\n'
         '    private val unplayable = MutableStateFlow<Set<String>>(emptySet())\n'
         '    fun hideUnplayablePicture(videoId: String) { unplayable.update { it + videoId }; pictureTick.intValue++ }\n'
         '    fun clearUnplayablePictures() { unplayable.value = emptySet(); pictureTick.intValue++ }\n')
    open(p, "w").write(s.replace(a, b)); n += 1
else:
    print("ui92 MISS onlyplayback")
p = J + "ui/player/MusicVideoPlayer.kt"
s = open(p).read()
reps = [
    ("            noPicture += id\n            unload()\n",
     "            noPicture += id\n            com.music.bitchord.playback.MusicOnlyPlayback.hideUnplayablePicture(id)\n            unload()\n"),
    ("                if (e.reason != StreamResolveException.Reason.NETWORK) noPicture += videoId\n",
     "                if (e.reason != StreamResolveException.Reason.NETWORK) {\n                    noPicture += videoId\n                    com.music.bitchord.playback.MusicOnlyPlayback.hideUnplayablePicture(videoId)\n                }\n"),
    ("                noPicture += videoId\n                loadedId = null\n                return@launch\n",
     "                noPicture += videoId\n                com.music.bitchord.playback.MusicOnlyPlayback.hideUnplayablePicture(videoId)\n                loadedId = null\n                return@launch\n"),
    ("                noPicture.clear()\n                streams.clear()\n",
     "                noPicture.clear()\n                com.music.bitchord.playback.MusicOnlyPlayback.clearUnplayablePictures()\n                streams.clear()\n"),
]
for a, b in reps:
    if s.count(a) == 1:
        s = s.replace(a, b); n += 1
    else:
        print("ui92 MISS", a[:40].strip())
open(p, "w").write(s)
print("ui92 edits", n)
