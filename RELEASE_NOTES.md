# Release notes

The newest section below becomes the "What's new" text of the next
GitHub release (and the in-app update popup). One bullet per line.
Add a new `## vX.Y.Z` section at the top for each release; the build
reads only the first section. A `notes` workflow input, if given,
overrides this file.

## v1.12.10

- **New Liquid Glass UI**: Completely refreshed glassmorphic design across Home, Search, Library, Settings, Account, Extensions, Listening History, Drawer, and Bottom Dock with smoother animations, refined depth, and crisp spacing.
- **Updated Wavr Logos Everywhere**: Replaced old icons with the new silver/chrome Wavr mark across the app launcher icons (adaptive & monochrome), opening animation, Home header, navigation drawer, Library, Account, widgets, notifications, and lyrics share cards.
- **Cleaner Opening & Login Flow**: Single animated Wavr logo with SF Pro wordmark on an obsidian backdrop, instant launch splash with no double-logo flash, and no Home screen flash before login.
- **Refined Light Theme**: High-contrast light palette (`#F6F8FC`), crisp black Wavr logos on light surfaces, readable song titles/metadata, and adaptive frosted glass pills and cards.
- **Player, Dial & Legacy Controls Polish**: Realigned bottom bar and player controls, symmetric frosted capsule buttons, audio quality badge (`Hi-Res` / `Lossless` / `HQ`) and Lyrics Share pill inside the Dial player, strict official music video matching, and a cleaner lyrics source switcher.
- **Artist & Radio Upgrades**: Spotify-powered **Featured on** playlists on artist pages (with proper album artwork and frosted placeholders), Popular songs capped to 10 (5 shown with inline **See more** / **Show less**), multi-artist Liked-style fan heroes, and working Spotify mixes/radio in the Radio tab.
- **Faster & More Reliable Spotify**: Updated live Spotify query hashes, bucketed rate-limit cooldowns, single-flight fast search, stronger track/album parsers with fallback hashes, and 10× match parallelism so playlists and albums stop showing "No tracks".
- **In-App Updates & Cleanup**: Added an in-app updates toggle and live **Check for updates** row in Settings → About using the modern `ACTION_VIEW` installer, polished Google Drive backup cards, removed broken unbundled extension link rows, and temporarily hid Listen Together while a new system is prepared.
- **Animated Album Art on Dial Player**: Fixed animated cover art (Canvas / Motion Art) on the iPod-style Dial player by removing the nested key reset, using the direct non-pooled decoder, and smoothly fading out the still cover via `onCoverChanged`.
- **Frame-0 Radio & Mix Fan Hero**: Fixed the 1–2s straight-to-styled flash when opening Radio / Mix / Spotify playlists so `CacheFan` renders immediately from frame 0 with smooth `AnimatedContent` crossfading.
- **Background Notification Artwork Fix**: Added Coil-backed `WavrBitmapLoader` (`Dispatchers.IO`, `544px` cap, fallback URL support, safe byte downsampling) and cleared stale `playlistMetadata` on track transitions so the notification panel banner always updates in the background.
- **Lower RAM Usage & Background Audio Stability**: Scaled ExoPlayer buffers adaptively (`96 MB → 12/20/28 MB`, audition `48 MB → 10/16 MB`, back buffer `30 s → 12 s`), lowered Coil memory cache (`20% → 8%/12%`) and disk cache (`100 MB → 64 MB`), added `onTrimMemory`/`onLowMemory` cache cleanup, trimmed `fullBlurCache`, and switched to `WAKE_MODE_NETWORK` so background audio stops breaking up when the screen turns off.
- **Source Brand Badges & Link TV / Windows**: Added color-coded rounded brand logo badges to every working audio source, added **Link TV & Windows** pairing (6-digit code + QR on the same Wi-Fi) in Settings → Account, and removed leftover external app identifiers.
- **Android TV Liquid Glass Overhaul**: Updated TV launcher banner, splash, top bar, and app mark to the sharp chrome Wavr logo; switched TV Dark, OLED, Midnight, `TvGlass`, and the web remote to obsidian + ice-silver Liquid Glass; and redesigned the 10-foot **Link your phone** screen with a `Wavr TV` badge, 6-digit code tiles, live LAN IP status, `New code` action, and ZXing QR card.
- **TV/Mobile QR Pairing & Spotify-Only TV Setup**: Added an offline **Scan QR** camera scanner inside mobile **Link TV & Windows**, enabled local Wi-Fi HTTP pairing in release builds (`usesCleartextTraffic`), auto-fixed `IP.port` dot typos, validated the 6-digit pairing code & fixed Spotify token parsing on TV (`TvAuthServer` `/submit` + `/api/pair`), replaced all remaining TV **"YouTube Music"** Setup/Settings/Dialog/Web labels with **Spotify**, matched the TV Android 12+ splash to `#05070A`, and constrained pairing dialogs for tablet/4K layouts.
- **Podcasts, Like Button & Smoothness Fixes**: Fixed Spotify podcasts/shows opening as broken playlists by routing them through `spotify:show:` + `SpotifyCatalog.showEpisodes()` with a **Podcast** badge; fixed the Like button silently ignoring taps on Spotify-only Radio/Autoplay tracks by optimistically liking and resolving the Spotify track ID in the background; fixed UI lag and mid-playback skip crashes by removing aggressive `TRIM_MEMORY_RUNNING_LOW`/`BACKGROUND` cache wipes, restoring smoother Coil cache sizing (`10%/16%`) & `80ms` crossfade, synchronizing `ArtworkMeshBackdrop` caches, copying Media3 notification bitmaps in `WavrBitmapLoader`, adding `ACCESS_WIFI_STATE`, and tuning `BACK_BUFFER_MS` to `20s`.

## v1.11.86

- Discord the Metrolist way: connect Discord inside wavr once (Settings, Discord, Connect Discord in wavr) and the card goes straight to Discord, with no Discord app needed on the phone; without that sign-in the card still goes through the Discord app as before. The Spotify small-logo switch is now in Discord settings too, so the wavr logo can be picked on the wavr card.
- Liking a song puts it in Liked Songs at once, at the top of the Library list and the Liked Songs playlist, instead of only appearing after the next refresh. Un-liking takes it out at once too.
- Spotify Catchup: plays Spotify missed are sent afterwards for as long as you actually listened, never twice, with switches for Catchup, Use mobile data and Leave out advertisements. Advertisements are never sent as listening.
- Play counting holds at 0.5x to 2x speed, and the mirror books what it counted live so only the missed remainder is ever sent again.
- Lighter on the battery: background checks slow down while music plays and while the app is not on screen, and swiping wavr away closes it completely.
- A new playlist page: the cover folds away as you scroll, with Add, Edit with undo and redo, Sort, Select and Name and details, and every change shown at once.
- Liked Songs, Downloaded and Cached look like playlists too. Downloaded and Cached sort by extension, quality and size, and can show one extension's songs.
- Now Playing names the quality in one word (Lossless, Hi-Res Lossless or High quality), with a seal on verified files and a Lossy warning on files made from a lossy source. ALAC downloads are saved as FLAC with the same audio where the phone can decode ALAC.
- Home is arranged around New releases, and Music, Podcasts and Audiobooks open at once.
- Extension store: pick each extension's colour, install from a file, automatic checks, and Ak1ra 2.0. Server-backed extensions still need their server link added before they can play.
- The volume buttons control your music again in the background, and the Discord link is in About.

## v1.11.85

- New lock screen, exactly like the reference: animated artwork or the official video plays behind a blurred cover, behind the date and big clock, the sung lyric line crossfades under the clock, and a dark glass card at the bottom carries title, artist, seek bar with times, star, previous, pause, next, lyrics button, volume slider and the output device pill.
- Lyrics on the lock screen: tap the quote button for word-by-word synced lyrics over the blurred artwork, tap again to go back; with interactive lyrics on, tapping a line seeks to it.
- Search is instant, the Spotishit way (credit to Spotishit by obeliskbots, with permission): typing now asks Spotify's light suggestions service the moment each letter lands - no waiting timer, no queue behind other screens, and Search warms its connection when it opens, so songs appear as you type with no search press, no blank page and no long loading skeleton.
- Legacy is the default appearance again: an install that never picked a player theme opens in Legacy, while Dot Matrix stays available in Settings, Appearance, and a theme you picked yourself is kept.
- Discord card updates reliably: switching the Spotify card or small logo now redraws the card at once, identical cards are no longer re-sent until Discord drops the real update, a failed push retries once, and the card goes out as soon as a track is chosen so the sleeve is not late. With the Spotify card off, the wavr badge is served from a host Discord actually fetches, so the logo shows.
- Animated album art on Discord, as far as Discord allows: Discord only animates GIF, animated WebP or AVIF images on a Rich Presence card, while Apple motion art is HLS and Spotify Canvas is MP4, so those clips cannot animate there; when an animated image is already known it is used, otherwise the still sleeve is sent immediately instead of waiting on a canvas.
- Animated cover lookup can actually finish: Apple's token is warmed when the app opens, and the Apple/Spotify canvas searches are given time to answer in the background instead of timing out at 3-4 seconds before either could reply.
- Spotify play-count mirror stays on the right song: start commands are sent in order and a superseded start is dropped, so the page no longer lands back on the previous track, and a page that wanders to another song is paused and the wanted track is started again instead of being left.
- Lossless and High Quality get their chance: a fast lossy copy no longer cancels the lossless sources still searching, so a track asked for in Lossless waits a few seconds for FLAC before settling, instead of starting on Opus or HQ while Monochrome, Tidal or Qobuz were still looking.
- The package name is wavr everywhere it ships: phone, TV and watch now declare com.music.wavr in source, matching the package already installed, so updates and your data carry over as before.

## v1.11.83

- Hi-Res seek works: dragging the progress bar on a lossless or Hi-Res track now moves the song forward and back instead of doing nothing, and the audio no longer comes through distorted on those tracks.
- Search answers as you type: one fast search instead of two competing ones, results stay on screen while the next answer loads, and the official song still comes first.
- Play next and Add to queue work on every row: Spotify catalogue rows are matched to their audio first and then queued, instead of answering "No tracks here" or doing nothing.

## v1.11.82

- Clean text everywhere: the sampled dot type from 1.11.81 was hard to read, so headings, song rows, player title, times and lyrics are back in the clean SF font. Only the artwork keeps the dot rendering.
- Dot covers show the whole picture: home, search and library covers are no longer centre-cropped or washed into flat colour bands - the full artwork, in its real colours, at a finer dot grid.
- Lyrics are bright and readable again, with only a gentle fade away from the line being sung.
- Convert back to audio works: after Convert to video, converting back now returns to the audio version at the same position instead of reporting no audio version. The official video itself, 52 Bars and Mood lyrics are untouched.

