import sys,glob
root=sys.argv[1] if len(sys.argv)>1 else "."
n=0
for F in glob.glob(root+"/sharedUi/src/**/ui/components/Common.kt", recursive=True):
    s=open(F).read()
    a="model = com.music.bitchord.ui.player.rememberRemoteArtworkUrl(song)?.artworkAt(ROW_ART_PX),"
    if a not in s: print("pattern missing",F); continue
    b='''model = com.music.bitchord.ui.player.rememberRemoteArtworkUrl(song)?.artworkAt(ROW_ART_PX)
                        ?: song.videoId.takeIf { it.length == 11 && !it.contains(':') && !it.contains('/') }
                            ?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" },'''
    s=s.replace(a,b,1); open(F,"w").write(s); n+=1; print("ui63 ok",F)
print("files",n)
