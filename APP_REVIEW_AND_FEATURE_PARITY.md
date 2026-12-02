# yt-mini: stability review and full feature parity (December 2026)

This review covers the whole Android app (`app/`, about 30,000 lines of Kotlin). It has three
parts: the bugs fixed in this pass, every feature of the official YouTube and YouTube Music
apps (from minor to major) and whether yt-mini supports it, and what yt-mini does that the
official apps don't, plus ideas for what to build next.

Status values: **Yes**: works like the official app. **Yes (new)**: added in the second pass (see 1b). **Partial**: works with gaps (see the
remark). **Different**: deliberately done another way. **No**: missing.
Statuses come from reading the code and the existing parity notes. They were not re-checked on
a device in this pass.

---

## 1. Bugs, pitfalls, leaks and crashes fixed in this pass

| # | Area | Problem | Effect for the user | Fix |
|---|---|---|---|---|
| 1 | Playback service (`onBind`) | Every client that bound to the service got the app's private binder, and the media session binder was thrown away | **Android Auto, Wear OS, Assistant and other external media controllers could never connect**, even though the app declares Auto support | Session actions get the session binder; only the app's own UI gets the private one |
| 2 | Stable volume | `LoudnessEnhancer` stayed attached to the old audio session when the session changed (the equalizer was reset, this was not) | Stable volume stopped boosting quiet videos after a session change, and a native audio effect leaked | Released and rebuilt on every audio session change |
| 3 | Error retry | An automatic retry (1-3 s after a playback error) re-loaded the video that failed, even if you had already moved on | **Skipping or opening another video right after an error snapped playback back to the failed one** | The retry is a cancellable job, cancelled by any new load, and it checks the item is still current |
| 4 | Play button | Pressing play after a video or song had ended did nothing (`play()` at `STATE_ENDED` is a no-op) | You had to seek back by hand to watch again | Play at the end restarts from 0, as in the official apps |
| 5 | Shuffle | Shuffle picked a random track on every Next, so songs repeated, Up next didn't show the real order, and Previous ignored shuffle | Repeated songs, a misleading queue, and crossfade switched off whenever shuffle was on | Shuffle now reorders Up next once (YT Music behaviour); turning it off restores the original order and keeps tracks added meanwhile; crossfade works while shuffled |
| 6 | App swiped away | A paused or empty player kept the service (and its notification) alive after the app was removed from recents | Wasted memory and battery; a stale notification | `onTaskRemoved` stops the service unless something is actually playing |
| 7 | Ambient mode (`FrameGrabber`) | `TextureView.getBitmap()` was called on a background thread | **Possible native crash** when the watch page closed while a frame was being sampled | Frame copy on the main thread (it's 16x9 pixels); colour maths stays in the background |
| 8 | Home inline previews | A preview cancelled mid-load (by scrolling) left a stale "loading" marker | Coming back to that card never started its preview again | The marker is cleared when the load is cancelled |
| 9 | Stream info de-duplication | A forced refresh removed *another* caller's in-flight request from the shared map | Duplicate network requests for the same video under contention | Only the caller's own entry is removed |
| 10 | YT Music page cache | The artist/album/playlist page cache had no size limit | Memory grew with every page opened during a long session | Capped at 40 entries |
| 11 | **Jank: app root** | `NexusApp` read the whole `PlaybackState`, which changes every 400 ms during playback | **The app shell, both home screens and every open page recomposed about 2.5 times a second** whenever anything played, along with rebuilt mini-player hooks | Each needed field (`currentItem`, `isPlaying`, video mode, PiP eligibility) is a separate `derivedStateOf`; it only fires when that value changes |
| 12 | Jank: Home | `YouTubeHomeScreen` also read the whole state, only to learn the playback mode | The whole feed recomposed on every position tick | Derived playback mode only |
| 13 | Jank: floating player / pages | `FloatingHooks` carried the full state into every page; the progress line was laid out in composition | Every page recomposed on every tick | The floating window reads the state itself; progress is drawn in the draw phase (no recomposition) |
| 14 | Jank: Samples | The Samples pager read the whole state | The pager recomposed on every tick | A snapshot with position fields cleared |
| 15 | CPU: ad filter | Up to 12 regular expressions ran over the full signed URL on every 4 MB stream chunk | Wasted CPU on every request | Stream hosts (`googlevideo.com`) only need the ad query check |
| 16 | Dead code | An unused list was built on every short precache | Small waste | Removed |

### Checked and found sound (no change needed)

- `PlaybackCache` is a process-wide singleton, so two `SimpleCache` instances can't collide on one folder.
- Player listeners, lifecycle observers and receivers in the UI are all removed in `onDispose`.
- Download progress notifications are throttled to one a second.
- Feed and stream caches are LRU-bounded; `prefetched` is capped and expires.
- `io {}` wraps in `runCatching`, but `withContext` still rethrows cancellation, so cancelled loads don't show errors.
- Shorts players are released when the tab is left, and background play is blocked for Shorts.

### Known risks left as they are (they need a device to change safely)

| Risk | Why it's left | Suggested next step |
|---|---|---|
| Two notifications share id 1001: Media3's automatic media notification, and the app's own one posted with `startForeground` | Changing it means picking one notification path and testing it on Android 12-15 | Drop the custom notification and use a `MediaNotification.Provider` (custom next/previous via session commands) |
| Two noisy-audio handlers (ExoPlayer's `setHandleAudioBecomingNoisy` and a manual receiver) | Harmless duplicate | Remove the manual receiver |
| `VideoWatchScreen` and `MusicPlayerScreen` still recompose on each position tick | They show the position, and they are 1,500+ line screens | Move position into its own `StateFlow` and read it only in the seek bar and time labels |
| The inline preview player has no audio focus when unmuted | Rare (previews never run while yt-mini plays) | Give it `AudioAttributes` with focus handling |
| R8 minification is off by default | Needs a device check of NewPipeExtractor and Rhino reflection | Turn on `-Pminify=true` with keep rules for both; the APK gets smaller and startup faster |
| Scraping (NewPipeExtractor / InnerTube) breaks when YouTube changes its site | Inherent to an unofficial client | Keep the extractor version current; the in-app updater ships fixes |

---

## 1b. Features added in the second pass

| Feature | Where | How it works |
|---|---|---|
| Clips | Watch page **Clip** pill; You → **Your clips** | 5-60 s from the current moment, with a title; saved clips play on a loop (the service seeks back at the end); share as `youtu.be/ID?t=start` |
| Shorts seek bar | Bottom of the playing short | Progress drawn without recomposition; drag to scrub, with a time label |
| Lyrics on the lock screen | Settings → Lyrics on the lock screen (on) | The service fetches time-synced lyrics (cached with Now playing) and the session player reports the sung line as the artist line |
| Speed dial | YT Music Home | Pins (long-press or song menu) then recent songs, 3 x 3 |
| Podcast inbox | YT Music Library → New episodes / Episodes for later | YT Music's own auto playlists (`VLRDPN`, `VLSE`), signed in |
| Mini player style | Settings → Floating mini player | Off docks minimised videos in the bar above the tabs, as on YouTube |
| Quiet hours | Settings → Notifications → Quiet hours | Upload alerts arrive silently in the chosen window, which may cross midnight |
| Report | Video menu → Report | Opens the video on youtube.com in a browser, where the signed-in report form is |

Covered by 14 new unit tests (`NewFeaturesTest`): quiet-hour windows, clip ranges, links and storage, and Speed dial ordering.

### What can't be built, and why

| Feature | Reason |
|---|---|
| Super Thanks, Super Chat, memberships, purchases | Payments run through Google Play billing in YouTube's own app |
| YouTube Kids / supervised accounts | Supervised accounts can't sign in to third-party apps |
| Listen together | Needs Google's session servers |
| Hum / sing to search, Lens | Needs Google's recognition services |
| Tune your mix | The controls aren't exposed to other clients |
| Premiere countdown | The data sources don't report a premiere's start time |
| Shorts camera, Remix, upload, go live | Content creation, left out on request |

---

## 1c. Third pass: the remaining buildable items, and the ambient-mode fix

**Ambient mode was not working.** The settings flag and the frame sampling were wired up, but the
glow was drawn *behind* the video surface, which paints an opaque black box over its whole area.
So the glow inside the player (and the coloured bars in fullscreen) was always hidden. The only
visible part was a 28% page tint that was easy to miss, and nothing showed until a frame had been
sampled. Fixed:

- The surface is transparent around the picture under ambient mode, so fullscreen bars are coloured.
- A radial halo bleeds out around the player box on the watch page, and the tint down the page is
  stronger (45% on dark, 22% on light) and reaches further.
- The thumbnail's colour is used the moment a video opens; the real frame takes over once sampled.
- The colour maths is plain Kotlin with unit tests (`AmbientTintTest`).

| Added | Where |
|---|---|
| Live video in the docked mini-player bar | Home and every page, when the floating mini player is off |
| Search inside a channel | Magnifier in a channel page's top bar |
| Spelling correction | Above search results |
| Shorts, Live now and Posts shelves | Home feed, "All" chip |
| Multiview | "Multiview" on the Live now shelf |
| 360° video | Automatic for streams with 360 metadata |
| Playlist visibility | Lock / link / globe button on an account playlist |
| Android TV launch support | TV home screen (remote navigation, phone layout) |
| Accessibility | Seek bars as sliders; player rewind / forward / play actions |

Still not done: real YouTube clips on the account (no public endpoint, so clips stay on the device),
a TV-specific interface, VR headset mode, and a full accessibility audit.

---

## 1d. Resume sync and the TV interface

**Resume sync.** Signed-in feeds and history mark each video with how much of it the account has
watched (YouTube's red bar, from any device). Both layouts are read: `percentDurationWatched` (classic) and
`startPercent` (lockup). The share is merged into this device's resume points; a place saved here in
the last 10 minutes wins because it hasn't reached the account yet. Videos finished elsewhere drop
their resume point, and a share with no known length is kept until the video is played. So a video
left on a TV or computer continues at the same place here (`ResumeSyncTest`, 10 tests).

**TV interface.** On Android TV / Google TV the app opens a 10-foot layout instead of the phone
screens. The rows are Continue watching, Recommended, Live now, subscriptions per channel, search with
recent searches, Library (Watch later, Liked, History, Downloads, playlists) and YT Music shelves. The
player and the account sync are shared with the phone app.

---

## 2. Official YouTube app: feature parity

### 2.1 Navigation and shell

| Feature | Status | Remarks |
|---|---|---|
| Bottom bar: Home, Shorts, Create (+), Subscriptions, You | Partial | Home, Shorts, Subscriptions, You. Create is a camera button in the top bar |
| Side navigation rail on tablets and foldables | Yes | Shown at 600 dp width and above |
| Top bar: logo, Cast, notifications bell, search | Yes | The logo also switches to YT Music |
| Pull to refresh | Yes | A failed refresh keeps the list |
| Tap Home again to scroll to the top | Yes | |
| Back from another tab returns to Home | Yes | |
| Predictive back gesture (Android 14+) | Yes | Pages follow the gesture |
| Light / dark / system theme | Yes | |
| App language and content country | Yes | Per-app locale on Android 13+ |
| Hide the bottom bar on scroll | Yes | |
| Mini player bar above the tabs | Yes (new) | Settings → **Floating mini player** off docks videos in the bar, showing the live video, like YouTube; on (default) keeps the movable floating window |

### 2.2 Home and discovery

| Feature | Status | Remarks |
|---|---|---|
| Personalised home feed (signed in) | Yes | InnerTube account feed |
| Topic chips | Yes | The account's own chips when signed in |
| Explore / Trending destinations | Yes | Gaming is excluded on purpose |
| Muted inline playback in the feed | Yes | With a scrubber and mute button; off with Data saver |
| Continue watching shelf / red progress bars on thumbnails | Yes | Progress bars from saved positions |
| "Not interested" / "Don't recommend channel" | Yes | Hidden locally and sent to the account with YouTube's own feedback tokens |
| Shorts shelf inside Home | Yes (new) | A Shorts shelf after the first videos on Home; a tap opens the Shorts tab on that short |
| Ads, promoted content, Premium upsell | Different | None: ad-free by design |
| Posts / community shelf in Home | Yes (new) | "Posts" shelf with recent posts from the channels you follow (text, image, poll choices, attached video) |
| Breaking news / live shelves | Yes (new) | "Live now" shelf on Home, with a Multiview button |

### 2.3 Search

| Feature | Status | Remarks |
|---|---|---|
| Text search with suggestions | Yes | |
| Search history (local) | Yes | |
| Voice search | Yes | System speech recogniser |
| Filters: type, upload date, duration, features, sort | Yes | |
| Search inside a channel | Yes (new) | Magnifier on channel pages; uses the channel's own search tab |
| Spelling correction ("Showing results for") | Yes (new) | "Showing results for X · Search instead for Y", or a tappable "Did you mean X" |
| Search by image / Lens, hum to search | No | Needs Google Lens and Google's audio-recognition service |

### 2.4 Watch page and player

| Feature | Status | Remarks |
|---|---|---|
| Adaptive streaming (DASH) up to the highest quality | Yes | Generated DASH manifest; progressive and combined-stream fallbacks |
| Quality picker (Auto, fixed, Higher picture / Data saver) | Yes | Separate Wi-Fi and mobile defaults |
| Playback speed 0.25x-2x, custom speed | Yes | Remembered per video |
| Captions, auto-translate, caption styling | Yes | Size and background options |
| Audio track / language picker (dubs, descriptive audio) | Yes | |
| Double-tap seek with running total | Yes | Seek length is configurable |
| Swipe down to minimise, swipe up for fullscreen | Yes | |
| Pinch to zoom / fill in fullscreen | Yes | Pinch out fills the screen, pinch in fits the whole picture |
| Screen lock in fullscreen | Yes | |
| Chapters (seek bar gaps, list, current chapter) | Yes | |
| Storyboard previews while seeking | Yes | |
| Most replayed heat map, Jump ahead | Yes | |
| End screens and info cards | Yes | |
| Autoplay toggle and Up next | Yes | YouTube's own Up next list first |
| Loop video | Yes | |
| Sleep timer, including end of video | Yes | |
| Stable volume | Yes | Based on YouTube's loudness data; fixed in this pass |
| Ambient mode | Yes (fixed) | Was invisible: the video surface's black background covered the glow. Now a halo around the player and a tint down the page, starting from the thumbnail's colour and then following the picture |
| Picture-in-picture, including auto-enter | Yes | Android 12+ auto-enter; aspect ratio follows the video |
| Background play | Different | Always on (a Premium feature in the official app) |
| Like / dislike, subscribe, notification bell | Yes | Synced with the account when signed in |
| Share, Save to playlist, Download | Yes | |
| Description with links, timestamps and hashtags | Yes | |
| Comments: sort, like, reply, post (signed in) | Yes | |
| Live streams, live chat and chat replay | Yes | |
| Transcript | Yes | |
| Cast to a TV / Link with TV code | Yes | Google Cast plus the TV-code lobby |
| Clip | Yes (new) | **Clip** pill on the watch page: 5-60 s from the current moment, with a title. Saved clips play on a loop in Your clips and share as a link to their start. YouTube's own clip links need its servers, so they are saved on the device; the account's clips page is linked from Your clips |
| Thanks / Super Thanks, Super Chat, memberships | No | Payments go through Google Play billing in YouTube's own app; a third-party app can't charge for them |
| Report | Yes (new) | Opens the video on youtube.com in the browser, where YouTube's signed-in report form is (reports can't be filed from a third-party app) |
| Remix, "Create a Short with this sound" | No | Creating content is out of scope, like upload |
| Multi-view (several live streams) | Yes (new) | Up to four live streams in a grid; tap a tile to hear it, expand to open it |
| 360° video | Yes (new) | Videos whose stream carries 360 metadata play on Media3's spherical surface; turn the phone to look around. No VR (Cardboard) headset mode |
| Premieres countdown and reminders | Partial | Reminder notifications exist; the data sources don't report a premiere's start time, so there is no countdown |

### 2.5 Shorts

| Feature | Status | Remarks |
|---|---|---|
| Vertical swipe feed, loop | Yes | Two-deck player: the next short is prepared before you swipe |
| Like, dislike, comments, share, save, subscribe | Yes | |
| Recommended Shorts feed | Yes | YouTube's own sequence first |
| Shorts never play in the background or PiP | Yes | |
| Shorts progress / scrub bar | Yes (new) | Thin progress line on the playing short; drag along it to scrub, with a time label |
| Remix, Use this sound, Shorts camera, effects | No | |

### 2.6 Subscriptions, notifications and You

| Feature | Status | Remarks |
|---|---|---|
| Subscriptions feed, channel row, All page | Yes | |
| Notifications inbox | Yes | |
| New-upload push notifications | Yes | Background worker (polling, not real push) |
| Notification settings, quiet hours | Yes (new) | Per-channel All / Personalised / None bell; new **Quiet hours** deliver upload alerts silently overnight |
| History, with pause and clear | Yes | |
| Playlists: create, edit, reorder, privacy | Yes (new) | Create, rename, add, remove, reorder and **visibility** (Public / Unlisted / Private), all mirrored to the account |
| Watch later, Liked videos | Yes | |
| Downloads: quality choice, Wi-Fi only, smart downloads | Yes | |
| Your clips, Your movies, Time watched | Yes | |
| Account and brand-account switcher | Yes | |
| Incognito mode | Yes | |
| Restricted mode | Yes | |
| Take a break / bedtime reminders | Yes | Counts watching time only |
| YouTube Kids / supervised accounts, parental controls | No | Supervised Google accounts can't sign in to third-party apps; Restricted mode is the available filter |
| Purchases and memberships, Premium settings | No | Billing only (see Super Thanks); Premium features are free here anyway |
| Upload video, go live, YouTube Studio | Not in scope | Left out on request |

### 2.7 System integration

| Feature | Status | Remarks |
|---|---|---|
| Open youtube.com / youtu.be links, share-to-app | Yes | |
| App shortcuts, home-screen widgets | Yes | |
| Media notification, lock screen controls | Yes | Duplicate notification id risk noted above |
| Android Auto | Yes (fixed) | Couldn't connect before this pass (binder bug) |
| Wear OS / Assistant media control | Yes (fixed) | Same fix |
| Google TV / Android TV app | Yes (new) | Its own TV interface: side menu (Home, Subscriptions, Search, Library, Music), rows of large cards that grow when focused, and a full-screen remote-driven player (OK play/pause, left/right seek, Back to the menu). Settings and sign-in are still done on the phone layout |
| Accessibility (TalkBack labels, large text) | Partial (improved) | Seek bars (video, music, Shorts) are now TalkBack sliders; the player has Rewind / Forward / Play actions in place of double-tap; player buttons announce as buttons. Not a full audit |

---

## 3. Official YouTube Music app: feature parity

| Feature | Status | Remarks |
|---|---|---|
| Bottom bar: Home, Samples, Explore, Library | Yes | Samples feed added earlier |
| Home moods, shelves, Listen again, Quick picks | Yes | |
| Your Mix / personalised mixes | Yes | |
| Explore: new releases, charts, moods and genres, podcasts | Yes | |
| Search with Songs / Videos / Albums / Artists / Playlists / Podcasts / Episodes filters | Yes | |
| Song / Video switch for the same track | Yes | Plays the paired music video |
| Now playing: Up next, Lyrics, Related | Yes | |
| Time-synced lyrics (karaoke) | Yes | |
| Endless radio / autoplay | Yes | Refills when two tracks are left |
| Start radio, Play next, Add to queue | Yes | |
| Reorder or remove queue items (drag, swipe) | Yes | |
| Shuffle | Yes (fixed) | Now reorders Up next once, like YT Music |
| Repeat one / all | Yes | |
| Crossfade between songs | Yes | True overlapping crossfade (YT Music has none) |
| Equalizer | Yes | Presets plus custom bands (YT Music sends you to the system EQ) |
| Skip silence | Yes | |
| Album, artist and playlist pages, Go to album / artist | Yes | |
| Song credits | Yes | |
| Library: playlists, songs, albums, artists, subscriptions | Yes | Signed in |
| History, Recap | Yes | Signed in |
| Downloads, smart downloads, offline mixtape | Yes | Smart downloads with a song-count setting play the same role as the offline mixtape |
| Uploaded music / On this device | Partial | On this device yes; uploading to the cloud library no |
| Podcasts: episodes, resume, speed, followed shows | Yes (new) | Library tabs **New episodes** (followed shows) and **Episodes for later** (signed in), plus the Podcasts tab and Explore |
| Speed dial | Yes (new) | 3 x 3 grid on Home: pinned items first (long-press, or Pin in a song's menu), then recent songs |
| Listen together | No | Needs Google's session servers, which third-party apps can't use |
| Hum to search, Sing to search | No | Needs Google's audio-recognition service |
| Your Mix customisation ("tune your mix") | No | YouTube doesn't expose the tuning controls to other clients |
| Car mode / Android Auto browsing | Yes (fixed) | Auto library browsing works now that the binder is fixed |
| Sleep timer | Yes | Including end of song |
| Lock screen and notification lyrics | Yes (new) | The line being sung shows on the lock screen, in the notification and in Auto (switch in Settings) |

---

## 4. What yt-mini has that the official apps don't

| Extra | Remarks |
|---|---|
| One app for both YouTube and YouTube Music | Tap the logo to switch; each side remembers its tab, scroll and last track |
| No ads anywhere | Blocks ad hosts and ad formats at the stream level |
| Background play, PiP and downloads without Premium | |
| SponsorBlock auto-skip | Can be switched off |
| Return YouTube Dislike counts | Can be switched off |
| True crossfade between songs and a built-in equalizer | |
| Skip silence, also for videos | |
| Per-video remembered playback speed | |
| Resume position for every long video, also offline | |
| Floating mini-player window on every page | Drag to move, pinch to resize |
| Liquid-glass design with blur, haptics and ambient glow | |
| Local backup and restore, Takeout import | Library, history and settings |
| Official Data API first, scraping fallback, with a quota guard | Keeps working when either source fails |
| In-app updater and a crash reporter | |
| Playback self-test (diagnostics) in Settings | |
| Data saver with separate Wi-Fi and mobile quality caps | |
| Offline-aware playback | Waits for the network, then continues from the same spot |

---

## 5. Recommended next features and improvements

Ordered by value for the effort.

### Stability and speed

1. **One media notification**: replace the hand-built notification with a Media3 `MediaNotification.Provider`. This ends the shared-id conflict and gives proper custom buttons (like, shuffle).
2. **A separate position flow**: move `currentPositionMs` / `bufferedPositionMs` out of `PlaybackState` into their own `StateFlow` that only seek bars and time labels read. The watch page and Now playing then stop recomposing several times a second.
3. **R8 plus baseline profile**: turn on minification with keep rules for NewPipeExtractor and Rhino, and regenerate `baseline-prof.txt` with a Macrobenchmark. The official apps rely on both; expect roughly 20-30% faster cold start and a smaller APK.
4. **Watchdog for stuck loads**: if `isResolving` lasts more than 20 s, cancel and retry with `forceRefresh`, the way the official player recovers silently.
5. **Image loading tuned to the device**: cap Coil's memory cache by `ActivityManager.memoryClass` and use `RGB_565` for thumbnails on low-RAM phones.
6. **StrictMode and LeakCanary in debug builds**: catch main-thread disk access and leaked activities automatically.
7. **UI screenshot tests (Paparazzi) and a Macrobenchmark scroll test in CI**: catch regressions before release.

### Features

Done in the second pass: Shorts seek bar, lock-screen lyrics, clips, quiet hours, podcast inbox, Speed dial, and a docked mini-player option.

1. **Live video in the docked mini-player bar** (it shows the thumbnail today).
2. **360 / VR video** using Media3's spherical surface.
3. **Search within a channel** (InnerTube channel search).
4. **Clips on the account**: create real YouTube clips when signed in (needs its clip endpoint).
5. **Podcast auto-download** of new episodes from followed shows.
6. **Queue persistence across process death**, including the radio continuation token.
7. **DeArrow-style original titles and thumbnails** (optional, like SponsorBlock).
8. **Audio-only mode for any video**, saving data (the data path already exists through the music player).
9. **Download to SD card and download quality per network**.
10. **Android TV / Google TV build**, reusing the data layer with a Leanback / Compose for TV UI.
11. **Material You dynamic colour option** alongside the liquid-glass theme.
12. **Offline search of downloads and history**.
13. **Hum to search** (on-device audio fingerprint, or a lyrics-snippet search fallback).
