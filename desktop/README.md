# wavr desktop (Windows / macOS / Linux)

Desktop build of **wavr**, a GPL-3.0 fork of [BitChord](https://github.com/kushagrasinghx/BitChord) (credit: BitChord authors). The player, lyrics and Now Playing UI are the app's own Android sharedUi code running on Compose Multiplatform. Themes: Obsidian (black + champagne) and Bone (cream).

Branch: `lossless-desktop` (dispatched via `desktop-installers` workflow). Desktop module: `desktop/`, shared player UI: `sharedUi/`.

## Status: what is real vs untested

REAL (verified on Linux/Xvfb with local files, on the first handoff build):
- App launches and runs stable (60s+ clean, no exceptions).
- Home/Search/Library screens render.
- Playback: position advances, scrubber and synced lyrics track the song (mpv backend).
- Now Playing: glass styling, video mode (16:9) and audio mode.

UNTESTED:
- Installers: Windows MSI/EXE + portable zip (mpv bundled, verified in
  the packaged app), macOS DMG (Apple silicon + Intel) and Linux
  DEB/AppImage/portable tar.gz build in the same workflow
  (macOS/Linux best-effort, unsigned; SHA256SUMS.txt on every release).
- The newer Now Playing layout (lyrics hidden by default with a toggle) is not on this branch yet and not yet runtime-verified.
- Online streaming could not be verified (sandbox IP blocked); local-file playback was.

## Requirements
- Runtime: Windows bundles mpv. macOS/Linux need **mpv** installed (`brew install mpv` / your distro mpv package) until it is bundled there too.
- Build: JDK 17.

## Build and run
```
./gradlew :desktop:run
./gradlew :desktop:packageDmg   # on a Mac
./gradlew :desktop:packageMsi   # on Windows
./gradlew :desktop:packageDeb   # on Linux
```

## Fonts
SF Pro Display OTFs are bundled under `desktop/src/main/resources/fonts/` per the project owner's decision. Without them the theme falls back to the system sans. Newsreader (OFL) is bundled.

## Screenshots
See `captures/` (Linux/Xvfb captures from the first handoff build, local files).

## Credit

Desktop build by Krishna Vijay.
