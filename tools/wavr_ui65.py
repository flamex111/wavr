import sys,glob
root=sys.argv[1] if len(sys.argv)>1 else "."
n=0
for F in glob.glob(root+"/sharedUi/src/**/ui/player/PlayerState.kt", recursive=True):
    s=open(F).read()
    a="    val artUrl = remoteArt?.artworkAt(ART_PX)\n"
    b="""    // wavr: the big YouTube rendition (maxresdefault) answers 404 for many videos, and
    // retrying the same URL never helps. After one failure fall back to the rendition
    // every video has, which is what the list rows already show.
    var useOriginalArt by remember(remoteArt) { mutableStateOf(false) }
    val originalArt = remoteArt?.let { if (it.contains("ytimg.com") || it.contains("img.youtube.com")) it.artworkAt(100) else it }
    val artUrl = if (useOriginalArt) originalArt else remoteArt?.artworkAt(ART_PX)
"""
    c="        if (artUrl == null || !art.failed || art.attempt >= ART_RETRIES) return@LaunchedEffect\n"
    d="""        if (artUrl != null && art.failed && !useOriginalArt && originalArt != null && originalArt != artUrl) {
            useOriginalArt = true
            return@LaunchedEffect
        }
        if (artUrl == null || !art.failed || art.attempt >= ART_RETRIES) return@LaunchedEffect
"""
    if a not in s or c not in s: print("pattern missing",F); continue
    s=s.replace(a,b,1).replace(c,d,1)
    if "import androidx.compose.runtime.getValue" not in s or "import androidx.compose.runtime.setValue" not in s: print("WARN imports",F)
    open(F,"w").write(s); n+=1; print("ui65 ok",F)
print("files",n)
