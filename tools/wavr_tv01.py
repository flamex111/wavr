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

print("wavr_tv01 done")
