# wavr 1.0.16: leftover "BitChord" text in user-visible strings and the exported log header, loudness
# normalization on the phone speaker (it was off by default there), wider album-art prefetch for the notification.
import os, re, sys
root = sys.argv[1] if len(sys.argv) > 1 else "."
n = 0
J = os.path.join(root, "app/src/main/java/com/music/bitchord/")
def rd(p):
    return open(p).read() if os.path.exists(p) else None
def wr(p, s):
    open(p, "w").write(s)

# 1) exported log header + log tags
p = os.path.join(root, "shared/src/jvmSharedMain/kotlin/com/music/bitchord/data/TrackLog.kt")
s = rd(p)
if s and 'appendLine("BitChord log' in s:
    wr(p, s.replace('appendLine("BitChord log', 'appendLine("wavr log')); n += 1
else:
    print("ui89 MISS tracklog header")
for rel in ("playback/PlaybackService.kt",):
    p = J + rel
    s = rd(p)
    if s:
        t = re.sub(r'(?m)^(\s*)"BitChord",$', r'\1"wavr",', s)
        if t != s:
            wr(p, t); n += 1
for p in (os.path.join(root, d) for d in (
        "shared/src/jvmSharedMain/kotlin/com/music/bitchord/data/TopPicks.kt",
        "shared/src/jvmSharedMain/kotlin/com/music/bitchord/data/YtMusicRepository.kt",
        "shared/src/jvmSharedMain/kotlin/com/music/bitchord/data/innertube/StreamResolver.kt",
        "shared/src/jvmSharedMain/kotlin/com/music/bitchord/data/innertube/Innerube.kt",
        "shared/src/jvmSharedMain/kotlin/com/music/bitchord/data/innertube/Innertube.kt",
        "shared/src/jvmSharedMain/kotlin/com/music/bitchord/data/innertube/InnerTubeXResolver.kt")):
    s = rd(p)
    if s and 'private const val TAG = "BitChord"' in s:
        wr(p, s.replace('private const val TAG = "BitChord"', 'private const val TAG = "wavr"')); n += 1

# 2) user-visible messages (protocol names, user agents and file names are left alone)
def swap_lines(path, skip=()):
    global n
    s = rd(path)
    if not s:
        print("ui89 MISS file", path); return
    out = []; ch = False
    for line in s.split("\n"):
        if "BitChord" in line and '"' in line and not any(k in line for k in skip + ("HEADER", "USER_AGENT", "User-Agent", "TAG", "X-BitChord", "realm")) \
                and not line.lstrip().startswith(("//", "*", "/*")):
            line2 = line.replace("BitChord", "wavr"); ch = ch or line2 != line; line = line2
        out.append(line)
    if ch:
        wr(path, "\n".join(out)); n += 1
swap_lines(J + "ui/classipod/ClassipodHost.kt", skip=("BitChordIcons", "BitChordTheme", "import "))
swap_lines(J + "data/sources/AddonSource.kt", skip=("import ",))
swap_lines(J + "data/sources/addon/AddonClient.kt", skip=("startsWith(\"BitChord\"", "import "))
swap_lines(J + "data/sources/addon/SourceFormats.kt", skip=("import ",))
swap_lines(J + "data/sources/addon/AddonAuth.kt", skip=("import ", "realm"))

# 3) loudness normalization on the phone speaker: default ON there too
p = J + "data/settings/AppSettings.kt"
s = rd(p)
a1 = "val loudnessOffOnSpeaker = MutableStateFlow(true)"
a2 = "loudnessOffOnSpeaker.value = prefs.getBoolean(KEY_LOUDNESS_OFF_ON_SPEAKER, true)"
if s and s.count(a1) == 1 and s.count(a2) == 1:
    wr(p, s.replace(a1, "val loudnessOffOnSpeaker = MutableStateFlow(false)").replace(a2, "loudnessOffOnSpeaker.value = prefs.getBoolean(KEY_LOUDNESS_OFF_ON_SPEAKER, false)")); n += 1
else:
    print("ui89 MISS loudness default")

# 4) notification art: prefetch the next three covers, tighter network timeouts
p = J + "playback/PlaybackService.kt"
s = rd(p)
a = "com.music.bitchord.playback.WavrBitmapLoader.prefetch(this@PlaybackService, nextItem.mediaMetadata.artworkUri)"
b = ("for (k in 0 until 3) { val ix = nextIdx + k; if (ix < exoPlayer.mediaItemCount) "
     "com.music.bitchord.playback.WavrBitmapLoader.prefetch(this@PlaybackService, exoPlayer.getMediaItemAt(ix).mediaMetadata.artworkUri) }")
if s and s.count(a) == 1:
    wr(p, s.replace(a, b)); n += 1
else:
    print("ui89 MISS prefetch")
p = J + "playback/WavrBitmapLoader.kt"
s = rd(p)
a = "private val http = OkHttpClient()"
b = ("private val http = OkHttpClient.Builder().connectTimeout(5, java.util.concurrent.TimeUnit.SECONDS)"
     ".readTimeout(8, java.util.concurrent.TimeUnit.SECONDS).build()")
a2 = "LruCache<String, Bitmap>(24)"
if s and s.count(a) == 1 and s.count(a2) == 1:
    wr(p, s.replace(a, b).replace(a2, "LruCache<String, Bitmap>(48)")); n += 1
else:
    print("ui89 MISS loader")
print("ui89 edits", n)
