import re, sys

root = sys.argv[1] if len(sys.argv) > 1 else "."
TV = root + "/tv/src/main/java/com/music/bitchord/"


def patch(path, pairs, name):
    try:
        s = open(path).read()
    except FileNotFoundError:
        print(name, "MISSING FILE", path)
        return
    for old, new in pairs:
        if old in s:
            s = s.replace(old, new)
            print(name, "ok:", old[:40].replace("\n", " "))
        elif new in s:
            print(name, "already:", new[:40].replace("\n", " "))
        else:
            print(name, "MISS:", old[:40].replace("\n", " "))
    open(path, "w").write(s)


def patch_block(path, start_marker, end_marker, pairs, name):
    """Apply replacements only inside the block between two markers."""
    s = open(path).read()
    i = s.find(start_marker)
    j = s.find(end_marker, i) if i >= 0 else -1
    if i < 0 or j < 0:
        print(name, "BLOCK MISS", start_marker)
        return
    block = s[i:j]
    for old, new in pairs:
        if old in block:
            block = block.replace(old, new)
            print(name, "ok:", old[:30])
        elif new in block:
            print(name, "already:", new[:30])
        else:
            print(name, "MISS:", old[:30])
    open(path, "w").write(s[:i] + block + s[j:])


# ---- 1. App name
patch(root + "/tv/build.gradle.kts", [
    ('resValue("string", "app_name", "BitChord TV")',
     'resValue("string", "app_name", "wavr TV")'),
], "app_name")

# ---- 2. Theme: wavr champagne on obsidian
THEME = TV + "ui/tv/theme/TvTheme.kt"

patch_block(THEME, "val TvDarkPalette", "val TvOledPalette", [
    ("Color(0xFFFFFFFF)", "Color(0xFFD6C39A)"),
    ("Color(0x66FFFFFF)", "Color(0x66D6C39A)"),
    ("Color(0xFFE5E5EA)", "Color(0xFFEDE1C8)"),
    ("Color(0xFFD1D1D6)", "Color(0xFFC9B489)"),
    ("Color(0xFF0A84FF)", "Color(0xFFD6C39A)"),
    ("Color(0xFF08080B)", "Color(0xFF0B0A08)"),
    ("Color(0xFF101015)", "Color(0xFF14120E)"),
    ("Color(0xFF17171E)", "Color(0xFF1A1712)"),
    ("Color(0xFF22222C)", "Color(0xFF241F16)"),
    ("Color(0xFF323242)", "Color(0xFF3A3224)"),
    ("Color(0xFF38151D)", "Color(0xFF2E2716)"),
    ("Color(0xFFA0A0AB)", "Color(0xFFB9AE99)"),
    ("Color(0xFF6E6E7A)", "Color(0xFF7E7462)"),
    ("Color(0xFF282834)", "Color(0xFF2C2618)"),
    ("Color(0x3320202E)", "Color(0x332A2114)"),
    ("Color(0x44FFFFFF)", "Color(0x44D6C39A)"),
    ("Color(0xFF150D18)", "Color(0xFF1B1510)"),
    ("Color(0xFF0A090D)", "Color(0xFF0D0B08)"),
    ("Color(0xFF050507)", "Color(0xFF070605)"),
], "dark-palette")
# textPrimary was also FFFFFFFF and is now champagne: set it back to warm white
s = open(THEME).read()
m = re.search(r"(val TvDarkPalette = TvColorPalette\(.*?val TvOledPalette)", s, re.S)
if m and "textPrimary = Color(0xFFD6C39A)" in m.group(1):
    s = s.replace("textPrimary = Color(0xFFD6C39A)", "textPrimary = Color(0xFFF7EFDF)", 1)
    print("dark-palette ok: textPrimary warm white")
open(THEME, "w").write(s)