## v1.11.80

- New Dot Matrix player theme in Settings, Appearance, Player theme: the cover rendered as a circle of dots with one red dot, dot-matrix song title, dotted progress with a red playhead, and big rounded play controls, in pure black and white.
- Lyrics in dots too: with Dot Matrix on, tapping lyrics shows the words as dot text, the sung words lit, the word being sung in red, and tapping a line still jumps to it. Word timing is untouched.
- Everything else stays: queue, shuffle, repeat, output, video and lossless work exactly as before, and the other player themes are unchanged.

## v1.11.79

- Premium home-screen widgets: five WAVR widgets in obsidian, ivory and silver, tinted with the playing album's own colours and signed with the cursive wavr. Signature 4x2 is the hero player with large artwork, progress and favourite; Mini 4x1 is one quiet row; Artwork 2x2 is the cover full-bleed; Immersive 4x3 adds progress times, shuffle and repeat; Now Playing 4x4 is the full dashboard with album and timeline.
- Widgets that actually play: play/pause, previous, next, favourite, shuffle and repeat drive the same playback as the app, notification and lock screen. Title, artist, artwork and progress follow the song, tapping the artwork or song name opens wavr on the now-playing screen, and every widget resizes.
- Widget gallery in Settings: preview all five widgets and add them to the home screen from inside wavr, with the manual route written out for launchers that need it.

## v1.11.78

- Straight into the opening: the static wavr splash before the animation is gone. Launch now opens directly on the black fabric, light writes the cursive wavr in the centre with the soft writing sound, and "Feel Every Frequency" settles below - no still logo sitting in front of it first.
- Lossless and Hi-Res play from the first note: a Monochrome FLAC (and the other lossless sources) now starts the song itself instead of arriving late as a mid-song swap after Opus, so there is no silent gap and no quality jump halfway in.
- Listening minutes count properly: the mirror page no longer falls behind and restarts while a song plays, so the minutes you listen actually add up, in wavr and on Spotify.

## v1.11.77

- The opening writes the word now: on the phone the light reveal showed a plain white strip where the cursive wavr should appear, because the mask that kept the silver inside the letters did nothing on that device. The reveal is now clipped to the letters themselves, so the pen writes wavr in silver light over the black fabric, centred, with the soft writing sound, exactly like the opening it was copied from.
- No more golden splash: the first frame was the old gold wavr before the opening started. It is now the same silver-ice wavr on black as the opening, and the app icon's wordmark matches it too, winter snow and all.
- Lossless plays from the first note the Spotishit way: wavr waited only 2.5 seconds for the FLAC chain before starting Opus, so Monochrome landed 40 seconds late as a mid-song swap with a hole of silence. The wait now matches the lookup budget, the next song resolves under the music, and if a swap ever does happen it only lands on audio already buffered ahead - never a silent gap. A cold tap on a slow lossless answer can take a few seconds to start; that is the trade for FLAC from note one instead of Opus first.
- Convert to video proves the picture before switching, the Spotishit way: the direct stream ladder runs first, square cover-art tracks are vetoed at every layer, and the artist's own Videos list counts as proof of the official video. No more black box for 25 seconds - either the official video frame plays, or the cover stays and the song never stops. Official video first, else the official lyrics video, else nothing; 52 Bars and Mood lyrics untouched.
- Listening minutes count without the mirror restarting: the page landing late was read as drift, so it seeked, restarted and realigned in a loop and no counted listen ever built up. Now the start echo, active-device check and settle window match the Spotishit process, the page reports as a desktop web player instead of a phone, and a seek that would restart the page is never repeated for that song.
- Extensions install and run without prompts: "Verify once" was the row misreading a session that was renewing by itself, and switching a source on opened a dialog before even trying silently. Sessions now settle in the background, switches tell the truth, JioSaavn and SoundCloud are on, and rows whose backend is not in wavr say so plainly in English instead of offering a fake install that asks for a link.

## v1.11.76

- Listening minutes actually count now, in wavr and on Spotify: the mirror page reports its position as an anchor that does not move between player events, and wavr read that anchor as the live position, so the page looked stuck at a few seconds and every alignment seek restarted it - Spotify registered the start in history but no counted listen ever built up. The page position is now extrapolated the way Spotishit does it (credit to Spotishit by obeliskbots, with permission; behaviour reimplemented), alignment only happens on the local tick with the same gates, and a seek that restarts the page stops further seeks for that song so the listen plays through and counts.
- Listening history minutes no longer leak: the stats snapshot shared live entries with the writer thread and a failed write was never retried, the tail of every pause or skip was dropped, and a video twin swap reset the play. History now shows minutes live, top artists and tracks carry their minutes, and the minutes line is always there in English.
- Convert to video is back: a converted song kept its catalogue audio id and named the official video separately, but that picture id was dropped when the song crossed into the player, so the picture resolved to the audio track's square cover, got vetoed, and the video disappeared on convert. The picture id now round-trips, the surface and menu ask about the picture that is actually shown, the direct picture ladder no longer rejects playable streams with a tail probe Spotishit does not have, and H.264 is picked first again. Official video first, else the official lyrics video, else nothing - same rule, and 52 Bars and Mood lyrics are untouched.
- Lossless Hi-Res works again: Qobuz and Tidal need one browser check before their session renews silently, but nothing in the app could open that check, so every play fell back to opus behind a switch that said Hi-Res. Tapping the row or switching it on now opens the one-time check, rows tell the truth (Verify once, or verified until a date and renews silently), and the silent bootstrap no longer stampedes. Monochrome is back at the top of Extensions with Qobuz and Tidal: its challenge minter was never attached to the activity, so it could never hold a session - that line is restored and the session is kept across restarts. Extensions that need an addon server link still say Add link; no link, no fake install.
- New opening: black woven fabric, a bass wave through the cloth, a thin silver line, then light writes the cursive wavr dead centre with a soft sound as each letter lands, and "Feel Every Frequency" settles below before the app fades in. Tap to skip; silent mode stays silent.
- The whole app now wears the opening's colours: black, silver and ice instead of black and gold, in the player, library, settings and login. Album colours, Spotify green, Discord and the winter snow are unchanged.

## v1.11.75

- Convert-to-video actually plays now: the picture comes straight from the player endpoint the way Spotishit fetches it (credit to Spotishit by obeliskbots, with permission; behaviour reimplemented) - no watch-page scrape and no heavy probe gate, which were both dying and leaving only a spinner and "Auto" in the quality sheet. One answer carries the stream and every height, so the quality list fills in too. Official video first, else the official lyrics video, else nothing - same rule, square covers still never play as video.
- Listening history is readable: its headings and rows were black text on the black background because that screen never asked for the theme colour. Now they use it, like every other screen.
- Discord card toggle works at once: flipping "Spotify card" now re-sends the card immediately instead of waiting for the next song, the preview in Discord settings shows the card you actually picked (real Spotify card or wavr card), and Spotify mode is the real card in full - name, album line, logo and only the Play on Spotify button, whatever older custom settings say. Turning it off brings the wavr card and badge back.
- Winter theme falls properly: more snow, bigger flakes with depth, a smooth continuous fall instead of a slow jump every cycle, and the festive lights at real size.
- Winter app icon: the launcher icon is now the wavr mark on its black ground with snow, festive bulbs and a Santa hat for Christmas and New Year. If you picked a different icon in Settings, App icon, switch back to Default to see it.

## v1.11.74

- Previous button after a search tap: the song that was playing now stays behind the new one, so pressing previous goes back to it instead of only restarting the song you just picked. The same carry-over applies when you tap a song in a list.
- Search history survives updates now, the way it does in Spotishit: searches are written to disk immediately instead of being queued (an update install killed the queued write), entries written by an older build are read one by one so a single changed row can no longer empty the whole list, and a mirror copy restores the history if the shared settings file ever comes back without it. Clearing search history yourself still clears it for good.
- Mixing (Automix) now works on every song: songs that arrived as a video row or were converted to video were silently refused a mix, so only catalogue rows blended. The next song is also prepared much earlier (18s before the fade instead of 4s), so a slow lossless/YouTube resolve no longer makes the mix miss, and Automix is on by default - turn it off in Settings if you do not want it.
- Listening history, like Spotishit: the History page now shows your local Stats, Top artists, Top tracks and History with the time each song played, with Clear all and a remove button on every row. It reads what this phone actually played, so it works without any sign-in.
- Search no longer shows "Spotify is busy": when Spotify asks for a wait, search now waits the full time Spotify named and retries by itself, up to three times, the way Spotishit does. You only see results, a little later - never the busy error.
- Discord card is the real Spotify card by default: "Listening to Spotify", the Spotify logo on the album art and only the Play on Spotify button. Turn off "Spotify card" in Discord settings to get the wavr card back.
- Extensions menu, like Spotishit: Discover, Lossless, Search and Installed tabs listing every extension (NoteBurner, Monochrome, SpotiFLAC, Ak1ra, Cyan, FLAC Bridge Multi, Qobuz, Tidal, LRCLIB Lyrics, JioSaavn, SoundCloud, Home Server WebDAV and more). The important ones are already installed and on, with their real switches; the rest install with their addon server link. Open it from the side panel or Settings.
- Convert-to-video frame, the thumbnail-stuck fix: the quality button now shows as soon as video mode opens (it used to appear only after the stream resolved, so a stuck resolve left just the thumbnail and no button), tapping quality restarts a dead picture instead of doing nothing, a load that never rendered is loaded afresh instead of being "resumed" forever, and resolve retries now back off past the 60-second miss stamp and keep asking while the video is wanted instead of giving up inside it. A refused/exhausted picture is no longer marked pictureless for the session. Official video first, else the official lyrics video, else nothing - same rule.
- Winter theme: gentle falling snow and festive lights over the app for Christmas and New Year, in wavr's black-gold look. Turn it off any time in Settings, Appearance, Winter theme.

## v1.11.73

