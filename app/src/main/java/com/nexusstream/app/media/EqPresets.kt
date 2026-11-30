package com.nexusstream.app.media

/**
 * Equalizer presets. A preset is five gains in dB for (roughly) 60 Hz, 230 Hz, 910 Hz, 3.6 kHz and
 * 14 kHz; phones expose their own number of bands, so [bandLevels] stretches the five to fit.
 */
object EqPresets {
    const val OFF = "Off"
    const val CUSTOM = "Custom"
    const val BAND_COUNT = 5
    val BAND_LABELS = listOf("60 Hz", "230 Hz", "910 Hz", "3.6 kHz", "14 kHz")
    /** The most a slider may boost or cut, in dB. */
    const val MAX_DB = 12f

    val presets: LinkedHashMap<String, List<Float>> = linkedMapOf(
        "Flat" to listOf(0f, 0f, 0f, 0f, 0f),
        "Bass boost" to listOf(6f, 4f, 0f, 0f, 0f),
        "Treble boost" to listOf(0f, 0f, 0f, 4f, 6f),
        "Vocal" to listOf(-2f, 0f, 3f, 3f, 0f),
        "Rock" to listOf(4f, 2f, -1f, 2f, 4f),
        "Pop" to listOf(-1f, 2f, 4f, 2f, -1f),
        "Electronic" to listOf(4f, 3f, 0f, 2f, 4f),
        "Classical" to listOf(3f, 2f, -1f, 2f, 3f)
    )

    /** Every choice in menu order. */
    val names: List<String> = listOf(OFF) + presets.keys + CUSTOM

    /** The five gains of [name] (the saved [custom] ones for Custom, none for Off). */
    fun gainsFor(name: String, custom: List<Float>): List<Float> = when (name) {
        CUSTOM -> custom.padded()
        else -> presets[name] ?: List(BAND_COUNT) { 0f }
    }

    private fun List<Float>.padded(): List<Float> =
        List(BAND_COUNT) { getOrNull(it)?.coerceIn(-MAX_DB, MAX_DB) ?: 0f }

    /**
     * [gains] spread over a device's [bands] bands, in millibels, each limited to [minMb]..[maxMb].
     * The first and last gain land on the lowest and highest band; the ones between are interpolated.
     */
    fun bandLevels(gains: List<Float>, bands: Int, minMb: Int, maxMb: Int): List<Int> {
        if (bands <= 0 || gains.isEmpty()) return emptyList()
        return List(bands) { band ->
            val position = if (bands == 1) 0f else band.toFloat() / (bands - 1) * (gains.size - 1)
            val low = position.toInt().coerceIn(0, gains.lastIndex)
            val high = (low + 1).coerceAtMost(gains.lastIndex)
            val gain = gains[low] + (gains[high] - gains[low]) * (position - low)
            Math.round(gain * 100f).coerceIn(minMb, maxMb)
        }
    }

    /**
     * Volume multiplier (0..1) for the fade between songs: out over the last [fadeMs] of a song
     * that has a successor, in over the first [fadeMs] of the next. 1 = untouched.
     */
    fun fadeFactor(positionMs: Long, durationMs: Long, fadeMs: Long, hasNext: Boolean): Float {
        if (fadeMs <= 0L || positionMs < 0L) return 1f
        val fadeIn = if (positionMs < fadeMs) positionMs.toFloat() / fadeMs else 1f
        val fadeOut = if (hasNext && durationMs > 2 * fadeMs && durationMs - positionMs < fadeMs) {
            (durationMs - positionMs).coerceAtLeast(0L).toFloat() / fadeMs
        } else 1f
        return minOf(fadeIn, fadeOut).coerceIn(0f, 1f)
    }
}
