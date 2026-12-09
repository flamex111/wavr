wavr lossless + hi-res port (from Laya v1.9.7)
============================================

DROP-IN LOCATION
----------------
Copy every file under /shared/ into your wavr repo at:
  shared/src/commonMain/kotlin/com/music/bitchord/

Files land at:
  shared/src/commonMain/kotlin/com/music/bitchord/data/sources/MusicSource.kt
  shared/src/commonMain/kotlin/com/music/bitchord/data/sources/StreamFormat.kt
  shared/src/commonMain/kotlin/com/music/bitchord/data/sources/SourceKind.kt
  shared/src/commonMain/kotlin/com/music/bitchord/data/sources/SourceRegistry.kt
  shared/src/commonMain/kotlin/com/music/bitchord/data/sources/SourceResolver.kt
  shared/src/commonMain/kotlin/com/music/bitchord/data/sources/lossless/LosslessProviders.kt
  shared/src/commonMain/kotlin/com/music/bitchord/data/sources/lossless/ZarzSession.kt
  shared/src/commonMain/kotlin/com/music/bitchord/data/sources/lossless/LosslessSource.kt
  shared/src/commonMain/kotlin/com/music/bitchord/data/sources/lossless/DashToHls.kt
  shared/src/commonMain/kotlin/com/music/bitchord/data/sources/lossless/LosslessReminders.kt
  shared/src/commonMain/kotlin/com/music/bitchord/data/sources/platform/NetHttp.kt          (expect)
  shared/src/commonMain/kotlin/com/music/bitchord/data/sources/platform/Blocking.kt       (expect)
  shared/src/commonMain/kotlin/com/music/bitchord/data/sources/platform/ConcurrentMap.kt  (expect)
  shared/src/commonMain/kotlin/com/music/bitchord/data/sources/platform/LogSeams.kt       (expect)
  shared/src/commonMain/kotlin/com/music/bitchord/data/sources/platform/Text.kt           (expect)
  shared/src/commonMain/kotlin/com/music/bitchord/data/sources/platform/Time.kt           (expect)

JVM actuals (copy into shared/src/jvmMain/kotlin/com/music/bitchord/platform/):
  NetHttpJvm.kt, PlatformJvm.kt

BUILD
-----
1. shared/build.gradle.kts — add the ktor + serialization deps (see shared/build.gradle.kts in this pack).
2. gradle.properties — add LOSSLESS_USER_AGENT=wavr/1.0 (see gradle.properties in this pack).
3. Wire LosslessStore.read/write + manifestFile in app/src/androidMain and desktopApp (EncryptedSharedPreferences on Android, local files on desktop).
4. Add Tidal/Qobuz rows to the Sources screen; call LosslessSource.toggled() on the verify switch and LosslessSource.watchExpiry() at startup.
5. Add a quality ceiling (Lossless / Capped / Best) to player settings; feed it into StreamRequest.
6. Song already carries sourceQuality / sourceHiRes — those feed the resolver's tier ranking.

ANDROID APK
-----------
./gradlew assembleProdRelease
-> app/build/outputs/apk/prod/release/wavr-prod-release.apk

WINDOWS DESKTOP (PC)
--------------------
./gradlew :desktopApp:packageMsi   (or :desktopApp:packageExe)
-> desktopApp/build/compose/binaries/

NOTES
-----
- Tidal/Qobuz stream through the Zarz broker (api.zarz.moe) — same as Laya v1.9.7, ported from SpotiFLAC/Mornye (LGPL-3.0).
- First time a lossless source is turned on, the app shows a one-time captcha verification page; after that it renews by itself every hour.
- Direct Source Stream: a YouTube-queued track asks Tidal/Qobuz first, plays lossless from the first note, falls back to YouTube after 15 s.
- No GitHub login needed — just paste the files in and build.
