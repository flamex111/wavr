import sys
root=sys.argv[1] if len(sys.argv)>1 else "."
F=root+"/shared/src/jvmSharedMain/kotlin/com/music/bitchord/data/YtMusicRepository.kt"
s=open(F).read()
ok=True

old_pair = '''        officialVersion(song, wantAudio = false)?.let { video ->
            videoVersionCache[song.videoId] = video
            return video
        }
        val target = TrackMatcher.targetOf(song)
        for (query in TrackMatcher.queries(target)) {
            val candidates = search(query, SearchFilter.VIDEOS)
                .getOrNull()
                ?.filterIsInstance<SearchResult.Track>()
                ?.map { it.song }
                .orEmpty()
            TrackMatcher.best(candidates, target)?.let { match ->
                Log.d(TAG, "video switch: '${song.title}' -> '${match.title}' ($query)")
                videoVersionCache[song.videoId] = match
                return match
            }
        }'''

new_pair = '''        // wavr: YouTube's own pairing is a shortcut, not the answer. When it throws
        // — it can, deep inside the parser — the search below still has a chance,
        // so the throw is logged and swallowed instead of ending the resolve. That
        // is what made every video switch report "no distinct video".
        val wavrPair = runCatching { officialVersion(song, wantAudio = false) }
        wavrPair.exceptionOrNull()?.let { e ->
            Log.w(TAG, "version pair threw " + e.javaClass.simpleName + " / " + (e.message ?: "no message") + " @ " + e.stackTrace.take(3).joinToString(" < ") { it.toString() })
        }
        wavrPair.getOrNull()?.let { video ->
            videoVersionCache[song.videoId] = video
            return video
        }
        val target = TrackMatcher.targetOf(song)
        for (query in TrackMatcher.queries(target)) {
            val candidates = runCatching {
                search(query, SearchFilter.VIDEOS)
                    .getOrNull()
                    ?.filterIsInstance<SearchResult.Track>()
                    ?.map { it.song }
                    .orEmpty()
            }.onFailure { e ->
                Log.w(TAG, "video switch search threw " + e.javaClass.simpleName + " / " + (e.message ?: "no message") + " @ " + e.stackTrace.take(3).joinToString(" < ") { it.toString() })
            }.getOrDefault(emptyList())
            // wavr: an "Official Audio" upload is a still over the song, not a
            // picture; and a re-upload only stands in when it credits the track's
            // own artist. The official music video wins when there is one.
            val official = candidates.filter { it.wavrIsOfficialVideo() }
            val uploads = candidates.filter {
                !it.wavrIsOfficialVideo() && !it.wavrIsStillPicture() &&
                    TrackMatcher.sharesArtist(song.artist, it.artist)
            }
            (TrackMatcher.best(official, target) ?: TrackMatcher.best(uploads, target))?.let { match ->
                Log.d(TAG, "video switch: '${song.title}' -> '${match.title}' ($query)")
                videoVersionCache[song.videoId] = match
                return match
            }
        }'''

if new_pair.split("\n")[0].strip() in s:
    print("resolve already")
elif old_pair in s:
    s=s.replace(old_pair,new_pair,1); print("resolve ok")
else:
    print("resolve ANCHOR MISSING"); ok=False

anchor = '''    /**
     * The other version of [song] as YouTube Music pairs it'''
helpers = '''    /** An upload whose title says it is audio over a still picture. */
    internal fun Song.wavrIsStillPicture(): Boolean =
        WAVR_STILL_PICTURE.containsMatchIn(title) && !WAVR_SAYS_VIDEO.containsMatchIn(title)

    /** An upload whose title says it is the official music video. */
    internal fun Song.wavrIsOfficialVideo(): Boolean =
        WAVR_SAYS_VIDEO.containsMatchIn(title) && !WAVR_STILL_PICTURE.containsMatchIn(title)

''' + anchor
if "fun Song.wavrIsStillPicture" in s:
    print("helpers already")
elif anchor in s:
    s=s.replace(anchor, helpers, 1); print("helpers ok")
else:
    print("helpers ANCHOR MISSING"); ok=False

if ok:
    if "WAVR_SAYS_VIDEO" not in s.split("internal fun Song.wavrIsStillPicture")[0]:
        tail = '''

/** wavr: titles that promise a still picture over the audio, and titles that promise a video. */
private val WAVR_STILL_PICTURE = Regex("(?i)\\\\b(official\\\\s+audio|audio\\\\s+only|lyric\\\\s+video|visuali[sz]er|audio)\\\\b")
private val WAVR_SAYS_VIDEO = Regex("(?i)\\\\b(official\\\\s+(music\\\\s+)?video|video)\\\\b")
'''
        s = s.rstrip("\n") + tail + "\n"
        print("regexes ok")
    open(F,"w").write(s)
print("ALL OK" if ok else "FAILURES")
