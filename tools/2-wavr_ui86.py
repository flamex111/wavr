# wavr 1.0.13: InnerTubeX 0.7.0 -> 0.13.2. v0.7.0 solves YouTube's sig/n challenges with a bundled solver
# that fails on current player versions after ~87 s; 0.13.2 drops that solver and caps one extraction at 30 s.
import os, sys
root = sys.argv[1] if len(sys.argv) > 1 else "."
n = 0
for rel in ("shared/build.gradle.kts", "app/build.gradle.kts"):
    p = os.path.join(root, rel)
    if not os.path.exists(p):
        continue
    s = open(p).read()
    if "innertubex:v0.7.0" in s or "innertubex-android:v0.7.0" in s:
        s = s.replace("innertubex:v0.7.0", "innertubex:v0.13.2").replace("innertubex-android:v0.7.0", "innertubex-android:v0.13.2")
        open(p, "w").write(s); n += 1
print("ui86 edits", n)
