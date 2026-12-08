# wavr 1.0.11: Discord card carries wavr's round logo as the small image, points at wavr instead of BitChord,
# and the quality line states what the decoder really got (codec, bitrate, rate) for lossy streams too.
# Lossless / Hi-Res are still only said when the stream measures as such.
import os, sys
root = sys.argv[1] if len(sys.argv) > 1 else "."
n = 0
R = os.path.join(root, "app/src/main/java/com/music/bitchord/data/discord/DiscordRPC.kt")
if os.path.exists(R):
    s = open(R).read()
    if "BADGE_URL" not in s:
        a = "            smallImage = null,"
        b = "            smallImage = RpcImage.ExternalImage(BADGE_URL),"
        c = "            smallText = null,"
        d = "            smallText = \"wavr\","
        e = "        const val PROJECT_URL = \"https://github.com/kushagrasinghx/BitChord\""
        f = ("        const val BADGE_URL = \"https://raw.githubusercontent.com/flamex111/wavr/main/docs/assets/1-wavr-badge.png\"\n"
             "        const val PROJECT_URL = \"https://github.com/flamex111/wavr\"")
        if a in s and c in s:
            s = s.replace(a, b, 1).replace(c, d, 1)
            if e in s: s = s.replace(e, f, 1)
            else:
                import re
                s = re.sub(r'const val PROJECT_URL = "[^"]*"', 'const val BADGE_URL = "https://raw.githubusercontent.com/flamex111/wavr/main/docs/assets/1-wavr-badge.png"\n        const val PROJECT_URL = "https://github.com/flamex111/wavr"', s, 1)
            s = s.replace('DEFAULT_BUTTON_2 = "Visit BitChord"', 'DEFAULT_BUTTON_2 = "Visit wavr"')
            open(R, "w").write(s); n += 1
        else:
            print("ui83 rpc anchor MISS")
Q = os.path.join(root, "app/src/main/java/com/music/bitchord/data/discord/DiscordAudioQuality.kt")
if os.path.exists(Q):
    s = open(Q).read()
    if "else -> null" not in s:
        a = "        else -> return null\n    }"
        b = "        else -> null\n    }"
        g = "        add(quality)\n"
        h = "        quality?.let(::add)\n"
        if a in s and g in s:
            s = s.replace(a, b, 1).replace(g, h, 1)
            t = ".joinToString(\" · \").take(DISCORD_TEXT_LIMIT).trimEnd()"
            if t in s: s = s.replace(t, t + ".ifEmpty { null }", 1)
            else: print("ui83 tail anchor MISS")
            open(Q, "w").write(s); n += 1
        else:
            print("ui83 quality anchor MISS")
print("ui83 edits", n)
