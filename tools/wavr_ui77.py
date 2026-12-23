import re, sys, os
root = sys.argv[1] if len(sys.argv) > 1 else "."
A = root + "/app/src/main/java/com/music/wavr/"
# Android IPC publishes directly to the Discord app. The legacy gateway
# cover-prefetch code relies on the retired KizzyRPC superclass.
with open(A + "data/discord/DiscordRPC.kt") as source:
    if "DiscordIpcPresence.publish(" in source.read():
        print("ui77: skipping legacy Discord gateway patch for local IPC")
        sys.exit(0)
n = 0
# 1. KizzyRPC: resolve (and cache) a cover ahead of time
K = root + "/shared/src/jvmSharedMain/kotlin/com/my/kizzy/rpc/KizzyRPC.kt"
s = open(K).read()
if "prefetchImage" not in s:
    a = "    suspend fun setActivity("
    add = '''    /** wavr: resolves a cover onto Discord's CDN ahead of time so the next presence needs no round trip. */
    suspend fun prefetchImage(applicationId: String, image: RpcImage) {
        runCatching {
            image.resolveImage { url ->
                fetchExternalAsset(
                    client = discordApiClient,
                    applicationId = applicationId,
                    token = token,
                    imageUrl = url,
                    userAgent = userAgent,
                    superPropertiesBase64 = superPropertiesBase64,
                )
            }
        }
    }

'''
    if a in s:
        s = s.replace(a, add + a, 1); open(K, "w").write(s); n += 1
    else:
        print("ui77 kizzy anchor MISS")
# 2. DiscordRPC: prefetch helper, wavr button text and link (activity name stays the app name)
D = A + "data/discord/DiscordRPC.kt"
s = open(D).read()
if "prefetchArt" not in s:
    s = s.replace("https://github.com/kushagrasinghx/Wavr", "https://github.com/flamex111/wavr").replace('"Visit Wavr"', '"Visit wavr"')
    a = "    /**\n     * The name Discord puts after"
    add = '''    /** wavr: mirrors the next track's cover to Discord ahead of time. */
    suspend fun prefetchArt(song: Song) {
        val art = song.artworkAt(ART_PX)
            ?.let { youTubeThumbnailFallback(it) ?: it }
            ?.takeIf { it.startsWith("http") }
            ?.let(RpcImage::ExternalImage) ?: return
        prefetchImage(DiscordApplication.ID, art)
    }

'''
    if a in s:
        s = s.replace(a, add + a, 1); n += 1
    else:
        print("ui77 discord anchor MISS")
    open(D, "w").write(s)
# 3. PlaybackService: prefetch the next track's cover when a presence is pushed
P = A + "playback/PlaybackService.kt"
s = open(P).read()
a = "        discordPresenceUp = true\n        discordUpdateJob = scope.launch(Dispatchers.IO) {\n            rpc.updateSong("
if "rpc.prefetchArt" not in s and a in s:
    b = '''        discordPresenceUp = true
        runCatching {
            val nx = exoPlayer.nextMediaItemIndex
            if (nx != androidx.media3.common.C.INDEX_UNSET) {
                val ns = exoPlayer.getMediaItemAt(nx).toSong()
                scope.launch(Dispatchers.IO) { runCatching { rpc.prefetchArt(ns) } }
            }
        }
        discordUpdateJob = scope.launch(Dispatchers.IO) {
            rpc.updateSong('''
    s = s.replace(a, b, 1); open(P, "w").write(s); n += 1
elif "rpc.prefetchArt" not in s:
    print("ui77 service anchor MISS")

# 4. fire at track change, and don't tear the presence down for a buffering gap
s = open(P).read()
old1 = "            if (isPlaying) {\n                pushDiscordPresence(exoPlayer)\n                startLyricsTicker()\n            } else {\n                clearDiscordPresence()"
new1 = "            if (isPlaying) {\n                pushDiscordPresence(exoPlayer)\n                startLyricsTicker()\n            } else {\n                if (!exoPlayer.playWhenReady || exoPlayer.playbackState == Player.STATE_ENDED || exoPlayer.playbackState == Player.STATE_IDLE) clearDiscordPresence()"
if old1 in s:
    s = s.replace(old1, new1, 1); n += 1
else:
    print("ui77 pause anchor MISS")
old2 = "        // in between is Discord's own arithmetic.\n        if (exoPlayer.isPlaying) pushDiscordPresence(exoPlayer)"
new2 = "        // in between is Discord's own arithmetic.\n        if (exoPlayer.isPlaying || exoPlayer.playWhenReady) pushDiscordPresence(exoPlayer)"
if old2 in s:
    s = s.replace(old2, new2, 1); n += 1
else:
    print("ui77 transition anchor MISS")
open(P, "w").write(s)
d = open(D).read()
o3 = "endTime = currentTime + adjustedRemainingDuration,"
if o3 in d:
    d = d.replace(o3, "endTime = if (durationMillis > 0) currentTime + adjustedRemainingDuration else null,", 1)
    open(D, "w").write(d); n += 1

# 5. DM list / friends card status line: show the song title (details) like Spotify does
d = open(D).read()
o4 = "statusDisplayType = if (useDetails) StatusDisplayType.DETAILS else StatusDisplayType.STATE,"
if o4 in d:
    d = d.replace(o4, "statusDisplayType = StatusDisplayType.DETAILS,", 1)
    open(D, "w").write(d); n += 1
else:
    print("ui77 statusDisplay anchor MISS")
print("ui77 edits", n)
