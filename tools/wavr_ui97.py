import sys
root=sys.argv[1] if len(sys.argv)>1 else "."
A=root+"/app/src/main/java/com/music/bitchord/"
# wavr: the "Convert to video" row is always present again. Gating it on a clip
# existing hid the only way back to the still cover for every song without one,
# which is most songs. ui56's state-aware label goes with it: one label, decided
# by the toggle itself.
F=A+"ui/components/SongActionsMenu.kt"
s=open(F).read()
g="        onToggleAnimatedCover?.takeIf { animatedCoverAvailable || !animatedCoverOn }?.let {\n"
if g in s:
    s=s.replace(g,"        onToggleAnimatedCover?.let {\n",1); print("row gate removed")
else:
    print("row gate already clear")
l='label = if (!animatedCoverOn) "Show animated clip" else if (animatedCoverAvailable) "Show album art" else if (animatedCoverSearching) "Looking for an animated clip..." else "No animated clip found for this song",'
if l in s:
    s=s.replace(l,'label = if (animatedCoverOn) "Show album art" else "Show animated clip",',1); print("label simplified")
open(F,"w").write(s)
