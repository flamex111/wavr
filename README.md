<div align="center">

<img src="docs/assets/icon.svg" alt="wavr" width="108" />

# wavr

**Your music. Your wave.**

A free, open-source music app for Android and Windows. Sign in with Spotify, bring your playlists, and play every track from YouTube in a dark glass interface that stays out of the way.

<a href="https://github.com/flamex111/wavr/releases/latest"><img src="https://img.shields.io/github/v/release/flamex111/wavr?style=for-the-badge&color=d6c39a&labelColor=0a0a0a&label=RELEASE" alt="Latest release" /></a>
<a href="https://github.com/flamex111/wavr/releases"><img src="https://img.shields.io/github/downloads/flamex111/wavr/total?style=for-the-badge&color=d6c39a&labelColor=0a0a0a&label=DOWNLOADS" alt="Downloads" /></a>
<a href="LICENSE"><img src="https://img.shields.io/badge/LICENSE-GPL--3.0-8a8578?style=for-the-badge&labelColor=0a0a0a" alt="GPL-3.0" /></a>
<a href="https://discord.gg/s6CJGHwfEP"><img src="https://img.shields.io/badge/DISCORD-JOIN-d6c39a?style=for-the-badge&labelColor=0a0a0a" alt="Join the Discord" /></a>

<a href="https://flamex111.github.io/wavr/">Website</a> &nbsp;·&nbsp; <a href="#download">Download</a> &nbsp;·&nbsp; <a href="#screenshots">Screenshots</a> &nbsp;·&nbsp; <a href="#features">Features</a> &nbsp;·&nbsp; <a href="#build">Build</a> &nbsp;·&nbsp; <a href="#credits">Credits</a>

</div>

<a id="download"></a>

## Download

| Platform | Get it | Notes |
| --- | --- | --- |
| **Android** | [Latest APK](https://github.com/flamex111/wavr/releases/latest) | Android 8.0 or newer. Open the APK and allow "Install unknown apps" when asked. |
| **Windows** | [wavr-1.10.1.msi](https://github.com/flamex111/wavr/releases/download/desktop-build-4/wavr-1.10.1.msi) or [wavr-1.10.1.exe](https://github.com/flamex111/wavr/releases/download/desktop-build-4/wavr-1.10.1.exe) | [Windows release notes](https://github.com/flamex111/wavr/releases/tag/desktop-build-4). Mac is coming. |

Builds are signed with a CI key, so a build signed with a different key has to be installed fresh instead of as an update.

<a id="screenshots"></a>

## Screenshots

<div align="center">
<table>
<tr>
<td align="center"><img src="docs/assets/1-s-home.jpg" width="220" alt="Home" /><br /><sub>Home</sub></td>
<td align="center"><img src="docs/assets/2-s-np.jpg" width="220" alt="Now playing" /><br /><sub>Now playing</sub></td>
<td align="center"><img src="docs/assets/3-s-lyrics.jpg" width="220" alt="Lyrics" /><br /><sub>Lyrics</sub></td>
</tr>
<tr>
<td align="center"><img src="docs/assets/4-s-art.jpg" width="220" alt="Artwork first" /><br /><sub>Artwork first</sub></td>
<td align="center"><img src="docs/assets/5-s-glass.jpg" width="220" alt="Glass card" /><br /><sub>Glass card</sub></td>
<td align="center"><img src="docs/assets/6-s-minimal.jpg" width="220" alt="Minimal" /><br /><sub>Minimal</sub></td>
</tr>
</table>

<img src="https://raw.githubusercontent.com/flamex111/wavr/desktop-krishna/captures/1-01-b2btn_default-db6c995d.png" width="720" alt="wavr on Windows" />
<br /><sub>Desktop (Windows)</sub>
</div>

<a id="features"></a>

## Features

**Play anything**
- Search and play music and videos from YouTube Music, with no ads.
- Gapless playback, crossfade, offline downloads and background playback.
- Word-synced lyrics with translations, sleep timer, equalizer and playback speed.
- Your local music library sits next to the streaming catalogue.

**Bring your music**
- Sign in with Spotify to browse your playlists and Liked Songs. Each track is matched to YouTube and played from there. wavr does not stream audio from Spotify.
- Sign in with Google for personalised picks.
- Last.fm and ListenBrainz scrobbling, Discord Rich Presence.
- An optional JioSaavn source, off by default (Settings > Sources).

**Made to look good**
- A dark glass interface with a champagne accent, a floating tab bar and a calm home screen.
- Player styles to pick from: the default player, artwork first, glass card and minimal.
- Replay, your year in music, in the style you like.

<a id="build"></a>

## Build from source

```
git clone https://github.com/flamex111/wavr
cd wavr
./gradlew assembleProdRelease
```

The wavr look is applied by the `Build wavr APK` workflow (`.github/workflows/build-wavr.yml`) on top of the source in this repository before it builds. Debug builds from the plain source keep the upstream look.

<a id="support"></a>

## Support

Found a bug or want a feature? [Open an issue](https://github.com/flamex111/wavr/issues) with your Android or Windows version and what you tapped, or ask in the [Discord](https://discord.gg/s6CJGHwfEP).

<a id="credits"></a>

## Credits and licence

wavr is free software under the **GNU General Public License v3.0** and is based on [BitChord](https://github.com/kushagrasinghx/BitChord) by kushagrasinghx. See [NOTICE.md](NOTICE.md), [ADDITIONAL.md](ADDITIONAL.md) and [LICENSE](LICENSE). The Windows build includes work by Krishna Vijay. Anything you build from this repository stays under GPL-3.0 and keeps these notices.

wavr is not affiliated with YouTube, Google or Spotify. Use it at your own discretion and follow the terms of the services you sign in to.
