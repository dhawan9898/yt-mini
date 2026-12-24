package com.nexusstream.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Country / language of the content YouTube returns (trending, search ranking...). */
object ContentRegions {
    /** Country code to display name, in the order shown in settings. */
    val countries: List<Pair<String, String>> = listOf(
        "US" to "United States", "GB" to "United Kingdom", "IN" to "India", "CA" to "Canada",
        "AU" to "Australia", "DE" to "Germany", "FR" to "France", "ES" to "Spain", "IT" to "Italy",
        "BR" to "Brazil", "MX" to "Mexico", "JP" to "Japan", "KR" to "South Korea",
        "ID" to "Indonesia", "TR" to "Turkey"
    )

    private val languages = mapOf(
        "DE" to "de", "FR" to "fr", "ES" to "es", "MX" to "es", "IT" to "it", "BR" to "pt",
        "JP" to "ja", "KR" to "ko", "ID" to "id", "TR" to "tr"
    )

    /** Interface language YouTube should use for a country (English where unsure); the app language wins when set. */
    fun languageFor(country: String): String = AppSettings.appLanguage.value.ifBlank { null } ?: languages[country] ?: "en"

    /** Languages offered for the app language setting. */
    val appLanguages: List<Pair<String, String>> = listOf(
        "" to "Device language", "en" to "English", "es" to "Español", "fr" to "Français", "de" to "Deutsch",
        "it" to "Italiano", "pt" to "Português", "hi" to "हिन्दी", "te" to "తెలుగు", "ta" to "தமிழ்", "ja" to "日本語",
        "ko" to "한국어", "id" to "Bahasa Indonesia", "tr" to "Türkçe", "ru" to "Русский", "ar" to "العربية"
    )

    fun nameOf(country: String): String = countries.firstOrNull { it.first == country }?.second ?: country
}

/**
 * User preferences from the Settings screen, persisted in SharedPreferences.
 * Call [init] once (the activity does; workers and the service call it too - it is idempotent).
 */
object AppSettings {
    private const val PREFS = "nexus_settings"
    private var prefs: android.content.SharedPreferences? = null

    private val _themeMode = MutableStateFlow(ThemeMode.SYSTEM)
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    /** Highest video quality on Wi-Fi (e.g. 1080); 0 = Auto (adapts to the connection). */
    private val _defaultVideoHeight = MutableStateFlow(0)
    val defaultVideoHeight: StateFlow<Int> = _defaultVideoHeight.asStateFlow()

    /** Highest video quality on mobile data; 0 = Auto. */
    private val _mobileVideoHeight = MutableStateFlow(0)
    val mobileVideoHeight: StateFlow<Int> = _mobileVideoHeight.asStateFlow()

    /** Caps video at 480p and audio at 96 kbps. */
    private val _dataSaver = MutableStateFlow(false)
    val dataSaver: StateFlow<Boolean> = _dataSaver.asStateFlow()

    private val _autoplay = MutableStateFlow(true)
    val autoplay: StateFlow<Boolean> = _autoplay.asStateFlow()

    private val _captionsByDefault = MutableStateFlow(false)
    val captionsByDefault: StateFlow<Boolean> = _captionsByDefault.asStateFlow()

    private val _wifiOnlyDownloads = MutableStateFlow(false)
    val wifiOnlyDownloads: StateFlow<Boolean> = _wifiOnlyDownloads.asStateFlow()

    /** Show dislike counts from the Return YouTube Dislike service (off: no request is made). */
    private val _showDislikeCounts = MutableStateFlow(false)
    val showDislikeCounts: StateFlow<Boolean> = _showDislikeCounts.asStateFlow()

    /** Hide videos watched to the end from Home and Subscriptions. */
    private val _hideWatched = MutableStateFlow(false)
    val hideWatched: StateFlow<Boolean> = _hideWatched.asStateFlow()

