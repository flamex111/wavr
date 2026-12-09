# wavr 1.0.22: lyrics for a converted video follow the audio version (same provider, same timing),
# shifted by the official version time map's intro offset.
import os, sys
root = sys.argv[1] if len(sys.argv) > 1 else "."
def edit(rel, pairs, tag):
    p = os.path.join(root, rel)
    s = open(p).read()
    for a, b in pairs:
        if s.count(a) != 1:
            print("ui95 MISS", tag, s.count(a)); return
    for a, b in pairs:
        s = s.replace(a, b)
    open(p, "w").write(s)
    print("ui95 edit", tag)

edit("sharedUi/src/jvmSharedMain/kotlin/com/music/bitchord/ui/components/Common.kt", [(
    "object VideoThumbnails {\n    var square by mutableStateOf(false)\n}\n",
    "object VideoThumbnails {\n    var square by mutableStateOf(false)\n}\n\n"
    "/** How far the playing video runs ahead of the audio version its lyrics were timed to, in ms. */\n"
    "object LyricsVersionShift {\n    var ms by mutableStateOf(0)\n}\n")], "common")

edit("sharedUi/src/jvmSharedMain/kotlin/com/music/bitchord/ui/player/PlayerLyrics.kt", [
    ("    val positionMs: Long get() = adjustedLyricsPosition(position.positionMs, offsetMs.value)\n",
     "    val positionMs: Long get() = adjustedLyricsPosition(position.positionMs - com.music.bitchord.ui.components.LyricsVersionShift.ms, offsetMs.value)\n"),
    ("        get() = (position.sampledSeeks.toLong() shl 32) or (offsetMs.value.toLong() and 0xFFFF_FFFFL)\n",
     "        get() = (position.sampledSeeks.toLong() shl 32) or ((offsetMs.value + com.music.bitchord.ui.components.LyricsVersionShift.ms).toLong() and 0xFFFF_FFFFL)\n"),
], "playhead")

edit("app/src/main/java/com/music/bitchord/MainActivity.kt", [(
    "        player.song?.let {\n            viewModel.loadLyrics(\n                it.videoId,\n                it.title,\n                it.artist,\n",
    "        player.song?.let { playing ->\n"
    "            // A converted video asks for the words of its audio version: same\n"
    "            // title, length and id as normal playback, so the same provider answers,\n"
    "            // and the video's own intro is handled as a shift of the clock.\n"
    "            val audioTwin = if (playing.isVideo) YtMusicRepository.cachedAudioVersion(playing.videoId)?.takeIf { a -> !a.isVideo && a.videoId != playing.videoId } else null\n"
    "            com.music.bitchord.ui.components.LyricsVersionShift.ms = if (audioTwin != null) {\n"
    "                (YtMusicRepository.versionTimeMap(audioTwin.videoId, playing.videoId)?.map(0L) ?: 0L).coerceIn(0L, 120_000L).toInt()\n"
    "            } else 0\n"
    "            val it = audioTwin ?: playing\n"
    "            viewModel.loadLyrics(\n                it.videoId,\n                it.title,\n                it.artist,\n")], "main")

import re
mp = os.path.join(root, "app/src/main/java/com/music/bitchord/MainActivity.kt")
ms = open(mp).read()
rx = re.compile(r"(                it\.artist,\n)(.*?)(                it\.albumName,\n                it\.localUri,\n)", re.S)
found = rx.findall(ms)
if len(found) == 1 and "audioTwin" in ms:
    def build(m):
        lines = m.group(2).splitlines()
        comments = [l for l in lines if l.strip().startswith("//")]
        expr = " ".join(l.strip() for l in lines if l.strip() and not l.strip().startswith("//")).rstrip(",")
        return (m.group(1) + "\n".join(comments) + "\n"
                + "                if (audioTwin != null && audioTwin.durationMillis() > 0L) audioTwin.durationMillis() else (" + expr + "),\n"
                + m.group(3))
    ms = rx.sub(build, ms, count=1)
    open(mp, "w").write(ms)
    print("ui95 edit dur")
else:
    print("ui95 MISS dur", len(found))