patch_block(THEME, "val TvOledPalette", "val TvMidnightPalette", [
    ("accentRed = Color(0xFFFFFFFF)", "accentRed = Color(0xFFD6C39A)"),
    ("Color(0x66FFFFFF)", "Color(0x66D6C39A)"),
    ("Color(0xFFE5E5EA)", "Color(0xFFEDE1C8)"),
    ("Color(0xFFD1D1D6)", "Color(0xFFC9B489)"),
    ("Color(0xFF0A84FF)", "Color(0xFFD6C39A)"),
    ("Color(0xFF282828)", "Color(0xFF3A3224)"),
    ("Color(0xFF202020)", "Color(0xFF2E2716)"),
    ("Color(0x44FFFFFF)", "Color(0x44D6C39A)"),
    ("borderFocused = Color(0xFFFFFFFF)", "borderFocused = Color(0xFFD6C39A)"),
    ("borderFocusedWhite = Color(0xFFFFFFFF)", "borderFocusedWhite = Color(0xFFD6C39A)"),
], "oled-palette")

patch_block(THEME, "val TvMidnightPalette", "// ─────", [
    ("Color(0xFF0A84FF)", "Color(0xFFD6C39A)"),
    ("Color(0x660A84FF)", "Color(0x66D6C39A)"),
    ("Color(0xFF5E5CE6)", "Color(0xFFEDE1C8)"),
    ("Color(0xFFBF5AF2)", "Color(0xFFC9B489)"),
    ("Color(0xFF64D2FF)", "Color(0xFFE3CD9C)"),
    ("Color(0xFF283B64)", "Color(0xFF3A3224)"),
    ("Color(0xFF172B4D)", "Color(0xFF2E2716)"),
], "midnight-palette")

# ---- 3. App mark + header mark
patch(TV + "ui/tv/TvApp.kt", [
    ("Brush.linearGradient(listOf(Color(0xFFFF5468), Color(0xFFE3173A)))",
     "Brush.linearGradient(listOf(Color(0xFF1B1510), Color(0xFF0B0A08)))"),
    ("tint = Color.White,\n            modifier = Modifier.size(size * 0.52f),",
     "tint = Color(0xFFD6C39A),\n            modifier = Modifier.size(size * 0.52f),"),
    ('contentDescription = "BitChord"', 'contentDescription = "wavr"'),
    ("/** The BitChord mark, for the few places that show the app itself. */",
     "/** The wavr mark, for the few places that show the app itself. */"),
    ("tint = TvGlass.TextPrimary,", "tint = Color(0xFFD6C39A),"),
], "tvapp")

# ---- 4. User-visible strings
patch(TV + "ui/tv/screens/TvSettingsScreen.kt", [
    ("preferences for BitChord on this TV.", "preferences for wavr on this TV."),
    ("The background behind BitChord's pages.", "The background behind wavr's pages."),
    ("Download and install the new version of BitChord for TV.",
     "Download and install the new version of wavr for TV."),
], "settings")
patch(TV + "ui/tv/screens/TvDetailScreen.kt", [
    ("BitChord needs permission to read music", "wavr needs permission to read music"),
], "detail")
patch(TV + "ui/tv/dialogs/TvDialogs.kt", [
    ("Connect these on the BitChord phone app", "Connect these on the wavr phone app"),
    ('TvDialog(title = "BitChord"', 'TvDialog(title = "wavr"'),
], "dialogs")
patch(TV + "ui/tv/dialogs/TvUpdateDialog.kt", [
    ("A new BitChord TV release is out", "A new wavr TV release is out"),
    ('title = "BitChord ${update.version} Is Available"', 'title = "wavr ${update.version} Is Available"'),
], "update")
patch(TV + "ui/tv/onboarding/TvSetupScreen.kt", [
    ('"BitChord will use ${account?.name ?: "your account"}', '"wavr will use ${account?.name ?: "your account"}'),
    ('title = "Welcome to BitChord"', 'title = "Welcome to wavr"'),
], "setup")
patch(TV + "ui/tv/screens/TvSearchScreen.kt", [
    ('title = "Search BitChord"', 'title = "Search wavr"'),
], "search")
patch(TV + "ui/tv/auth/TvAuthServer.kt", [
    ('"BitChord TV"', '"wavr TV"'),
    ("BitChord TV • Mobile Remote", "wavr TV • Mobile Remote"),
    ("BitChord TV Remote", "wavr TV Remote"),
    ("Connecting to BitChord TV", "Connecting to wavr TV"),
    ("BitChord TV \u2022 1-Tap Sign In", "wavr TV \u2022 1-Tap Sign In"),
    ("Sign In to BitChord TV", "Sign In to wavr TV"),
    ("BitChord TV \u2022 Connected", "wavr TV \u2022 Connected"),
    ("Your BitChord TV is now connected", "Your wavr TV is now connected"),
], "authserver")