    fun setHideWatched(enabled: Boolean) {
        _hideWatched.value = enabled
        prefs?.edit()?.putBoolean("hide_watched", enabled)?.apply()
    }

    /** Auto-skip sponsor segments, intros, and self-promos via SponsorBlock. */
    private val _sponsorBlockEnabled = MutableStateFlow(true)
    val sponsorBlockEnabled: StateFlow<Boolean> = _sponsorBlockEnabled.asStateFlow()

    fun setSponsorBlockEnabled(enabled: Boolean) {
        _sponsorBlockEnabled.value = enabled
        prefs?.edit()?.putBoolean("sponsorblock_enabled", enabled)?.apply()
    }

    private val _contentCountry = MutableStateFlow("US")
    val contentCountry: StateFlow<String> = _contentCountry.asStateFlow()

    /** Glow matching the current video's dominant colors around the player. */
    private val _ambientMode = MutableStateFlow(true)
    val ambientMode: StateFlow<Boolean> = _ambientMode.asStateFlow()

    /** Normalizes audio levels across videos (Stable Volume). */
    private val _stableVolume = MutableStateFlow(true)
    val stableVolume: StateFlow<Boolean> = _stableVolume.asStateFlow()

    /** Equalizer: a preset name from [com.nexusstream.app.media.EqPresets] ("Off" = no equalizer). */
    private val _eqPreset = MutableStateFlow("Off")
    val eqPreset: StateFlow<String> = _eqPreset.asStateFlow()

    /** The five slider gains (dB) of the Custom equalizer setting. */
    private val _eqCustom = MutableStateFlow(List(5) { 0f })
    val eqCustom: StateFlow<List<Float>> = _eqCustom.asStateFlow()

    /** Seconds a song fades out (and the next fades in); 0 = no fade between songs. */
    private val _fadeSeconds = MutableStateFlow(0)
    val fadeSeconds: StateFlow<Int> = _fadeSeconds.asStateFlow()

    /** Which app was open when the app was last closed ("youtube" or "music"). */
    private val _lastApp = MutableStateFlow("youtube")
    val lastApp: StateFlow<String> = _lastApp.asStateFlow()

    /** Skips silent stretches in playback (talks, podcasts, lectures). */
    private val _skipSilence = MutableStateFlow(false)
    val skipSilence: StateFlow<Boolean> = _skipSilence.asStateFlow()

    /** Restricted mode: asks YouTube to hide potentially mature videos (safety mode). */
    private val _restrictedMode = MutableStateFlow(false)
    val restrictedMode: StateFlow<Boolean> = _restrictedMode.asStateFlow()

    /** How far a double tap on the left / right of the video seeks, in seconds. */
    private val _doubleTapSeekSec = MutableStateFlow(10)
    val doubleTapSeekSec: StateFlow<Int> = _doubleTapSeekSec.asStateFlow()

    /** Caption text size relative to the default (0.75 small ... 2 huge). */
    private val _captionScale = MutableStateFlow(1f)
    val captionScale: StateFlow<Float> = _captionScale.asStateFlow()

    /** Caption background: 0 none (outlined text), 1 translucent, 2 opaque. */
    private val _captionBackground = MutableStateFlow(1)
    val captionBackground: StateFlow<Int> = _captionBackground.asStateFlow()

    /** App language ("" = the device's): the per-app locale and the language of YouTube content. */
    private val _appLanguage = MutableStateFlow("")
    val appLanguage: StateFlow<String> = _appLanguage.asStateFlow()

    /** Smart downloads: how many recommended songs to keep offline (0 = off). */
    private val _smartDownloads = MutableStateFlow(0)
    val smartDownloads: StateFlow<Int> = _smartDownloads.asStateFlow()

    fun setAppLanguage(tag: String) {
        _appLanguage.value = tag
        prefs?.edit()?.putString("app_language", tag)?.apply()
    }

