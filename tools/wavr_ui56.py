import re,sys
root=sys.argv[1] if len(sys.argv)>1 else "."
A=root+"/app/src/main/java/com/music/bitchord/"
# 1) publish whether the current track has a clip
P=root+"/sharedUi/src/jvmSharedMain/kotlin/com/music/bitchord/ui/player/PlayerState.kt"
s=open(P).read()
if "WavrCanvasStatus" in s:
    print("status already")
else:
    r="    return canvas?.takeIf { canvasAllowedNow && (!disableSpotifyCanvas || it.source != CanvasSource.SPOTIFY) }\n}\n"
    print("return anchor",r in s)
    s=s.replace(r,'''    val shown = canvas?.takeIf { canvasAllowedNow && (!disableSpotifyCanvas || it.source != CanvasSource.SPOTIFY) }
    val hasClipNow = shown != null
    // Only ever raise the flag here, keyed to this song: the clip on
    // screen can also arrive through the AutoMix pair (promoted incoming
    // clip) while this session lookup came back empty, and clearing the
    // flag from here made the menu say "No animated clip found" over a
    // clip that was playing. A new song clears it below.
    LaunchedEffect(hasClipNow, song.videoId) {
        if (hasClipNow) {
            WavrCanvasStatus.clipSongId.value = song.videoId
            WavrCanvasStatus.hasClip.value = true
        } else if (WavrCanvasStatus.clipSongId.value != song.videoId) {
            WavrCanvasStatus.hasClip.value = false
        }
    }
    return shown
}

/** wavr: whether the track on the player has an animated clip right now, for the player's menu. */
object WavrCanvasStatus {
    val hasClip = kotlinx.coroutines.flow.MutableStateFlow(false)
    val searching = kotlinx.coroutines.flow.MutableStateFlow(false)
    val clipSongId = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
}
''',1)
    q="        canvas = PlayerPlatform.host.canvasFor(song) ?: canvas\n"
    print("lookup anchor",q in s)
    s=s.replace(q,"        WavrCanvasStatus.searching.value = true\n        try {\n            canvas = PlayerPlatform.host.canvasFor(song) ?: canvas\n        } finally {\n            WavrCanvasStatus.searching.value = false\n        }\n",1)
    open(P,"w").write(s); print("status patched")
    # The clip actually on screen may come from the AutoMix pair rather
    # than the session lookup above; publish that too, or the menu denies
    # a clip the listener can see.
    NP=root+"/sharedUi/src/jvmSharedMain/kotlin/com/music/bitchord/ui/player/NowPlayingScreen.kt"
    n=open(NP).read()
    if "WavrCanvasStatus" in n:
        print("nowplaying already")
    else:
        a="    val staticCanvasMix = pair?.started == true && !pair.liveOutgoing\n"
        print("nowplaying anchor",a in n)
        n=n.replace(a,"    LaunchedEffect(canvas?.url, song.videoId) {\n        if (canvas != null) {\n            WavrCanvasStatus.clipSongId.value = song.videoId\n            WavrCanvasStatus.hasClip.value = true\n        }\n    }\n"+a,1)
        open(NP,"w").write(n); print("nowplaying patched")
# 2) menu label
F=A+"ui/components/SongActionsMenu.kt"
m=open(F).read()
if "animatedCoverAvailable" in m:
    print("menu already")
else:
    a="    animatedCoverOn: Boolean = true,\n"
    print("param anchor",a in m)
    m=m.replace(a,a+"    animatedCoverAvailable: Boolean = true,\n    animatedCoverSearching: Boolean = false,\n",1)
    l='label = if (animatedCoverOn) "Show album art" else "Show animated clip",'
    print("label anchor",l in m)
    m=m.replace(l,'label = if (!animatedCoverOn) "Show animated clip" else if (animatedCoverAvailable) "Show album art" else if (animatedCoverSearching) "Looking for an animated clip..." else "No animated clip found for this song",',1)
    open(F,"w").write(m); print("menu patched")
# 3) call site
M=A+"MainActivity.kt"
k=open(M).read()
if "animatedCoverAvailable" in k:
    print("main already")
else:
    c="                animatedCoverOn = AppSettings.animatedCanvas.collectAsStateWithLifecycle().value,\n"
    print("call anchor",c in k)
    k=k.replace(c,c+"                animatedCoverAvailable = com.music.bitchord.ui.player.WavrCanvasStatus.hasClip.collectAsStateWithLifecycle().value,\n                animatedCoverSearching = com.music.bitchord.ui.player.WavrCanvasStatus.searching.collectAsStateWithLifecycle().value,\n",1)
    open(M,"w").write(k); print("main patched")