- Recently played count, the actual root cause: a song with no Spotify id yet (a search/YouTube row) was looked up once, and if Spotify answered "busy" (429) that transient failure was cached as a permanent miss - the mirror skipped the song forever, Spotify showed only the phone device, and the Discord button fell back to a search link. The lookup now waits out Spotify's cooldown and retries, a genuine no-match is parked for ten minutes instead of forever, and a title-plus-runtime match is accepted when Spotify spells the byline differently. The next song in the queue is looked up ahead of its turn too.
- The mirror page now presents as a desktop web player, the way Spotishit does (credit to Spotishit by obeliskbots, with permission; behaviour reimplemented, no code copied): desktop user agent and Windows client hints, the phone's Connect device name, and session cookies as the web player sets them. That is the device that counts the play and shows with the laptop/web icon in Spotify.
- While the mirror page holds playback, wavr's own Connect device steps aside instead of stealing the active slot back every second, which paused the page and lost the count. The hold starts only when the page device actually starts, and stopping the mirror pauses the page and keeps it ready for the next song instead of reloading the whole player.
- Discord button opens the exact Spotify track once the lookup lands, instead of a search page.
- Convert-to-video frame: a stream probe that never got an answer (network shaped or timed out) no longer counts as a refusal - the stream is kept as a fallback and no miss is stamped against the retry. The NewPipe picture extraction's time budget starts when it actually runs, not while it queues behind audio extraction, and only a definitive empty/refused answer stamps a miss.
- Convert-to-video no longer cancels a slow-but-working picture resolve at 12 seconds and starts over one rung down; it joins the running resolve, and the lower retry runs only after the first resolve truly settles empty, with dead candidates invalidated first. Official video first, else the official lyrics video, else nothing - same rule.

## v1.11.72

- Recently played count, root cause found: Spotishit feeds its mirror the same snapshot every second, carrying the resolved Spotify id and the live position. wavr only told the mirror on play/pause, when a YouTube row had no Spotify id yet, so the mirror skipped once and was never asked again - no page, no "mirror landed", no Recents count (Supreme log). The mirror now runs off the Connect snapshot every second, starts as soon as the id resolves, and its log lines show in the exported log.
- Convert-to-video no longer picks a square cover twin: Old Money's twin (-K-WY0WRT48) was a catalogue art track, its stream proved 720x720 and the cover stayed stuck. "- Topic" channel and square-thumbnail art tracks are now rejected during resolve, so the real official music video is picked, else the official lyrics video, else nothing - same rule.
- Discord card small logo actually shows: the Spotify icon URL answered 400 and Discord left the badge circle empty from the Pages host. Both logos now come from hosts Discord can fetch, with the toggle on or off.
- App text and release notes are in English.

## v1.11.71

- Mirror wala option wapas Spotify screen par, aur count asal mein chale: is branch par mirror ka init aur play par chalane wala call hi gayab tha, isliye 1.11.70 mein mirror kabhi start hi nahi hua aur Recents count nahi hua. Ab dono wapas, toggle ke neeche haal bhi dikhta hai (Ready/Counting), page device turant report hota hai, dead page dobara load hota hai. Log mein "mirror landed" aur Spotify Recents mein count dekhna hai.
- Search par "52" No results nahi: typing aur typeahead dono ek hi search do baar bhej rahe thay, Spotify 429 laga deta tha aur woh khaali results ban jata tha. Ab ek hi cached/single-flight search, 429 par busy wala message ya purane results, aur official gaana pehle (52 Bars upar, sped/karaoke/cover neeche).
- Convert-to-video frame: stream resolve fail ho to ab teen baar dobara maanga jata hai, dead NewPipe URLs baar-baar probe nahi hote, aur probe-OK fallback dead failsafe ke peeche nahi rukta. Official video pehle, warna official lyrics, warna kuch nahi - wahi rule.
- Album art turant: har update par image cache saaf hona band, song-change reveal 2.6 second se 0.35 second. Art cache se pehle frame ke aas-paas aayega.
- Discord card par chhota logo choice: Discord settings mein "Spotify logo on card" toggle, default wavr badge hi hai, on karo to Spotify logo dikhega. Discord baaki jaisa tha waisa hi.

## v1.11.70

- Recently played count ab Spotify par bhi: Spotishit wala system lagaya hai (dost ke repo se, permission aur credit ke saath) - chhupa hua Spotify Web Player page gaana command se chalata hai, volume bilkul halka aur muted, ads skip, pause saath mein, na chale to teen baar retry. Isse Spotify Recents mein "songs played" count hona chahiye jaise Spotishit mein hota hai. 1.11.69 wala shelves snapshot feature jaisa tha waisa hi hai.
- Sach ye hai ki count pakka device test par hi hoga: Spotify Recents aur log mein "mirror landed" dekhna hoga.

## v1.11.68

- Home ab der se nahi khulta: pehle Home tab tak nahi dikhta tha jab tak sabse dheemi shelf (playlists/albums wali lambi library walk) khatam na ho jaye. Ab Home ek hi Spotify home request se banta hai jaise Spotishit mein hota hai (credit ke saath, code copy nahi), dheemi shelves 6 second par ruk ke purani wali dikha deti hain, aur last wala feed cache se turant aata hai.
- Profile photo aur naam ab turant: pehle Home ke upar purana YouTube wala placeholder dikhta tha kyunki photo YouTube account se pehle padhi jati thi aur Spotify profile der se aata tha. Ab Spotify photo+name disk cache se pehle frame par, peeche se fresh.
- Album par dabane par Spotify timeout wala error nahi: album read ab rate-limit par Spotify ke bataye time tak ruk ke ek baar dobara maangta hai jaise Spotishit karta hai, repeat open cache se turant, aur error aaye bhi to raw timeout text screen par nahi aata.

- Discord login ab sach mein connect hota hai: token check ka dusra hissa digits maang raha tha, jabki Discord token ka woh hissa digits hota hi nahi - isliye sahi token bhi har baar reject ho raha tha, login ke baad page chhup jaata tha aur account "Not connected" reh jaata tha. Ab check Wavr jaisa hai, login ke baad seedha account dikhega.
- Spotify Connect wapas: mirror page ke chalte device khud ko inactive bol deta tha, Spotify par koi active device hi nahi bachta tha aur Connect band lagta tha. Ab dono parallel chalte hain, device active rehta hai.
- Convert-to-video par frame: video stream frame na de to ab chaar baar fresh stream ek rung neeche se dobara maanga jaata hai, aur cover art 7 second mein chipakne ke bajaye picture ko poora mauka milta hai. Official video pehle, warna official lyrics, warna kuch nahi - wahi rule, square cover wala twin ab bhi picture nahi banta.

## v1.11.67

- Spotify playlists ab khulte hi dikhti hain: pehle app khulte hi Home ke saath-saath library ki bhi saari requests ek saath jaati thi, Spotify rate-limit (429) laga deta tha aur playlists 30-40 second baad aati thi, beech mein "Spotify is busy" aur khaali screen. Ab last wali list cache se turant dikhti hai, fresh peeche se hota hai, aur library ki requests Home ke baad jaati hain. Busy wala message sirf tab aata hai jab sach mein kuch na ho.
- Explore section hata diya: bottom bar se Explore button bhi gaya, uski category requests bhi band - wahi requests rate limit khaati thi. Bottom bar ab chaar button (Home, Radio, Library, Search) barabar saje hue, wahi black-gold glass, tap turant.
- Recently played mein timing: gaane ke neeche artist ke saath "2h ago" jaisa kab suna, woh bhi dikhta hai. Spotify ke played_at se aata hai; repeat plays ab chhupte nahi.

- Convert-to-video par video ab aata hai: Attention par ek square cover wala twin official video ki jagah aa gaya tha, stream probe OK hota tha par frame kabhi nahi aata tha aur cover hi dikhta rehta tha. Ab kamzor match official video wale jawab ka intezaar karta hai, square cover stream picture nahi banta, aur official music video pehle, warna official lyrics video, warna kuch nahi - wahi rule.

- Discord login ka purana flow wapas: login hote hi wavr token leke seedha Discord screen par account dikhata hai, Friends page nahi khulta. Pehle capture ki 12 koshish navigation hooks hi kha jaate the, token likhne se pehle hi koshish khatam ho jaati thi aur Friends page screen par reh jaata tha, account "Not connected". Ab login detect hote hi WebView chhup jaata hai aur token ke liye 60 second tak poll hota hai.
- Token capture ab alert() par nahi chalta: value evaluateJavascript ke result se aati hai, page alert badal de to bhi capture nahi rukta. Token na mile to log mein wajah aati hai - kitni reads hui, kis page par - token khud kabhi log mein nahi aata.
- "Discord rejected this token" banner wala haal theek: wahi token dobara login/paste karne par bhi naya attempt banta hai. Pehle band pada gateway instance hi wapas milta tha, isliye banner bhi rehta tha aur card bhi nahi aata tha. Ab rejected state clear hota hai aur naya gateway banta hai, ek hi connection ke saath.
- Card Spotify jaisa: gaana, artist, album art, wavr logo, progress, aur "Play on Spotify" button seedha track par. Wavr (kushagrasinghx/Wavr) ke in-app login/gateway tareeke aur ungive/discord-music-presence ke card andaaz se liya gaya hai, credit ke saath; code copy nahi kiya gaya.

## v1.11.63

- Discord 4004 ki asli wajah mili: login screen token ko `localStorage.token` se padh kar uske pehle aur aakhri character kaat deti thi, ye soch kar ki woh quoted JSON hai. Jab Discord token bina quotes ke rakhta hai, woh kat jata tha - teen segment aur poora length bacha rehta tha, isliye purana check pakad nahi paata tha, aur Discord sahi token ko bhi 4004 bolta tha. Ab token jaisa rakha hai waisa hi liya jata hai, quotes hain to sirf wahi hatta hain.
- Token ka check ab asli hai: pehle do segment base64 se khol kar dekha jata hai (account id aur issue time, dono digits) - kata hua ya dobara quote hua token ab save hone se pehle hi pakda jata hai.
- Log mein ab token ka sirf length aur aakhri 4 characters aate hain - capture ke waqt aur use ke waqt - taaki pata chale ki jo save hua wahi gateway tak pahuncha ya nahi. Token khud kabhi log mein nahi aata.
- Capture hote hi ek `/users/@me` check bhi chalta hai: sirf status code. 200 matlab Discord token maan raha hai aur 4004 identify ki baat hai; 401 matlab token hi galat hai.
- AutoPlay radio: jab radio sirf ek track deta hai, ab doosre seed (pichhla track, warna artist) se ek baar dobara maanga jata hai - ek track ka "radio" radio nahi hota.
- "no Spotify match" line ab saaf bolti hai ki woh us cache key ke liye miss hai - wahi gaana doosri byline ke saath aane par agle hi pal resolve ho sakta hai.
- Spotify ke 429 ab apne aap theek hote hain: cooldown ke andar dobara request nahi hoti. Pehle retry ka intezaar 15s par clamp ho jata tha, isliye 40s ka window 15s baad hi dobara maara jata tha, phir 429 aata, aur window badhta chala jata tha - wahi "Spotify is busy" jo kabhi clear nahi hota. Ab jab window bada ho to retry nahi hoti, jo pehle se pada hai wahi dikhta hai.
- Video mode ka picture ab dikhta hai: convert dabate hi row video ban jati thi aur swap bhi ho jata tha, par player ka picture gate (music-only ka "kept" set) service ki taraf se baad mein bharta tha - isliye player compose karte waqt "kept nahi" dekh kar koi surface hi nahi banata tha. Ab picture convert ke waqt hi keep ho jata hai, aur agar phir bhi na dikhe to log ek line deta hai ki wajah kya thi.
- Popular Radio (aur Home se khulne wale category grids) ke cards ab khulte hain: category screen sirf Explore tab par banti hai, isliye pushed grid se tap karne par state set hota tha par screen wahi rehti thi - kuch hota hi nahi dikhta tha. Ab tap seedha Explore ke category page par le jata hai.
- Library screen par "Sign in to Spotify" ka message ab sirf tab aata hai jab sach mein sign-in nahi hai: gate YouTube account dekhta tha, isliye Spotify se signed-in hone par bhi (avatar upar, Spotify screen par Connected) woh message dikhta tha.
- Spotify app mein play dabane par takeover ab kaam karta hai: transfer command aata tha par `handled=false` ho jata tha, kyunki MediaController us waqt connect ho raha hota tha aur command turant "player not running" maan liya jata tha. Ab takeover wale command controller ke liye 1.5s tak rukte hain, aur jab command fail ho to log mein asli wajah bhi aati hai.

