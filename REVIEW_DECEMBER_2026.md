# yt-mini: full review and stabilisation plan (December 2026)

Scope: the whole Android app (`app/`, about 33,000 lines of Kotlin: data layer, playback service,
Compose UI). The web prototype in `src/` and `web/` is a design mock-up on sample data and was not
reviewed. Parts 1-3 are the review, part 4 is what this pass changed, and part 5 is the plan for
what is left.

Verification: the 275 JVM unit tests pass (3 are new) and the debug APK builds. **Nothing was run
against live YouTube**: the build environment can't reach youtube.com. That is why every change
that moves a screen to the website keeps the official API as its fallback, so a scraping failure
leaves the screen no worse off than before.

---

## 1. Overall verdict

The app is ambitious and, for an unofficial client, well built. It is much more than a thin
wrapper:

- **Strengths.** Extensive defensive code (`io {}` wraps everything in `Result`, with one retry for
  dropped connections), de-duplicated and cached stream lookups, LRU-bounded caches, a patient load
  policy for ExoPlayer, careful service lifecycle handling (the foreground-start refusal on Android
  12+ is handled), friendly error wording (`FriendlyError`), 270+ unit tests including a mock-server
  test of the API client, and Paparazzi screenshots of the real composables.
- **Main weakness before this pass: API usage was upside down.** The official Data API was asked
  first for search, the watch page, channels, playlists, comments and links. The website was only
  the fallback. Because playback must scrape the video anyway, the watch page paid for every video
  twice: API units *and* the extractor request. Search used 100 units each, so the day's budget
  allowed only about 60 searches.
- **Second weakness: duplicated requests.** Opening one video triggered: the extractor's
  `StreamInfo` (shared with playback, good), the API video plus channel lookups, **two** identical
  website `next` requests (Up next, then Most replayed / live chat), and **two extra full searches**
  to pad the related list. That is slow on mobile data and makes YouTube's bot checks more likely.
- **Size.** Several files exceed 1,000 lines (`MediaPlaybackService` 1,945, `YouTubeRepository`
  1,933, `VideoWatchScreen` 1,623, `WatchPlayer` 1,286). They work, but they are hard to change
  safely. See the plan.

## 2. Backend review: how YouTube is reached

| Layer | What it does | Assessment |
|---|---|---|
| `NewPipeDownloader` | OkHttp downloader for NewPipeExtractor; retries GETs once on 5xx or a dropped connection; maps 429 to a CAPTCHA error | Sound. 60 s call timeout, cookies only when signed in |
| `InnerTube` | The website's own JSON API (`youtubei/v1`) as the WEB client, with SAPISIDHASH auth when signed in; falls back to an older client version on HTTP 400 | Sound. `next` was requested twice per video (fixed). Client version string will age; the fallback covers one step |
| `YouTubeWeb` | Filtered search, channel tabs, posts, Home chips, Explore, the Shorts sequence | Good protobuf `params` encoding and tolerant tree-walking parsers |
| `CommentsApi`, `AccountApi`, `YTMusicApi`, `YTMusicPages` | Comments with actions, account library, YT Music | Website-first already |
| `YouTubeDataApi` | Official v3 client: persisted daily `QuotaTracker`, a separate cap for 100-unit calls, a 60-entry cache, retries for transient errors, a key kill-switch | Well engineered. The problem was *when* it was called, not how |
| `YouTubeRepository` | Chooses the source for each screen | Was `apiFirst` almost everywhere. Now `webFirst` (see part 4) |

Specific findings:

1. `details()` asked the API first while starting the extractor in parallel. The extractor result
   arrives anyway for playback, so the API units bought nothing.
2. `relatedFor()` ran a title search and a channel search on every video open, although the watch
   page already shows YouTube's own Up next list.
3. `ChannelAvatars.request()` made **one API call per card** that lacked a channel picture. A feed
   of 30 videos could cost 30 units, where one batched call costs 1.
4. Home's personal blend used `channelRecent()`: 3 units per channel and up to 8 channels, about
   24 units every time Home refreshed (every 20 minutes). The channels' public feeds give the same
   newest uploads for free.
5. Signed-out comments used the API (2 units a page) although the website's comments API, which
   has sorting, pins and hearts, was right there.
6. `videoFromUrl()` (opening a shared link) used the API, then playback scraped the same video
   anyway.
7. `formatCount()` used the device locale, so German phones showed "1,2M" next to YouTube's
   English labels.
8. `subFeedCache` was written from IO threads without `@Volatile`.

## 3. UX/UI review

What works well: the visual system (liquid glass with a frosted fallback before Android 12,
spring motion, predictive back, a player that drags down into the mini player), dark and light
themes, tablet and TV layouts, accessibility hooks on seek bars, real empty states, plain-language
errors, and background play, PiP and downloads.

