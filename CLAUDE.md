# yt-mini (NexusStream)

Ad-free Android client for YouTube and YouTube Music. Kotlin, Jetpack Compose, Media3, one module (`app/`).
`src/`, `web/` and `index.html` are an old design mock-up on sample data, not the product.

## Where things are (`app/src/main/java/com/nexusstream/app/`)

- `ui/NexusApp.kt`: root UI, player sheet, service binding. `ui/Navigation.kt`: routes.
- `ui/youtube/`, `ui/ytmusic/`, `ui/player/`, `ui/tv/`: screens. `ui/components/`: shared pieces.
- `ui/theme/`: `AppPalette` colours, `Glass.kt` surfaces and `GlassMotion`, `NexusTheme` type and tokens.
  Use these instead of new colours, blur or animation specs.
- `media/MediaPlaybackService.kt`: playback. Its `position` flow ticks every 400 ms: read it in the draw phase
  or a small composable, never at the top of a screen.
- `data/YouTubeRepository.kt`: picks the source for each screen. Website first, official API as fallback,
  because API quota is limited.

## Rules

- **Every push to `main` publishes a release that users' phones offer as an update.** Work on a branch.
- Build and test only through the `gradle-run` skill. Its output is short; a raw Gradle log is not.
- Several files pass 1,000 lines. Find the function with `grep -n`, then read that range, not the file.
- Do not read `package-lock.json`, `app/build/` or the review documents in the root unless the
  task is about them. `REVIEW_DECEMBER_2026.md` part 5 lists what is known and still open.
- Never swallow `CancellationException`. Background scopes use `SafeCoroutines.handler`.
- R8 minify stays off: a minified build broke playback for users.

## Skills and agents

- Load the one skill that fits the change, not several to be safe. `frontend-design` is only for deciding a
  new look; it is written for the web, so take the design advice and ignore the CSS.
- `code-reviewer` and `screen-checker` are for when the user asks for an agent. Each one starts cold and
  re-reads the code, so a small change is cheaper to check directly.
