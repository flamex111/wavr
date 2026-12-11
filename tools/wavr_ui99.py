import sys
root=sys.argv[1] if len(sys.argv)>1 else "."
A=root+"/app/src/main/java/com/music/bitchord/"
ok=True

def sub(path, old, new, tag):
    global ok
    p=root+"/"+path if not path.startswith("/") else path
    s=open(p).read()
    if new.strip() and new.strip() in s:
        print(tag, "already"); return
    if old not in s:
        print(tag, "ANCHOR MISSING"); ok=False; return
    open(p,"w").write(s.replace(old,new,1)); print(tag,"ok")

# 1) community canvas: drop files claimed by too many songs, then wire it back in
sub("app/src/main/java/com/music/bitchord/data/canvas/CommunityCanvas.kt",
    '    private const val TTL_MS = 30L * 60 * 1000',
    '    private const val TTL_MS = 30L * 60 * 1000\n\n'
    '    /**\n'
    '     * wavr: a video file claimed by more songs than this is not that song\'s\n'
    '     * artwork. The index reuses a handful of loops across unrelated tracks —\n'
    '     * one file covered eighteen songs, Starboy among them, and played an\n'
    '     * unrelated clip. Ten keeps the hand-curated entries and drops the reused\n'
    '     * filler.\n'
    '     */\n'
    '    private const val MAX_SONGS_PER_FILE = 10',
    "cc.const")

sub("app/src/main/java/com/music/bitchord/data/canvas/CommunityCanvas.kt",
    '        if (parsed.isNotEmpty()) {\n'
    '            Log.d(TAG, "manifest holds ${parsed.size} entries")\n'
    '            entries = parsed\n'
    '        }',
    '        // wavr: see [MAX_SONGS_PER_FILE]. Counted across the whole manifest\n'
    '        // before anything is filtered, so the decision is per file and does not\n'
    '        // depend on which entry is looked at first.\n'
    '        val perFile = parsed.groupingBy { it.url }.eachCount()\n'
    '        val kept = parsed.filter { (perFile[it.url] ?: 0) <= MAX_SONGS_PER_FILE }\n'
    '        if (kept.isNotEmpty()) {\n'
    '            Log.d(TAG, "manifest holds ${kept.size} of ${parsed.size} entries")\n'
    '            entries = kept\n'
    '        }',
    "cc.filter")

# 2) wire the community source back in (four call sites)
for i in range(1):
    p="app/src/main/java/com/music/bitchord/data/canvas/CanvasRepository.kt"
    s=open(root+"/"+p).read()
    import re
    block=re.compile(r'(\n\s*// wavr: community index unwired[^\n]*\n(?:\s*//[^\n]*\n)*\s*)// \{ CommunityCanvas\.search\(title, artist, album\) \},')
    s2,n=block.subn(lambda m: m.group(1)+'{ CommunityCanvas.search(title, artist, album) },', s)
    s3,m=re.subn(r'(\n\s*// wavr: community index unwired[^\n]*\n(?:\s*//[^\n]*\n)*\s*)// \{ CommunityCanvas\.searchAlbum\(name, credit\) \},',
                 lambda m: m.group(1)+'{ CommunityCanvas.searchAlbum(name, credit) },', s2)
    if "// { CommunityCanvas.search" in s3:
        print("cr.unwire ANCHOR MISSING"); ok=False
    else:
        open(root+"/"+p,"w").write(s3); print("cr.wire ok", n, m)

# 3) NPE logging: the warm path
sub("app/src/main/java/com/music/bitchord/ui/MainViewModel.kt",
    'com.music.bitchord.data.TrackLog.d("BitChord", "warm: video twin failed after " + (System.currentTimeMillis() - t0) + "ms: " + (e.message ?: e.javaClass.simpleName), about = song.videoId)',
    'com.music.bitchord.data.TrackLog.d("BitChord", "warm: video twin failed after " + (System.currentTimeMillis() - t0) + "ms: " + e.javaClass.simpleName + " / " + (e.message ?: "no message") + " @ " + e.stackTrace.take(3).joinToString(" < ") { it.toString() }, about = song.videoId)',
    "warm.stack")

