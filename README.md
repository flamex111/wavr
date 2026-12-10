<div align="center">

<img src="docs/assets/3-wavr-banner.jpg" alt="wavr: all the music, none of the noise" width="100%" />

# wavr

**Your music. Your wave.**

A free, open-source music app for Android and Windows. Sign in with Spotify, bring your playlists, and play every track from YouTube in a dark interface that stays out of the way.

<a href="https://github.com/flamex111/wavr/releases/latest"><img src="https://img.shields.io/github/v/release/flamex111/wavr?style=for-the-badge&color=d6c39a&labelColor=0a0a0a&label=RELEASE" alt="Latest release" /></a>
<a href="https://github.com/flamex111/wavr/releases"><img src="https://img.shields.io/github/downloads/flamex111/wavr/total?style=for-the-badge&color=d6c39a&labelColor=0a0a0a&label=DOWNLOADS" alt="Downloads" /></a>
<a href="LICENSE"><img src="https://img.shields.io/badge/LICENSE-GPL--3.0-8a8578?style=for-the-badge&labelColor=0a0a0a" alt="GPL-3.0" /></a>
<a href="https://discord.gg/s6CJGHwfEP"><img src="https://img.shields.io/badge/DISCORD-JOIN-d6c39a?style=for-the-badge&labelColor=0a0a0a" alt="Join the Discord" /></a>

<a href="https://flamex111.github.io/wavr/">Website</a> &nbsp;·&nbsp; <a href="#download">Download</a> &nbsp;·&nbsp; <a href="#screenshots">Screenshots</a> &nbsp;·&nbsp; <a href="#features">Features</a> &nbsp;·&nbsp; <a href="#build">Build</a> &nbsp;·&nbsp; <a href="https://github.com/flamex111/wavr">GitHub</a> &nbsp;·&nbsp; <a href="#licence">Licence</a>

</div>

<a id="download"></a>

## Download

