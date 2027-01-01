<div align="center">

<img src="docs/assets/1-wavr-badge.png" alt="wavr logo" width="148" />

# wavr

### FEEL EVERY FREQUENCY

**Music, beyond the ordinary.**

A free, open-source music player for **Android and Android TV** — your Spotify
library with no ads, word-synced lyrics, and Lossless / Hi-Res playback inside
a rebuilt obsidian & **Liquid Glass** interface.

<p>
<a href="https://github.com/flamex111/wavr/releases/latest"><img src="https://img.shields.io/github/v/release/flamex111/wavr?style=for-the-badge&color=8fa8bc&labelColor=05070a&label=RELEASE" alt="Latest release" /></a>
<a href="https://github.com/flamex111/wavr/releases/latest"><img src="https://img.shields.io/github/downloads/flamex111/wavr/total?style=for-the-badge&label=DOWNLOADS&color=8fa8bc&labelColor=05070a&cacheSeconds=3600" alt="Total downloads" /></a>
<a href="LICENSE"><img src="https://img.shields.io/github/license/flamex111/wavr?style=for-the-badge&color=b7c4d0&labelColor=05070a&label=LICENCE" alt="GPL-3.0 licence" /></a>
<a href="https://github.com/flamex111/wavr/actions/workflows/build-wavr.yml"><img src="https://github.com/flamex111/wavr/actions/workflows/build-wavr.yml/badge.svg" alt="Build status" /></a>
<a href="https://github.com/flamex111/wavr/stargazers"><img src="https://img.shields.io/github/stars/flamex111/wavr?style=for-the-badge&color=8fa8bc&labelColor=05070a&label=STARS" alt="Stars" /></a>
<a href="https://github.com/flamex111/wavr/issues"><img src="https://img.shields.io/github/issues/flamex111/wavr?style=for-the-badge&color=b7c4d0&labelColor=05070a&label=ISSUES" alt="Open issues" /></a>
<img src="https://img.shields.io/badge/PLATFORM-ANDROID%20%7C%20TV%20%7C%20WINDOWS-8fa8bc?style=for-the-badge&labelColor=05070a" alt="Android, Android TV, and Windows" />
</p>

