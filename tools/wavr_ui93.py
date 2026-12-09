# wavr 1.0.20: log the loudness figure YouTube gave for each resolved stream, and which client gave it.
import os, sys
root = sys.argv[1] if len(sys.argv) > 1 else "."
p = os.path.join(root, "shared/src/jvmSharedMain/kotlin/com/music/bitchord/data/innertube/StreamResolver.kt")
s = open(p).read()
a = 'TrackLog.d(TAG, "resolved $videoId via InnerTubeX ${found.profileId} @ ${found.kbps}kbps")'
if s.count(a) == 1:
    open(p, "w").write(s.replace(a, 'TrackLog.d(TAG, "resolved $videoId via InnerTubeX ${found.profileId} @ ${found.kbps}kbps, loudnessDb=${found.loudnessDb}")'))
    print("ui93 edits 1")
else:
    print("ui93 MISS")
