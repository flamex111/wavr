# wavr desktop 1.11.55 follow-up: phone login badge local resource + album cover disk-cache/error-rotate; desktop login remains sp_dc paste, no desktop onboarding.
# wavr desktop 1.11.55: shared Qobuz/Tidal silent first-time bootstrap (no verify UI, captcha backoff persisted), Monochrome session prewarm/state logs, FLAC upgrade landing inside warmed buffer + stay on own-duration match; phone Tension Opus fix, Discord sent/failed log. Spotishit behaviour, author permission + credit. Search/Library YouTube Music/Google text erased (shared strings), Podcasts/Audiobooks search/home fallback no raw browseSection error, artist sections data shared. UI/theme unchanged.
# wavr desktop 1.11.54: shared Spotify catalog parity with phone — fast artist page (parallel discography, Albums/Singles & EPs grouping), Recently played REST-first with fallbacks, Pathfinder pacing + one 429 retry; phone Discord Listen-on-Spotify track resolve. Spotishit behaviour, author permission + credit. UI/theme unchanged.
# wavr desktop 1.11.53: Spotify match is an audio track (isVideo=false, Spotify title/artist/duration win) so lossless is always asked, Spotishit behaviour with author permission + credit; phone Wavy Opus fix (lossless trio asked regardless of source order, cache/crossfade second look, sources all ON again). UI/theme unchanged.
# wavr desktop 1.11.52 fix: fix15 patch anchor rebased to the Spotify share comment (desktop #143 failed at fix15 WavrAppState apply); no UI/theme change.
# wavr desktop 1.11.52: TrackMatcher official-video evidence (hasOfficialVideoEvidence/isLabelOfficialVideo) now on desktop so convert-to-video compiles and tiers label/VEVO official video above catalogue twins; Spotify home/search signed out too (anonymous token, live typeahead, empty search is not a sign-in wall); Tidal/Qobuz rows silent — no verification text, sessions renew silently; YouTube sign-in/Google banner and charts label erased (Spotify sign-in, Charts); dead YouTube home/search paths removed. Desktop Spotify login remains sp_dc paste; Discord presence code is not in this snapshot (share/Discord link already Spotify).
# wavr desktop 1.11.51: Spotify catalog/sources Spotishit-style with author permission + credit (shared catalog), UI/theme unchanged; phone Discord-all, login albums, zen music.
# wavr desktop 1.11.50: signed-out Spotify public home (anonymous token), Podcasts/Radio/Artists shelves, 429 cooldown cap; phone Recently/Discord fixes.
# wavr desktop 1.11.49: Discord Listen on Spotify + Spotify share link + lossless-first playback mirrored; phone login intro/outro reference flow.
# wavr desktop 1.11.48: phone login real album covers + colourful badge centre notes — desktop unchanged.
# wavr desktop 1.11.47: phone login reference-video layout (gold ring draw, real album orbit, bottom sheet, zen flute loop) — desktop login remains sp_dc paste, no desktop onboarding change.
# wavr desktop 1.11.46: Connect Spotify flow mirrored in shelf names (Recently played, Top artists & tracks, Charts, New releases for you); desktop login remains sp_dc paste.
# wavr desktop: Spotify-only presented catalogue (shared with phone 1.11.46)

- Signed-out Home/Search present Spotify sign-in/sections only; Spotify failure no longer falls back to YouTube shelves/search. YouTube stays internal for official-video convert. Desktop Spotify login is still sp_dc paste in Settings.

---

# wavr desktop: Spotify primary catalogue (shared with phone 1.11.44)