## v1.11.62

- Recently Played ab home feed ke top par wapas aata hai, chahe Spotify jawab na de. Pehle uski ek hi source thi - Spotify ki recently-played - aur read fail ya rate-limited hone par shelf khaali thi aur khaali shelf hata di jati thi, isliye section gayab ho jata tha. Ab app apne aap yaad rakhta hai ki is phone par kya baja (aakhri 30 tracks, local), aur wahi shelf mein dikhta hai jab Spotify chup rehta hai.

## v1.11.61

- Spotify parallel sync (Spotishit wala tareeka, credit ke saath): mirror page jab account ka playback hold karta hai to Connect device active slot ke liye ladta nahi - pehle page dusra device lagta tha aur wavr khud pause ho jata tha ("playback moved to another device").
- Discord: ek hi gateway session chalega - pehle do connection ek saath identify kar rahe the, ek READY hoke 4003 aur dusra 4004 pe band ho raha tha, card isiliye nahi dikhta tha.
- Security: Copy Log mein Discord token ab kabhi nahi chhapta - har gateway payload redact hai, session id bhi nahi.
- Home ke upar profile photo ab Spotify profile se aati hai; pehle sirf YouTube account ki photo padhi jati thi, isliye Spotify login hone par bhi khaali icon dikhta tha. Photo na mile to profile dobara try hota hai, placeholder hamesha ke liye cache nahi hota.

## v1.11.60

- Discord token reject hone par ab saaf dikhta hai: 4004 aane par reconnect loop ruk jata hai (har second retry band), aur Discord screen "Discord rejected this token" bolkar "Replace token" row dikhati hai - pehle dead token ko badalne ka koi raasta nahi tha.
- Gateway ab Wavr jaisa hi hai: v9 aur identify mein shard [0,1] - wahi combination jo us phone par card dikhata hai.
- Spotify profile: screen band hone se cancel hui read ko failure nahi gina jata, isliye bewajah 1/5/15 minute ka backoff nahi lagta.

## v1.11.59

- Gaana shuru hone ka 37-second gap gaya: Direct Source Stream ka gate sirf "jo baj raha hai" aur "jo agla hai" jaanta tha, isliye jo track aapne khud chuna woh dono mein se koi nahi tha aur uski resolve pichhle gaane ke 25-second window tak ruki rehti thi. Ab chuna hua track turant khulta hai, aur jab kuch bhi nahi baj raha to koi intezaar nahi.
- "executor rejected" ka asli wajah mila: Discord presence band hote hi poore app ka HTTP transport band ho jata tha - Ktor client band karte waqt shared OkHttp dispatcher ko shutdown kar deta hai, aur uske baad koi stream khulti hi nahi. Ab Discord ka apna alag client hai, playback ka transport zinda rehta hai.
- Home profile photo: Spotify ka profile jawab naam deta hai par photo nahi, isliye chehra nahi dikhta tha. Ab avatar ke saare shapes padhe jate hain, aur photo na mile to REST /me se sirf photo li jati hai.
- Spotify screen ka message ab sach bolta hai: "sign in below" ke neeche asli Sign in button hai, aur login hote hi line khud badal jati hai (state ab settings badalne par refresh hoti hai).
- Artist ke naam par tap ab artist page kholta hai: Spotify row ke paas artist ka naam hota hai par id nahi, isliye YouTube par exact naam dhoondha jata tha aur "Couldn't find Katy Perry" aata tha. Ab pehle Spotify se artist id li jati hai, YouTube lookup sirf fallback hai.
- Category page (jaise Happy Holidays) ab poora aata hai: browse response ka sirf pehla section aa raha tha, ab agle section pages bhi maange jate hain, aur jo section carry hua par parse nahi hua woh log mein naam se dikhta hai - kaali page chup-chaap nahi rehti. New releases mein bhi wahi galti thi: card par likha title ab padha jata hai, isliye ek card ki jagah poori row.
- Spotify device takeover ka flap: focus loss ke baad resume ab handoff ke baad bhi chalta hai aur device wapas assert karta hai (30s cooldown ke saath), isliye pause-resume-pause nahi hota.
- Spotify profile ab rate limit ke andar request nahi karta: 429 ke cooldown mein chup rehta hai aur fail hone pe 1 minute, 5 minute, 15 minute ke gap se dobara try karta hai - track badalne pe 429 nahi.
- Log mein ab dono sire dikhte hain: "track selected; waiting for first audio" aur "source open requested Nms after track selected" - lambi shuruaat resolve ki wajah se hai ya player ki, ek line mein.
- Discord card ke liye: gateway ki saari lines ab app ke apne log mein aati hain (pehle sirf logcat mein thi, isliye Copy Log mein push dikhta tha par jawab nahi), close code ka matlab shabdon mein likha hota hai, aur identify bheja gaya ya nahi woh bhi. Saath mein do asli bugs: resume URL v9 par ja raha tha (ab v10), aur INVALID_SESSION ke baad 150ms mein dobara identify - Discord 1-5 second maangta hai.

## v1.11.57

- Home ab pehle se pada hua feed dikhata hai - process band hone ke baad bhi - aur khali feed pe skeleton nahi, "yahan kuch nahi" + retry.
- Search type karte hi shuru hota hai (400ms debounce, aakhri keystroke jeetta hai), pehli rows typeahead se turant, wahi query dobara to cache se.
- Category pages Spotify ke saare sections order mein dikhate hain, neeche Categories list - pehle sirf pehli row aati thi aur baaki page kaala.
- Spotify ab device wapas nahi chheenta, aur Spotify mein Playing/Paused ka flap khatam: source swap ka ek-pal ka pause publish nahi hota, aur 422 pe local state nahi badalta.
- Video mode lossless audio rakhta hai - picture video se, awaaz gaane se. 160kbps opus nahi.
- Hi-res FLAC ka stutter gaya: stall pe pehle buffer badhta hai, reload uske baad.
- Pause button ka spinner khatam - paused player ko "loading" nahi dikhaya jata.
- Discord presence wapas chalta hai: gateway v9 se v10, aur user token se bot-only shard field hataya.
- Spotify screen ab saaf batata hai ki mirror plays count ho rahe hain, Spotify login chahiye, ya off hai; session sp_dc ke saath sp_key bhi save karta hai.
- Home profile photo YouTube sign-in ke bina bhi load hoti hai.

## v1.11.56

- Spotify token: mint fail hua (TOTP/clock/api/token non-200) toh ab web-player harvest fallback chalega, aur log line batati hai kaunsa raasta token serve kiya - Home/playlists chup-chaap blank nahi rehte.
- Artist page 429: rate limit pe page ~1.5s mein settle hota hai, 12s skeletons nahi; album walk 12x4 se 8x2 - wahi burst agli 429 bulata tha. Cached page stale hone pe bhi dikhta hai.
- Lossless match ab source pe hi judge hota hai: Monochrome/Tidal/Qobuz search rows target ke bina caller pe nahi chhorti, aur FLAC ki apni length STREAMINFO se check hoti hai (40s tolerance) - 1:26 ke naam pe 5:14 wala gaana nahi bajta.
- Poora UI copy: kisi bhi language mein YouTube/Google naam nahi - 19 locale files se woh keys hata di, English fallback Spotify text. Drive backup lines waise hi (woh sach mein Google hai).
- Profile photo aur naam ab Spotify account se (pehle YouTube Account se padha ja raha tha, isliye khali).
- Connect device Spotify ke apne app ke aane ke baad bhi device list mein rehta hai (presence keep-alive), aur Discord card ki poori diagnosis ek Copy Log mein: app id, resolved art/badge keys, socket before/after.

## v1.11.55

- Tension wala Opus fix: Qobuz/Tidal pehli baar bhi chup-chaap silent bootstrap karte hain — "never verified" bolke skip nahi, verify UI/tap nahi; captcha aaye toh 10 minute backoff, baaki sources serve karte hain, har track pe verification-refused loop nahi. (Spotishit behaviour, dost ki permission + credit.)
- Monochrome session app khulte hi prewarm hota hai, race ke andar mint shuru nahi hota; direct wait 12s se 9s, pehla audio jaldi.
- FLAC upgrade ab warmed buffer ke andar hi land karta hai — buffer se aage land karke stall/revert hoke Opus pe wapas nahi jata; official-video duration lambi ho toh bhi apni duration se match karta FLAC rehta hai.
- Search/Library se YouTube Music/Google sign-in text gaya — shared strings hi purani thi, ab Spotify library/catalog states. Podcasts/Audiobooks browseSection hash fail pe raw error nahi, Spotify search/home se populate hote hain.
- Artist page Spotify sections: Artist Pick, Popular (play counts ke saath), Popular releases, Albums, Singles & EPs, Compilations, Featuring, About, official Videos — wavr black-gold UI hi.
- Discord har track pe log deta hai: presence sending/sent ya exact reason (disabled/not connected token missing/not playing/gateway failed) — chup-chaap skip nahi, video-mode pe bhi.
- Music-video track (Cheques jaisa) bhi lossless poochhta hai aur synced lyrics song title se load hote hain; official-video rule same, Mood lyrics untouched.
- NoteBurner sach: Spotishit repo mein NoteBurner code nahi hai, woh alag signed extension hai — dost se extension/source ya endpoint mile bina AAC 256 source nahi chal sakta, row jhootha claim nahi karti. Spotify mirror track+position sync log deta hai; Connect device-name wala full sync abhi nahi, counted guarantee nahi.
- Login album covers: badge ab local resource se pehle frame pe, album cards disk-cache + error pe dusra real cover — khali gold placeholder squares nahi.
- Login black box gaya: badge+spinner loading state pehle frame se, page ready hote hi Spotify sign-in. Spotify profile photo+name account drawer mein dikhta hai.
- Log mein ab bootstrap state, Monochrome session state, upgrade landing vs buffered, upgrade stay/revert reason aur Discord presence sent/failed saaf dikhta hai. YouTube sirf official video, UI/theme wavr black-gold unchanged.

