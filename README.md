<div align="center">

<img src="docs/assets/1-wavr-badge.png" alt="wavr" width="180" />

# wavr

### FEEL EVERY FREQUENCY

**Music, beyond the ordinary.**

A free, open-source music player for **Android and Android TV** —
your Spotify library with no ads, word-synced lyrics, and lossless / Hi-Res
playback, in an obsidian black-silver interface.

> [!IMPORTANT]
> **Updating from an older wavr (v1.11.85 or earlier)? One-time reinstall needed.**
> wavr has moved to this repository with a new signing key, so the new APK cannot update the old app in place. Download [wavr v1.11.86](https://github.com/flamex111/wavr/releases/download/v1.11.86/wavr-mobile-v1.11.86.apk), uninstall the old wavr first, then install the new APK and sign in again. After this one-time reinstall, future updates will come inside the app from this repository.

<a href="https://github.com/flamex111/wavr-legacy/releases/latest"><img src="https://img.shields.io/github/v/release/flamex111/wavr-legacy?style=for-the-badge&color=758a9a&labelColor=050505&label=RELEASE" alt="Latest release" /></a>
<a href="https://github.com/flamex111/wavr-legacy/releases"><img src="https://img.shields.io/github/downloads/flamex111/wavr-legacy/total?style=for-the-badge&label=DOWNLOADS&color=758a9a&labelColor=050505" alt="Total downloads" /></a>
<a href="LICENSE"><img src="https://img.shields.io/github/license/flamex111/wavr?style=for-the-badge&color=a7a7a7&labelColor=050505&label=LICENCE" alt="GPL-3.0 licence" /></a>
<a href="https://github.com/flamex111/wavr/actions/workflows/build-wavr.yml"><img src="https://github.com/flamex111/wavr/actions/workflows/build-wavr.yml/badge.svg" alt="Build status" /></a>
<a href="https://github.com/flamex111/wavr/stargazers"><img src="https://img.shields.io/github/stars/flamex111/wavr?style=for-the-badge&color=758a9a&labelColor=050505&label=STARS" alt="Stars" /></a>
<a href="https://github.com/flamex111/wavr/network/members"><img src="https://img.shields.io/github/forks/flamex111/wavr?style=for-the-badge&color=758a9a&labelColor=050505&label=FORKS" alt="Forks" /></a>
<a href="https://github.com/flamex111/wavr/issues"><img src="https://img.shields.io/github/issues/flamex111/wavr?style=for-the-badge&color=a7a7a7&labelColor=050505&label=ISSUES" alt="Open issues" /></a>
<a href="https://github.com/flamex111/wavr/pulls"><img src="https://img.shields.io/github/issues-pr/flamex111/wavr?style=for-the-badge&color=a7a7a7&labelColor=050505&label=PRs" alt="Open pull requests" /></a>
<img src="https://img.shields.io/badge/PLATFORM-ANDROID%20%7C%20TV-758a9a?style=for-the-badge&labelColor=050505" alt="Android and Android TV" />

[WEBSITE](https://flamex111.github.io/wavr/) &nbsp;|&nbsp; [FEATURES](#features) &nbsp;|&nbsp; [SCREENSHOTS](#screenshots) &nbsp;|&nbsp; [PLATFORMS](#platforms) &nbsp;|&nbsp; [INSTALLATION](#installation) &nbsp;|&nbsp; [DOCUMENTATION](#documentation) &nbsp;|&nbsp; [CONTRIBUTING](#contributing)

**[Visit the wavr website →](https://flamex111.github.io/wavr/)** &nbsp;·&nbsp; [Download](#installation) &nbsp;·&nbsp; [What's new](#whats-new) &nbsp;·&nbsp; [FAQ](#faq) &nbsp;·&nbsp; [Discord](https://discord.gg/s6CJGHwfEP)

<img src="docs/assets/3-wavr-banner.jpg" alt="wavr — all the music, none of the noise" width="100%" />

</div>

---

<a id="features"></a>

## Features

**Lossless / Hi-Res playback**
Matching tracks play in Lossless or Hi-Res quality where a source is
available — Tidal, Qobuz, Monochrome and FLAC Bridge — with a
standard-quality fallback. Sessions are saved and renew quietly; honest
labels mean wavr only says "Lossless" or "Hi-Res" when the stream really is.

**Your Spotify library**
Sign in once and your playlists, Liked Songs, Recently played, Charts, New
releases and Made For You live inside wavr, in wavr's own black-silver
interface. No ads. Downloads happen only when you press download.

**Word-synced lyrics**
Lyrics that follow every word, with translation and romanization, on the
player, the lock screen and the TV. Share a lyric
card as a story image.

**Official video, animated art**
Convert to video switches to the artist's official music video — or the
official lyrics video when no music video exists, never a third-party
upload — synced from where the song is playing. Animated album art plays on
the cover where a song has it.

**Smart Radio & Automix**
Radio keeps similar, official songs coming when the queue ends. Automix
blends track changes like a DJ, with an art transition to match.

**Listen Together & Wavr Connect**
Listen in sync with friends, or send playback from your phone to the
[desktop app](https://github.com/flamex111/wavr-desktop) with a code and use the phone as the remote.

**Wrapped, history, discovery**
Listening history and stats, a Wrapped story in three styles built from your
real listening, search that puts the official song first, artist pages with
popular tracks and full discography, and an Extensions menu for extra
sources and looks.

**And the rest**
Equalizer, offline downloads, local files, gapless / crossfade, sleep
timer, Chromecast, scrobbling, Discord presence with a Listen on Spotify
button, backup export/import, home-screen widgets, and a Liquid Glass
circular bottom bar.

> Honest notes: some extension backends (NoteBurner / Ak1ra / Cyan type)
> need a separate server link that is not bundled with wavr, so those rows
> say "Add link" until that link is supplied. Features are
> confirmed on real devices, not by a green build.

---

<a id="screenshots"></a>

## Screenshots

Real captures straight off the phone — nothing here is a mock-up.

<div align="center">
<table>
<tr>
<td align="center"><img src="docs/assets/shots/home-1.11.jpg" width="200" alt="Home" /><br /><sub><b>Home</b> — circular Liquid Glass bar</sub></td>
<td align="center"><img src="docs/assets/shots/lossless.jpg" width="200" alt="Now playing in Hi-Res Lossless" /><br /><sub><b>Now playing</b> — Hi-Res Lossless</sub></td>
<td align="center"><img src="docs/assets/shots/lyrics.jpg" width="200" alt="Synced lyrics" /><br /><sub><b>Lyrics</b> — word-synced</sub></td>
</tr>
<tr>
<td align="center"><img src="docs/assets/shots/lockscreen.jpg" width="200" alt="Lock screen player" /><br /><sub><b>Lock screen</b> — synced lyric line</sub></td>
<td align="center"><img src="docs/assets/shots/playlist.jpg" width="200" alt="Playlist" /><br /><sub><b>Playlist</b> — Spotify import</sub></td>
<td align="center"><img src="docs/assets/shots/album.jpg" width="200" alt="Album page" /><br /><sub><b>Album page</b></sub></td>
</tr>
<tr>
<td align="center"><img src="docs/assets/shots/listen.jpg" width="200" alt="Listen Together" /><br /><sub><b>Listen Together</b></sub></td>
<td align="center"><img src="docs/assets/shots/android-search.jpg" width="200" alt="Search" /><br /><sub><b>Search</b> — official song first</sub></td>
<td align="center"><b>Desktop version</b><br /><a href="https://github.com/flamex111/wavr-desktop">flamex111/wavr-desktop →</a></td>
</tr>
</table>
</div>

<sub>Still wanted, from real devices only: fresh Wrapped, Wavr Connect,
Android TV player and home-screen widgets captures.</sub>

---

<a id="platforms"></a>

## Platforms

| Platform | What you get | Notes |
| --- | --- | --- |
| **Android phone** | Full wavr: Spotify library, lossless / Hi-Res, lyrics, video, widgets | Android 8.0+ |
| **Android TV** | Its own app: launcher banner and splash, D-pad transport controls, lyrics ready in Now Playing | Sideload the TV APK |
| **Desktop** | Moved to its own repository | [flamex111/wavr-desktop](https://github.com/flamex111/wavr-desktop) |


---

<a id="installation"></a>

## Installation

| Platform | Download | Version | Notes |
| --- | --- | --- | --- |
| **Android phone** | [**wavr-mobile-v1.11.83.apk**](https://github.com/flamex111/wavr/releases/download/v1.11.83/wavr-mobile-v1.11.83.apk) | [1.11.83](https://github.com/flamex111/wavr/releases/tag/v1.11.83) | Android 8.0+, about 103 MB |
| **Android TV** | [**wavr-tv-v1.11.83.apk**](https://github.com/flamex111/wavr/releases/download/v1.11.83/wavr-tv-v1.11.83.apk) | [1.11.83](https://github.com/flamex111/wavr/releases/tag/v1.11.83) | Sideload on Android TV, about 91 MB |
| **Desktop** | [**wavr-desktop**](https://github.com/flamex111/wavr-desktop/releases/latest) | Latest | Desktop version lives in [flamex111/wavr-desktop](https://github.com/flamex111/wavr-desktop) |

All builds so far: [Releases](https://github.com/flamex111/wavr-legacy/releases) — wavr moved to this clean repository; earlier releases and the download count above are kept from the legacy repository, and new releases will be published here. ·
Website with QR code: [flamex111.github.io/wavr](https://flamex111.github.io/wavr/)

**Android**

1. Download the APK above.
2. Open it and allow **"Install unknown apps"** for your browser or file
   manager when asked.
3. Done — updates arrive in-app after that. (Builds are CI-signed; a build
   signed with a different key must be installed fresh.)

**Android TV**

1. Download the TV APK and sideload it (USB drive or a file-transfer app).
2. Open wavr from the TV launcher — it has its own banner, splash and
   D-pad player controls.

**Desktop**

The desktop version has moved — download it from
[flamex111/wavr-desktop](https://github.com/flamex111/wavr-desktop).

### Build from source

Requirements: JDK 17, Android SDK (compileSdk 37, targetSdk 36, minSdk 26).

```bash
git clone https://github.com/flamex111/wavr
cd wavr
./gradlew assembleProdRelease
```

The wavr look is applied by the `Build wavr APK` workflow
(`.github/workflows/build-wavr.yml`) on top of the source in this
repository before it builds. Debug builds from the plain source keep the
plain look.

---

<a id="documentation"></a>

## Documentation

### Architecture

wavr is a Kotlin Multiplatform project. Shared playback and catalogue logic
lives in `shared/`, shared Compose UI in `sharedUi/`, the Android phone app
in `app/` and the Android TV app in `tv/`. The desktop app lives in
[flamex111/wavr-desktop](https://github.com/flamex111/wavr-desktop). Playback runs through a media-session service, so
the notification, lock screen, widgets and Discord presence all follow the
same player.

### Tech stack

- **Kotlin** 2.3.20, **Jetpack Compose** (Material 3), Kotlin Multiplatform
- **Media3 / ExoPlayer** for playback and the media session
- **Coil 3** for artwork, **Ktor** + kotlinx.serialization for networking
- **Palette** for artwork-driven colour, **Haze** for glass surfaces
- Gradle with AGP 8.10.1; CI builds phone + TV APKs

### Repository structure

```
app/        Android phone app (Compose UI, playback service, widgets)
tv/         Android TV app (D-pad interface, shares phone sources)
shared/     Shared Kotlin Multiplatform logic (sources, catalogue, lyrics)
sharedUi/   Shared Compose UI components and theme
docs/       Website (flamex111.github.io/wavr) and brand assets
.github/    CI workflows: phone/TV builds, site
```

### Configuration

- **Spotify**: sign in inside the app (phone/TV).
- **Lossless sources**: *Settings → Sources* — turn on Tidal or Qobuz and
  finish the one-time verification; sessions renew quietly after that.
- **Extensions**: *Settings → Extensions* — important sources are
  pre-installed; rows that need a separate server link say "Add link".
- **Defaults**: Legacy appearance, Liquid Glass on, Direct Source Stream on for lossless,
  lyrics below the video, download only when you press download.

### Integrations

Spotify catalogue and library · Tidal / Qobuz / Monochrome / FLAC Bridge
lossless · word-synced lyrics with translation and romanization · official
music video · Discord presence · Last.fm scrobbling · Chromecast ·
Listen Together · Wavr Connect · Drive backup.

### Troubleshooting

- **Lossless not playing?** Check *Settings → Sources*: the source must be
  on and verified once. If no lossless match exists for a track, wavr falls
  back to standard quality and labels it honestly.
- **Search or library looks empty?** Spotify rate-limits bursts; wavr waits
  and retries instead of showing a raw error. Give it a few seconds.
- **Update will not install over the old app?** A build signed with a
  different key must be installed fresh; export a backup first
  (*Settings → Backup*).

---

<a id="whats-new"></a>

## What's new

### Android / TV 1.11.85
- **Lock screen, instant search, Legacy default** — the lock screen now matches the reference design (blurred artwork, large clock, the sung lyric line under it, dark glass card with seek and times, volume and device pill), search answers as each letter is typed the light way, and Legacy is again the default appearance for anyone who never picked a theme (Dot Matrix stays available, a picked theme is kept). Discord card updates, the Spotify mirror start, lossless waiting and animated-art timing were also reworked. Device test pending — none of this is confirmed until it is tested on a real phone.


### Android / TV 1.11.83
- **Hi-Res seek, fast search, working queue** — dragging the progress bar on a lossless or Hi-Res track now moves the song forward and back instead of doing nothing, and the audio no longer comes through distorted on those tracks. Search answers as you type with one fast pipeline instead of two competing ones, results stay on screen while the next answer loads, and the official song still comes first. Play next and Add to queue now work on every row: Spotify catalogue rows are matched to their audio first and then queued, instead of answering "No tracks here" or doing nothing. Device test pending — none of this is confirmed until it is tested on a real phone.

### Android / TV 1.11.82
- **Readable type, full covers, video back to audio** — text is back to clean SF type everywhere (the sampled dot type was hard to read), while the dot look stays on the artwork: Home, Search and Library covers are now sampled full-frame with no cropping, edge to edge, in their real colours at a finer grid. Lyrics are brighter and easier to read over the glass backdrop. Convert-to-video can now convert back to audio at the same position instead of refusing. Device test pending — none of this is confirmed until it is tested on a real phone.

### Android / TV 1.11.81
- **Dot Matrix across the whole app** — the dot-matrix look now covers the full interface, not just the player: Home, Search, Library, artist and playlist pages use dot-sampled album covers in their real colours, dot headings and labels, and a black, white, grey and red palette with the glass effect kept everywhere. The player keeps the familiar layout with a large square colour-dot cover over a cover-tinted ambient wash, dot title, artist in SF, dotted progress with a red playhead, and the Hi-Res / Lossless badge. Lyrics open as a full dot screen over a glass backdrop, with each word lighting up as it is sung and no clipped or overlapping lines. Animated album art (Apple Music first, then Spotify canvas) also plays in dot style, the mini player and the four circular bottom-menu buttons follow the theme, and Dot Matrix is now the default for anyone who has not picked a player theme — a theme you already chose is kept. Device test pending — none of this is confirmed until it is tested on a real phone.

### Android / TV 1.11.80
- **Dot Matrix player theme** — a new player theme (Settings > Appearance > Player theme > Dot Matrix) inspired by dot-matrix displays: the full square album cover is rendered in colour dots sampled from the real artwork, the song title is set in fine dot-matrix type with the artist in SF, a dotted progress waveform with big rounded transport blocks, and tapping lyrics opens dot-matrix lyrics where each word lights up as it is sung, upcoming lines fade back, and the view scrolls smoothly with the song. The mini player follows the theme too. The existing look stays the default. Device test pending — none of this is confirmed until it is tested on a real phone.

### Android / TV 1.11.79
- **Premium home-screen widgets** — five resizable widgets (Signature 4x2, Mini 4x1, Artwork 2x2, Immersive 4x3 and Now Playing 4x4) in obsidian, ivory and silver with the cursive wavr signature, dynamic album-art colours, real play/pause/previous/next, favourite, shuffle and repeat where the size supports them, tap to open the player, and a Settings > Widgets gallery with add-to-home-screen buttons. Progress refreshes every 10 seconds while playing to save battery.

### Android / TV 1.11.78
- **Lossless from the first note, direct opening** — a tap now resolves lossless / Hi-Res before the first note even for a cached track, so Monochrome FLAC plays instead of a cached standard-quality copy taking over mid-song (the first note may wait a few seconds while the lossless source is resolved). The static splash wordmark is gone: launch goes straight to the animated opening. Listening minutes and the Spotify device type are reworked again. Device test pending — none of this is confirmed until it is tested on a real phone.

### Android / TV 1.11.77
- **Spotishit process, opening and extensions** — the opening now writes the centred silver wavr wordmark with no white strip and no golden splash, a tap resolves and plays FLAC directly (the first note may wait a few seconds while the lossless source is resolved, the same trade Spotishit makes), convert-to-video shows the official video frame or a clean cover fallback (official lyrics video only if no official music video exists, else nothing), listening minutes count with Spotify showing the web/laptop-type device, and Extensions add to sources without verify or link prompts. Extensions that need a separate server link (NoteBurner/Ak1ra/Cyan type) still wait on that link, which is not part of the Spotishit code. Device test pending — none of this is confirmed until it is tested on a real phone.

### Android / TV 1.11.76
- **New opening, black-silver look** — the app opens with the centred cursive wavr wordmark being written, with a soft writing sound, and the whole app moves to a black-silver colour scheme. This round also targets listening minutes counting in the app and on Spotify, the convert-to-video frame and quality list, lossless Hi-Res actually playing with Monochrome visible, and Extensions doing real work. Device test pending — none of this is confirmed until it is tested on a real phone.

### Android / TV 1.11.75
- **Convert-to-video stream, working Extensions, winter icon** — convert-to-video now fetches the picture straight from the player endpoint the way Spotishit does (credit to Spotishit by obeliskbots, with permission; behaviour reimplemented), with the full quality list, keeping the official-video-only rule (official lyrics video only if no official music video exists, else nothing). Extensions rows are wired for real: SoundCloud is built in as a search source, SpotiFLAC / Lossless FLAC / FLAC Bridge Multi switch the lossless sources they name, and Lyrics Romanizer, Never Play, Blocks Demo (Poster player), Sunset Look, Fresh Home, Live Radio autoplay and Downloads Wi-Fi-only are real switches, while extensions wavr does not bundle (Sidify, Melzo, Culture, Ak1ra, Cyan) honestly say Add link. Listening history text is readable again, flipping the Discord "Spotify card" toggle re-sends the card at once with a matching preview, the winter snow falls heavier and smoother, and the launcher icon gets a winter version. Device test pending — none of this is confirmed until it is tested on a real phone.

### Android / TV 1.11.74
- **Listening history, Extensions, winter theme** — a Listening history page (Stats, Top artists, Top tracks and a timed History log) in the side panel and Library, an Extensions menu with Discover/Lossless/Search/Installed tabs and the important sources pre-installed, and a default-on winter snow and festive-lights theme (Settings > Appearance > Winter theme to turn it off). Search now waits out Spotify rate limits and retries instead of showing a busy error, the Discord card shows the real Spotify card by default with a toggle to bring back the wavr card, convert-to-video restores the video frame and quality button, mixing is checked across songs, and the back button returns to the previous song. Device test pending — none of this is confirmed until it is tested on a real phone.

### Android / TV 1.11.73
- **Spotishit process, end to end** — playback now follows the Spotishit process (from the friend's repo, with permission and credit): the Spotify track id is resolved before the Recents mirror runs, the mirror device registers the way Spotishit's does so Spotify shows the laptop/web-type device and the play counts, the Discord card button opens the exact Spotify track instead of a search, and convert-to-video resolves and plays the official video frame (official lyrics video only if no official music video exists, else nothing). Device test pending — check Jackpot in Spotify Recents with its count, the laptop icon, the Discord exact-track button, the convert-to-video frame, and that 52 Bars, Mood lyrics and search "52" still work.

### Android / TV 1.11.72
- **Recents count, convert frame, Discord logo** — the Spotify Recents mirror now runs off the Connect snapshot every second and starts as soon as the Spotify id resolves (before, it was only told on play/pause, skipped once with no id, and was never asked again, so no count landed); convert-to-video rejects square cover / art-track twins during resolve so the real official music video is picked, else the official lyrics video, else nothing; the Discord card small logo (wavr or Spotify, per the toggle) now comes from hosts Discord can fetch so the badge actually shows. App text and release notes are in English. Device test pending.

### Android / TV 1.11.71
- **Mirror back, search fixed, instant album art** — the Spotify Recents mirror option and its on-play wiring are restored (they were missing in 1.11.70, so the count never ran), search runs one cached/single-flight request with the official song first instead of duplicate requests tripping Spotify rate limits into empty results, convert-to-video retries stream resolves while keeping the official-video-only rule, the image cache survives updates so album art appears right away, and Discord settings gain a "Spotify logo on card" toggle (wavr badge by default). Whether each fix lands is confirmed only by device test — check Spotify Recents with the "mirror landed" log line, search "52" for 52 Bars first, the Winning Speech convert frame, instant art, and the Discord logo toggle both ways.

### Android / TV 1.11.70
- **Spotify Recents count, instant Home shelves** — plays now also count on Spotify with the Spotishit-style system (from the friend's repo, with permission and credit): a hidden Spotify Web Player page plays the song on command at barely-there muted volume, skips ads, pauses in step and retries up to three times, so Spotify Recents should show the played count like Spotishit. Home shelves come from a snapshot so Home opens instantly. Whether the count lands is confirmed only by device test — check Spotify Recents and the "mirror landed" log line.

### Android / TV 1.11.68
- **Discord login, Connect and video frame rework** — Discord login is reworked to land straight on your account with the playing card, Spotify Connect stays active alongside playback, convert-to-video shows the official video frame instead of stuck album art, Home opens faster with your Spotify profile photo, and album pages retry quietly instead of showing a timeout error.

### Android / TV 1.11.67
- **Discord login fixed, faster start** — Discord login now goes straight to your account and the playing card shows with album art, progress and a Play on Spotify button. Convert-to-video only plays the official music video (or official lyrics video), playlists show instantly from cache instead of a busy wait, Recently played shows when you listened, and the Explore tab is gone so the bottom bar responds right away.

<details>
<summary><b>Older releases</b></summary>

### Android / TV 1.11.54- **Lossless actually gets asked, artist pages open fast** — Spotify-matched songs no longer skip the Qobuz/Tidal/Monochrome lookup, sources are asked wherever they sit in your order, and the log now shows the direct lookup. Artist pages load in parallel with Albums / Singles & EPs / Compilations shelves, Recently played fills on Home and in its box, Spotify rate limits pace and retry instead of showing raw errors, and Discord's Listen on Spotify opens the exact track.

### Android / TV 1.11.52
- **Discord presence stays, 429s retry** — the Discord card no longer cancels when the quality line changes; artist pages and search wait out Spotify rate limits and retry instead of going empty. Tidal/Qobuz sessions renew silently instead of asking to verify, Getting things ready shows honest ticks, and the login sheet stays wavr black-gold.

### Android / TV 1.11.47
- **Premium Connect Spotify login** — real album art orbiting the wavr ring in SF Pro, bottom-sheet sign-in (email & password, email code on Spotify's own page; sign in once, no name page, no background popup), Spotify connected account row, Almost there toggles, then Getting things ready with honest source states and a soft Japanese zen flute loop (mute on the login screen).
- **Spotify catalogue that fills in** — live search as you type, Home and Explore shelves (Recently played, Charts, New releases, Trending and categories), your playlists and Liked Songs as a normal playlist. Official video only — no extra login anywhere. Sources show FLAC Bridge Multi, Qobuz, Tidal and Monochrome with Hi-Res badges; downloads happen only when you press download.

### Android / TV 1.11.46
- **Connect Spotify** — welcome is name, then Connect your Spotify account (email & password, email sign-in code, all on Spotify's own login page; sign in once, session re-minted silently), Almost there optional toggles with no background popup, then Getting things ready with honest source states. Home shelves: Recently played, Top artists & tracks, Charts, New releases for you, Popular radio. Library recents with Liked pinned first. Signed-out Home/Explore/Library/Search/Radio present Spotify only, never a fallback catalogue; the official-video convert rule is unchanged.

### Android / TV 1.11.42
- **Monochrome lossless and video lyrics** — slow Monochrome searches no longer miss the upgrade window, and lyrics stay in sync in video mode.

### Android / TV 1.11.41
- **Monochrome lossless** — a slow-but-found FLAC is no longer discarded; it keeps its cache and retries, with less early-track bandwidth contention, so lossless can still take over instead of staying on opus.

### Android / TV 1.11.40
- **Playback hotfix** — expired stream links are no longer handed to the player, streams that get refused retry preferring IPv4, and slow-starting songs warm up a second source alongside the first (playback ideas reimplemented in wavr's own code).
- **UI glitch fix** — the white sheet that overlapped page transitions, search and Settings is gone, and the REPLAY pill no longer loops its letters.

### Android / TV 1.11.39
- **Official video and smoother playback** — Bulleya official-only video selection (official MV first, then official lyrics video), plus Barbaad lag/buffer/seek and long-press fixes.
- **Video and queue** — video minimize/expand glitch fix, wavr side panel, and a playlist queue fix.

### Android / TV 1.11.38
- **Official video, quality and lyrics** — official-video selection fixes, steadier HD video quality, and lyric-sync fixes.
- **Lossless playback and sessions** — Monochrome FLAC playback and Tidal/Qobuz session-renewal fixes.

### Android / TV 1.11.37
- **Animated album art and Monochrome lossless** — fixes for animated cover art getting stuck on “searching”, and for Monochrome FLAC upgrades not taking over playback.

### Android / TV 1.11.36
- **Sharper album-art loop and video** — higher-quality streams for the animated cover loop and video playback, so HD looks less blurry.
- **Monochrome lossless** — further session handling fixes so the playback session can start.

### Android / TV 1.11.35
- **Poster theme, easy to find** — Player theme now sits at the top of Settings → Appearance, with Poster as the second option.
- **Lyrics sync and Monochrome lossless** — video-mode lyric timing and Monochrome session handling fixes.

### Android / TV 1.11.34
- **Poster player style** — a new Poster theme for the player (Settings → Appearance → Player theme → Poster), inspired by ReChord.

### Android / TV 1.11.33
- **Official video, from the artist's own list** — convert-to-video now checks the artist's Videos shelf first, so the real official video (or the official lyrics video when there is no music video) plays instead of a third-party upload.
- **Search puts the official song first** — the original track ranks above sped-up, slowed, karaoke and cover versions.
- **Monochrome lossless, convert lyrics sync and cover fallback** — session handling, mid-song convert-to-video lyric sync, and no blank cover when a video frame is late.

### Android / TV 1.11.16
- **Album art loading** — cover art loads reliably again instead of staying blank or stale.
- **Animated art, faster** — animated / 3D art arrives without the long wait.
- **5–6 second clip fallback** — where a song has no animated or 3D art, a short Spotify-style clip from the song's video plays in its place.

### Android / TV 1.11.9
- **Full-screen album art is back** — animated Apple Music / Spotify clips fill the player, with an Animated | Simple art option in Settings.
- **No more stale art** — the cover always matches the song; high-res covers for video tracks, local files show their own embedded cover.
- **Convert to video fixed** — official video only, no thumbnail flash, retry instead of a permanent "not available".
- **Sessions stay signed in** — Tidal/Qobuz renew quietly instead of expiring mid-song.
- **Artist pages** show the artist's own releases only.

<details>
<summary><b>1.11.7</b></summary>

### Android / TV 1.11.7
- **Lyrics, lrc.red first** — every provider is searched, with the last fallback only when nothing else answers.
- **Convert to video, official only** — no third-party covers, starts instantly without a thumbnail flash.
- **Animated clips found again** — Canvas search fixed, clips loop; album art changes instantly on next.
- **Lossless that stands alone** — Tidal works without Qobuz; Qobuz sessions no longer expire in minutes.
- **New: Monochrome FLAC** lossless source, independent of Tidal/Qobuz.
- **New: Smart Crossmix** — transition styles, length presets and DJ stunts in Player Settings; art transitions on by default.

</details>

<details>
<summary><b>1.11.4</b></summary>

### Android / TV 1.11.4
- **Spotify Wrapped, fully animated** — ripple-wave story, count-up minutes, trading-card top artists, countdown; Apple Music Replay reel and the premium wavr glass/SF style alongside.
- **Album art transition fixed** — tapping next with animated art playing swaps instantly, no stale or late-reversed artwork.
- **Lossless honesty** — if a Tidal/Qobuz session truly expires, wavr says "verify again" instead of sitting on "Upgrading quality"; single-version matches accepted.
- **Menu back in original order**, animated-clip status always shown ("No animated clip found for this song" when there is none).
- **Backup onboarding** — "Keep your Wrapped safe" Drive backup step, auto-restore on reinstall, exports named `wavr-backup-…`.

</details>

<details>
<summary><b>1.11.3</b></summary>

### Android / TV 1.11.3
- **Lossless in seconds** — Tidal/Qobuz sessions renew properly, no more repeated verification, quality upgrade no longer takes half the song.
- **Lyrics instantly** — the first good answer applies right away instead of waiting on slow providers.
- **Wrapped in 3 styles** — Spotify story, Apple Music Replay reel, and the premium wavr style.
- **Wavr Connect** — send playback to the desktop app and remote-control it from the phone.
- Full 3-dot player menu (Upgrade quality, Lyrics, Best Part, animated art, Equalizer, Listen Together…), animated-art menu fixed.

</details>

<details>
<summary><b>Older releases (1.0.15 – 1.11.2)</b></summary>

**Android**
- **1.11.2**: iPhone-style lock-screen clock, working lock seek bar, quiet Tidal/Qobuz session renewal, much faster lyrics, fast convert-to-video with synced video lyrics, update popup fixed; TV logo/banner/splash, visible transport buttons, ready lyrics.
- **1.11.1**: Liquid Glass bar by default, faster automatic lossless, faster lyrics, Smart Radio, Spotify playlists queue properly, lock-screen player off by default.
- **1.11.0**: Tidal/Qobuz lossless arrives (verify once in Settings → Sources), Apple-style lock screen with tap-to-expand synced lyrics, smooth art transitions. Verified on the owner's phone: Hi-Res Lossless playing.
- **1.0.15 – 1.0.26**: in-app updater fixes, Song/Video switch and convert-to-video groundwork, lock-screen player, "Hide AI songs" (community [AiSList](https://github.com/Override92/AiSList), fetched at runtime, credited in NOTICE), artwork dissolve on track change. Several of these were CI builds marked unverified at the time.


</details>

---

</details>
---

<a id="faq"></a>

## FAQ

**Is wavr free?**
Yes — free and open source under GPL-3.0. No ads.

**Where does the music come from?**
Your Spotify library is the catalogue. Matching tracks play lossless /
Hi-Res where a source is available, with a standard-quality fallback
otherwise. wavr does not host music itself; Spotify sign-in brings your
playlists and Liked Songs into wavr.

**How do I turn on lossless?**
*Settings → Sources* → turn on Tidal or Qobuz → finish the one-time
verification. After that it just works and renews itself.

**Where is the desktop version?**
It has moved to [flamex111/wavr-desktop](https://github.com/flamex111/wavr-desktop).

---

<a id="contributing"></a>

## Contributing

Bug reports, feature ideas and pull requests are welcome.

- Read [CONTRIBUTING.md](CONTRIBUTING.md) before opening a pull request.
- Be kind: [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md).
- Security problem? Do not open a public issue — see
  [SECURITY.md](SECURITY.md).
- Found a bug? [Open an issue](https://github.com/flamex111/wavr/issues)
  with your platform, wavr version and what you tapped.
- Release news and help: [Discord](https://discord.gg/s6CJGHwfEP) ·
  [Website](https://flamex111.github.io/wavr/)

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

## Licence

wavr is free software under the **GNU General Public License v3.0**. See
[NOTICE.md](NOTICE.md), [ADDITIONAL.md](ADDITIONAL.md) and
[LICENSE](LICENSE).
Anything you build from this repository stays under GPL-3.0 and keeps these
notices.

wavr is not affiliated with Spotify. Use it at your own discretion and
follow the terms of the services you sign in to.

## Disclaimer

wavr is an independent, non-commercial project made by its contributors,
under the GPL-3.0 licence. It is not made, endorsed or sponsored by
Spotify, Last.fm or any music label or artist, and all names and logos
belong to their owners.

wavr does not host, store or sell any music. Songs, album art and lyrics
come from third-party services at the moment you play them, and what you
can hear depends on those services and on your own account and country.
You are responsible for following the terms of every service you sign in
to and the copyright rules where you live. The software comes with no
warranty, as the GPL says, and the contributors are not liable for how it
is used.

<div align="center">

<img src="docs/assets/1-wavr-badge.png" alt="wavr" width="90" />

**FEEL EVERY FREQUENCY**

</div>