# ---- 5. Launcher icon + TV banner (wave 1.5): wavr serif wordmark, champagne on obsidian
import os, glob
WAVR_PATH = "M29.93 47.8 25.2 48.18 25.1 49.1H25.54C26.58 49.1 26.97 49.33 26.97 49.92C26.97 50.17 26.89 50.58 26.76 51.01L25.43 55.53C25.13 56.55 25 57.17 25 57.7C25 59.21 26.07 60.18 27.73 60.18C28.85 60.18 29.88 59.72 30.74 58.85C31.38 58.21 31.76 57.75 32.68 56.37C32.66 56.76 32.63 57.14 32.63 57.42C32.63 59.11 33.71 60.18 35.39 60.18C37.13 60.18 38.48 59.28 39.83 57.19C41.24 55.05 42.26 51.91 42.26 49.81C42.26 48.66 41.57 47.8 40.67 47.8C40.01 47.8 39.5 48.36 39.5 49.07C39.5 49.51 39.63 49.79 40.04 50.25C40.65 50.94 40.75 51.14 40.75 51.68C40.75 52.65 40.27 54.26 39.6 55.56C38.48 57.7 37.25 58.82 36.05 58.82C35.19 58.82 34.65 58.14 34.65 56.99C34.65 56.07 34.8 55.17 35.24 53.69L36.9 48.18H34.68L33.4 52.44C32.96 54 32.2 55.51 31.18 56.91C30.26 58.21 29.39 58.82 28.52 58.82C27.76 58.82 27.2 58.29 27.2 57.6C27.2 57.04 27.22 56.96 27.71 55.28ZM54.15 48.18 53.46 50.48C53.29 48.89 52.01 47.8 50.35 47.8C48.77 47.8 47.34 48.59 46.14 50.15C44.84 51.83 44.07 53.97 44.07 56.02C44.07 58.52 45.58 60.18 47.85 60.18C49.46 60.18 50.45 59.54 51.73 57.7C51.63 58.08 51.6 58.26 51.6 58.52C51.6 59.51 52.24 60.18 53.16 60.18C54.28 60.18 55.25 59.57 56.14 58.31C56.68 57.57 57.09 56.86 57.4 56.2L56.6 55.76C55.63 57.73 54.74 58.77 54.08 58.77C53.77 58.77 53.54 58.49 53.54 58.14C53.54 57.85 53.64 57.42 53.82 56.76L56.37 48.18ZM50.78 49.2C51.98 49.2 52.72 50.04 52.72 51.47C52.72 52.95 52.21 54.97 51.42 56.58C50.63 58.16 49.71 58.88 48.43 58.88C47.16 58.88 46.39 57.93 46.39 56.37C46.39 54.13 47.39 51.5 48.74 50.09C49.3 49.51 50.02 49.2 50.78 49.2ZM64.36 47.8 59.64 48.18 59.57 49.1H60C60.99 49.1 61.45 49.33 61.45 49.84C61.45 50.04 61.35 50.55 61.2 51.01L60.33 53.95C60.02 55 59.85 56.07 59.85 56.86C59.85 58.75 61.25 60.2 63.11 60.2C64.88 60.2 66.46 59.08 67.84 56.88C69.11 54.82 70.06 51.8 70.06 49.81C70.06 48.69 69.37 47.8 68.47 47.8C67.84 47.8 67.33 48.36 67.33 49.07C67.33 49.51 67.45 49.81 67.86 50.27C68.47 50.94 68.58 51.14 68.58 51.7C68.58 52.6 68.12 54.13 67.45 55.51C66.46 57.57 65.03 58.85 63.73 58.85C62.76 58.85 62.04 58.01 62.04 56.88C62.04 56.07 62.22 55.05 62.63 53.69ZM77.66 47.8 73.04 48.18 72.94 49.1H73.55C74.58 49.1 75.04 49.33 75.04 49.81C75.04 49.99 74.93 50.53 74.78 51.01L72.18 59.79H74.4L75.6 55.76C76.54 52.57 78.66 49.35 79.83 49.35C80.19 49.35 80.29 49.53 80.29 50.22C80.29 50.91 80.73 51.32 81.49 51.32C82.36 51.32 83 50.63 83 49.69C83 48.59 82.16 47.8 80.98 47.8C79.55 47.8 78.43 48.64 77.08 50.76Z"
RES = root + "/app/src/main/res/"
TVRES = root + "/tv/src/main/res/"
def _w(p, t):
    os.makedirs(os.path.dirname(p), exist_ok=True)
    open(p, "w").write(t)
