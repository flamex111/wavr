import sys,re
root=sys.argv[1] if len(sys.argv)>1 else "."
F=root+"/app/src/main/java/com/music/bitchord/data/settings/AppSettings.kt"
try: s=open(F).read()
except Exception: print("no AppSettings"); sys.exit(0)
a="val smartFadeEnabled = MutableStateFlow(false)"
b='prefs.getBoolean(KEY_SMART_FADE, false)'
print("flow",a in s,"prefs",b in s)
s=s.replace(a,"val smartFadeEnabled = MutableStateFlow(true)").replace(b,'prefs.getBoolean(KEY_SMART_FADE, true)')
open(F,"w").write(s); print("ui62 ok")
