package com.nexusstream.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateAndCrashTest {

    @Test
    fun versionNumberIsTheLastNumber() {
        assertEquals(37, UpdateChecker.versionNumber("1.0.37"))
        assertEquals(37, UpdateChecker.versionNumber("v1.0.37"))
        assertEquals(120, UpdateChecker.versionNumber(" 1.0.120 "))
        assertNull(UpdateChecker.versionNumber("latest"))
    }

    @Test
    fun newerMeansHigherBuildNumber() {
        assertTrue(UpdateChecker.isNewer("1.0.37", "v1.0.38"))
        assertFalse(UpdateChecker.isNewer("1.0.37", "v1.0.37"))
        assertFalse(UpdateChecker.isNewer("1.0.37", "v1.0.12"))
        // A new series: the last number alone would call 2.2.0 older than 2.1.15.
        assertTrue(UpdateChecker.isNewer("2.1.15", "v2.2.0"))
        assertFalse(UpdateChecker.isNewer("2.2.0", "v2.1.15"))
        assertTrue(UpdateChecker.isNewer("unknown", "v1.0.1"))
        assertFalse(UpdateChecker.isNewer("2.1.15", "latest"))
    }

    @Test
    fun parsesLatestReleaseAndPicksTheApkAsset() {
        val json = """
            {"tag_name":"v1.0.42","html_url":"https://github.com/x/y/releases/tag/v1.0.42",
             "assets":[
               {"name":"notes.txt","browser_download_url":"https://example.com/notes.txt"},
               {"name":"NexusStream-v1.0.42.apk","size":31000000,"browser_download_url":"https://example.com/NexusStream-v1.0.42.apk"}
             ]}
        """.trimIndent()
        val release = UpdateChecker.parseLatest(json)!!
        assertEquals(42, release.version)
        assertEquals("https://example.com/NexusStream-v1.0.42.apk", release.downloadUrl)
        assertEquals(31_000_000L, release.sizeBytes)
        assertEquals("https://github.com/x/y/releases/tag/v1.0.42", release.pageUrl)
    }

    @Test
    fun badReleaseJsonGivesNull() {
        assertNull(UpdateChecker.parseLatest("not json"))
        assertNull(UpdateChecker.parseLatest("""{"message":"Not Found"}"""))
    }

    @Test
    fun crashReportContainsTheEssentials() {
        val report = CrashReporter.format("1.0.5", "Pixel (Android 15)", "main", IllegalStateException("boom"), 0L)
        assertTrue(report.contains("Version: 1.0.5"))
        assertTrue(report.contains("Device: Pixel (Android 15)"))
        assertTrue(report.contains("IllegalStateException: boom"))
    }

    @Test
    fun contentRegionsMapToLanguages() {
        assertEquals("de", ContentRegions.languageFor("DE"))
        assertEquals("en", ContentRegions.languageFor("US"))
        assertEquals("en", ContentRegions.languageFor("ZZ"))
        assertEquals("India", ContentRegions.nameOf("IN"))
        assertEquals("ZZ", ContentRegions.nameOf("ZZ"))
    }

    @Test
    fun theUpdaterInstallsTheRegularApkNotATestBuild() {
        // The exact order GitHub listed v3.0.26's assets in: alphabetical, the test build first.
        val json = """{"tag_name":"v3.0.26","html_url":"https://github.com/x/y/releases/tag/v3.0.26","body":"","assets":[
            {"name":"yt-mini-v3.0.26-smaller-test.apk","size":8563463,"browser_download_url":"https://github.com/x/y/releases/download/v3.0.26/yt-mini-v3.0.26-smaller-test.apk"},
            {"name":"yt-mini-v3.0.26.apk","size":20769675,"browser_download_url":"https://github.com/x/y/releases/download/v3.0.26/yt-mini-v3.0.26.apk"}]}"""
        val release = UpdateChecker.parseLatest(json)!!
        assertEquals("https://github.com/x/y/releases/download/v3.0.26/yt-mini-v3.0.26.apk", release.downloadUrl)
        assertEquals(20769675L, release.sizeBytes)

        // Only a test build on offer: nothing is installed.
        val onlyTest = """{"tag_name":"v3.0.27","assets":[{"name":"yt-mini-v3.0.27-smaller-test.apk","size":1,"browser_download_url":"https://h/yt-mini-v3.0.27-smaller-test.apk"}]}"""
        assertEquals("", UpdateChecker.parseLatest(onlyTest)!!.downloadUrl)
    }

    @Test
    fun anUnrecognisedPlaybackErrorNamesItsCode() {
        val text = com.nexusstream.app.ui.components.FriendlyError.playback(RuntimeException("x"), "ERROR_CODE_IO_UNSPECIFIED")
        assertTrue(text, text.endsWith("(Error: IO_UNSPECIFIED)"))
    }

    @Test
    fun releaseDigestIsReadAsSha256() {
        val hex = "a".repeat(64)
        val json = """{"tag_name":"v3.0.30","assets":[{"name":"yt-mini-v3.0.30.apk","size":20000000,"digest":"sha256:$hex","browser_download_url":"https://h/yt-mini-v3.0.30.apk"}]}"""
        assertEquals(hex, UpdateChecker.parseLatest(json)!!.sha256)
        assertEquals("", UpdateChecker.sha256FromDigest("md5:abc"))
        assertEquals("", UpdateChecker.sha256FromDigest("sha256:xyz"))
        assertEquals("", UpdateChecker.sha256FromDigest(null))
        // No digest listed: still parses, nothing to compare.
        val plain = """{"tag_name":"v3.0.30","assets":[{"name":"yt-mini-v3.0.30.apk","size":1,"browser_download_url":"https://h/yt-mini-v3.0.30.apk"}]}"""
        assertEquals("", UpdateChecker.parseLatest(plain)!!.sha256)
    }

    @Test
    fun downloadedUpdateIsVerifiedBeforeInstalling() {
        val sha = "b".repeat(64)
        assertNull(UpdateChecker.verifyDownload(20_000_000, sha, 20_000_000, sha))
        assertNull(UpdateChecker.verifyDownload(20_000_000, sha, 0, ""))
        assertTrue(UpdateChecker.verifyDownload(19_000_000, sha, 20_000_000, sha)!!.contains("early"))
        assertTrue(UpdateChecker.verifyDownload(21_000_000, sha, 20_000_000, sha)!!.contains("wrong size"))
        assertTrue(UpdateChecker.verifyDownload(500, sha, 0, "")!!.contains("not the app"))
        assertTrue(UpdateChecker.verifyDownload(20_000_000, "c".repeat(64), 20_000_000, sha)!!.contains("checksum"))
        // GitHub may list the digest in upper case.
        assertNull(UpdateChecker.verifyDownload(20_000_000, sha, 20_000_000, sha.uppercase()))
    }

    @Test
    fun twoCrashesRightAfterStartTurnOnSafeMode() {
        assertFalse(CrashReporter.shouldEnterSafeMode(0))
        assertFalse(CrashReporter.shouldEnterSafeMode(1))
        assertTrue(CrashReporter.shouldEnterSafeMode(2))
        assertTrue(CrashReporter.shouldEnterSafeMode(5))
    }

    @Test
    fun exitReportsCoverFreezesNativeCrashesAndForegroundMemoryKills() {
        val foreground = android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
        val cached = android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_CACHED
        assertTrue(CrashReporter.isWorthReporting(android.app.ApplicationExitInfo.REASON_ANR, cached))
        assertTrue(CrashReporter.isWorthReporting(android.app.ApplicationExitInfo.REASON_CRASH_NATIVE, cached))
        assertTrue(CrashReporter.isWorthReporting(android.app.ApplicationExitInfo.REASON_LOW_MEMORY, foreground))
        assertFalse(CrashReporter.isWorthReporting(android.app.ApplicationExitInfo.REASON_LOW_MEMORY, cached))
        // Kotlin crashes have their own report; the user swiping the app away is not a problem.
        assertFalse(CrashReporter.isWorthReporting(android.app.ApplicationExitInfo.REASON_CRASH, foreground))
        assertFalse(CrashReporter.isWorthReporting(android.app.ApplicationExitInfo.REASON_USER_REQUESTED, foreground))
        val text = CrashReporter.formatExit("3.0.30", "Pixel (Android 15)", CrashReporter.reasonName(android.app.ApplicationExitInfo.REASON_ANR),
            "Input dispatching timed out", foreground, 300_000, 400_000, 0L, "\"main\" prio=5")
        assertTrue(text.contains("Reason: App not responding"))
        assertTrue(text.contains("Details: Input dispatching timed out"))
        assertTrue(text.contains("PSS 292 MB"))
        assertTrue(text.contains("\"main\""))
    }
}
