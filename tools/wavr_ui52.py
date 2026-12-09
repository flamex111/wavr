import re,sys
root=sys.argv[1] if len(sys.argv)>1 else "."
A=root+"/app/src/main/java/com/music/bitchord/"
# A) menu row
F=A+"ui/components/SongActionsMenu.kt"
s=open(F).read()
if "onToggleAnimatedCover" in s:
    print("menu already")
else:
    a="    audioVersionMissing: Boolean = false,\n"
    print("menu param anchor",a in s)
    s=s.replace(a,a+"    /** wavr: flips the player's animated cover (Best Part clip) off or on. Null hides the row. */\n    onToggleAnimatedCover: (() -> Unit)? = null,\n    animatedCoverOn: Boolean = true,\n",1)
    b="        // The account's rows, or for a local file or download the offline\n"
    print("menu row anchor",b in s)
    row='''        onToggleAnimatedCover?.let {
            if (startsGroup()) IosMenuSeparator()
            ActionRow(
                icon = if (animatedCoverOn) SfIcons.MusicNote else SfIcons.Video,
                label = if (animatedCoverOn) "Show album art" else "Show animated clip",
                accent = palette.accent,
                onClick = it,
            )
        }

'''
    s=s.replace(b,row+b,1)
    open(F,"w").write(s); print("menu patched")
# B) call site
M=A+"MainActivity.kt"
k=open(M).read()
if "onToggleAnimatedCover" in k:
    print("main already")
else:
    c="                audioVersionMissing = song.videoId in missingVersions,\n"
    print("main anchor",c in k)
    k=k.replace(c,c+'''                onToggleAnimatedCover = if (fromPlayer) {
                    {
                        AppSettings.setAnimatedCanvas(!AppSettings.animatedCanvas.value)
                        songActions = null
                    }
                } else {
                    null
                },
                animatedCoverOn = AppSettings.animatedCanvas.collectAsStateWithLifecycle().value,
''',1)
    open(M,"w").write(k); print("main patched")
# C) remove the unclear top-right button
N=root+"/sharedUi/src/jvmSharedMain/kotlin/com/music/bitchord/ui/player/NowPlayingScreen.kt"
n=open(N).read()
m=re.search(r"[ ]*WhileShown\(\{ !collapsePastHalf \}\) \{\n\s*val wavrMotionOn.*?\n[ ]*\}\n(?=\s*WhileShown\(\{ !collapsePastHalf \}\) \{\n\s*SleeveNerdStats)",n,re.S)
print("button block found",bool(m))
if m:
    n=n[:m.start()]+n[m.end():]
    open(N,"w").write(n); print("button removed")