# 4) NPE logging: the switch path keeps the throwable
sub("app/src/main/java/com/music/bitchord/MainActivity.kt",
    'val video = runCatching { YtMusicRepository.resolveVideo(song) }.getOrNull()',
    'val wavrVideoResult = runCatching { YtMusicRepository.resolveVideo(song) }\n'
    '            wavrVideoResult.exceptionOrNull()?.let { e ->\n'
    '                TrackLog.w("Player", "video switch: resolveVideo threw " + e.javaClass.simpleName + " / " + (e.message ?: "no message") + " @ " + e.stackTrace.take(3).joinToString(" < ") { it.toString() }, song.videoId)\n'
    '            }\n'
    '            val video = wavrVideoResult.getOrNull()',
    "switch.stack")

# 5) back: one tap restarts, a second tap inside the window goes back a track
sub("app/src/main/java/com/music/bitchord/playback/PlaybackService.kt",
    '        /** Back, on a receiver: restart past the first seconds, else the previous track. */\n'
    '        private fun castPrevious() {\n'
    '            if (cast.positionMs > wrappedPlayer.maxSeekToPreviousPosition || !wrappedPlayer.hasPreviousMediaItem()) {\n'
    '                cast.seekTo(0L)\n'
    '            } else {\n'
    '                wrappedPlayer.seekToPreviousMediaItem()\n'
    '            }\n'
    '        }',
    '        /** Back, on a receiver: restart the song, a second tap goes back a track. */\n'
    '        private var wavrCastBackArmedAt = 0L\n\n'
    '        private fun castPrevious() {\n'
    '            val now = android.os.SystemClock.elapsedRealtime()\n'
    '            if (cast.positionMs > 0L) {\n'
    '                wavrCastBackArmedAt = now\n'
    '                cast.seekTo(0L)\n'
    '                return\n'
    '            }\n'
    '            if (now - wavrCastBackArmedAt in 1..WAVR_BACK_WINDOW_MS) {\n'
    '                wavrCastBackArmedAt = 0L\n'
    '                if (wrappedPlayer.hasPreviousMediaItem()) wrappedPlayer.seekToPreviousMediaItem() else cast.seekTo(0L)\n'
    '                return\n'
    '            }\n'
    '            cast.seekTo(0L)\n'
    '        }',
    "cast.back")

sub("app/src/main/java/com/music/bitchord/playback/PlaybackService.kt",
    '        override fun seekToPrevious() {\n'
    '            if (locked()) return\n'
    '            onAutoMixInterruptingIntent()\n'
    '            if (cast.active) {\n'
    '                castPrevious()\n'
    '                return\n'
    '            }\n'
    '            super.seekToPrevious()\n'
    '        }',
    '        /** wavr: set by the last restart, so a second tap inside the window goes back a track. */\n'
    '        private var wavrBackArmedAt = 0L\n\n'
    '        override fun seekToPrevious() {\n'
    '            if (locked()) return\n'
    '            onAutoMixInterruptingIntent()\n'
    '            if (cast.active) {\n'
    '                castPrevious()\n'
    '                return\n'
    '            }\n'
    '            // wavr: a tap restarts the song he is on; the stock three-second rule\n'
    '            // jumped a track on an immediate tap, which is not what he expects.\n'
    '            // A second tap inside the window still goes back a track, so the\n'
    '            // previous track is one tap further, not gone.\n'
    '            val now = android.os.SystemClock.elapsedRealtime()\n'
    '            if (currentPosition > 0L) {\n'
    '                wavrBackArmedAt = now\n'
    '                seekTo(0L)\n'
    '                return\n'
    '            }\n'
    '            if (now - wavrBackArmedAt in 1..WAVR_BACK_WINDOW_MS) {\n'
    '                wavrBackArmedAt = 0L\n'
    '                super.seekToPrevious()\n'
    '                return\n'
    '            }\n'
    '            seekTo(0L)\n'
    '        }',
    "seek.back")

if ok:
    p=root+"/app/src/main/java/com/music/bitchord/playback/PlaybackService.kt"
    s=open(p).read()
    if "WAVR_BACK_WINDOW_MS = 3000L" not in s:
        open(p,"a").write("\n\n/** wavr: how long a restart counts as the first half of a double tap on back. */\nprivate const val WAVR_BACK_WINDOW_MS = 3000L\n")
        print("window const ok")
print("ALL OK" if ok else "FAILURES")
