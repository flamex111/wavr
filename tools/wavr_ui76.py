import re, os, sys, glob
root = sys.argv[1] if len(sys.argv) > 1 else "."
M = root + "/app/src/main/"
A = M + "java/com/music/bitchord/"
n = 0
# 1. manifest: drop every launcher alias except LauncherDefault
p = M + "AndroidManifest.xml"
s = open(p).read()
def drop(m):
    return m.group(0) if 'android:name=".LauncherDefault"' in m.group(0) else ""
s2 = re.sub(r"[ \t]*<activity-alias\b.*?</activity-alias>[ \t]*\n?", drop, s, flags=re.S)
if s2 != s:
    open(p, "w").write(s2); n += 1
print("ui76 aliases left:", len(re.findall(r"<activity-alias", s2)))
# 2. AppIcon: default only, plus a migration that makes sure the default is enabled
open(A + "AppIcon.kt", "w").write('''package com.music.bitchord

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/** wavr ships one launcher icon. Older builds let the user switch between aliases that no longer exist. */
enum class AppIcon(val alias: String, val iconRes: Int, val labelRes: Int, val previewRes: Int? = null) {
    Default("LauncherDefault", R.mipmap.ic_launcher, R.string.app_icon_default);

    companion object {
        fun current(context: Context): AppIcon = Default

        /**
         * A phone that had picked another icon in an older build keeps that choice as a stored
         * override. The default alias may be stored as disabled, which would leave no launcher
         * entry once the other aliases are gone, so put it back to the manifest default.
         */
        fun ensureDefault(context: Context) {
            runCatching {
                context.packageManager.setComponentEnabledSetting(
                    ComponentName(context.packageName, "com.music.bitchord.LauncherDefault"),
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP,
                )
            }
        }
    }
}
''')
n += 1
# 3. Settings: remove the picker row
p = A + "ui/screens/SettingsSheet.kt"
s = open(p).read()
i = s.find("val appIconTitle = stringResource(R.string.app_icon)")
if i >= 0:
    j = s.find("row(appIconTitle", i)
    k = s.find("{", j)
    d = 0; e = k
    while e < len(s):
        if s[e] == "{": d += 1
        elif s[e] == "}":
            d -= 1
            if d == 0: break
        e += 1
    # also drop the closing paren-less call end (row(...) { } has no trailing paren)
    s = s[:i] + s[e + 1:].lstrip(" \t").lstrip("\n") if False else s[:i] + s[e + 1:]
    open(p, "w").write(s); n += 1
    print("ui76 picker removed")
else:
    print("ui76 picker anchor MISS")
# 4. call the migration at start
p = A + "MainActivity.kt"
s = open(p).read()
a = "super.onCreate(savedInstanceState)"
if "AppIcon.ensureDefault" not in s and a in s:
    s = s.replace(a, a + "\n        AppIcon.ensureDefault(this)", 1)
    open(p, "w").write(s); n += 1
# 5. delete the unused icon art
cnt = 0
for f in glob.glob(M + "res/mipmap-*/*"):
    b = os.path.basename(f)
    if re.match(r"ic_(liquid_glass|samsung_|pixel_|neon_|monochrome)", b):
        os.remove(f); cnt += 1
print("ui76 removed icon files", cnt, "edits", n)