**[Download v1.12.10](https://github.com/flamex111/wavr/releases/latest)** &nbsp;·&nbsp; [Features](#features) &nbsp;·&nbsp; [Platforms](#platforms) &nbsp;·&nbsp; [Screenshots](#screenshots) &nbsp;·&nbsp; [Build](#build-from-source) &nbsp;·&nbsp; [FAQ](#faq) &nbsp;·&nbsp; [Discord](https://discord.gg/s6CJGHwfEP)

<br />

<img src="docs/assets/3-wavr-banner.jpg" alt="wavr v1.12.10 — Feel Every Frequency" width="100%" />

</div>

---

<a id="download"></a>

## Download

| Platform | Package | Latest Version | Notes |
| --- | --- | --- | --- |
| **Android phone (ARM64)** | [**wavr-mobile-v1.12.10-arm64.apk**](https://github.com/flamex111/wavr/releases/download/v1.12.10/wavr-mobile-v1.12.10-arm64.apk) | [**v1.12.10**](https://github.com/flamex111/wavr/releases/tag/v1.12.10) | Recommended for modern phones (~63 MB) |
| **Android phone (Universal)** | [**wavr-mobile-v1.12.10.apk**](https://github.com/flamex111/wavr/releases/download/v1.12.10/wavr-mobile-v1.12.10.apk) | [**v1.12.10**](https://github.com/flamex111/wavr/releases/tag/v1.12.10) | Android 8.0+, all ABIs (~108 MB) |
| **Android TV** | [**wavr-tv-v1.12.10.apk**](https://github.com/flamex111/wavr/releases/download/v1.12.10/wavr-tv-v1.12.10.apk) | [**v1.12.10**](https://github.com/flamex111/wavr/releases/tag/v1.12.10) | Sideload on Android TV (D-pad ready) |
| **Windows desktop** | [**wavr-1.6.0-win-x64-setup.exe**](https://github.com/flamex111/wavr-desktop/releases/download/v1.6.0/wavr-1.6.0-win-x64-setup.exe) | [**v1.6.0**](https://github.com/flamex111/wavr-desktop/releases/tag/v1.6.0) | Separate repo: [flamex111/wavr-desktop](https://github.com/flamex111/wavr-desktop) |

> **All releases & SHA-256 checksums:** [github.com/flamex111/wavr/releases/latest](https://github.com/flamex111/wavr/releases/latest) &nbsp;·&nbsp; **Website:** [flamex111.github.io/wavr](https://flamex111.github.io/wavr/)

### Quick install

- **Android:** Download `wavr-mobile-v1.12.10-arm64.apk` (or the universal APK for older 32-bit devices), open it, and allow **Install unknown apps** if prompted. Official releases are signed with the permanent CI key, so **v1.12.10 updates directly over v1.12.9** and earlier official builds.
- **In-app updates:** Toggle automatic update checks or tap **Check for updates** anytime in **Settings → About**.
- **Android TV & Windows pairing:** Use **Settings → Link TV & Windows** to pair with a 6-digit code or QR over the same Wi-Fi.
- **Android TV:** Sideload `wavr-tv-v1.12.10.apk` via USB or a file transfer app. Includes its own launcher banner, splash, and D-pad controls.
- **Windows:** Grab the latest installer (`.exe` or `.msi`) from [wavr-desktop releases](https://github.com/flamex111/wavr-desktop/releases/latest).

---

<a id="features"></a>

## Features

### Rebuilt Liquid Glass Interface
- **Unified Glass Design:** Frosted liquid-glass cards, translucent pill controls, circular floating bottom dock, glass navigation drawer, and smooth spring transitions across Home, Search, Library, Artist, Album, Settings, Account, Extensions, and Listening History.
- **New Chrome / Silver Wavr Brand:** Updated sharp silver `W` mark across adaptive & monochrome launcher icons, obsidian launch opening (SF Pro Display), Home header, drawer, Library, Account, widgets, notifications, and lyrics share cards.
- **Refined Dark & Light Themes:** Deep obsidian dark mode with album-tinted ambience alongside a crisp, high-contrast light mode (`#F6F8FC`) featuring black Wavr logos and readable metadata.
- **Multiple Player Themes:** Switch between **Legacy** (refined frosted capsule controls), **Dial** (with live audio quality badge, animated album art, and one-tap Lyrics Share), **Poster**, and **Dot Matrix**.

### Lossless / Hi-Res Audio
- Plays matching tracks in **Lossless** or **Hi-Res Lossless** via Tidal, Qobuz, Monochrome, and built-in sources (with color-coded rounded brand logo badges), automatic fallback, and honest quality labels (`Hi-Res`, `Lossless`, `HQ`).
- **Automix & Smart Radio:** DJ-style track transitions powered by bundled ONNX beat & vocal analysis models, plus seamless Spotify-powered mixes in the Radio tab.
- **Equalizer, Offline & Local Files:** Full EQ, gapless/crossfade, sleep timer, Wi-Fi-only or manual offline downloads, and local library playback.

### Fast Spotify Integration
- **Your Spotify Library:** Sign in once to bring your playlists, Liked Songs, Recently Played, Charts, New Releases, and Made For You right into wavr with zero ads.
- **Instant Typeahead Search:** Single-flight live search with updated Spotify hashes and bucketed rate-limit cooldowns so browsing stays fast and reliable.
- **Artist & Album Polish:** Spotify-powered **Featured on** shelves with full covers, artist **Popular** list (5 shown with inline **See more** up to 10), multi-artist Liked-style fan heroes rendered from frame 0, and hardened track/album parsers.

### Lyrics, Video & Social
- **Word-Synced Lyrics:** Smoothly scrolling word-by-word lyrics with translation, romanization, source switcher, and styled **Lyrics Share** cards stamped with the new silver Wavr mark.
- **Official Video & Animated Art:** Convert-to-video switches strictly to official music videos (or official lyric videos) at the exact playback position; animated album art loops across album pages and players (including the Dial player).
- **Link TV & Windows, Discord, Last.fm & Backup:** Pair Android TV and Windows desktop with a 6-digit code or QR over local Wi-Fi, Rich Presence (Spotify or wavr card), Last.fm scrobbling, Chromecast, home-screen widgets (5 resizable styles), Listening History & Wrapped stories, and backup export/import (including Google Drive file backup).

---

<a id="whats-new"></a>

## What's new in v1.12.10

- **New Liquid Glass UI** across every major screen, sheet, drawer, and the floating circular dock.
- **Updated Wavr Logos everywhere** — launcher icons (adaptive & monochrome), opening animation, Home, drawer, Library, Account, widgets, notifications, and lyrics share cards.
- **Single-logo SF Pro opening & login flow** with zero double-logo or Home-screen flash before login.
- **High-contrast Light Theme** with black Wavr logos and readable song titles/controls.
- **Player, Dial & Legacy polish** — symmetric capsule controls, Dial quality badge (`Hi-Res`/`Lossless`/`HQ`), Dial Lyrics Share pill, fixed animated album art on Dial player, official MV matching, and clean lyrics source switching.
- **Spotify upgrades** — updated query hashes, bucketed 429 cooldowns, stronger track/album parsers, 10× match parallelism, Spotify **Featured on** on artist pages, Popular 10-track cap (`See more` / `Show less`), frame-0 Radio/Mix fan heroes, and working Spotify Radio mixes.
- **Background reliability & lower RAM** — Coil-backed notification artwork loader (`WavrBitmapLoader`), stale `playlistMetadata` reset, `WAKE_MODE_NETWORK` Wi-Fi lock for stutter-free background playback, adaptive ExoPlayer RAM buffers (`96 MB → 12/20/28 MB`), slimmer Coil caches (`20% → 8%/12%`, `64 MB` disk), and `onTrimMemory`/`onLowMemory` cleanup.
- **Source badges, Link TV & Windows & cleanup** — rounded brand badges for working audio sources, **Link TV & Windows** QR/6-digit code pairing in Settings, dedicated **In-app updates** toggle + live **Check for updates** row in Settings → About (`ACTION_VIEW` installer), polished Drive backup card, broken unbundled extension rows removed, and Listen Together temporarily hidden while a new system is prepared.
- **Android TV Liquid Glass overhaul** — new chrome Wavr logo on the TV launcher banner, splash, top bar, and app mark; obsidian + ice-silver `TvTheme` & web remote; and a redesigned 10-foot **Link your phone** pairing screen with 6-digit code tiles, live LAN IP status, `New code`, and ZXing QR code.

Full changelog: [RELEASE_NOTES.md](RELEASE_NOTES.md)

---

<a id="platforms"></a>

## Platforms

| Platform | Repository | Status |
| --- | --- | --- |
| **Android phone** | This repo (`app/`) | **v1.12.10** — Android 8.0+ |
| **Android TV** | This repo (`tv/`) | **v1.12.10** — D-pad interface |
| **Windows desktop** | [flamex111/wavr-desktop](https://github.com/flamex111/wavr-desktop) | **v1.6.0** — separate repo |

---

<a id="screenshots"></a>

## Screenshots

<div align="center">
<table>
<tr>
<td align="center"><img src="docs/assets/shots/home-1.11.jpg" width="210" alt="Home" /><br /><sub><b>Home</b> — Liquid Glass dock</sub></td>
<td align="center"><img src="docs/assets/shots/player-1.11.jpg" width="210" alt="Now playing" /><br /><sub><b>Now Playing</b> — Hi-Res Lossless</sub></td>
<td align="center"><img src="docs/assets/3-s-lyrics.jpg" width="210" alt="Synced lyrics" /><br /><sub><b>Lyrics</b> — word-synced</sub></td>
<td align="center"><img src="docs/assets/shots/playlist.jpg" width="210" alt="Playlist" /><br /><sub><b>Playlist</b> — Spotify import</sub></td>
</tr>
</table>
</div>

<sub>Previous release captures shown; fresh v1.12.10 device screenshots will be added as captured on hardware.</sub>

---

<a id="build-from-source"></a>

## Build from source

Requirements: **JDK 17**, **Android SDK** (`compileSdk 37`, `targetSdk 36`, `minSdk 26`).

```bash
git clone https://github.com/flamex111/wavr.git
cd wavr
./gradlew assembleProdRelease
```

> Official releases are built directly from this repository by [`.github/workflows/build-wavr.yml`](.github/workflows/build-wavr.yml) with the permanent CI signing key, 16 KB page alignment (`zipalign -P 16`), and automatic asset fetching for large binaries (ONNX models, native libs, and fonts).

---

<a id="documentation"></a>

## Architecture & Tech Stack

```
app/        Android phone app (Compose UI, Media3 service, widgets, updater)
tv/         Android TV app (D-pad UI sharing core playback & sources)
shared/     Kotlin Multiplatform core (Spotify, lossless sources, lyrics)
sharedUi/   Shared Compose UI components, Liquid Glass theme & players
wearos/     Companion Wear OS protocol & UI
docs/       Website (flamex111.github.io/wavr) and brand assets
.github/    Clean CI build, signing, and release workflow
```

- **Kotlin 2.3.20**, **Jetpack Compose** (Material 3), **Kotlin Multiplatform**
- **Media3 / ExoPlayer** for playback and media sessions
- **Coil 3** for artwork & animated covers, **Ktor** + `kotlinx.serialization`
- **Haze** for frosted glass surfaces, **Palette** for artwork-driven ambience
- **ONNX Runtime** for local Automix beat & vocal analysis (`beat_this`, `umxhq`)
- **Gradle + AGP 8.10.1** producing universal & split APKs + TV APK

---

<a id="faq"></a>

## FAQ

**Is wavr free?**
Yes — completely free and open source under **GPL-3.0**, with no ads.

**Can I update straight over v1.12.9?**
Yes. Official GitHub releases share the same permanent CI signing key, so install `v1.12.10` directly or use **Settings → About → Check for updates**.

**How do I enable Lossless / Hi-Res playback?**
Go to **Settings → Sources**, enable Tidal or Qobuz, and complete the one-time verification. Sessions renew quietly afterward.

**Why is Listen Together missing right now?**
It is temporarily hidden in `v1.12.10` while a redesigned system is being built.

**Where is the Windows desktop app?**
In its dedicated repository: [flamex111/wavr-desktop](https://github.com/flamex111/wavr-desktop).

---

<a id="contributors"></a>

## Contributors

<div align="center">

<a href="https://github.com/flamex111"><img src="https://avatars.githubusercontent.com/u/252903008?v=4" alt="flamex111" width="72" /></a>
&nbsp;&nbsp;&nbsp;
<a href="https://github.com/ftgamer2"><img src="https://avatars.githubusercontent.com/u/248530312?v=4" alt="FTGAMERV2" width="72" /></a>

**[flamex111](https://github.com/flamex111)** — creator
&nbsp;&nbsp;·&nbsp;&nbsp;
**[FTGAMERV2](https://github.com/ftgamer2)** — contributor

</div>

---

<a id="licence"></a>

## Licence & Disclaimer

wavr is free software under the **GNU General Public License v3.0**. See [LICENSE](LICENSE), [NOTICE.md](NOTICE.md), [ADDITIONAL.md](ADDITIONAL.md), and [THANK_YOU.md](THANK_YOU.md).

- Read [CONTRIBUTING.md](CONTRIBUTING.md) before opening a pull request.
- Security issues: see [SECURITY.md](SECURITY.md).
- Community & help: [Discord](https://discord.gg/s6CJGHwfEP) · [Issues](https://github.com/flamex111/wavr/issues)

wavr is an independent, non-commercial project and is not affiliated with, endorsed, or sponsored by Spotify, Last.fm, Google, or YouTube. wavr does not host, store, or sell any music; all audio, artwork, and lyrics are fetched at runtime from third-party services according to your account and region.

<div align="center">

<img src="docs/assets/1-wavr-badge.png" alt="wavr" width="72" />

**FEEL EVERY FREQUENCY**

</div>
