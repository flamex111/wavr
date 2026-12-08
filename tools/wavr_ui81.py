# wavr 1.0.8: the Search video swap keeps the catalogue song's title, artist, album and length,
# so the lyrics lookup is asked about the song exactly as BitChord asks it, not about the video upload.
import os, re, sys, glob
root = sys.argv[1] if len(sys.argv) > 1 else "."
n = 0
old = "onSongClick(tracks, tracks.indexOf(wavrVideoTwin(row.song, tracks) ?: row.song).coerceAtLeast(0))"
new = ("run { val tw = wavrVideoTwin(row.song, tracks); "
       "if (tw == null) onSongClick(tracks, tracks.indexOf(row.song).coerceAtLeast(0)) "
       "else { val ti = tracks.indexOf(tw); "
       "onSongClick(tracks.toMutableList().also { it[ti] = tw.copy(title = row.song.title, artist = row.song.artist, "
       "albumName = row.song.albumName ?: tw.albumName, durationText = row.song.durationText ?: tw.durationText) }, ti) } }")
for F in glob.glob(os.path.join(root, "sharedUi/src/**/ui/screens/SearchScreen.kt"), recursive=True):
    s = open(F).read()
    if old in s and "tw.copy(title = row.song.title" not in s:
        open(F, "w").write(s.replace(old, new)); n += 1
    else:
        print("ui81 search anchor MISS", F)
M = os.path.join(root, "app/src/main/java/com/music/bitchord/MainActivity.kt")
if os.path.exists(M):
    s = open(M).read()
    a = "player.durationMs.takeIf { ms -> ms > 0L } ?: it.durationMillis(),"
    b = ("if (it.isVideo && it.durationMillis() > 0L && player.durationMs > 0L && "
         "kotlin.math.abs(it.durationMillis() - player.durationMs) <= 6_000L) it.durationMillis() "
         "else (player.durationMs.takeIf { ms -> ms > 0L } ?: it.durationMillis()),")
    if a in s and b not in s:
        open(M, "w").write(s.replace(a, b, 1)); n += 1
    else:
        print("ui81 duration anchor MISS")
print("ui81 edits", n)
