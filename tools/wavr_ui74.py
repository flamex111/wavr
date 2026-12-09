import sys, os, re
root = sys.argv[1] if len(sys.argv) > 1 else "."
here = os.path.dirname(os.path.abspath(__file__))
A = root + "/app/src/main/java/com/music/bitchord/"
n = 0
for src, dst in (("wavr_ui74_AutoplayStyle.kt", "playback/AutoplayStyle.kt"),
                 ("wavr_ui74_AutoplayStyleDialog.kt", "ui/components/AutoplayStyleDialog.kt")):
    p = os.path.join(here, src)
    if os.path.exists(p):
        open(A + dst, "w").write(open(p).read()); n += 1; print("ui74 wrote", dst)
    else:
        print("ui74 MISSING source", src)

# Autoplay.kt: shape the radio list
F = A + "playback/Autoplay.kt"
s = open(F).read()
a = "    val related = YtMusicRepository.radio(seed, preferVideo = videos).getOrElse { return Result.failure(it) }\n"
b = ("    val radioList = YtMusicRepository.radio(seed, preferVideo = videos).getOrElse { return Result.failure(it) }\n"
     "    val related = AutoplayStyle.shape(seedSong, radioList, existing)\n")
if "AutoplayStyle.shape" in s:
    print("autoplay already")
elif a in s:
    open(F, "w").write(s.replace(a, b, 1)); n += 1; print("autoplay ok")
else:
    print("autoplay anchor MISS")

# AppSettings.init: attach
F = A + "data/settings/AppSettings.kt"
s = open(F).read()
if "AutoplayStyle.attach" in s:
    print("attach already")
else:
    m = re.search(r"    fun init\(context: Context, authStore: AuthStore\) \{\n", s)
    if m:
        s = s[:m.end()] + "        com.music.bitchord.playback.AutoplayStyle.attach(context)\n" + s[m.end():]
        open(F, "w").write(s); n += 1; print("attach ok")
    else:
        print("attach MISS")

# Settings row after the don't-repeat row
F = A + "ui/screens/SettingsSheet.kt"
s = open(F).read()
if "AutoplayStyleDialog" in s:
    print("row already")
else:
    a = "                    onClick = { AppSettings.setDontRepeatSuggestions(!dontRepeatSuggestions) },\n                )\n            }\n"
    b = a + """            val autoplayStyleTitle = "AutoPlay style"
            row(autoplayStyleTitle, "radio", "autoplay", "mood", "genre", "discover", "similar", "artist") {
                val styleOpen = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
                SettingsRow(
                    icon = SfIcons.History,
                    title = autoplayStyleTitle,
                    subtitle = "Choose mood, genre, same artist or discover",
                    value = com.music.bitchord.playback.AutoplayStyle.style.collectAsStateWithLifecycle().value.label,
                    onClick = { styleOpen.value = true },
                )
                if (styleOpen.value) com.music.bitchord.ui.components.AutoplayStyleDialog(onDismiss = { styleOpen.value = false })
            }
"""
    if a in s:
        open(F, "w").write(s.replace(a, b, 1)); n += 1; print("row ok")
    else:
        print("row anchor MISS")
print("ui74 done, edits", n)

import subprocess as _sp, os as _os
_sp.check_call(["python3", _os.path.join(_os.path.dirname(_os.path.abspath(__file__)), "wavr_ui75.py"), root])
