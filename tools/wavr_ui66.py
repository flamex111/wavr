import sys,glob
root=sys.argv[1] if len(sys.argv)>1 else "."
n=0
for F in glob.glob(root+"/app/src/**/data/canvas/CanvasRepository.kt", recursive=True):
    s=open(F).read()
    a="    suspend fun canvasFor(song: Song): CanvasArtwork? {\n"
    b="""    suspend fun canvasFor(song: Song): CanvasArtwork? {
        // wavr: a clip found before the album was known is re-checked against the
        // album the track now has, so a wrong-release clip never shows.
        val found = canvasForUnchecked(song) ?: return null
        return found.takeIf { it.matches(song.title.cleaned(), song.artist.cleaned(), song.albumName) }
    }

    private suspend fun canvasForUnchecked(song: Song): CanvasArtwork? {
"""
    c="        return synchronized(cache) { cache[key]?.artwork }\n"
    d="        return synchronized(cache) { cache[key]?.artwork }\n            ?.takeIf { it.matches(song.title.cleaned(), song.artist.cleaned(), song.albumName) }\n"
    if a not in s or c not in s: print("pattern missing",F); continue
    s=s.replace(a,b,1).replace(c,d,1); open(F,"w").write(s); n+=1; print("ui66 ok",F)
print("files",n)
