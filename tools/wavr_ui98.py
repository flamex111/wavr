import sys
root=sys.argv[1] if len(sys.argv)>1 else "."
# wavr: the current lyric line belongs under the animated cover, not on it. The
# music-video card is the player's whole width and is centred on the square sleeve,
# so on a phone its foot hangs below the artwork box and lands on the first row of
# the deck (the lyric line), which then reads as printed on the video. Lift the card
# so its foot stops short of the deck: same card, line below it.
F=root+"/sharedUi/src/jvmSharedMain/kotlin/com/music/bitchord/ui/player/NowPlayingScreen.kt"
s=open(F).read()
old='                                            val centre = (artTop() + artSize() / 2).roundToPx()\n                                            IntOffset(0, centre - height / 2)'
new="                                            val centre = (artTop() + artSize() / 2).roundToPx()\n                                            // wavr: the card is the player's whole width, so on a phone it is taller than\n                                            // the square it is centred on, and its foot hangs below the artwork box onto the\n                                            // first row of the deck below: the current lyric line, which then reads as printed\n                                            // on the picture. Lifted so its foot stops short of the deck, so the line sits\n                                            // under the clip instead of on it.\n                                            val foot = constraints.maxHeight - 8.dp.roundToPx()\n                                            IntOffset(0, (centre - height / 2).coerceAtMost(foot - height))"
if "val foot = constraints.maxHeight - 8.dp.roundToPx()" in s:
    print("clip card foot already")
elif old not in s:
    print("clip card foot anchor MISSING"); sys.exit(1)
else:
    open(F,"w").write(s.replace(old,new,1)); print("clip card foot lifted")
