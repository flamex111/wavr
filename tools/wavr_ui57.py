import sys,os
root=sys.argv[1] if len(sys.argv)>1 else "."
F=root+"/app/src/main/java/com/music/bitchord/ui/classipod/ClassipodRoot.kt"
if not os.path.exists(F):
    print("no classipod root; skipped")
else:
    s=open(F).read()
    if "safeDrawing" in s:
        print("insets already")
    else:
        a="            .padding(horizontal = 14.dp, vertical = 10.dp),\n    ) {\n        ClassipodStatusBar"
        print("anchor",a in s)
        s=s.replace(a,"            .windowInsetsPadding(WindowInsets.safeDrawing)\n"+a,1)
        i="import androidx.compose.foundation.layout.height\n"
        s=s.replace(i,i+"import androidx.compose.foundation.layout.WindowInsets\nimport androidx.compose.foundation.layout.safeDrawing\nimport androidx.compose.foundation.layout.windowInsetsPadding\n",1)
        open(F,"w").write(s); print("patched")
