import sys
root = sys.argv[1] if len(sys.argv) > 1 else "."
n = 0

# TV reuses ../app/src/main/java, so ListenTogether.kt compiles against TV's
# own BuildConfig: it needs the same fallback field and relay default.
F = root + "/tv/build.gradle.kts"
s = open(F).read()
a = '''        ?: "https://bitchord-listen-together.onrender.com"
    ).trim().trimEnd('/')'''
b = '''        ?: "https://wavr-party.onrender.com"
    ).trim().trimEnd('/')

// The previous Listen Together host, kept only as the health-checked fallback
// when our own relay is down (free tier sleeps, outages). Overridable per build.
val listenTogetherFallbackServer: String = (
    localProps.getProperty("LISTEN_TOGETHER_FALLBACK_SERVER")
        ?: System.getenv("LISTEN_TOGETHER_FALLBACK_SERVER")
        ?: "https://bitchord-listen-together.onrender.com"
    ).trim().trimEnd('/')'''
if a not in s: print("gradle anchor missing", F)
else: s = s.replace(a, b, 1); n += 1
a2 = '''        buildConfigField(
            "String",
            "LISTEN_TOGETHER_SERVER",
            "\\"${listenTogetherServer.replace("\\\\", "\\\\\\\\").replace("\\"", "\\\\\\"")}\\"",
        )'''
b2 = a2 + '''
        buildConfigField(
            "String",
            "LISTEN_TOGETHER_FALLBACK_SERVER",
            "\\"${listenTogetherFallbackServer.replace("\\\\", "\\\\\\\\").replace("\\"", "\\\\\\"")}\\"",
        )'''
if a2 not in s: print("gradle field anchor missing", F)
else: s = s.replace(a2, b2, 1); n += 1
open(F, "w").write(s); print("ui71 tv gradle done")
print("edits", n)
