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

The key is not in the repository. Provide it one of three ways:

```bash
./gradlew assembleRelease -PytApiKey=YOUR_KEY          # command line
export YT_API_KEY=YOUR_KEY                             # environment (CI uses the YT_API_KEY secret)
echo "yt.api.key=YOUR_KEY" >> local.properties         # git-ignored file
```

Without a key the build works and the official-API fallback is simply off.

### Protect the key

An API key inside an APK can be copied. In the Google Cloud console, restrict it to **YouTube Data API v3** and to **Android apps** with package `com.nexusstream.app` and the SHA-1 of `keystore/nexusstream.p12`. The app sends the matching `X-Android-Package` / `X-Android-Cert` headers, so a restricted key keeps working.

```bash
keytool -list -v -keystore keystore/nexusstream.p12 -storetype pkcs12 -storepass nexusstream | grep SHA1
```

## Tests

`./gradlew testDebugUnitTest`. `YouTubeDataApiTest` runs the API client against a local mock server (quota, caching, retries, error handling); `YouTubeApiFallbackTest` covers the mapping into the app's models.

## Web prototype (`src/`, `web/`, `index.html`)

A Vite + React mock-up of the app's look, running on sample data in `src/data/catalog.ts`. It is a design
prototype only: it does not talk to YouTube and is not part of the Android build. Run it with
`npm install && npm run dev`. The Android app in `app/` is the product.
