import re, sys, os
root = sys.argv[1] if len(sys.argv) > 1 else "."
F = root + "/app/src/main/java/com/music/bitchord/data/discord/DiscordRPC.kt"
s = open(F).read()
if "wavr presence" in s:
    print("ui77 already"); sys.exit(0)
a = s.find("        setActivity(\n            name = name,")
endm = re.search(r"            status = status,\n        \)\n", s[a:])
im = re.search(r"largeImage = (song\.artworkAt\(ART_PX\).*?\?\.let\(RpcImage::ExternalImage\)),", s, re.S)
if a < 0 or not endm or not im:
    print("ui77 anchors MISS", a, bool(endm), bool(im)); sys.exit(0)
call = s[a:a + endm.end()]
art_expr = im.group(1)
call2 = call.replace(im.group(0), "largeImage = img,")
call2 = call2.replace("        setActivity(", "        suspend fun push(img: RpcImage?) = setActivity(", 1)
# wavr presence: Discord shows "Listening to <song>" when the activity name is the title
call2 = call2.replace("            name = name,", "            name = if (activityName.isEmpty()) song.title else name,", 1)
call2 = call2.replace("statusDisplayType = if (useDetails) StatusDisplayType.DETAILS else StatusDisplayType.STATE,",
                      "statusDisplayType = if (activityName.isEmpty()) StatusDisplayType.NAME else if (useDetails) StatusDisplayType.DETAILS else StatusDisplayType.STATE,", 1)
tail = '''
        // wavr presence: text first, cover second. Mirroring the cover onto Discord's CDN is a
        // separate HTTP round trip, and the card used to wait for it before showing at all.
        val art: RpcImage? = ''' + art_expr + '''
        if (art != null) push(null)
        push(art)
'''
s = s[:a] + call2 + tail + s[a + len(call):]
s = s.replace("https://github.com/kushagrasinghx/BitChord", "https://github.com/flamex111/wavr").replace('"Visit BitChord"', '"Visit wavr"')
open(F, "w").write(s)
print("ui77 ok")
