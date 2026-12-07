import sys,os
root=sys.argv[1] if len(sys.argv)>1 else "."
F=root+"/app/src/main/java/com/music/bitchord/ui/player/CanvasArtworkPlayer.kt"
s=open(F).read()
a="        if (nowPlaying && player.isPlaying && player.currentPosition - currentStartPositionMs < 180L) return false\n        if (nowPlaying && !wavrFirstFrameOk(view)) return false\n"
print("guard found",a in s)
if a in s:
    s=s.replace(a,"        // wavr: the first-frame guard that sat here could keep a dark clip hidden for good; BitChord's own reveal path is back.\n",1)
    open(F,"w").write(s); print("guard removed")
