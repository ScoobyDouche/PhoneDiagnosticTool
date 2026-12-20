package com.phonediagnostic.data

/**
 * Hands-on hardware checks — the ones you would run before buying a used
 * phone. Several pass on their own once the hardware has shown it works
 * (every touch cell covered, both volume keys seen, near and far both
 * reported); the rest need the person holding the phone to say what they saw
 * or heard. None needs a runtime permission: the microphone check is left out
 * deliberately, as it would need RECORD_AUDIO.
 */
enum class CheckupTest(val automatic: Boolean) {
    TOUCH(automatic = true),
    MULTITOUCH(automatic = false),
    DISPLAY(automatic = false),
    SPEAKER(automatic = false),
    EARPIECE(automatic = false),
    VIBRATION(automatic = false),
    FLASHLIGHT(automatic = false),
    BUTTONS(automatic = true),
    PROXIMITY(automatic = true),
    LIGHT(automatic = true),
    MOTION(automatic = true),
    CHARGING(automatic = true),
    HEADPHONES(automatic = true),
    // 1.7: the system camera app takes the picture, so no camera permission.
    CAMERA_BACK(automatic = false),
    CAMERA_FRONT(automatic = false),
    WIFI(automatic = true),
    BLUETOOTH(automatic = true),
    BATTERY_DRAIN(automatic = true)
}

enum class CheckStatus { NOT_RUN, PASS, FAIL, SKIPPED }

data class CheckupResults(val statuses: Map<CheckupTest, CheckStatus> = emptyMap()) {

    fun status(test: CheckupTest): CheckStatus = statuses[test] ?: CheckStatus.NOT_RUN

    fun with(test: CheckupTest, status: CheckStatus) = copy(statuses = statuses + (test to status))

    val passed: Int get() = statuses.values.count { it == CheckStatus.PASS }
    val failed: Int get() = statuses.values.count { it == CheckStatus.FAIL }
    val run: Int get() = statuses.values.count { it == CheckStatus.PASS || it == CheckStatus.FAIL }
    val isEmpty: Boolean get() = statuses.values.all { it == CheckStatus.NOT_RUN }

    companion object {
        /**
         * Light sensor passes once readings span a real change — covering the
         * sensor, or moving between a lamp and shade. A factor of 5 with at
         * least 10 lx of difference rules out noise around a constant level.
         */
        fun lightPasses(minLux: Float, maxLux: Float): Boolean =
            maxLux - minLux >= 10f && maxLux >= (minLux.coerceAtLeast(0.5f) * 5f)

        /**
         * Accelerometer passes once the phone has been turned over enough that
         * gravity moved between axes: two of the three axes must each have spanned 12 m/s².
         */
        fun motionPasses(spans: FloatArray): Boolean = spans.size >= 3 && spans.take(3).count { it >= 12f } >= 2

        /** Screen-on drain above this (%/hour) fails the drain test: a healthy phone idling with the screen on uses roughly 5–15. */
        const val DRAIN_FAIL_PER_HOUR = 25f

        /**
         * Battery drain in % per hour between two readings. Uses the charge
         * counter (µAh) when both readings have it, since 1 % level steps are
         * too coarse for a 10-minute test; the counter's offset cancels in the
         * difference, and full capacity is estimated from counter/level at
         * the start. Falls back to the level. Null when unusable.
         */
        fun drainPerHour(
            levelStart: Int, levelEnd: Int,
            counterStartUah: Long?, counterEndUah: Long?,
            elapsedMs: Long
        ): Float? {
            if (elapsedMs < 60_000L || levelStart !in 1..100 || levelEnd !in 0..100) return null
            val hours = elapsedMs / 3_600_000f
            if (counterStartUah != null && counterEndUah != null && counterStartUah > 0 && counterEndUah > 0) {
                val full = counterStartUah * 100.0 / levelStart
                val dropPct = (counterStartUah - counterEndUah) * 100.0 / full
                if (dropPct >= 0) return (dropPct / hours).toFloat()
            }
            val drop = levelStart - levelEnd
            return if (drop >= 0) drop / hours else null
        }
    }
}
