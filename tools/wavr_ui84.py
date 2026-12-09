# wavr 1.0.12: diagnostic. Adding a whole playlist/album to the queue now always answers with a toast:
# how many songs went in, or that the list was empty. Nothing else changes.
import os, sys
root = sys.argv[1] if len(sys.argv) > 1 else "."
M = os.path.join(root, "app/src/main/java/com/music/bitchord/MainActivity.kt")
n = 0
if os.path.exists(M):
    s = open(M).read()
    if "wavrQueueToast" not in s:
        a = "                    showQueueNotice(message)\n"
        b = ("                    showQueueNotice(message)\n"
             "                    Toast.makeText(context, message, Toast.LENGTH_SHORT).show() // wavrQueueToast\n")
        c = "            }\n        }\n    }\n    val addSongsToQueue: (List<Song>) -> Unit"
        d = ("            }\n        } else {\n"
             "            Toast.makeText(context, context.getString(R.string.no_tracks_here), Toast.LENGTH_SHORT).show()\n"
             "        }\n    }\n    val addSongsToQueue: (List<Song>) -> Unit")
        if s.count(a) == 1 and s.count(c) == 1:
            s = s.replace(a, b, 1).replace(c, d, 1)
            open(M, "w").write(s); n += 1
        else:
            print("ui84 anchor MISS", s.count(a), s.count(c))
print("ui84 edits", n)