Issues found:

| # | Issue | Effect |
|---|---|---|
| U1 | No connection indicator anywhere | Going offline only showed up as a failed screen; nothing told the user the network was the cause until they opened something |
| U2 | Error screens never recovered on their own | After a tunnel or a Wi-Fi switch, every failed screen needed a manual Retry |
| U3 | Error title always read "Couldn't load content" | Read as an app fault even when the phone was simply offline |
| U4 | Sharing text without a video into the app did nothing | Looked like the app ignored the share |
| U5 | Tapping a link no app can open (in a description or comment) **crashed the app** | See C2 |
| U6 | "Your Mix" tile could stay disabled if the screen was left mid-build | The tile stopped responding |
| U7 | The watch page waited on two padding searches to complete its related list | Slower related list on mobile data |
| U8 | Large screens recompose on every 400 ms position tick (known, from the earlier review) | Battery and jank on low-end phones |

Crash and stability findings:

| # | Where | Problem |
|---|---|---|
| C1 | `NexusApp` service start | `startForegroundService` and `bindService` shared one `try`. When Android refused the foreground start (activity returning while the app still counts as background), the bind was skipped and **the app had no player at all** |
| C2 | Description links (`LinkAnnotation.Url`) | Compose's default `UriHandler` throws `IllegalArgumentException` when no app can open a URL. One tap on a malformed link crashed the app |
| C3 | Background scopes (playback service, library sync, precache, avatar lookups) | `SupervisorJob` without a `CoroutineExceptionHandler`: one unexpected exception in a fire-and-forget job killed the whole app, music included |
| C4 | Android Auto voice search (`onAddMediaItems`) | The returned future was never completed if the search threw, so the car's request hung |
| C5 | Launch intents from other apps | A malformed extra (`BadParcelableException`) crashed the app at launch |
| C6 | Settings, "Clear image cache" | An I/O error clearing the disk cache was uncaught |
| C7 | `MusicSamples` | `mix.first()` with no guard |

## 4. What this pass changed

### Using the website before the API (API quota)

| Screen | Before | Now |
|---|---|---|
| Search | API first, 100 units each (about 60 per day) | Website first; API only if the website fails and budget remains |
| Watch page details | API (about 4 units) plus the extractor | Extractor only (the request playback already makes); API on failure |
| Related videos | Extractor list plus 2 extra searches per video | Extractor list; one title search only when that list is short (under 8) |
| Up next, Most replayed, live chat | 2 identical `next` requests | 1 shared request, cached 5 minutes, de-duplicated while in flight, keyed by account and region |
| Channel and playlist pages | API first | Extractor first; API on failure |
| Opened or shared links | API first | Extractor first (this also warms up playback) |
| Comments, signed out | API first | Website comments API first, then API, then extractor |
| Home personal blend | About 3 units per channel, up to 8 channels | The channel's public long-uploads feed (`UULF` playlist RSS, Shorts left out), free; API only for @handles or if the feed fails |
| Channel pictures | 1 API call per card | Requests gathered for 250 ms into one batched call: 50 channels for 1 unit |
| Trending chart for Home | API (1 unit) | Unchanged: it is the best source and costs only 1 unit |

Expected effect: a typical session that used several hundred units now uses a few dozen. Search
is no longer capped at about 60 a day. Opening a video makes 3 fewer network requests.

### Stability

C1-C7 above are fixed. Background scopes now share `SafeCoroutines.handler`, which logs a failed
job and keeps the app running; `Error`s such as out-of-memory still go to the crash reporter.
`subFeedCache` is volatile, and counts are formatted the same in every language.

### UX/UI

- **Connection pill** at the top: "No connection · downloads still play" while offline, then
  "Back online" for 2 seconds. It is announced to screen readers (polite live region). U1
- **Error screens reload by themselves** when the connection returns, but only on the
  offline-to-online change, never in a loop. U2
- Error title reads **"You're offline"** when that is the cause. U3
- **Shared text without a video** shows "No YouTube video in what was shared". U4
- **Links no app can open** show "No app can open this link" instead of crashing. U5
- The **Your Mix** tile always re-enables. U6
- A **faster related list**. U7

### Tests

`QuotaSavingTest`:
- 30 channel pictures cost 1 request and 1 unit, and a repeat costs nothing.
- The long-uploads feed URL is built correctly.
- Counts read "1.2M" on a German locale.

## 5. The plan, second pass: what was done

Verification for this pass:
- All JVM unit tests pass, 6 of them new.
- All 16 Paparazzi screenshots match. 15 were unchanged, which confirms the watch page and music
  player render exactly as before the position split. The new one is the loading skeleton.