- Spotify is the primary catalogue when connected (idea credited to Spotishit by obeliskbots, AGPL-3.0 — reimplemented, no code copied): Home (recently played, top tracks, your playlists, saved albums, followed artists) and Search (songs/artists/albums/playlists) read from Spotify; Spotify playlist/album/artist pages open and match in wavr; the heart also writes to Spotify Liked Songs. YouTube stays only for the official music/lyrics video convert (strict wavr rule, unchanged) and audio fallback.
- Desktop login gap, stated plainly: there is no in-app Spotify login window on desktop yet. Paste your `sp_dc` cookie in Settings -> Spotify; it is stored with desktop settings and the bearer is silently re-minted from it. Minting is best-effort (Spotify may demand the web player's TOTP proof, which desktop cannot produce without a WebView minter) — on failure Home/Search fall back to the old catalogue, logged.
- Play-count mirroring is phone-only in this round (hidden muted Web Player); desktop has no WebView to mirror in, so no desktop play-count claim is made.
- Lossless Sources: FLAC Bridge Multi is labelled phone-only (desktop has no addon bridge host yet); then Qobuz, Tidal, Monochrome in Settings.
- Live album art is Apple Music animated art, then Spotify Canvas, else static; no video-loop/Tidal/community fallback. Convert to video official rule unchanged. Automatic lossless download on proved FLAC is phone-only this round; desktop Monochrome still has no challenge minter.
- 1.11.43 smart shuffle artist spacing preserved unchanged.

---

# wavr desktop: smart shuffle artist spacing (shared with phone 1.11.43)

- Shuffle next no longer lands on the same primary artist twice in a row when the queue offers anyone else (idea from Spotishit by obeliskbots, AGPL-3.0 — reimplemented, no code copied, credit to Spotishit).

---

# wavr desktop: Monochrome slow probe retry (shared with phone 1.11.42)

- Video-mode lyrics sync (Barbaad): very strong measured near-zero alignment accepted despite onset disagreement, so no invented intro offset; correct sync untouched.
- A timed-out Monochrome FLAC probe retries once slower before giving up (Barbaad). Desktop Monochrome still has no challenge minter.

---

# wavr desktop: Monochrome audition retry (shared with phone 1.11.41)

- Slow-but-proved lossless audition keeps its cache and retries once instead of discarding the found FLAC; header warm skipped early in track; Monochrome ranges 256kB.

---

# wavr desktop: playback hotfix (shared with phone 1.11.40)

- BitChord v1.11.1 hotfix ideas, reimplemented (GPL-3.0, credit to BitChord): expired stream URLs are never handed out or served from cache, and after a stream refusal the shared transport prefers IPv4 for the session. Note desktop media bytes are fetched by mpv, which resolves DNS itself, so the IPv4 preference covers minting/probing here.
- Already present and unchanged: fresh-stream retry on refusal, official-video-only rule, background-vocal/syllable lyrics.

---

# wavr desktop: macOS + Linux builds, Windows player hardening (shared with phone 1.11.39)

- macOS .dmg (Apple silicon + Intel) and Linux .deb + AppImage + portable tar.gz now build in the same desktop workflow as Windows MSI/EXE, BitChord-PC style. All unsigned: Windows SmartScreen "More info -> Run anyway", macOS right-click -> Open (or Privacy & Security -> Open Anyway). First macOS/Linux builds are best-effort and never block the Windows release.
- macOS/Linux need mpv installed for playback (brew install mpv on macOS, your distro mpv package on Linux); Windows keeps its bundled, SHA-256-pinned mpv.exe + libmpv-2.dll, now verified inside the packaged app before publishing so a missing player binary fails the build instead of shipping a mute player.
- Package version is stamped from the build run number (1.0.<run>, matching the desktop-build-<run> tag); the old version sed anchor had gone stale.
- A portable Windows zip is always published, and one SHA256SUMS.txt now covers every release asset.
- Side panel, Apple-Music style with wavr branding: Search / Home / New, Library (Recently Played, Artists, Albums, Songs, Made for You, Downloads), Playlists (All Playlists, Liked Songs), Profile + Settings, with smooth animated selection.
- Windows player: a refused/expired stream now re-resolves once and resumes where it died instead of stopping on an error; seek is exact (no keyframe jump aage-peeche), clamped inside the track, and a seek asked while mpv is still starting lands on load instead of snapping back; a dead mpv pipe no longer reads as connected. Queue: mpv's double end-of-track signal no longer skips a song; autoplay radio prefetches earlier.
- 3-dot menu panel is more transparent frosted glass. Karaoke toggle in the lyrics panel (centre-cut vocal reduction in mpv) over the word-synced lyrics; clicking a lyric line still seeks.
- Official video hard rule: official music video first, else the official lyrics video, else nothing — no third-party, catalogue or visualizer substitute. Film-label uploads like Bulleya (Full Video) on SonyMusicIndiaVEVO (wTgrZE9RWNY) are now admitted by the tight label gate instead of the catalogue upload (9MhxA1pafso) playing; the artist-shelf audio/visualizer floor no longer substitutes in video mode, and a track only self-certifies as its own official video on YouTube's own OMV answer.

---

# wavr desktop: Bulleya official video + Monochrome upgrade shelf (shared with phone 1.11.38)

- Official video: Bollywood label "Full Video" uploads admitted under the tight label gate (Bulleya -> SonyMusicIndiaVEVO wTgrZE9RWNY), artist Videos shelf checks up to three credited artists, wanted take markers (reprise/remix) must be present in the candidate, lyrical videos are lyrics-fallback only, never the music video.
- Extraction under a 1080p cap keeps asking sharper clients instead of accepting the first 720p.
- Upgrade: matched lossless stream is shelved the moment the search answers, same-track reselection no longer cancels its own hunt, cancelled hunts don't block re-entry, no-swap-point streams are shelved and re-offered instead of discarded. Desktop Monochrome still has no challenge minter.
- Tidal/Qobuz session: renewal throttle yields when the end is imminent and a session up to a day past its stated end is still silently refreshed/re-bootstrapped (Laya approach) instead of demanding captcha.
- Phone-only in this round: video stall/commit-seek discipline, held-HD cache, lyrics provisional offset + measurement retry. Desktop video-mode lyric transform still lags phone.

---

# wavr desktop: animated-clip searching budget + Monochrome upgrade proof (shared with phone 1.11.37)

- Canvas lookup has a hard ~9s budget and the menu searching state settles on it (bloodline stuck searching); late passes continue in background.
- Artist-shelf official-audio/visualizer floor for the loop when no music/lyrics video exists (never displaces a found music video).
- Upgrade audition: header warm capped 256kB and hard-abandoned after 1.5s, audition seeks to live position, proved-but-slow FLAC accepted instead of discarded after 71s. Desktop Monochrome still has no challenge minter.

---

# wavr desktop: higher picture quality (shared with phone 1.11.36)

- Extraction no longer accepts a 360p stream under a 720/1080p cap while a sharper client is still unasked (quality floor with fallback).
- Phone-only in this round: held HD really asks 1080p, album-art loop asks 1080p / best Apple variant, Monochrome Turnstile check runs in a real-sized view with a tap sheet if needed. Desktop Monochrome still has no challenge minter.

---

# wavr desktop: Poster theme discoverability + Monochrome session (shared with phone 1.11.35)

- Video lyrics sync: duration-prior alignment ported from phone (exes near-zero alias rejected, prior lag scored, #alt substitute never measured as video) plus convert position-reset guard.
- Poster is now the second Player theme option and Settings search finds it by "poster" (Settings -> Appearance -> Player theme -> Poster).
- Player theme now sits second in Settings -> Appearance, right under Theme and above Font (it was buried about 13th, so Poster read as missing), with Poster as its second option.
- Monochrome lossless: shared detached session mint, 60-second mint backoff stamped at failure (was five minutes), session usable until a minute before expiry (was 30), every session/stream null logs its reason, and an upgrade second look blocked only by the session is deferred once instead of burned.

---

# wavr desktop: Poster player style (shared with phone 1.11.34)

- Poster player theme mirrored from the phone build (Settings -> Player theme -> Poster on portrait windows; landscape/tablet/video/lyrics/queue keep the existing player). Adapted from ReChord's Poster style (GPL-3.0), based on the Poster concept from Mochy Music by @realidkroo; credited in NOTICE.

---

# wavr desktop PRERELEASE: Fix 7 to Fix 10 (UNTESTED, compile-checked in CI only)

Prerelease for testing only. Not the recommended Windows download; build 25 (1.0.7) stays the current one. Nothing here has been run on a real Windows PC.

Fix 9 (mpv IPC), on top of Fix 7 and Fix 8:
- The player now retries the connection to mpv for up to 15 seconds instead of giving up early.
- A real connect failure is logged instead of being swallowed.
- Compile-checked only. Whether it fixes the Windows playback problem is untested.

Fix 10 (fallback audio):
- If mpv cannot start or its pipe never connects, playback switches to a built-in JavaFX audio backend (OpenJFX 21.0.4 from Maven Central) so songs still play.
- The installer grows by about 15-20 MB.
- The fallback has no EQ (speed, volume, seek, mute and crossfade are mapped). Never run on a real PC.

Includes everything in the previous Fix 7 + Fix 8 prerelease (cover and lyrics prefetch, AutoPlay retry, crash log, mpv pipe fix, crossfade handoff).
- Updater note: the in-app updater counts prereleases, so existing installs are offered this build.
- Unsigned, so SmartScreen may warn. mpv is bundled as before.

---

# wavr desktop: bundle 3 (unsigned build)

Adds, all opt-in unless noted: 30 lyrics themes + Settings picker, app-wide glass look (Obsidian/Bone), EQ + playback extras, scrobbling (ListenBrainz, Last.fm), Discord Rich Presence (wavr app id 1579825880635670591), Listen Together tab, downloads with offline synced lyrics, Taste Evaluation tab, SponsorBlock, UI zoom, tray/notifications/mini player, Windows media keys/SMTC/autostart/keep-awake/Mica, hover + SAVED list polish, per-theme crossfade length (mixing stays ON by default).

Default home, default lyrics look, app icon (kris's current one) and installer size are unchanged.

## UNTESTED (compile-verified only; never run)
- Windows-only: media keys + hotkeys, SMTC overlay, autostart, keep-awake, Mica, tray, notifications.
- Live network features: Listen Together against the relay, Discord, Last.fm (needs the user's own API key), ListenBrainz, SponsorBlock, downloads + offline playback.
- Audio results: EQ, speed, normalise, per-theme crossfade length (applied to mpv, never heard).
- Zoom, mini player, tray menu (not screenshot-checked); Spinning Record animation.
- Listen Together syncs track/position only (no shared queue).

## Added on the wavr side before release
- Discord presence: shows the new song right away on track change, no clear while the next track buffers (pause clears after 4 s), re-sent once the duration is known, status line shows the song, "Visit wavr" button. Compile-checked in CI only, never run against Discord.

- Login album-art + SF Pro style round mirrored in notes; desktop has no onboarding orbit.

Desktop build fix: rebased handoff1/fix8 patch anchors (Spotify imports) so desktop-installers patch stack applies; Spotify home (Recently played first), wavr UI/theme unchanged.