## v1.11.54

- Artist page fast: naam pe click karte hi top songs + Albums / Singles & EPs / Compilations shelves Spotify jaisi — poori discography ek-ek karke load nahi hoti, isliye 20-25 second wala wait gaya. (Spotishit behaviour, dost ki permission + credit.)
- Recently played box aur Home shelf ab bhara aata hai: Spotify recents seedha pehle, phir home, phir top — khali "Nothing played yet" nahi.
- 429 wala error gaya: Spotify calls paced hain, rate-limit aaye toh chup-chaap ruk ke ek retry — screen pe raw "libraryV3 rate-limited" nahi dikhta, Retry button hai.
- Discord Listen on Spotify ab seedha usi track pe khulta hai, artist naam search pe nahi — bina Spotify id wale song ka id pehle resolve hota hai.

## v1.11.53

- Wavy wala Opus fix: Spotify song ab YouTube Opus pe chup-chaap nahi rukta — Spotify row audio track hai, video flag lossless search ko rok nahi sakta; Qobuz/Tidal/Monochrome order mein kahin bhi hon, lossless hamesha poochha jata hai (Spotishit behaviour, dost ki permission + credit). Cache/crossfade track pe bhi dusri lossless look chalti hai. Sources teeno phir se ON.
- Log mein ab "direct lookup: ... asking Qobuz, Tidal, Monochrome" dikhta hai, taaki pata chale lossless poochha gaya ya nahi.

## v1.11.52

- Artist page 429 pe khali nahi: Spotify rate-limit pe cooldown ruk ke retry, discography walk paced — top tracks/albums/songs aate hain. Search bhi 429 pe ek retry karta hai, khali nahi chhodta. (Spotishit behaviour, dost ki permission + credit.)
- Tidal/Qobuz verify wala chakkar gaya: verification refused aaye toh session chup-chaap renew karke wahi search/stream ek baar phir try — "verify needed, skipping" nahi.
- Getting things ready ab sach dikhata hai: Qobuz/Tidal/Monochrome ON = Ready tick, FLAC Bridge optional; sessions wahi pe silent renew shuru.
- Discord presence cancel nahi hota: quality-line badalne pe bhejta hua card rukta nahi; login sheet white nahi, wavr black-gold hi.
- Search placeholder se YouTube Music naam gaya — "Search songs, artists, albums". YouTube sirf official video ke liye, UI/theme wavr black-gold unchanged.

## v1.11.51

- Spotify playback/catalog/sources Spotishit (obeliskbots/spotishit) jaisa, author ki permission ke saath, credit Spotishit ko: Spotify catalog (home/search/artist/library pathfinder), lossless sources pehle (Qobuz/Tidal/Monochrome sab ON, verify nahi, NoteBurner AAC 256 uske baad), YouTube sirf official video/fallback. UI/theme wavr wala hi, koi change nahi.
- Discord sab: card pe status, activity type/name, dono buttons, details/state, audio quality line — jo Discord screen pe set hai wahi card pe jata hai; Listen on Spotify + Visit wavr.
- Login pe album covers zyada (10), bade aur saaf dikhte hain; Japanese zen flute music proper soft stereo, ghatiya wala gaya.

## v1.11.50

- Recently Played ab Spotify session se khulta hai, sign-in wala gate gaya; Home pe bhi wahi list.
- Discord presence card ab sach mein bheja jata hai jab song play ho, Listen on Spotify ke saath.
- Skip sign-in pe Home/Search/Explore khali nahi: Spotify ke public shelves (Charts, New releases, Podcasts, Radio, Artists, categories) bina login dikhte hain; YouTube naam kahin nahi.
- Home pe Podcasts, Radio aur Artists shelves add; 429 cooldown ab 60s se zyada park nahi karta.

## v1.11.49

- Login ab reference video jaisa hi: pehle ring centre mein draw hota hai, album cards halke dim ghumte hain, phir sheet upar aati hai aur hero chhota ho jata hai; glow halka, cards chhote. End mein SPOTIFY · LOSSLESS · YOURS tagline ke saath band hota hai.
- Home: Recently played sabse pehle, Made For You dusra; 429 pe cache/backoff, refresh spinner atakta nahi, white sheet glitch gaya. Artist page pe full songs/albums/official videos.
- Tidal/Qobuz/Monochrome sab lossless Hi-Res on, verify nahi — session chup chaap renew hota hai.
- Sources mein NoteBurner AAC 256 source add (addon server URL daalne pe chalega, lossless nahi hai).
- Discord pe ab Listen on Spotify dikhta hai, share link Spotify ka jata hai; playback lossless pehle, YouTube opus sirf fallback.

## v1.11.48

- Login orbit mein ab pehle frame se asli album covers ghumte hain (gold placeholder gaya), centre mein real colourful wavr badge.
- Japanese zen flute login pe ab saaf sunai deta hai, pehle note se; speaker button se mute/unmute.
- Sign-in header mein bada real wavr badge logo.

## v1.11.47

- Login bilkul reference video jaisa: dark gold glow, italic wavr gold ring draw hota hai, asli album cards perfect orbit alignment mein ghumte hain, neeche bottom sheet mein Connect Spotify (gold button + options), Spotify connected naam account se, Almost there toggles, Getting things ready sources ticks, Start listening. SF Pro har jagah. Soft original Japanese zen flute loop login pe, mute toggle, Start listening pe band.
- Spotify catalog fix: search/home/explore ab pathfinder GraphQL se (library wala rasta jo chal raha tha), live typeahead typing pe, har failure ka real error log/UI mein, khali silent nahi.
- YouTube/Google naam/login user-facing har jagah se gaya; Liked Songs normal playlist row, hero nahi; Sources lossless/Hi-Res badge, manual download hi.

## v1.11.46

