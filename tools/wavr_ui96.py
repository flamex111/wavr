# wavr 1.0.23: when InnerTubeX cannot give a picture, ask NewPipe's own client set for a progressive MP4 video-only stream.
import os, sys
root = sys.argv[1] if len(sys.argv) > 1 else "."
def edit(rel, a, b, tag):
    p = os.path.join(root, rel)
    s = open(p).read()
    if s.count(a) != 1:
        print("ui96 MISS", tag, s.count(a)); return
    open(p, "w").write(s.replace(a, b)); print("ui96 edit", tag)

SR = "shared/src/jvmSharedMain/kotlin/com/music/bitchord/data/innertube/StreamResolver.kt"
edit(SR,
"    private suspend fun extractStream(\n",
'''    /**
     * A picture from NewPipe's own client set, for when InnerTubeX's clients all refuse:
     * the best progressive MP4 video-only stream at or under [maxHeight], or null.
     */
    suspend fun newPipeVideo(videoId: String, maxHeight: Int): InnerTubeXResolver.VideoStream? =
        extractionGate.withLock {
            withContext(Dispatchers.IO) {
                init
                val extractor = ServiceList.YouTube.getStreamExtractor(
                    "https://www.youtube.com/watch?v=$videoId",
                )
                extractor.fetchPage()
                val all = extractor.videoOnlyStreams.filter {
                    !it.content.isNullOrBlank() &&
                        it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP &&
                        it.format?.mimeType == "video/mp4" &&
                        it.height > 0
                }
                val pick = all.filter { it.height <= maxHeight }.maxByOrNull { it.height }
                    ?: all.minByOrNull { it.height }
                if (pick == null) {
                    TrackLog.d(TAG, "NewPipe has no progressive mp4 picture", about = videoId)
                    null
                } else {
                    TrackLog.d(TAG, "NewPipe picture ${pick.width}x${pick.height}", about = videoId)
                    InnerTubeXResolver.VideoStream(
                        videoId = videoId,
                        url = pick.content,
                        width = pick.width,
                        height = pick.height,
                        mimeType = "video/mp4",
                        headers = emptyMap(),
                        heights = all.map { it.height }.distinct().sortedDescending(),
                        profileId = "newpipe",
                    )
                }
            }
        }

    private suspend fun extractStream(
''', "newpipe")

MV = "app/src/main/java/com/music/bitchord/ui/player/MusicVideoPlayer.kt"
edit(MV,
"    private suspend fun resolve(videoId: String, cap: Int): InnerTubeXResolver.VideoStream? {\n",
'''    private suspend fun resolve(videoId: String, cap: Int): InnerTubeXResolver.VideoStream? {
        val first = try {
            resolveViaInnerTubeX(videoId, cap)
        } catch (e: StreamResolveException) {
            newPipePicture(videoId, cap) ?: throw e
        }
        return first ?: newPipePicture(videoId, cap)
    }

    /** NewPipe's clients, tried when every InnerTubeX client has refused the picture. */
    private suspend fun newPipePicture(videoId: String, cap: Int): InnerTubeXResolver.VideoStream? {
        if (videoId in refused && "newpipe" in refused[videoId].orEmpty()) return null
        return try {
            com.music.bitchord.data.innertube.StreamResolver.newPipeVideo(videoId, cap)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            TrackLog.d(TAG, "video: NewPipe picture failed: " + (e.message ?: e.javaClass.simpleName), about = videoId)
            null
        }
    }

    private suspend fun resolveViaInnerTubeX(videoId: String, cap: Int): InnerTubeXResolver.VideoStream? {
''', "resolve")
