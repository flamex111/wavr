# Notices

wavr is free software, released under the GNU General Public License v3.0 (see the LICENSE file).

## Copyright

- Copyright (C) 2026 Kushagra Singh (kushagrasinghx) and Wavr contributors. wavr is a modified version of [Wavr](https://github.com/kushagrasinghx/Wavr). The shared player code (`shared`, `sharedUi`) and the Android app are Wavr code, used under GPL-3.0.
- Modifications Copyright (C) 2026 flamex111 and the wavr contributors: the wavr interface and brand, Spotify login and playlist import, the Classipod interface, and the changes applied by the `Build wavr APK` workflow.
- The lock-screen player (`LockScreenActivity`, its settings row and screen-on trigger) is ported from [Laya](https://github.com/impin2rex/Laya) (GPL-3.0) and adapted to wavr; its lyrics come from wavr's own lyrics code.
- The Tidal/Qobuz session reminders (`LosslessReminders`, `LosslessReminderAlarms`) and the live-album-art / video-lyrics clock approach are ported from [Laya](https://github.com/impin2rex/Laya) (GPL-3.0) and adapted to wavr.
- The song-change artwork dissolve (`SongChangeReveal`) and the "Hide AI songs" filter (`AiSongs`) are ported from [Laya](https://github.com/impin2rex/Laya) (GPL-3.0) and adapted to wavr.
- Live album art follows the Live Album Cover approach of [Lyricify](https://github.com/WXRIW/Lyricify-App) by WXRIW / XY Wang (CC BY-SA 4.0): Apple Music album-level motion artwork (`editorialVideo`) first, then Spotify Canvas, then a loop of the official video. Lyricify's exact Live Album Cover code is not open source; wavr's implementation is its own, adapted from that approach and from the Apache-2.0 [Lyricify-Backgrounds](https://github.com/WXRIW/Lyricify-Backgrounds) dynamic-cover idea.
- Hide AI songs uses the community list [AiSList](https://github.com/Override92/AiSList) (aisloplist.com), licensed CC BY-NC 4.0. The list is downloaded at run time and is not bundled with the app.
- The Windows desktop module (branch `desktop-krishna`, `desktop/`) is the work of Krishna Vijay. It is not merged into this branch and is published separately under the same GPL-3.0 licence.

- The Poster player style is adapted from the Poster style in [ReChord](https://github.com/dabestakoh/ReChord) (GPL-3.0), itself based on the Poster concept from Mochy Music by @realidkroo (GPL-3.0); wavr's implementation is its own subset against wavr's player controls, with no SF Pro fonts. See NOTICE.md.

## LastWave (Discord presence)

Discord presence is published through the Discord app's own Android RPC service
(`com.discord.socialsdk.rpc`), not to Discord's gateway. The AIDL stubs under
`app/src/main/java/com/discord/socialsdk/rpc/`, the transport with its package
discovery and bind/handshake (`DiscordIpcTransport`) and the shape of the
activity frame are ported from **LastWave**
(https://github.com/Clash-Projects/LastWave-Native), Copyright (C) 2026 LastWave
Authors, GPL-3.0-only, and adapted to wavr. wavr's own card content, logging and
playback wiring are its own.

## Fonts and bundled components

- Vazirmatn font: SIL Open Font License 1.1. The licence text is in `sharedUi/src/commonMain/composeResources/files/OFL-Vazirmatn.txt`.
- Newsreader fonts (used by the Windows desktop module): SIL Open Font License 1.1, Copyright the Newsreader Project Authors (Production Type). The licence text ships with the desktop branch.
- SF Pro Display font files are inherited from the upstream Wavr project. They are Apple's fonts and are not covered by the GPL or the OFL. They are being replaced.
- Signalsmith Linear and Signalsmith Stretch (native audio code): see `native/third_party/*/LICENSE.txt`.
- DSD/DST decoder (`app/src/main/cpp/dsd/dst`): LGPL-2.1, see its NOTICE.md and COPYING.LGPL-2.1.
- mpv is used by the Windows build as a separate program the user installs. It is not bundled.

## Spotishit (Spotify Connect)

The Spotify Connect device code under `app/src/main/java/com/music/wavr/data/spotify/connect/`
is ported from **Spotishit** (https://github.com/obeliskbots/spotishit), Copyright (C) 2026
Spotishit contributors, licensed under the GNU Affero General Public License v3.

Ported with the author's permission, given to the wavr author in December 2026. wavr's own
licence therefore moved from GPL-3.0 to AGPL-3.0: see `LICENSE`.

Ported: the Spotify Connect dealer connection, the device-state protobuf encoder, the cluster
and remote-command parsers, the connection state machine and the session coordinator.
Rewritten for wavr: the player bridge, the app-level manager and all UI. No Spotishit
interface or visual design is used; wavr keeps its own black-and-gold look.

wavr is not affiliated with YouTube, Google, Spotify or Tidal.

This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU Affero General Public License for more details.

Source code: https://github.com/flamex111/wavr