- Connect Spotify like the video, wavr black-and-gold: email & password, email sign-in code, Google and more ways (all on Spotify's own login page, sign in once), then Almost there optional toggles with no background popup, then Getting things ready listing FLAC Bridge Multi/Qobuz/Tidal/Monochrome/lossless order/official video/library with honest ready or needs-setup states. Home shelves: Recently played, Top artists & tracks, Charts, New releases for you, Popular radio. Library: Playlists/Albums/Artists, recents with Liked pinned first.

- Welcome is Spotify now: the first-open pages are name, then Connect your Spotify account (sign in once, persistent session re-minted silently) with animated wavr waves/equalizer in the old black-and-gold theme. No Connect your YouTube account / Sign in with Google page, and no background/battery popup on first open — the lock player is opt-in (off by default) and its permission ask only runs after onboarding, only if you turn it on.
- The YouTube name is erased from user-facing song/login/source/search/stats text (Sources row reads Official video); it remains internal only for the official-video convert. No YouTube presented anywhere: signed-out Home/Explore/Library/Search/Radio show Spotify sign-in/sections (recently played, top tracks, playlists, saved albums, new releases, trending, categories, followed artists), never YouTube Music sign-in, trending or albums. Spotify failure no longer falls back to YouTube shelves/search. YouTube stays internal only for the official-video convert rule (official MV, else official lyrics, else nothing).

## v1.11.45

- Spotify Home/Explore, old theme kept: Recently played, Your top tracks, New releases, Trending on Spotify, Explore categories, your playlists, saved albums, followed artists. Explore tab shows Spotify categories and each category opens its playlists. Shelves Spotify refuses simply stay hidden; YouTube fallback unchanged.
- No auto-download on play: playing/proving FLAC never queues a download now. Downloads are manual only. Sources screen cleaned: FLAC Bridge Multi header is no longer a duplicate add button (Add source below is the one button), and the duplicate auto-download switches are gone. Sources order stays FLAC Bridge Multi (addon/multi), Qobuz, Tidal, Monochrome, drag to reorder.
- Paisa lossless fallback: a blocked/empty-challenge Monochrome mint no longer holds the source race hostage (12s session wait, mint continues detached), and the second look defers up to 3 times instead of burning its only retry — every retry re-asks all lossless sources, so Qobuz/Tidal/FLAC Bridge get their fallback pass before opus is settled.
- Greedy official video only: an explicit Convert tap now evicts a wrongly self-certified cache entry first (it previously answered before eviction could run, so the non-official self id kept playing), self-certification requires a settled distinct-official miss, and the tap re-proves self through the resolver where a distinct official twin outranks it. Official MV, else official lyrics, else nothing — unchanged.
- Desktop: patch stack rebased for the Spotify changes (desktop build failure fixed), Spotify Home gains New releases + Trending, greedy/Monochrome shared fixes mirrored. Desktop Monochrome still has no challenge minter; desktop Spotify login is still sp_dc paste.

## v1.11.44

- Spotify is now the primary catalogue (idea credited to Spotishit by obeliskbots, AGPL-3.0 — reimplemented, no code copied): when Spotify is connected, Home (recently played, top tracks, your playlists, saved albums, followed artists), Search (songs/artists/albums/playlists) and Library (Liked Songs, playlists, albums, artists) all read from your Spotify account, and YouTube Music's catalogue is gated off those tabs. Not connected, or the new "Spotify is the catalogue" toggle off, falls back to the old catalogue so the app is never dead; a Spotify request failure also falls back, logged.
- YouTube is now only for the official video: convert-to-video still uses wavr's strict rule — official music video first, else the official lyrics video, else nothing — plus the audio fallback. No third-party/lyrics-upload substitute was added.
- Spotify account actions work from wavr: Liked Songs like/unlike from the heart, add to your Spotify playlists, create a Spotify playlist, remove from a Spotify playlist, imports unchanged. Login stays persistent: the session cookie is kept encrypted, the bearer is silently re-minted, a rotated cookie is captured, and a failed mint backs off instead of looping a sign-in.
- Play-count mirroring (Spotishit mechanism, reimplemented): while a Spotify track plays, a hidden muted Spotify Web Player mirrors it so Spotify registers the listen. This is best-effort mirroring, not a guarantee — wavr cannot prove Spotify counted a play, and Spotify's terms may treat automated playback as misuse. Toggle: Spotify screen, "Mirror plays to Spotify" (on by default).
- Automatic lossless download: when a FLAC is proved in playback (audition passed, swap landed), the track queues for download automatically if that source's auto-download switch is on. Sources screen: FLAC Bridge Multi (your addon/multi sources, tried first, honest empty state when none added), then Qobuz, Tidal, Monochrome in that order by default, drag to reorder, per-source auto-download toggle; enabling a source is still its install/verify step.
- Lossless gaps (Janiye/Barbaad class): the proved-FLAC point now also queues the download, and the lossless walk order is Qobuz -> Tidal -> Monochrome. Desktop Monochrome still has no challenge minter.
- Live album art is now Apple Music animated art, then Spotify Canvas, else the static cover. The 5-6 second official-video loop behind the cover is removed; convert to video still plays the official video in full, unchanged.
- 1.11.43 smart shuffle artist spacing is preserved unchanged, as are Poster, Liquid Glass, 52 Bars and Mood lyrics paths (untouched).

## v1.11.43

- Smart shuffle artist spacing (idea from Spotishit by obeliskbots, AGPL-3.0 — reimplemented in wavr's own code, no Spotishit code copied, credit to Spotishit): shuffle no longer clumps one artist back-to-back. The random order is kept as far as spacing allows, the picked/playing artist is avoided first when anyone else is queued, and user-queued tracks stay pinned exactly as before. Desktop shuffle gets the same spacing.
- Already in wavr and verified against Spotishit's feature list, unchanged: gapless/crossfade with standby player, sleep timer with fade-out, skip-silence, playback speed, loudness levelling with peak limiter, spatial widening/crossfeed, 10-band EQ with balance, word-synced lyrics, lock-screen lyrics, Liquid Glass, Android Auto, offline downloads, backup, Replay, lossless/Hi-Res with quality label. Not added: Spotishit's extension/plugin host and AI DJ (large new systems; wavr keeps its own sources), and no fake lossless-verified analysis label.

## v1.11.42

- Video-mode lyrics sync (Barbaad): a very strong measured near-zero alignment (lag -2.43s, confidence 0.945) is no longer rejected just because the onset method disagreed while extra duration was unexplained — that rejection let the duration-diff provisional invent a large intro offset. Correct lyrics/small-diff sync and real-intro offsets are untouched.
- Monochrome slow-search race fixed (Barbaad: search took 11.9s, the 15s upgrade deadline cancelled the FLAC probe, and the single 6s probe timed out again on manual retry, so opus kept playing): the background upgrade race now allows 40s for a slow search plus probe (audio already playing, ends at once on FLAC), and a timed-out Monochrome probe retries once slower before giving up.

## v1.11.41

- Monochrome FLAC no longer discarded when its audition buffers slowly (Janiye: FLAC matched and proved, but under video/canvas contention it buffered 3.8s in 30s, timed out and opus kept playing): a slow-but-proved audition keeps its cached bytes and retries once from the live position, the header warm no longer competes with the audition early in a track, and Monochrome streams fetch in 256kB ranges so a slow range cannot sit uncompleted until read-timeout.

## v1.11.40

- Playback hotfix ideas from Wavr v1.11.1 (GPL-3.0, reimplemented in wavr's own code, credit to Wavr): a stream URL whose own expire stamp has passed is never handed to the player or served from cache; after a playing stream is refused, the shared transport prefers IPv4 for the session (some networks refuse every stream over IPv6); Direct Source Stream now warms the YouTube resolve alongside the addon lookup so a slow addon no longer means a cold start after the timeout.
- Already in wavr and verified against the same changelog, unchanged: dropped-stream recovery, fallback source ladder, signed-in upload escalation, official-video-only fallbacks, refusal reasons in Copy Log, non-blocking Discord presence, background-vocal and syllable-timed lyrics. Video fallbacks were deliberately not loosened — official video, else official lyrics video, else nothing.

## v1.11.39

- Seek / buffer / long-press (Barbaad Reprise): the scrubber now claims the finger at once (the player's swipe/dismiss drags could steal a scrub or a long hold mid-drag and snap the handle back), a cancelled gesture no longer seeks, the dropped handle is held through a buffering seek instead of snapping back at 4s, and a seek is no longer dropped while a FLAC/video rendition briefly reports no duration. Poster arc: one rim-only gesture that seeks once on release (it seeked on every drag move, anywhere on the cover — a rebuffer storm). Holding previous/next now seeks -/+15s (main transport and Poster rail; a hold had no long-press at all and the release skipped). The side panel closes when the player opens, so its scrim no longer eats taps/long-presses on song rows after minimizing. Buffering: the audio buffer ceiling rises 8MB -> 24MB (at FLAC rates the 30s back buffer spent half of 8MB and read-ahead collapsed into stalls), and a buffering stall with no progress for 9s reloads the item at the live position once instead of spinning forever (never during a swap/crossfade).
- Video thumbnail expand/minimize glitch: minimizing now hands the frame claim to the mini-player surface at once (it only cleared it, so the thumbnail fell back to the cover and popped back), expanding/minimizing fades the picture in over the cover for 180ms instead of snapping a frameless new surface to full alpha (black/transparent flash), and each video's own aspect is restored at claim so the thumbnail no longer lays out at the previous track's shape and jumps. Parked picture is still kept — no reload on minimize/expand — and the cover remains the fallback until a frame lands.

- Official video hard rule: convert and the animated loop now pick strictly 1) the official music video, else 2) the official lyrics video, else 3) nothing (static cover, no loop). The artist-shelf audio/visualizer floor is removed, a bare catalogue twin can no longer outrank an explicit official upload from search, pairing or the artist shelf, and Bollywood label "Full Video | film | cast | singers" uploads on VEVO channels are admitted and tiered as official (Bulleya now selects SonyMusicIndiaVEVO's wTgrZE9RWNY, not the catalogue twin 9MhxA1pafso; a "full video" search query was added so that row is actually asked for).
- New wavr side panel (menu button, top bar): Search / Home / New, Library (Recently Played, Artists, Albums, Songs, Made for You, Downloads), Playlists (All Playlists, Liked Music), with profile and Settings at the bottom, sliding in smoothly over the existing tabs and routes.
- Whole-playlist queue keeps the playlist's own source: adding a playlist to the queue (or Play next) preserves its running order and now reads as that playlist in the queue instead of inheriting the currently playing track's context.
- Already in wavr and verified this round, unchanged: the player's transparent 3-dot panel (Like/Dislike/Share, Revert to Original, Convert to Video, Add to playlist, Start radio, Play next, Add to queue, Download, Open album, Open artist, Lyrics offset), autoplay/radio refill, and Android Auto browsing (Quick Picks, Recents, Playlists, Liked, Downloads) with car Radio/Revert buttons. Karaoke vocal slider is not in this update: true stem separation is not feasible in this round and a fake slider was not shipped.
- Desktop goes cross-platform, Wavr-PC style: the desktop release now also builds macOS (.dmg, Apple silicon + Intel) and Linux (.deb + AppImage + portable tar.gz) alongside Windows MSI/EXE, all unsigned, with a single SHA256SUMS.txt covering every asset. First macOS/Linux builds are best-effort and do not block the Windows/phone release; macOS/Linux still need mpv installed (brew install mpv / your distro mpv package) until it is bundled there like on Windows.
- Windows player error hardening: the desktop package version is now stamped from the build run number (the old sed anchor had gone stale, so installers could carry a wrong version), the bundled mpv.exe + libmpv-2.dll are verified inside the packaged app before publishing (a missing player binary now fails the build instead of shipping a mute player), and a portable Windows zip is always published next to the installers.
- Already in wavr from the Wavr lineage and kept: crossfade/Automix transitions, Discord Rich Presence, sleep timer, offline downloads, word-synced lyrics, animated artwork and full-screen music video. Spotify playlists/Liked Songs and Listen Together/Connect from Wavr-PC are not in this update.

## v1.11.38

- Official video: Bollywood label "Full Video" uploads are now admitted under the same tight label gate (exact title, every credited artist named, close runtime, no wrong-take words) — Bulleya converts to SonyMusicIndiaVEVO's wTgrZE9RWNY instead of playing its own catalogue upload. The artist Videos shelf now checks up to three credited artists (composer included). A wanted take marker (reprise/remix/...) must be present in the candidate, so the plain original cannot stand in for Barbaad Reprise, and lyrical videos are treated as lyrics videos (official-only fallback), never as the music video.
- Video quality smooth + sharp: seek-induced buffering no longer counts as a stall (Bulleya stepped 1080p down with 30s+ buffered ahead), step-down is from the actual stream height, commit seeks only arm on convert landing and lead only pays for unbuffered targets (no +-470ms oscillation), held HD is not satisfied by an Auto-warmed 720p stream, and extraction under a 1080p cap keeps asking sharper clients instead of accepting the first 720p.
- Monochrome lossless actually plays: a matched FLAC is parked on the shelf the moment the search answers, same-track reselection no longer cancels its own upgrade hunt, a cancelled hunt no longer blocks re-entry, and a found stream with no swap point right now is shelved and re-offered instead of silently discarded back to Opus.
- Tidal/Qobuz sessions renew silently for a day-plus (Laya approach): half-remaining watcher wakes give a ~5-minute grant several renewal attempts, reminder alarms are exact when allowed (Doze batching killed short grants), the renewal throttle yields when the end is imminent, and a session up to a day past its stated end is still silently refreshed/re-bootstrapped instead of demanding captcha.
- Video lyrics sync: while alignment measurement is pending or rejected, a duration-diff provisional offset (video 2.5s-60s longer than catalogue) keeps lyrics in sync instead of transformDelta=0 for the whole play (Tu Chahiye); a real measurement always replaces it, it never seeks audio, and a failed measurement retries once. Correct sync (small/no diff) is untouched.

- Kabira lyrics sync: a same-opening proof now rejects the false duration-prior offset (the video's extra ~29s is outro/dialogue, not intro, so lyrics sat ~28s off), and a same-track restart revalidates a standing large-offset transform instead of reviving it.

## v1.11.37

- Animated clip no longer stuck on "Searching animated clip...": the canvas lookup now has a total ~9s budget (Apple timeout + Spotify miss + no loop twin used to search through every retry for most of the song, bloodline), a provider timeout is short-cached for a minute instead of re-paying Apple's full 12s cap on each retry, and the menu searching state settles on that budget while late passes continue in the background.
- Official-video loop consistency: when a song has no music/lyrics video, the artist's own official-audio/visualizer upload from their Videos shelf can now serve as the loop floor (exact title/artist/runtime, live/cover/remix still vetoed, search results unchanged, and it never displaces a found music video).
- Monochrome lossless upgrade actually lands: the FLAC header warm is capped at 256kB and hard-abandoned after 1.5s (a slow range blocked it for 45s, so the audition started ~50s behind and never proved in 71s), the audition seeks to the live position, and a proved-but-slow FLAC (right codec/duration, real bytes buffered) is accepted instead of discarded back to Opus, and Monochrome streams are fetched as bounded ranges (the open-ended read was paced to a trickle).

## v1.11.36

- Higher picture quality: an explicit HD/FullHD pick now really asks up to 1080p (it was silently clamped to 720p while the menu said FullHD), a slow resolve retries one rung down instead of straight to 360p, and extraction no longer accepts a 360p stream under a 720/1080p cap while a sharper client is still unasked.
- Album-art loop quality: the official-video loop now asks 1080p first (720p cropped to the cover read blurry), and Apple animated art starts at its best HLS variant instead of ramping up from the lowest over a 5-8s clip.
- Monochrome lossless: the Turnstile check now runs in a real-sized view (the old 1x1 hidden view could never pass, so the token came back empty every time); if the check wants a tap, a small sheet appears at the bottom to tap, and every failure now logs its reason.

## v1.11.35

- Video lyrics sync: a near-zero alignment alias no longer wins when the video is much longer than the catalogue cut (exes) — the duration-prior lag is scored explicitly, unexplained near-zero offsets need strong agreement, and the substitute (#alt) cut is never measured as the video. Direct official-video playback now publishes/measures the lyric timing too (no swap needed). Convert position-reset guard now watches 10s and is not disarmed by its own seek.
- Poster player style is now the second Player theme option and Settings search finds it by "poster" (Settings -> Appearance -> Player theme -> Poster). In 1.11.34 it sat third in a scrolling five-option control with no search keyword, so it was easy to miss.
- Player theme now sits second in Settings -> Appearance, right under Theme and above Font (it was buried about 13th, so Poster read as missing), with Poster as its second option.
- Monochrome lossless: the playback-session mint now runs detached and shared, so a race deadline cancelling one wait no longer kills the Turnstile check for the next look; a failed mint backs off for 60 seconds (was five minutes) stamped at the failure, a minted session stays usable until a minute before it expires (was 30), search cache hits also prewarm the session, every session/stream null now logs its reason, and an upgrade second look that only failed because the session was blocked is deferred once instead of burned for the track.

## v1.11.34

- New Poster player style (Settings -> Player theme -> Poster): full-bleed cover with a curved bottom edge, an arc of progress ticks you can tap or drag to seek, one big current lyric line, and a vertical like/menu/prev/play/next rail on the right, over the cover's own gradient. Portrait only — landscape, tablet, music video and the lyrics/queue panels keep the existing player. Adapted from ReChord's Poster style (GPL-3.0), based on the Poster concept from Mochy Music by @realidkroo; credited in NOTICE.

## v1.11.33

- Official video: the artist's own Videos list is now checked alongside search/pairing and wins over a wrong strong search hit (Housewife); when no official music video exists, an official lyrics video from the artist is used instead of a third-party lyrics upload (TIT FOR TAT).
- Search: a plain title search also checks the Songs catalogue and promotes the exact official song to the top result (Him & I), instead of a different song or covers.
- Monochrome lossless: cancelled/timed-out searches no longer poison the cache for ten minutes, identical searches are shared instead of duplicated, and the playback session is warmed while searching so the FLAC probe is not cancelled by the race deadline.
- Convert-to-video mid-song keeps lyrics syncing, and a video that renders no frame falls back to the cover instead of a blank/black box (Attention).

## v1.11.32

- Artist profiles show their full video list (continuation pages included), and convert-to-video also looks on the artist's own Videos shelf, so bare official titles (Shawn Mendes, greedy) are found without opening the artist page.
- Video playback is smoother on high-ping connections: auto quality opens at 720p, buffering is deeper, and sync seeks no longer thrash the picture.
- Official video for bare VEVO titles: "Halsey - Without Me" carries no official/music-video wording and the search row credits Halsey, not HalseyVEVO, so the official MV scored under the distinct-twin gate and convert found nothing. A typed video row and the bare artist-dash-title shape now count as evidence (capped below official-worded uploads); plain audio, official-audio and lyric uploads still cannot win.
- Monochrome lossless actually streams: the stream host only serves FLAC to a playback session minted from its quick Turnstile check, so Origin/Referer headers alone kept returning HTTP 401. The app now mints that session (usually invisible, a rare tap may be needed), carries it on the stream URL, and re-checks once on a stale session.
- Search ranking: a plain title search ("him and i") now puts the official/original song first; sped/slowed/karaoke/cover uploads the query did not ask for sink below clean rows.

## v1.11.31

- Official video actually lands and plays: a distinct twin must now prove it is a music video (official/music-video wording or VEVO, or YouTube's own OMV pairing) instead of a plain audio upload winning by default (Him & I), every search query's candidates are pooled and the best-scored official match wins, and untyped Videos-tab rows reach the matcher. The converted target is always marked as video so its picture loads.
- Video frame fast: Auto opens at 720p, a stream that renders no frame in 6s is re-extracted fresh at 360p resuming at the audio position, and cover/animated art returns under the picture after 7s instead of a blank/black box for 20s.
- Monochrome lossless actually streams: tracks.monochrome.st only serves FLAC to its own web origin, so search worked but every track probe was HTTP 401; Origin/Referer now ride the search, the probe and the player fetch.
- Video-mode lyrics keep the catalogue lines (cached audio version fallback) instead of a cold lookup against the video title returning no lines.

## v1.11.30

- Convert to video no longer plays the song's own audio-upload picture as if it were the official video (Him & I, Dusk Till Dawn, Without Me): a 16:9 thumbnail or a "views" byline no longer marks catalogue audio as a video, the playing upload cannot certify itself from the search shelf, and only an official-music-video-typed upload (Attention) counts as its own video. Convert now hunts the distinct official twin, with the found video id logged.

## v1.11.29

- Qobuz/Tidal verification no longer expires ~5 minutes after verifying: silent renewal now runs well before the stated end, scaled to the grant's life (last hour for a long grant, a third of the life left for a short one), a successful refresh that states no new end no longer keeps the old near/past end, a clock check alone never drops the session or toasts, and the expired notice fires at most once an hour until a manual verify.
- Radio/autoplay now queues official/original full songs only (catalogue audio, no covers/karaoke/sped edits or under-90s clips) and keeps topping up from earlier seeds instead of stopping at one track.

- Official-video matching now recognises a duet/feat. artist head ("G-Eazy & Halsey - Him & I (Official Music Video)"): credit joiners (&, feat., ft., x) no longer stop the dash head being read as the artists, the strict score re-parses with the full credit, and the video search also asks once with every credited artist. The same round closes the general gaps behind "some songs never get their official video": label-channel uploads in either artist/song order or exact-core with the artist named, a long dialogue intro past the old 90s drift veto when the listing is explicit official on the artist channel, "(Official Video Version)" packaging, reject words that are part of the song's own title ("Live Your Life"), colon/bullet artist separators, a leading "the", and a title-alone official search. Artist-channel matches still outrank every label admission, so working songs keep their video.

## v1.11.28

- Apple Music animated art search tries term variants (artist + core title, with and without the album, bare title; feat. credits and edition suffixes like "(Apple Music Edition) - EP" stripped), more storefronts (device, US, IN, CA), a wider result window, and the album's motion artwork from the same search response — Antidote / Four Me no longer misses on a single folded search term. Nothing else changed.

## v1.11.27

- Convert to video now maps the two cuts when their durations differ by an intro/outro (Starboy video 4:34 vs audio 3:51, 52 Bars): alignment uses the duration difference as a prior, decodes the longer cut far enough for a full overlap, bounds the lag to plausible intro/outro positions, and accepts envelope+onset agreement or a peak at the prior instead of rejecting the true ~40s offset at the old window edge.
- Lyrics in video mode read off the mapped clock again (video position minus the measured offset / YouTube time map), and a measurement that lands after the swap seeks the playing item by the remaining delta so audio, picture and lyrics describe the same moment; a position-reset guard stops a convert restarting from zero.
- The animated loop and picture share the NewPipe failsafe on every extractor failure (not only NO_PLAYABLE_STREAM), an exhausted video goes straight to the failsafe instead of re-walking clients for ~22s, and a refused NewPipe picture URL is re-extracted fresh at a lower height instead of dying for the session.
- Catalogue lyrics seeded across a convert show at once instead of lines=0 while a lookup against the video title/duration misses.
- Radio/AutoPlay is on by default and persists; turning it on explicitly loads suggestions at once even inside a bounded album/playlist context, with the reason logged when a refill is skipped.
- Picture warm races the NewPipe failsafe in parallel after 4s instead of serially exhausting every client first (33s warm), and a position collapse seconds after a convert is put back where the song was.

## v1.11.26

- Convert to video and the animated loop now have a failsafe picture source: when every InnerTubeX client is refused/unplayable (Starboy), the video stream is derived through NewPipe/VISIONOS and probed before playing, instead of a static cover and a video that never starts.
- Convert lands the picture where the audio actually is: a preload that resolved late seeks to the live audio position on commit instead of starting seconds behind and nudging.
- Alignment measurement retries on onset attacks when the energy correlation is too weak, so the swap (and lyrics with it) can still land on the musical moment; confidence gates are unchanged.
- Animated loop extraction tries 720/360 plain and age-restricted in turn, and one late art retry runs so a transient no longer leaves a static cover for the whole song.

## v1.11.25

- Video picture is probed before it plays, like audio: a client googlevideo would refuse (403) is skipped during warm-up and the next client is asked, instead of a black box, repeated refusals and giving up for the session. A refused PO token is dropped so the next client mints a fresh one.
- Video-mode lyrics no longer jump behind when the alignment measurement lands: the measured offset still lands the swap, but it no longer shifts the lyric clock a second time (52 Bars was exactly the measured 2.07s behind).
- The animated-clip menu row tells the truth during a version switch: a found clip is published at once even in video mode, and the audio/video twins share one clip cache, so the row no longer flips to "No animated clip found" over a clip that exists.
- If a video picture never renders, the black loading box gives way to the cover/animated art instead of spinning forever; a late first frame still takes over.

## v1.11.24

- Convert to video works when the playing track already IS the official video (Attention): it is recognised as its own video instead of hunting a twin that does not exist.
- A version swap can no longer land on the next track: skipping mid-swap cancels it instead of showing the old song's picture/version over the new one.
- Spotify/Apple animated art no longer replaces the music video picture, and art that is showing stays instead of being downgraded or dropped when a later lookup lands.
- Animated art lookup respects its time caps: the loop floor shows early while Apple/Spotify keep searching for the upgrade.
- Video picture sync is tighter (smaller drift before correcting, rate nudge instead of waiting out a seek cooldown).

## v1.11.23

- Convert to video picks the official music video, not a live performance cut, and "(Music Video)" uploads like Ashke are found.
- Lyrics sync and the red current line are restored; a low-confidence alignment measurement no longer shifts lyrics by seconds.
- Animated art shows the loop quickly instead of searching for a minute, Apple art still wins when it arrives, and Spotify art no longer blocks Convert to video.
- Tidal/Qobuz verify is asked once, not every few minutes: renewal retries properly and short sessions get a renewal reminder before they end.

## v1.11.22

- Live album art no longer dies on a failed Apple token scrape: that used to answer "miss" instantly for every song and cache it. A token/network failure is now retried for real, and the menu settles instead of searching forever.
- Convert to video retries when the official-video search itself fails, instead of settling on "no video" for songs whose official video exists.
- Video player lags less, including at 480p, and minimizing the app no longer makes the video load from scratch with a spinner when you come back.
- The synced lyric line below the video no longer stays blank after Convert to video until you tap outside it.

## v1.11.21

- Live album art, copied from Laya's approach: the lookup no longer skips songs guessed to be videos, Apple Music animated art (album motion artwork included, US catalogue as fallback) and Spotify Canvas get their full time to answer, and the 5-6 second official-video loop starts alongside them instead of after — so the cover shows live art instead of "not available". Apple first, then Spotify, then the loop.
- Video mode lyrics, Laya's single audio clock: the synced line below the video keeps advancing while the video buffers, instead of freezing.
- Tidal/Qobuz sessions last, Laya's way: reminders renew the session in the background 60 and 30 minutes before it ends (no captcha, even with the app closed), a renewed session keeps its known end, and a captcha-demanding broker is asked at most once an hour instead of on every check — one clear "verify in Settings > Sources" state, no repeated expired notices.

## v1.11.20

- Convert to video no longer dies on a proved video: the playing track itself is never taken as its own video twin, a transient picture-extraction failure does not grey the menu out, and once the official video is found the menu stays found (Starboy, Shape of You).
- Animated album art actually gets its chance: Apple and Spotify are asked in parallel with time to answer (Apple first), a provider timeout is not cached as "no clip", and the 5-6 second official-video loop still follows.
- Qobuz/Tidal verification recovery is visible and complete: silent re-bootstrap is attempted on every refusal path, including a session lost earlier, and its outcome is written to the log instead of failing silently.
- Lossless upgrades prove themselves on slow links: a found FLAC is no longer discarded for buffering at playback speed after a slow broker link.

## v1.11.19

- Convert to video plays the official music video, not a live/concert cut (Blinding Lights, New Rules); label-channel official uploads are found too (XYZ).
- Animated art in Krishna's order: Apple Music first, then Spotify Canvas, then the 5-6 second official-video loop — and it actually shows, without the long searching wait or the menu flipping back to "No animated clip found".
- Tidal/Qobuz verification lasts: sessions renew well before expiry and silently re-bootstrap if refused, instead of "verification over" after a few minutes.
- Lossless/Hi-Res lands faster and more reliably instead of falling back to YouTube Opus.
- Video player: picture warms faster, interrupted ranges retry instead of stalling, and the synced lyric line below the video keeps advancing in video mode.

## v1.11.18

- Song-change art transition is back to the previous build's, exactly as it was.
- YouTube video is back to the previous build's behaviour; the lyrics line no longer sits on top of the video, it stays below like before.
- Animated album art actually shows now, including on mobile data: songs without animated art get the Spotify-style 5-second loop from their official video.

## v1.11.17

- Back button works: a tap near the start goes to the previous song, a tap later restarts, exactly like the swipe preview already promised.
- Song-change art transition is quick now, and a slow or missing cover no longer leaves the previous song's art stuck on screen.
- Every song without animated art gets the Spotify-style 5-second loop from its own official video, including on mobile data and when Convert to video found the video first.

## v1.11.16

- Album art loads again: blank/dead covers fall back instead of staying empty, and a coverless song shows its animated clip full-screen.
- Animated art arrives fast: next song's clip is prefetched, providers time out instead of hanging.
- No animated art? A 5-6 second loop from the song's own official video plays, like Spotify Canvas.

## v1.11.15

- Player artwork, animated clip and video as in 1.11.2: square artwork otherwise, full-screen only with the full-screen artwork setting ON, Spotify Canvas full-screen on phone, original song-change dissolve.
- Convert to video finds the official video (Starboy) instead of saying no video version exists; a transient failure no longer blacks it out for the session.
- Tidal/Qobuz: provider 503s retry with backoff, and verification landing just after a track starts still upgrades that track to lossless/Hi-Res.
- Lyrics retry by themselves after a total miss instead of waiting for a tap; lrc.red still first.

## v1.11.14

- Player artwork, animated clip and video restored exactly as in 1.11.2: square artwork otherwise, full-screen only with the full-screen artwork setting ON, Spotify Canvas full-screen on phone, and the original song-change artwork dissolve.
- Animated clip and official-video finding keep the newer fixes, so clips and videos that exist are found; convert to video never switches to a 3D/8D reupload.
- Tidal/Qobuz lossless and Hi-Res unchanged.

## v1.11.13

- Apple Music-style player (Wavr/Auris): animated clip full-bleed, large square artwork otherwise, full-screen artwork setting controls the still cover, colours follow the cover.
- Convert to video never switches to a 3D/8D reupload; official video or it stays on audio.
- No more ghost/double artwork when an animated clip plays.
- Convert to video finds the official video again (Starboy, 52 Bars); "No video version found" only when there really is none.
- Song menu says "No animated clip found" honestly instead of "Show album art" when no clip exists.
- Tidal/Qobuz lossless and Hi-Res unchanged.

## v1.11.11

- Animated clip now dissolves in on a song change instead of cutting, on the same curve as the cover.
- "Show animated clip / Show album art" row is always there in the song menu.
- Community canvas clips reused across many songs are dropped, so a wrong clip cannot play for a song.
- Back button: one tap restarts the song, a second tap goes to the previous track.
- Video switch: a failed official-video pairing no longer ends the search; the lyric line sits under the video card, not on it.
- Tidal/Qobuz lossless and Hi-Res stay as they were in 1.11.9.

## v1.11.10

- Animated clip now dissolves in on a song change instead of cutting, on the same curve as the cover.
- "Show animated clip / Show album art" row is always there in the song menu.
- Community canvas clips reused across many songs are dropped, so a wrong clip cannot play for a song.
- Back button: one tap restarts the song, a second tap goes to the previous track.
- Video switch: a failed official-video pairing no longer ends the search; the lyric line sits under the video card, not on it.
- Tidal/Qobuz lossless and Hi-Res stay as they were in 1.11.9.

## v1.11.9

- Album art settle restored from the old build: no more full-screen/card flash when an animated clip hands over to still art.
- Artist pages now show only the artist's own albums and singles (from Laya v1.9.8).
- Lock-screen player permissions cleaned up: overlay only, no full-screen intent permission.

## v1.11.8

- Full-screen album art is back: Apple Music and Spotify animated clips play full-bleed, still art fills the screen by default.
- Animated / Simple art option with the 5-second loop, and art transitions between songs.
- High-res covers for YouTube video tracks — no low-res or flickering covers during transitions; local tracks show their own cover.
- Stale album art, canvas clip search and session expiry fixes.
- Convert to video retries instead of wrongly saying the original video is not available.

## v1.11.7

- Lyrics: lrc.red is checked first and every provider is searched; YouTube Music is only the last fallback.
- Convert to video now picks the official video only — no third-party covers — and starts without a thumbnail flash.
- Animated clip (Canvas) search fixed: clips that exist are found and play as a loop again.
- Qobuz session no longer expires after a few minutes; Tidal lossless works on its own, without Qobuz.
- Automix mixing no longer tears on lossless/Hi-Res tracks, and album art changes instantly on next.
- New: Monochrome FLAC lossless source, independent of Tidal/Qobuz.
- New: Smart Crossmix — transition styles, length presets and DJ stunts in Player Settings.
- Art transition and mini-player art transition settings, on by default.

## v1.11.6

- Album art morphs into the next song instantly (slide + blur), background colours follow the art, lyrics stay in sync.
- Automix model is included with the app now — no separate download.
- New: lyrics timing nudge and source label, playlist import/export (Spotify, Apple Music, M3U8, JSON, CSV), Wrapped streak and top hour.
- New: audio-info sheet, search by lyric line, save your own .lrc, per-song EQ presets, block a song, smart playlists, privacy controls, library check.
- Convert to video starts faster, with synced lyrics on the video.
- Dynamic Island player removed.

## v1.11.5

- Album art transition fixed: no old art flashes when the song changes.
- Lossless is faster, and an expired Tidal/Qobuz session now clearly asks to re-verify.
- Lyrics: lrc.red is checked first, lyrics are cached, and they apply automatically.
- Animated clip status is shown clearly in the player.
- New Dynamic Island player: a floating pill at the top that expands with seek/like controls; toggle it in Settings.
- Player menu is back in the original order.

## v1.11.4

- Spotify Wrapped with full animation: ripple waves, count-up minutes, flipping cards.
- Premium wavr Wrapped: frosted glass, champagne gold, SF fonts.
- Album art transition fixed, including next while animated art is playing.
- Lossless: expired Tidal/Qobuz session now asks clearly to re-verify instead of getting stuck, and upgrade is faster.
- Player menu back in the original order, with animated clip status shown clearly.
- Gmail/Drive backup in onboarding so your Wrapped stats survive reinstall; backup file is now named wavr-backup.

## v1.11.3

- Lossless (Tidal/Qobuz) arrives in seconds, no repeated verification.
- Lyrics load instantly.
- Animated album art menu fixed.
- Replay/Wrapped in 3 styles (Apple Music, Spotify, wavr).

## v1.11.2

- Lock screen: big iPhone-style clock in the centre, seek bar fixed.
- Tidal/Qobuz verification is no longer asked again and again.
- Lyrics load much faster, and the current line shows on the lock screen.
- Convert to video is fast now, with lyrics in sync with the video.
- Update popup no longer offers the version you already have.
- TV: new wavr logo and banner, next/previous buttons in the player, faster lyrics.

## v1.11.1

- Liquid Glass circular bar is on by default again.
- Lossless (Tidal/Qobuz) arrives automatically and faster; lyrics load faster.
- Lock-screen player is opt-in now; output pill tap switches device.
- Fast convert-to-video with synced lyrics; Smart Radio; Spotify tab removed from search.

- Login orbit cards now show real Spotify album art (new releases, then trending/featured covers); gold badge fallback when Spotify refuses pre-login. SF Pro Display (bundled) on login titles/wordmark.