- The debug APK builds, and so does the minified release APK.
- Still nothing was run on a device or against live YouTube.

| # | Item | Status |
|---|---|---|
| 1 | One notification path | **Not changed, on purpose.** The app's notification and Media3's share id 1001, and the app relies on Media3 to drop foreground status on pause. Rewiring that wrongly crashes the service (foreground-service timeouts) or gets background playback killed, and it can only be checked on Android 12-15 devices. Still the top device task |
| 2 | Position as its own flow | **Done.** `MediaPlaybackService.position` (`PlaybackPosition`) carries the 400 ms ticks. `PlaybackState` changes only on real events. The seek bars, time labels, lyrics, transcript, chapter row, end screens, cards and the mini-player progress read the position through `derivedStateOf`, the draw phase or small dedicated composables (`LiveSeekBar`) |
| 3 | R8 | **Fixed and offered.** `-Pminify=true` did not build at all: R8 stopped on Rhino's JVM-only `jdk.dynalink` references. It now builds an 8.5 MB APK. Activity, service, workers, widgets, the Cast provider, NewPipe's YouTube service, Rhino and nanojson are confirmed present in the dex. It was briefly attached to releases as `-smaller-test.apk`, but the in-app updater picked it (it sorted first) and videos stopped playing for at least one user. **It is no longer published**, and the updater now only installs the regular APK. Minify stays opt-in until a minified build has been checked on a phone |
| 4 | StrictMode | **Done** (debug builds only, log only) |
| 5 | Client version | **Done.** Read at most once a day from the website's `ytcfg` (`sw.js_data`, then the home page) and saved; never goes back past the built-in version; the old fallback is kept |
| 6 | `@handle` channels | **Done.** `ChannelIds` resolves each handle once and remembers it on disk. Handles now use the free feeds and the batched picture lookups |
| 7 | Disk caches | **Done.** `DiskCache` keeps snapshots of Home's first page (per signed-in state), the subscriptions feed and channel pictures. A cold start shows them at once and swaps in the live feed, without jumping if the user has scrolled. Signing in or out clears them |
| 8 | Empty first search page | **Done.** The website's second page is tried before the 100-unit API search |
| 9 | Units in Settings | **Done.** Shows units used today out of the cap, or why the API backup is off |
| 10 | Load-more failures | **Done** on Home, Search, Shorts, channel, playlist and comments: a throttled message, and `loadingMore` can no longer get stuck when a screen is left mid-load |
| 11 | Skeletons | **Done.** Card-shaped placeholders on Home, Search, Subscriptions, channel and playlist pages; row placeholders for comments and notifications |
| 12 | Pull-to-refresh | **Done** on Subscriptions and playlists (Home already had it); the list stays up while refreshing |
| 13 | TalkBack | **Checked.** Icon buttons are labelled and at least 48 dp. One fix: the playback-error overlay's tap blocker no longer reads as an unlabelled button. A full audit with TalkBack on a device is still worth doing |
| 14 | Split large screens | **Started.** The comments UI and the transcript and live chat sheets moved out of `VideoWatchScreen` (1,623 to 1,206 lines) into `WatchComments.kt` and `WatchSheets.kt` |

### Left for a device

1. The notification path (item 1).
2. A minified build (`./gradlew assembleRelease -Pminify=true`) installed by hand and checked on a phone: playback first,
   then downloads, sign-in, Cast and Android Auto. Only then make minify the default.
3. Check that the `UULF` long-uploads feed is served for every channel. If not, those channels
   fall back to the API automatically, at the old cost.
4. A TalkBack walk-through of the main flows.
5. Further splits of `WatchPlayer` and `YouTubeHomeScreen`, each with Paparazzi screenshots.

## 6. Third pass: stability review of every file (24 December 2026)

About 85 defects in playback, sync, restore, downloads, alerts, updates and screens were fixed, with
unit tests where the logic can run without a phone. Stream fetching and ad blocking were not reviewed
or changed. Nothing was run on a device.

Still open:

1. **The signing key and its password are committed** in a public repository.
2. Casting does not forward the phone's controls or advance the queue.
3. The app's media notification and Media3's still share an id; headset Play after the process is
   gone and Bluetooth buttons in Shorts are not handled. All three need a device.
4. A headset play/pause press while a stream is loading may skip the track (not verified).
5. Channels are matched by name, so two with the same name share one subscription.
6. After a restore while signed in, likes, Watch later and subscriptions follow the account at the
   next sync.

Check on a phone: swipe-away with music playing, a track change with the screen off, live chat,
fullscreen exit while sideways, Android Auto browsing, TV focus after Back.
