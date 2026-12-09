import sys, os, re
root = sys.argv[1] if len(sys.argv) > 1 else "."
here = os.path.dirname(os.path.abspath(__file__))
A = root + "/app/src/main/java/com/music/bitchord/"
n = 0

# 1) new files
for src, dst in (("wavr_ui73_WavrFx.kt", "playback/audio/WavrFx.kt"),
                 ("wavr_ui73_WavrFxDialog.kt", "ui/components/WavrFxDialog.kt")):
    p = os.path.join(here, src)
    if os.path.exists(p):
        open(A + dst, "w").write(open(p).read()); n += 1
        print("ui73 wrote", dst)
    else:
        print("ui73 MISSING source", src)

# 2) DspChain: add the fx stage
F = A + "playback/audio/DspChain.kt"
s = open(F).read()
if "WavrFxProcessor" in s:
    print("dspchain already")
else:
    o = s
    s = s.replace("    val loudness: LoudnessProcessor = LoudnessProcessor(),\n) :",
                  "    val loudness: LoudnessProcessor = LoudnessProcessor(),\n    val fx: WavrFxProcessor = WavrFxProcessor(),\n) :", 1)
    s = s.replace("        loudness.configure(sampleRate, channelCount)\n    }",
                  "        loudness.configure(sampleRate, channelCount)\n        fx.configure(sampleRate, channelCount)\n    }", 1)
    s = s.replace("        transition.process(block)\n",
                  "        transition.process(block)\n        fx.process(block)\n", 1)
    s = s.replace("loudness.holdLimiter = dspNeedsLimiter(", "loudness.holdLimiter = fx.isActive || dspNeedsLimiter(", 1)
    s = s.replace("        loudness.flush()\n    }", "        loudness.flush()\n        fx.flush()\n    }", 1)
    s = s.replace("        loudness.reset()\n    }", "        loudness.reset()\n        fx.reset()\n    }", 1)
    print("dspchain", "ok" if s != o and s.count("fx.") >= 5 else "PARTIAL/MISS", s.count("fx."))
    open(F, "w").write(s); n += 1

# 3) AppSettings.init: attach the fx prefs
F = A + "data/settings/AppSettings.kt"
s = open(F).read()
if "WavrFx.attach" in s:
    print("attach already")
else:
    m = re.search(r"    fun init\(context: Context, authStore: AuthStore\) \{\n", s)
    if m:
        s = s[:m.end()] + "        com.music.bitchord.playback.audio.WavrFx.attach(context)\n" + s[m.end():]
        open(F, "w").write(s); n += 1; print("attach ok")
    else:
        print("attach MISS")

# 4) Settings row
F = A + "ui/screens/SettingsSheet.kt"
s = open(F).read()
if "WavrFxDialog" in s:
    print("row already")
else:
    a = "                        onClick = onEqualizer,\n                    )\n                }\n            }\n"
    b = a + """            val wavrFxTitle = "Advanced audio"
            row(wavrFxTitle, "8d", "reverb", "effects", "compressor", "dynamics", "preset") {
                BypassedByBitPerfect(bitPerfectReady) {
                    val fxOpen = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
                    SettingsRow(
                        icon = SfIcons.Tune,
                        title = wavrFxTitle,
                        subtitle = "8D audio, reverb, dynamics and saved presets",
                        onClick = { fxOpen.value = true },
                    )
                    if (fxOpen.value) com.music.bitchord.ui.components.WavrFxDialog(onDismiss = { fxOpen.value = false })
                }
            }
"""
    if a in s:
        s = s.replace(a, b, 1); open(F, "w").write(s); n += 1; print("row ok")
    else:
        print("row anchor MISS")
print("ui73 done, edits", n)
import subprocess
subprocess.check_call(["python3", os.path.join(here, "wavr_ui74.py"), root])
