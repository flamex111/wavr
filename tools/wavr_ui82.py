# wavr 1.0.10: remove the Search video-twin swap. Tapping a song in Search plays that exact song
# (no swap to a music video), lyrics use the song's own metadata. The player's Song/Video switch stays.
import os, re, sys, glob
root = sys.argv[1] if len(sys.argv) > 1 else "."
n = 0
plain = "onSongClick(tracks, tracks.indexOf(row.song).coerceAtLeast(0))"
for F in glob.glob(os.path.join(root, "sharedUi/src/**/ui/screens/SearchScreen.kt"), recursive=True):
    s = open(F).read()
    # forms produced by the earlier twin steps (original and ui81 metadata-copy)
    a = s.find("onSongClick(tracks, tracks.indexOf(wavrVideoTwin(row.song, tracks)")
    b = s.find("run { val tw = wavrVideoTwin(row.song, tracks);")
    start = a if a >= 0 else b
    if start >= 0:
        # find end of the call expression by balanced parens/braces from the start
        i = start; depth = 0; end = -1
        if start == b:
            i = start; depth = 0
            while i < len(s):
                if s[i] == "{": depth += 1
                elif s[i] == "}":
                    depth -= 1
                    if depth == 0: end = i + 1; break
                i += 1
        else:
            i = s.find("(", start); depth = 0
            while i < len(s):
                if s[i] == "(": depth += 1
                elif s[i] == ")":
                    depth -= 1
                    if depth == 0: end = i + 1; break
                i += 1
        if end > 0:
            s = s[:start] + plain + s[end:]
            n += 1
    if "wavrVideoTwin(row.song" in s:
        print("ui82 twin call still present", F)
    open(F, "w").write(s)
print("ui82 edits", n)