    fun setSmartDownloads(count: Int) {
        _smartDownloads.value = count
        prefs?.edit()?.putInt("smart_downloads", count)?.apply()
    }

    /** Ids the last smart download run added, so the next run can replace them. */
    var smartDownloadIds: Set<String>
        // Not "smart_download_ids": before 3.1 that list also held songs the user had downloaded
        // themselves, and it can't be told which. Those files all stay.
        get() = prefs?.getStringSet("smart_download_own_ids", emptySet()).orEmpty()
        set(value) { prefs?.edit()?.putStringSet("smart_download_own_ids", value)?.apply() }

    fun setDoubleTapSeekSec(seconds: Int) {
        _doubleTapSeekSec.value = seconds
        prefs?.edit()?.putInt("double_tap_seek", seconds)?.apply()
    }

    fun setCaptionScale(scale: Float) {
        _captionScale.value = scale
        prefs?.edit()?.putFloat("caption_scale", scale)?.apply()
    }

    fun setCaptionBackground(style: Int) {
        _captionBackground.value = style
        prefs?.edit()?.putInt("caption_background", style)?.apply()
    }

    fun setRestrictedMode(enabled: Boolean) {
        val changed = _restrictedMode.value != enabled
        _restrictedMode.value = enabled
        prefs?.edit()?.putBoolean("restricted_mode", enabled)?.apply()
        // Lists loaded without it must not stay on screen.
        if (changed) YouTubeRepository.clearFeedCaches()
    }

    /**
     * SHA-1 of the app's signing certificate ("AB:CD:..."), sent to Google so an API key restricted
     * to this app is accepted. Empty until [init] has run or when it cannot be read.
     */
    @Volatile
    var signingCertSha1: String = ""
        private set

    /**
     * Your own YouTube Data API key, entered in Settings ("" = none, the official-API backup is off).
     * It stays in the app's private storage and is left out of [exportJson], so a shared backup file
     * never carries it. Change it through [YouTubeRepository.setApiKey], which also applies it.
     */
    private val _youtubeApiKey = MutableStateFlow("")
    val youtubeApiKey: StateFlow<String> = _youtubeApiKey.asStateFlow()

    internal fun setYoutubeApiKey(key: String) {
        _youtubeApiKey.value = key
        prefs?.edit()?.putString("youtube_api_key", key)?.apply()
    }

    private val memoryQuota = MemoryQuotaStore()

    /** Where the YouTube Data API's daily quota count is kept (survives restarts once [init] has run). */
    fun quotaStore(): QuotaStore = object : QuotaStore {
        override fun get(key: String): String? = prefs?.getString("quota_$key", null) ?: memoryQuota.get(key)
        override fun put(key: String, value: String) {
            memoryQuota.put(key, value)
            prefs?.edit()?.putString("quota_$key", value)?.apply()
        }
    }

    /** The SIM / network country, else the phone's region setting, as an upper-case code. */
    private fun deviceCountry(context: Context): String? {
        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? android.telephony.TelephonyManager
        return listOfNotNull(tm?.simCountryIso, tm?.networkCountryIso, java.util.Locale.getDefault().country)
            .map { it.uppercase(java.util.Locale.ROOT) }
            .firstOrNull { it.length == 2 }
    }