| Platform | Get it | Version |
| --- | --- | --- |
| **Android phone** | [wavr-mobile-v1.11.2.apk](https://github.com/flamex111/wavr/releases/download/v1.11.2/wavr-mobile-v1.11.2.apk) | [1.11.2](https://github.com/flamex111/wavr/releases/tag/v1.11.2). Android 8.0 or newer, about 81 MB. Lossless Tidal and Qobuz sources, verified working on the owner's phone, see [what is new](#whats-new). |
| **Android TV** | [wavr-tv-v1.11.2.apk](https://github.com/flamex111/wavr/releases/download/v1.11.2/wavr-tv-v1.11.2.apk) | [1.11.2](https://github.com/flamex111/wavr/releases/tag/v1.11.2). Sideload it on an Android TV or Google TV, about 69 MB. New wavr logo, banner and splash, visible next/previous buttons, faster lyrics. A separate app from the phone one. |
| **Windows** | [wavr-1.0.50.msi](https://github.com/flamex111/wavr/releases/download/desktop-build-50/wavr-1.0.50.msi) or [wavr-1.0.50.exe](https://github.com/flamex111/wavr/releases/download/desktop-build-50/wavr-1.0.50.exe) | [desktop-build-50](https://github.com/flamex111/wavr/releases/tag/desktop-build-50), version 1.0.50, about 309 MB. Pause fixed (it no longer skips to the next track), robust Automix model download, a 3-dot track menu, full landscape video, robust in-app update downloads (retry/resume), a side synced-lyrics panel, convert to video, a glass/blur finish in wavr's own theme, your choice of player engine (FFmpeg by default, mpv or JavaFX), art transition and Automix settings, and Settings > Software Update > Check for updates. It installs over an older wavr; just close wavr first. The lossless Tidal and Qobuz sources are in Settings (verification and saved sessions; the desktop player does not play lossless streams yet). Unsigned, so SmartScreen may warn. |

**Install on Android.** Open the APK and allow "Install unknown apps" for your browser or file manager when asked. Builds are signed with a CI key, so a build signed with a different key has to be installed fresh instead of as an update.

**Install on Windows.** The installers are unsigned, so SmartScreen may warn you: choose *More info*, then *Run anyway*. The playback engine is bundled with the installer, so there is nothing extra to install. The window fits your screen's usable area and keeps the player bar above the taskbar. Mac is coming.

<a id="whats-new"></a>

## What's new (1.0.15 to 1.11.2)

Builds are compiled by CI. Older entries were written before on-device testing and say so; 1.11.0 and 1.11.1 have been run on the owner's phone, and Windows builds on a real PC; 1.11.2 and Windows 1.0.50 are the newest releases. Items marked *unverified* are attempts that may not work on your device.

**Android**
- **1.0.15**: fixes the in-app updater (unverified).
- **1.0.16**: leftover old names renamed to wavr. Speaker loudness matching is now off by default. The notification art is loaded ahead of time (unverified).
- **1.0.17 and 1.0.18**: the music video picture for the next Song to Video switch is prepared early, and the switch is logged (unverified).
- **1.0.19**: if a video picture is unavailable, the player drops back to the artwork instead of a black box with a spinner (unverified).
- **1.0.20**: logging only. Writes the loudness figure for each stream to the log.
- **1.0.21 to 1.0.23**: the video box starts at 16:9 on every load, so a square art clip no longer leaves it square. The video twin lookup is looser and logged. If YouTube refuses every InnerTubeX client for a picture, NewPipe is asked for an MP4 picture. This is an attempt, **unverified**, and YouTube may refuse it too. Real music videos may still fail on some songs.
- **1.0.23**: Convert to video now asks for the lyrics of the audio version, so the same provider answers as in normal playback, and the lyric clock is shifted by the video's intro when YouTube pairs the two versions (unverified).
- **1.0.25**: a lock screen player (artwork, synced lyrics from wavr's own lyrics lookup, controls), off by default and set up in Settings. The music video for the next track is prepared ahead, a track whose only "video" is a still cover no longer offers the switch, and a same-video reload keeps its last frame. CI build, **unverified** on a phone.
- **1.0.26**: the lock screen player is now on by default for a fresh install, and the app asks for the overlay, full-screen and battery permissions it needs when it first runs; if they are refused the Settings row says the player is on but not working instead of pretending. Settings has a new "Hide AI songs" switch, on by default: songs from AI uploaders on the [AiSList](https://github.com/Override92/AiSList) community list are kept out of search, quick picks and the radio tracks added at the end of the queue, and ones that still appear carry an AI badge. The list is fetched at runtime, never bundled (CC BY-NC 4.0, credited in NOTICE). On a direct song change the artwork now dissolves into the next song's art. CI build, **unverified** on a phone.
- **1.11.0**: lossless playback from Tidal and Qobuz (Settings > Sources, off by default): turn a source on and finish a one-time verification in the app; the session is saved and renews on its own, and tracks are matched to the lossless catalogues with YouTube as the fallback. The lock screen player is restyled after Apple Music, with tap-to-expand synced lyrics, and the album art now changes with a smooth transition when the song changes. Released and verified on the owner's phone: Tidal and Qobuz show Verified, and the player reports Hi-Res Lossless while playing.
- **1.11.1**: the Liquid Glass circular bottom bar is on by default again. Lossless tracks arrive faster and on their own when Tidal or Qobuz is on, and lyrics load faster in the app and on the lock screen. Smart Radio keeps similar songs playing from any song's menu, with lossless substitution. Spotify playlists now queue properly. Convert to video switches fast and the lock screen shows the video's lyrics too. The lock screen output pill (for example your earbuds) can be tapped to switch output, and the in-app update checker points at this repository and downloads the right files. The custom lock screen player is off by default now; turn it on in Settings if you want it.
- **1.11.2**: the lock screen gets a big iPhone-style clock with the date above it, and its seek bar works properly. Tidal and Qobuz no longer ask for verification again and again; the saved session is kept and renewed quietly. Lyrics arrive much faster in the app and the current line shows on the lock screen. Convert to video is fast, and the video's lyrics stay in sync. The update popup no longer offers the version you are already running. On Android TV: the correct wavr logo, launcher banner and splash, visible previous/play/next buttons in the player, and lyrics that are ready when you open Now Playing.

**Windows**
- [desktop-build-50](https://github.com/flamex111/wavr/releases/tag/desktop-build-50) (version 1.0.50) is the current Windows build. Pause is fixed (pressing pause no longer skips to the next track; the timeline advances normally, skip goes straight to the next track, and only one song plays at a time). The Automix model download and the in-app update download are robust now (retry and resume instead of timing out), there is a 3-dot track menu, and convert to video plays full landscape video instead of a square thumbnail. It adds a side synced-lyrics panel, convert to video for normal audio tracks, a glass/blur finish across the sidebar, panels and player bar in wavr's own Obsidian/Bone theme, a player-engine choice in Settings (FFmpeg by default, mpv or JavaFX), art transition and Automix settings, and a working Settings > Software Update > Check for updates; each build's version now increases, so it installs over an older wavr without uninstalling first (close wavr before installing). The lossless Tidal and Qobuz sources remain in Settings (one-time verification, sessions saved and renewed on their own; the desktop player does not play lossless streams yet). Unsigned, so SmartScreen may warn.


<a id="screenshots"></a>

## Screenshots
Real captures straight off the phone. Fresh 1.11.2 and Windows screenshots will be added here soon.
<div align="center">
<table>
<tr>
<td align="center"><img src="docs/assets/shots/home-1.11.jpg" width="200" alt="Home" /><br /><sub>Home</sub></td>
<td align="center"><img src="docs/assets/shots/lossless.jpg" width="200" alt="Now playing in Hi-Res Lossless" /><br /><sub>Now playing, Hi-Res Lossless</sub></td>
<td align="center"><img src="docs/assets/shots/lyrics.jpg" width="200" alt="Synced lyrics" /><br /><sub>Synced lyrics</sub></td>
</tr>
<tr>
<td align="center"><img src="docs/assets/shots/lockscreen.jpg" width="200" alt="Lock screen player" /><br /><sub>Lock screen</sub></td>
<td align="center"><img src="docs/assets/shots/playlist.jpg" width="200" alt="Playlist" /><br /><sub>Playlist (Spotify import)</sub></td>
<td align="center"><img src="docs/assets/shots/album.jpg" width="200" alt="Album page" /><br /><sub>Album page</sub></td>
</tr>
<tr>
<td align="center"><img src="docs/assets/shots/listen.jpg" width="200" alt="Listen together" /><br /><sub>Listen together</sub></td>
<td></td>
<td></td>
</tr>
</table>
</div>
<a id="features"></a>

## Features

### Android

**One place for what you listen to**
- Sign in with Spotify and your playlists and Liked Songs show up inside wavr. Each track is matched to YouTube and played from there. wavr does not stream audio from Spotify.
- Search songs, videos, albums and artists in one list, with no ads.
- Your local music files sit next to the online catalogue.
- An optional JioSaavn source, off by default (Settings > Sources).
- Optional lossless sources: turn on Tidal or Qobuz in Settings > Sources, verify once, and matching tracks play in lossless or Hi-Res quality, with YouTube as the fallback.

**Video that follows the song**
- Tap a song and wavr plays the matching video when one exists. The Song/Video switch lets you flip any time, and "Prefer video" decides which one starts first.
- Best Part clips: a short looping video shown behind the player while the song plays. A clip only fades in once it has real frames on screen.

**Player and lyrics**
- Word-synced lyrics with translations.
- Artwork-first and glass-card player styles, plus the standard player.
- Gapless playback, crossfade, offline downloads, background playback, sleep timer, equalizer and playback speed.

**Yours to keep**
- Replay'26, your year in music, with its own purple look.
- Last.fm and ListenBrainz scrobbling, and Discord Rich Presence.
- Sign in with Google for personalised picks.

**Honest about quality**
- wavr only shows "Lossless" or "Hi-Res" when the stream is measured to be lossless. YouTube audio is labelled as what it is.
- Smart Radio: start a station from any song and similar tracks keep coming, with lossless substitution when a source is on.

**Look**
- Obsidian black with a champagne accent, a floating tab bar and a calm home screen. Windows uses the same look and a sidebar.

<a id="build"></a>

### Windows

- Spotify login and playlist import. Tracks are matched to YouTube and played from there.
- Home, Search, Library, and album and artist pages.
- Now Playing with word-synced lyrics and lyric translation.
- Queue drawer and AutoPlay radio (on by default).
- Playback through a bundled engine, with a gapless option and an audio quality setting.
- Keyboard shortcuts for play/pause, mute, volume, queue, Now Playing and Search.
- Obsidian look with a champagne accent and a sidebar. In-app "Download and install update".

These come from what the code does. The current Windows build has been run on a real PC; not every feature is re-tested for every build. The Android list above is from the app's code and the owner's phone and is not fully re-tested for every release.

## Build from source

```
git clone https://github.com/flamex111/wavr
cd wavr
./gradlew assembleProdRelease
```

The wavr look is applied by the `Build wavr APK` workflow (`.github/workflows/build-wavr.yml`) on top of the source in this repository before it builds. Debug builds from the plain source keep the plain look.

<a id="support"></a>

## Support

Found a bug or want a feature? [Open an issue](https://github.com/flamex111/wavr/issues) with your Android or Windows version and what you tapped, or ask in the [Discord](https://discord.gg/s6CJGHwfEP).

<a id="licence"></a>

## Licence

wavr is free software under the **GNU General Public License v3.0**. See [NOTICE.md](NOTICE.md), [ADDITIONAL.md](ADDITIONAL.md) and [LICENSE](LICENSE). The Windows build includes work by Krishna Vijay. Anything you build from this repository stays under GPL-3.0 and keeps these notices.

wavr is not affiliated with YouTube, Google or Spotify. Use it at your own discretion and follow the terms of the services you sign in to.

<a id="disclaimer"></a>

## Disclaimer

wavr is an independent, non-commercial project made by its contributors, under the GPL-3.0 licence. It is not made, endorsed or sponsored by YouTube, YouTube Music, Google, Spotify, Last.fm or any music label or artist, and all names and logos belong to their owners.

wavr does not host, store or sell any music. Songs, album art and lyrics come from third-party services at the moment you play them, and what you can hear depends on those services and on your own account and country. You are responsible for following the terms of every service you sign in to and the copyright rules where you live. The software comes with no warranty, as the GPL says, and the contributors are not liable for how it is used.
