import sys
root=sys.argv[1] if len(sys.argv)>1 else "."
A=root+"/app/src/main/java/com/music/bitchord/"
# wavr: the "Convert to video" row belongs in the menu only when there is a clip to
# convert to. ui52 inserts the row and ui56 gives it its state-aware label; this runs
# last and gates the row itself, so a song with no clip shows nothing at all — no
# "Looking for an animated clip..." and no "No animated clip found for this song".
# The row stays while a clip is on, so the way back to the still cover is still there.
F=A+"ui/components/SongActionsMenu.kt"
s=open(F).read()
if "animatedCoverAvailable || !animatedCoverOn" in s:
    print("row gate already")
else:
    g="        onToggleAnimatedCover?.let {\n"
    print("gate anchor", g in s)
    s=s.replace(g,"        onToggleAnimatedCover?.takeIf { animatedCoverAvailable || !animatedCoverOn }?.let {\n",1)
    l='label = if (!animatedCoverOn) "Show animated clip" else if (animatedCoverAvailable) "Show album art" else if (animatedCoverSearching) "Looking for an animated clip..." else "No animated clip found for this song",'
    print("label anchor", l in s)
    s=s.replace(l,'label = if (animatedCoverOn) "Show album art" else "Show animated clip",',1)
    open(F,"w").write(s); print("row gated")
