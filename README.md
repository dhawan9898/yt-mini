# yt-mini (NexusStream)

An ad-free Android client for YouTube and YouTube Music (Kotlin, Jetpack Compose, Media3).
How it compares with the two official apps, feature by feature: [YOUTUBE_PARITY_REVIEW_AND_MIGRATION_ROADMAP.md](YOUTUBE_PARITY_REVIEW_AND_MIGRATION_ROADMAP.md).
Stability review, the full minor-to-major feature table, extras and the roadmap: [APP_REVIEW_AND_FEATURE_PARITY.md](APP_REVIEW_AND_FEATURE_PARITY.md).
The December 2026 full review (UX/UI, backend, API usage) and its plan: [REVIEW_DECEMBER_2026.md](REVIEW_DECEMBER_2026.md).

## Where the data comes from

The app runs on **YouTube's own website endpoints first** (InnerTube and NewPipeExtractor, the same
requests a browser makes). They cost no quota, and playback needs their data anyway. The
**official YouTube Data API v3** is the backup that keeps a screen working when YouTube changes its
pages or blocks a request, and the primary source only where it is clearly better.

| What | Primary | Fallback |
|---|---|---|
| Home feed "All" and topic chips with a YouTube category | Official most-popular chart (1 unit) | Website search |
| Personal part of Home (your channels' newest videos) | Channels' public feeds (no units) | API (3 units per channel) |
| Search (videos, channels, playlists) | Website search | API search (100 units), only while the day's search budget lasts |
| Filtered search, channel tabs, posts, Shorts, live now | Website | API where it has an equivalent |
| Video page (title, likes, views, description, chapters, storyboard, related) | Extractor: the same request playback makes, so no extra request | API (about 4 units) |
| Up next, Most replayed, live chat | Website `next`: one shared request per video, cached 5 minutes | - |
| Channel and playlist pages | Extractor | API (about 3 units) |
| Comments | Website comments API (sorting, likes, replies, posting) | API (2 units), then extractor |
| Channel pictures missing from a feed | API, batched: up to 50 channels for 1 unit | Website channel page |
| Playback streams, suggestions, YT Music, signed-in feeds | Extractor / InnerTube only (no API equivalent) | - |

If the website fails and the API is off, out of budget or fails too, you see the website's error.

### Quota

The Data API allows 10,000 units a day (resets at midnight Pacific time). The app keeps a persisted daily count (`QuotaTracker`) and stops at 9,000. Expensive calls (search, 100 units) may only use the first 6,000. Since the website now answers first, a normal day mostly spends units on the trending chart and on batched channel pictures. Identical requests are cached (15 minutes; 30 for searches), so reopening a screen costs nothing.

## Building

No key is needed: `./gradlew assembleRelease`.

### YouTube API key (optional)

The build contains no API key. Each user adds their own in the app: **Settings > YouTube data > YouTube API key**. The app checks it with Google, then keeps it in its private storage on that device (it is not part of the backup file). Without a key the official-API fallback is simply off.

To create one, turn on **YouTube Data API v3** in the Google Cloud console and create an API key. To limit it to this app, restrict it to **YouTube Data API v3** and to **Android apps** with package `com.nexusstream.app` and the SHA-1 of `keystore/nexusstream.p12`; the app sends the matching `X-Android-Package` / `X-Android-Cert` headers.

```bash
keytool -list -v -keystore keystore/nexusstream.p12 -storetype pkcs12 -storepass nexusstream | grep SHA1
```

## Tests

`./gradlew testDebugUnitTest`. `YouTubeDataApiTest` runs the API client against a local mock server (quota, caching, retries, error handling); `YouTubeApiFallbackTest` covers the mapping into the app's models.

## Web prototype (`src/`, `web/`, `index.html`)

A Vite + React mock-up of the app's look, running on sample data in `src/data/catalog.ts`. It is a design
prototype only: it does not talk to YouTube and is not part of the Android build. Run it with
`npm install && npm run dev`. The Android app in `app/` is the product.