    @Synchronized // a worker and the activity can start together: the second waits for loaded values
    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = p
        signingCertSha1 = AppSignature.sha1(context.applicationContext)
        _youtubeApiKey.value = p.getString("youtube_api_key", "") ?: ""
        _themeMode.value = runCatching { ThemeMode.valueOf(p.getString("theme", "SYSTEM") ?: "SYSTEM") }
            .getOrDefault(ThemeMode.SYSTEM)
        _defaultVideoHeight.value = p.getInt("default_height", 0)
        _mobileVideoHeight.value = p.getInt("mobile_height", 0)
        _dataSaver.value = p.getBoolean("data_saver", false)
        _autoplay.value = p.getBoolean("autoplay", true)
        _captionsByDefault.value = p.getBoolean("captions_default", false)
        _wifiOnlyDownloads.value = p.getBoolean("wifi_only_downloads", false)
        // Until a country is picked in settings, the phone's own country (when it is in the list),
        // so Home and trending match what the YouTube app shows here rather than the US feed.
        val deviceCountry = runCatching { deviceCountry(context) }.getOrNull()
            ?.takeIf { code -> ContentRegions.countries.any { it.first == code } } ?: "US"
        _contentCountry.value = p.getString("country", deviceCountry) ?: deviceCountry
        _showDislikeCounts.value = p.getBoolean("dislike_counts", false)
        _hideWatched.value = p.getBoolean("hide_watched", false)
        _sponsorBlockEnabled.value = p.getBoolean("sponsorblock_enabled", true)
        _ambientMode.value = p.getBoolean("ambient_mode", true)
        _stableVolume.value = p.getBoolean("stable_volume", true)
        _skipSilence.value = p.getBoolean("skip_silence", false)
        _lastApp.value = p.getString("last_app", "youtube") ?: "youtube"
        _eqPreset.value = p.getString("eq_preset", "Off") ?: "Off"
        _eqCustom.value = (p.getString("eq_custom", "") ?: "").split(",").mapNotNull { it.toFloatOrNull() }
            .let { saved -> List(5) { saved.getOrNull(it) ?: 0f } }
        _fadeSeconds.value = p.getInt("fade_seconds", 0).coerceIn(0, 12)
        _restrictedMode.value = p.getBoolean("restricted_mode", false)
        _doubleTapSeekSec.value = p.getInt("double_tap_seek", 10)
        _appLanguage.value = p.getString("app_language", "") ?: ""
        _smartDownloads.value = p.getInt("smart_downloads", 0)
        _captionScale.value = p.getFloat("caption_scale", 1f)
        _captionBackground.value = p.getInt("caption_background", 1)
        // On unless switched off (it used to start off, so most people never felt anything).
        _hapticsEnabled.value = p.getBoolean("haptics_enabled", true)
        _floatingMiniPlayer.value = p.getBoolean("floating_mini_player", true)
        _clearGlass.value = p.getBoolean("clear_glass", true)
        _lockScreenLyrics.value = p.getBoolean("lock_screen_lyrics", true)
        _quietStartMinute.value = p.getInt("quiet_start_minute", -1)
        _quietEndMinute.value = p.getInt("quiet_end_minute", 7 * 60)
    }

    /** Glass style: clear liquid glass (true) or opaque frosted glass (false). */
    private val _clearGlass = MutableStateFlow(true)
    val clearGlass: StateFlow<Boolean> = _clearGlass.asStateFlow()

    fun setClearGlass(enabled: Boolean) {
        _clearGlass.value = enabled
        prefs?.edit()?.putBoolean("clear_glass", enabled)?.apply()
    }

    /** Minimised videos float as a small movable window (true) or sit in the bar above the tabs, as on YouTube (false). */
    private val _floatingMiniPlayer = MutableStateFlow(true)
    val floatingMiniPlayer: StateFlow<Boolean> = _floatingMiniPlayer.asStateFlow()

    fun setFloatingMiniPlayer(enabled: Boolean) {
        _floatingMiniPlayer.value = enabled
        prefs?.edit()?.putBoolean("floating_mini_player", enabled)?.apply()
    }

    /** The current line of time-synced lyrics shows in the media notification and on the lock screen. */
    private val _lockScreenLyrics = MutableStateFlow(true)
    val lockScreenLyrics: StateFlow<Boolean> = _lockScreenLyrics.asStateFlow()

    fun setLockScreenLyrics(enabled: Boolean) {
        _lockScreenLyrics.value = enabled
        prefs?.edit()?.putBoolean("lock_screen_lyrics", enabled)?.apply()
    }

    /**
     * Quiet hours for new-upload notifications, as minutes of the day (start -1 = off). Uploads
     * found in that window are still added to the inbox, just without a sound or banner.
     */
    private val _quietStartMinute = MutableStateFlow(-1)
    val quietStartMinute: StateFlow<Int> = _quietStartMinute.asStateFlow()
    private val _quietEndMinute = MutableStateFlow(7 * 60)
    val quietEndMinute: StateFlow<Int> = _quietEndMinute.asStateFlow()

    fun setQuietHours(startMinute: Int, endMinute: Int) {
        _quietStartMinute.value = startMinute
        _quietEndMinute.value = endMinute
        prefs?.edit()?.putInt("quiet_start_minute", startMinute)?.putInt("quiet_end_minute", endMinute)?.apply()
    }

    /** True when [minuteOfDay] falls in the quiet hours (the window may run past midnight). */
    fun isQuietAt(minuteOfDay: Int, start: Int = _quietStartMinute.value, end: Int = _quietEndMinute.value): Boolean {
        if (start < 0 || start == end) return false
        return if (start < end) minuteOfDay in start until end else minuteOfDay >= start || minuteOfDay < end
    }

    private val _hapticsEnabled = MutableStateFlow(true)
    val hapticsEnabled: StateFlow<Boolean> = _hapticsEnabled.asStateFlow()

    fun setHapticsEnabled(enabled: Boolean) {
        _hapticsEnabled.value = enabled
        prefs?.edit()?.putBoolean("haptics_enabled", enabled)?.apply()
    }

    fun setThemeMode(mode: ThemeMode) {
        _themeMode.value = mode
        prefs?.edit()?.putString("theme", mode.name)?.apply()
    }

    fun setDefaultVideoHeight(height: Int) {
        _defaultVideoHeight.value = height
        prefs?.edit()?.putInt("default_height", height)?.apply()
    }

    fun setMobileVideoHeight(height: Int) {
        _mobileVideoHeight.value = height
        prefs?.edit()?.putInt("mobile_height", height)?.apply()
    }

    fun setDataSaver(enabled: Boolean) {
        _dataSaver.value = enabled
        prefs?.edit()?.putBoolean("data_saver", enabled)?.apply()
    }

    fun setAutoplay(enabled: Boolean) {
        _autoplay.value = enabled
        prefs?.edit()?.putBoolean("autoplay", enabled)?.apply()
    }

    fun setCaptionsByDefault(enabled: Boolean) {
        _captionsByDefault.value = enabled
        prefs?.edit()?.putBoolean("captions_default", enabled)?.apply()
    }

    fun setWifiOnlyDownloads(enabled: Boolean) {
        _wifiOnlyDownloads.value = enabled
        prefs?.edit()?.putBoolean("wifi_only_downloads", enabled)?.apply()
    }

    fun setContentCountry(country: String) {
        _contentCountry.value = country
        prefs?.edit()?.putString("country", country)?.apply()
    }

    fun setShowDislikeCounts(enabled: Boolean) {
        _showDislikeCounts.value = enabled
        prefs?.edit()?.putBoolean("dislike_counts", enabled)?.apply()
    }

    fun setAmbientMode(enabled: Boolean) {
        _ambientMode.value = enabled
        prefs?.edit()?.putBoolean("ambient_mode", enabled)?.apply()
    }

    fun setEqPreset(name: String) {
        _eqPreset.value = name
        prefs?.edit()?.putString("eq_preset", name)?.apply()
    }

    fun setEqCustom(gains: List<Float>) {
        _eqCustom.value = gains
        prefs?.edit()?.putString("eq_custom", gains.joinToString(","))?.apply()
    }

    fun setFadeSeconds(seconds: Int) {
        _fadeSeconds.value = seconds.coerceIn(0, 12)
        prefs?.edit()?.putInt("fade_seconds", _fadeSeconds.value)?.apply()
    }

    fun setLastApp(app: String) {
        _lastApp.value = app
        prefs?.edit()?.putString("last_app", app)?.apply()
    }

    fun setSkipSilence(enabled: Boolean) {
        _skipSilence.value = enabled
        prefs?.edit()?.putBoolean("skip_silence", enabled)?.apply()
    }

    fun setStableVolume(enabled: Boolean) {
        _stableVolume.value = enabled
        prefs?.edit()?.putBoolean("stable_volume", enabled)?.apply()
    }

    /** All settings as JSON, for backups. */
    fun exportJson(): org.json.JSONObject = org.json.JSONObject()
        .put("theme", _themeMode.value.name)
        .put("defaultHeight", _defaultVideoHeight.value)
        .put("mobileHeight", _mobileVideoHeight.value)
        .put("dataSaver", _dataSaver.value)
        .put("autoplay", _autoplay.value)
        .put("captions", _captionsByDefault.value)
        .put("wifiOnly", _wifiOnlyDownloads.value)
        .put("country", _contentCountry.value)
        .put("dislikeCounts", _showDislikeCounts.value)
        .put("hideWatched", _hideWatched.value)
        .put("sponsorBlock", _sponsorBlockEnabled.value)
        .put("ambientMode", _ambientMode.value)
        .put("stableVolume", _stableVolume.value)
        .put("restrictedMode", _restrictedMode.value)
        .put("doubleTapSeek", _doubleTapSeekSec.value)
        .put("appLanguage", _appLanguage.value)
        .put("smartDownloads", _smartDownloads.value)
        .put("captionScale", _captionScale.value.toDouble())
        .put("captionBackground", _captionBackground.value)

    /** Applies settings from a backup; missing or unknown values are left as they are. */
    fun importJson(json: org.json.JSONObject) {
        runCatching { ThemeMode.valueOf(json.optString("theme")) }.getOrNull()?.let { setThemeMode(it) }
        if (json.has("defaultHeight")) setDefaultVideoHeight(json.optInt("defaultHeight"))
        if (json.has("mobileHeight")) setMobileVideoHeight(json.optInt("mobileHeight"))
        if (json.has("dataSaver")) setDataSaver(json.optBoolean("dataSaver"))
        if (json.has("autoplay")) setAutoplay(json.optBoolean("autoplay"))
        if (json.has("captions")) setCaptionsByDefault(json.optBoolean("captions"))
        if (json.has("wifiOnly")) setWifiOnlyDownloads(json.optBoolean("wifiOnly"))
        json.optString("country").takeIf { c -> ContentRegions.countries.any { it.first == c } }?.let { setContentCountry(it) }
        if (json.has("dislikeCounts")) setShowDislikeCounts(json.optBoolean("dislikeCounts"))
        if (json.has("hideWatched")) setHideWatched(json.optBoolean("hideWatched"))
        if (json.has("sponsorBlock")) setSponsorBlockEnabled(json.optBoolean("sponsorBlock"))
        if (json.has("ambientMode")) setAmbientMode(json.optBoolean("ambientMode"))
        if (json.has("stableVolume")) setStableVolume(json.optBoolean("stableVolume"))
        if (json.has("restrictedMode")) setRestrictedMode(json.optBoolean("restrictedMode"))
        if (json.has("appLanguage")) setAppLanguage(json.optString("appLanguage"))
        if (json.has("smartDownloads")) setSmartDownloads(json.optInt("smartDownloads").coerceIn(0, 100))
        if (json.has("doubleTapSeek")) setDoubleTapSeekSec(json.optInt("doubleTapSeek").coerceIn(5, 60))
        if (json.has("captionScale")) setCaptionScale(json.optDouble("captionScale").toFloat().coerceIn(0.5f, 3f))
        if (json.has("captionBackground")) setCaptionBackground(json.optInt("captionBackground").coerceIn(0, 2))
    }
}
