import sys
root=sys.argv[1] if len(sys.argv)>1 else "."
F=root+"/app/src/main/java/com/music/bitchord/data/settings/AppSettings.kt"
s=open(F).read()
a="val fullBleedArtwork = MutableStateFlow(true)"
b="fullBleedArtwork.value = prefs.getBoolean(KEY_FULL_BLEED_ARTWORK, true)"
print("a",a in s,"b",b in s)
s=s.replace(a,"val fullBleedArtwork = MutableStateFlow(false)",1).replace(b,"fullBleedArtwork.value = prefs.getBoolean(KEY_FULL_BLEED_ARTWORK, false)",1)
open(F,"w").write(s); print("full-bleed player cover now defaults off")