_w(RES + "drawable/ic_launcher_foreground.xml",
   '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
   '    android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">\n'
   '    <path android:fillColor="#FFD6C39A" android:pathData="' + WAVR_PATH + '"/>\n</vector>\n')
_w(RES + "drawable/ic_launcher_background.xml",
   '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
   '    android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">\n'
   '    <path android:fillColor="#FF080808" android:pathData="M0,0h108v108h-108z"/>\n</vector>\n')
# banner: drop the red png banners, use a vector layer-list with the same mark
for f in glob.glob(TVRES + "drawable*/tv_banner.png"):
    os.remove(f)
_w(TVRES + "drawable/tv_banner.xml",
   '<layer-list xmlns:android="http://schemas.android.com/apk/res/android">\n'
   '    <item><shape><solid android:color="#FF080808"/></shape></item>\n'
   '    <item android:gravity="center" android:width="300dp" android:height="300dp"'
   ' android:drawable="@drawable/ic_launcher_foreground"/>\n</layer-list>\n')
print("launcher icon + banner written")

# ---- 6. In-app mark: swap the stripes logo for the wavr wordmark everywhere the TV shows it
# (header, Welcome, Settings/About, dialogs all draw R.drawable.ic_logo, 730x484 viewport)
_sc = 11.58
_w(RES + "drawable/ic_logo.xml",
   '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
   '    android:width="28dp" android:height="18dp" android:viewportWidth="730" android:viewportHeight="484">\n'
   '  <group android:translateX="%.2f" android:translateY="%.2f" android:scaleX="%.2f" android:scaleY="%.2f">\n'
   '    <path android:fillColor="#FFFFFFFF" android:pathData="' % (29.2 - 25 * _sc, 242 - 54 * _sc, _sc, _sc)
   + WAVR_PATH + '"/>\n  </group>\n</vector>\n')
try:
    _p = TV + "ui/tv/TvApp.kt"
    _s = open(_p).read()
    _n = _s.replace(".height(21.dp)\n                .aspectRatio(730f / 484f)", ".height(36.dp)\n                .aspectRatio(730f / 484f)")
    print("header mark size", "ok" if _n != _s else "MISS")
    open(_p, "w").write(_n)
except FileNotFoundError:
    print("header mark MISSING FILE")
print("in-app wordmark written")

print("wavr_tv01 done")
