// Top-level build file where you can add configuration options common to all sub-projects/modules.
buildscript {
    repositories {
        google()
    }
    dependencies {
        /*
         * Overrides the D8/R8 that AGP 8.10.1 bundles (8.10.9). Gradle's conflict
         * resolution picks the higher version, so this is the whole mechanism.
         *
         * 8.10.x miscompiles `NowPlayingScreen`, which is large enough — 36
         * parameters, ~5,500 dex instructions, registers past v287 — to hit a
         * register-allocation bug in debug-mode dexing. Resolving phis at one of
         * the join points emits `const/16 v29, #int 48` over the register already
         * holding the `MeshPalette` from `rememberArtworkColors`, and the
         * `MeshGradientBackground` call downstream then reads it back as a
         * reference:
         *
         *   [0x116d] copy-reference v16<-v29 type=PositiveByteConstant
         *
         * ART's verifier rejects the whole class for that, so the dev build died
         * with a VerifyError the moment the player composed. The JVM bytecode
         * kotlinc produces is valid — the fault is entirely in the dex lowering,
         * and it is fixed as of 8.11.32. 8.13.x is the newest 8.x line, and also
         * the first to read Kotlin 2.3 @Metadata: 8.10.9 caps out at 2.2.0 and
         * warns "malformed kotlin.Metadata" on every class this project compiles.
         *
         * Only debug dexing is affected — release-mode allocation keeps the
         * palette in place, which is why prod builds were fine and only dev
         * crashed. Removable once AGP itself bundles something past 8.11.32.
         */
        classpath("com.android.tools:r8:8.13.23")
    }
}
/*
 * The version of the phone app and of the watch app that ships inside it, in
 * one place. The watch has to move with the phone: it is installed and updated
 * from the phone's own APK (see app/build.gradle.kts), and Android refuses an
 * update whose versionCode is lower than the one installed.
 *
 * No "v" in the name — the in-app updater reads it as a number; the "v" is the
 * release tag's alone.
 */
/*
 * In CI the code is 1000 + the workflow run number, matching the
 * "wavr-build: <code>" marker the release job writes into the release
 * notes — the in-app updater (tools/wavr_ui53.py) offers an update only
 * when that marker beats the running build's VERSION_CODE, so the two
 * must be the same number for the build that produced the release, or
 * the app offers the version it is already running. This used to be a
 * workflow sed anchored on the literal 43; once this line moved past 43
 * the sed silently stopped matching, shipped builds kept the small
 * hand-bumped code, and every release looked newer than itself.
 * Deriving it here cannot drift. Local builds keep the hand-bumped code.
 */
extra["wavrVersionCode"] =
    System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull()?.plus(2000) ?: 77
extra["wavrVersionName"] = "1.12.10-beta2"

/*
 * Bump this by hand before cutting each sideloaded test build ("beta2",
 * "beta3", ...) and blank it out before cutting the real release. Marks the
 * versionName above as a pre-release: AppUpdateChecker.isNewer() treats any
 * "-suffix" as older than a clean release of the same number, so testers
 * still get the update prompt once the matching tag is actually published.
 *
 * Applied to release builds as well as debug ones, and that is the whole
 * point of it. A sideloaded beta is a *release* build — signed with the real
 * key, installed over the real package — so leaving the marker off it is
 * exactly the case that strands a tester: their build calls itself 1.6.1,
 * the published 1.6.1 then matches it, isNewer() says no, and no prompt ever
 * comes. Blanking this line is the one step that turns a beta into a release,
 * so it is the one place to get right.
 *
 * The watch app carries the same marker. It needs no prompt logic of its own:
 * the phone compares the watch's installed APK with the one it carries, so a
 * beta watch app shows "Update available" as soon as the phone has the release.
 */
extra["wavrBetaSuffix"] = ""

plugins {
    id("com.android.application") version "8.10.1" apply false
    id("com.android.library") version "8.10.1" apply false
    id("org.jetbrains.kotlin.android") version "2.3.20" apply false
    id("org.jetbrains.kotlin.multiplatform") version "2.3.20" apply false
    id("org.jetbrains.kotlin.jvm") version "2.3.20" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.3.20" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.3.20" apply false
    id("org.jetbrains.compose") version "1.10.3" apply false
}

/*
 * Dependency Kotlin metadata (ktor/serialization/innertubex and the
 * kotlin-stdlib 2.4.21 they pull in) is newer than the 2.3.20 compiler
 * above accepts. :app/:tv/:shared/:sharedUi each skip the metadata
 * version check in their own kotlin blocks, but :wearos did not, and
 * run #189 failed compiling against that newer metadata. Apply the
 * skip to every module's Kotlin compile tasks from here so no module
 * can drift out again; the runtime stdlib is the newer one.
 */
subprojects {
    tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
        compilerOptions.freeCompilerArgs.add("-Xskip-metadata-version-check")
    }
    // KMP common/metadata compilations are KotlinCompileCommon, not
    // KotlinCompile, so the block above never reached them.
    tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompileCommon>().configureEach {
        compilerOptions.freeCompilerArgs.add("-Xskip-metadata-version-check")
    }
}

/*
 * The graph that shipped in v1.11.56, pinned. Every one of these comes from a
 * transitive that overrides the version the modules declare (ktor resolves
 * 3.6.0 for the core modules while app/tv/shared ask for 3.5.2, innertubex
 * previously resolved 0.13.2 and is now pinned to 0.14.0 across modules, kotlinx-serialization
 * resolves 1.12.0 where they say 1.11.0), so which release actually shipped
 * depended on what the graph decided that morning. These are the exact
 * versions the green run #227 compiled and released, not the declared ones -
 * the declared ones are what is being overridden.
 */
allprojects {
    configurations.all {
        resolutionStrategy {
            force(
                "io.ktor:ktor-client-core:3.6.0",
                "io.ktor:ktor-http:3.6.0",
                "io.ktor:ktor-http-cio:3.6.0",
                "io.ktor:ktor-io:3.6.0",
                "io.ktor:ktor-utils:3.6.0",
                "io.ktor:ktor-websockets:3.6.0",
                "io.ktor:ktor-websocket-serialization:3.6.0",
                "io.ktor:ktor-serialization:3.6.0",
                "io.ktor:ktor-events:3.6.0",
                "io.ktor:ktor-sse:3.6.0",
                "io.ktor:ktor-network:3.6.0",
                "io.ktor:ktor-client-okhttp:3.5.2",
                "io.ktor:ktor-client-websockets:3.5.2",
                "io.ktor:ktor-client-content-negotiation:3.5.2",
                "io.ktor:ktor-serialization-kotlinx-json:3.5.2",
                "io.ktor:ktor-serialization-kotlinx:3.5.2",
                "org.jetbrains.kotlinx:kotlinx-serialization-json:1.12.0",
                "org.jetbrains.kotlinx:kotlinx-serialization-core:1.12.0",
                "org.jetbrains.kotlinx:kotlinx-serialization-json-io:1.12.0",
                "org.jetbrains.kotlinx:kotlinx-io-core:0.9.1",
                "org.jetbrains.kotlinx:kotlinx-io-bytestring:0.9.1",
                "com.github.MetrolistGroup.innertubex:innertubex:0.14.0",
                "com.github.MetrolistGroup.innertubex:innertubex-android:0.14.0",
                "org.jetbrains.kotlin:kotlin-stdlib:2.4.10",
            )
        }
    }
}
