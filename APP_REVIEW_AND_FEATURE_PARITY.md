# yt-mini: stability review and full feature parity (December 2026)

This review covers the whole Android app (`app/`, about 30,000 lines of Kotlin). It has three
parts: the bugs fixed in this pass, every feature of the official YouTube and YouTube Music
apps (from minor to major) and whether yt-mini supports it, and what yt-mini does that the
official apps don't, plus ideas for what to build next.

Status values: **Yes**: works like the official app. **Partial**: works with gaps (see the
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

### 2.2 Home and discovery

| Feature | Status | Remarks |
|---|---|---|
| Personalised home feed (signed in) | Yes | InnerTube account feed |
| Topic chips | Yes | The account's own chips when signed in |
| Explore / Trending destinations | Yes | Gaming is excluded on purpose |
| Muted inline playback in the feed | Yes | With a scrubber and mute button; off with Data saver |
| Continue watching shelf / red progress bars on thumbnails | Yes | Progress bars from saved positions |
| "Not interested" / "Don't recommend channel" | Partial | Hidden locally; not sent to the account |
| Shorts shelf inside Home | Partial | Shorts have their own tab |
| Ads, promoted content, Premium upsell | Different | None: ad-free by design |
| Posts / community shelf in Home | No | Posts are only on channel pages |
| Breaking news / live shelves | Partial | Live items appear, but there's no dedicated shelf |

### 2.3 Search

| Feature | Status | Remarks |
|---|---|---|
| Text search with suggestions | Yes | |
| Search history (local) | Yes | |
| Voice search | Yes | System speech recogniser |
| Filters: type, upload date, duration, features, sort | Yes | |
| Search inside a channel | Partial | Depends on the channel page source |
| Spelling correction ("Showing results for") | Partial | Shows whatever the extractor returns |
| Search by image / Lens, hum to search | No | |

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
| Pinch to zoom / fill in fullscreen | Partial | Fill mode exists; pinch gesture varies |
| Screen lock in fullscreen | Yes | |
| Chapters (seek bar gaps, list, current chapter) | Yes | |
| Storyboard previews while seeking | Yes | |
| Most replayed heat map, Jump ahead | Yes | |
| End screens and info cards | Yes | |
| Autoplay toggle and Up next | Yes | YouTube's own Up next list first |
| Loop video | Yes | |
| Sleep timer, including end of video | Yes | |
| Stable volume | Yes | Based on YouTube's loudness data; fixed in this pass |
| Ambient mode | Yes | Samples the real frame; crash fixed in this pass |
| Picture-in-picture, including auto-enter | Yes | Android 12+ auto-enter; aspect ratio follows the video |
| Background play | Different | Always on (a Premium feature in the official app) |
| Like / dislike, subscribe, notification bell | Yes | Synced with the account when signed in |
| Share, Save to playlist, Download | Yes | |
| Description with links, timestamps and hashtags | Yes | |
| Comments: sort, like, reply, post (signed in) | Yes | |
| Live streams, live chat and chat replay | Yes | |
| Transcript | Yes | |
| Cast to a TV / Link with TV code | Yes | Google Cast plus the TV-code lobby |
| Clip | No | Your clips list exists; making a clip doesn't |
| Thanks / Super Thanks, Super Chat, memberships | No | |
| Report, Remix, "Create a Short with this sound" | No | |
| Multi-view (several live streams), 360 / VR video | No | 360 plays flat |
| Premieres countdown and reminders | Partial | Reminder notifications exist; no countdown UI |

### 2.5 Shorts

| Feature | Status | Remarks |
|---|---|---|
| Vertical swipe feed, loop | Yes | Two-deck player: the next short is prepared before you swipe |
| Like, dislike, comments, share, save, subscribe | Yes | |
| Recommended Shorts feed | Yes | YouTube's own sequence first |
| Shorts never play in the background or PiP | Yes | |
| Shorts progress / scrub bar | Partial | Tap to pause; no seek bar |
| Remix, Use this sound, Shorts camera, effects | No | |

### 2.6 Subscriptions, notifications and You

| Feature | Status | Remarks |
|---|---|---|
| Subscriptions feed, channel row, All page | Yes | |
| Notifications inbox | Yes | |
| New-upload push notifications | Yes | Background worker (polling, not real push) |
| Notification settings, quiet hours | Partial | Enable / disable and bedtime; no per-channel "All / Personalised" choice |
| History, with pause and clear | Yes | |
| Playlists: create, edit, reorder, privacy | Partial | Create, add and remove; reordering and privacy depend on the account API |
| Watch later, Liked videos | Yes | |
| Downloads: quality choice, Wi-Fi only, smart downloads | Yes | |
| Your clips, Your movies, Time watched | Yes | |
| Account and brand-account switcher | Yes | |
| Incognito mode | Yes | |
| Restricted mode | Yes | |
| Take a break / bedtime reminders | Yes | Counts watching time only |
| YouTube Kids / supervised accounts, parental controls | No | |
| Purchases and memberships, Premium settings | No | |
| Upload video, go live, YouTube Studio | Partial | The upload screen exists but is hidden |

### 2.7 System integration

| Feature | Status | Remarks |
|---|---|---|
| Open youtube.com / youtu.be links, share-to-app | Yes | |
| App shortcuts, home-screen widgets | Yes | |
| Media notification, lock screen controls | Yes | Duplicate notification id risk noted above |
| Android Auto | Yes (fixed) | Couldn't connect before this pass (binder bug) |
| Wear OS / Assistant media control | Yes (fixed) | Same fix |
| Google TV / Android TV app | No | Phone and tablet only |
| Accessibility (TalkBack labels, large text) | Partial | Most controls have descriptions; not audited |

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
| Downloads, smart downloads, offline mixtape | Partial | Smart downloads yes; no offline-mixtape slider |
| Uploaded music / On this device | Partial | On this device yes; uploading to the cloud library no |
| Podcasts: episodes, resume, speed | Partial | Plays and resumes; no podcast subscriptions inbox |
| Listen together, Speed dial, Hum to search, Sing to search | No | |
| Your Mix customisation ("tune your mix") | No | |
| Car mode / Android Auto browsing | Yes (fixed) | Auto library browsing works now that the binder is fixed |
| Sleep timer | Yes | Including end of song |
| Lock screen and notification lyrics | No | |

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

1. **Shorts scrub bar** (long-press to seek) and a "more from this sound" link.
2. **Lyrics in the notification and lock screen** (YT Music has these on some devices).
3. **Clip creation** (start/end picker, then share a timestamped link).
4. **Per-channel notification level** (All / Personalised / None).
5. **Podcast inbox**: followed shows with new episodes and auto-download.
6. **Queue persistence across process death**, including the radio continuation token.
7. **DeArrow-style original titles and thumbnails** (optional, like SponsorBlock).
8. **Audio-only mode for any video**, saving data (the data path already exists through the music player).
9. **Download to SD card and download quality per network**.
10. **Android TV / Google TV build**, reusing the data layer with a Leanback / Compose for TV UI.
11. **Material You dynamic colour option** alongside the liquid-glass theme.
12. **Offline search of downloads and history**.
13. **Hum to search** (on-device audio fingerprint, or a lyrics-snippet search fallback).
