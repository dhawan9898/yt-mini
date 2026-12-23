---
name: gradle-run
description: Use when building yt-mini, running its unit tests or screenshot tests, or diagnosing a Gradle failure. Prints only failures instead of the full build log.
---

# Gradle run

Run every Gradle task through the wrapper, from the repository root:

```sh
.claude/skills/gradle-run/scripts/gradle.sh testDebugUnitTest --tests '*QuotaCutsTest'
```

It installs the Android SDK the first time if the machine has none, sends the full log to a file, and
prints one line on success or the compiler errors and failed tests on failure. The full log path is in
the output: search it with `grep`, never print it whole.

| Question | Task |
|---|---|
| Does it compile? | `compileDebugKotlin` |
| Does one test class pass? | `testDebugUnitTest --tests '*ClassName'` |
| Do all tests pass? | `testDebugUnitTest` |
| Did a screen change? | `verifyPaparazziDebug` (differences go to `app/build/paparazzi/failures`) |
| Record a screen's new look | `recordPaparazziDebug --tests '*ScreensScreenshotTest'` |
| Signed APK | `assembleRelease` |

- Pick the narrowest task that answers the question. After a failure, re-run only what failed.
- Record screenshots only for a change of look that was intended, and look at the new images first.
- `Could not resolve com.github.TeamNewPipe` means the network blocks `jitpack.io`. No code change fixes
  that: the host has to be allowed in the environment's network settings.
- `tabletHomePortrait` loads the real "Live now" shelf when the machine can reach YouTube, so it fails there
  without any change to the app. A difference only in that shelf is not a regression.
