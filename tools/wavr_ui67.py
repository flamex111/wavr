import sys,glob
root=sys.argv[1] if len(sys.argv)>1 else "."
n=0
for F in glob.glob(root+"/app/src/**/playback/PlayerConnection.kt", recursive=True):
    s=open(F).read()
    a=".setArtworkUri(artworkAt(NOTIFICATION_ART_PX)?.let { youTubeThumbnailFallback(it) ?: it }?.toUri())"
    b=""".setArtworkUri(
                (artworkAt(NOTIFICATION_ART_PX)?.let { youTubeThumbnailFallback(it) ?: it }
                    ?: videoId.takeIf { it.length == 11 && !it.contains(':') && !it.contains('/') }
                        ?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" })?.toUri(),
            )"""
    if a not in s: print("pattern missing",F); continue
    s=s.replace(a,b,1); open(F,"w").write(s); n+=1; print("ui67 ok",F)
print("files",n)
