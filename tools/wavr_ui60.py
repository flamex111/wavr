import sys
root=sys.argv[1] if len(sys.argv)>1 else "."
F=root+"/app/src/main/java/com/music/wavr/MainActivity.kt"
s=open(F).read()
a="onSongClick = ::playDetailSongs,"
n=s.count(a)
print("playDetailSongs taps",n)
if n:
    s=s.replace(a,"onSongClick = { wavrSongs, wavrIndex ->\n                                    // wavr: tapping a track plays the list in its own order; shuffle only applies when asked for.\n                                    QueueShuffle.disableForNextQueue()\n                                    playDetailSongs(wavrSongs, wavrIndex)\n                                },")
    if "import com.music.wavr.playback.QueueShuffle\n" not in s:
        s=s.replace("\nimport ","\nimport com.music.wavr.playback.QueueShuffle\nimport ",1)
    open(F,"w").write(s); print("ui60 ok")
