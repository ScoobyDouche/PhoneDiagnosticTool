package com.phonediagnostic.data

import android.content.Context
import com.phonediagnostic.BuildConfig
import com.phonediagnostic.data.elevated.AccessTier

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

/**
 * Where the optional latency probe connects (TCP port 53, DNS). The resolvers
 * see only a connection attempt, never a query; [GATEWAY] keeps the probe on
 * the local network entirely.
 */
enum class LatencyTarget(val host: String?) {
    GATEWAY(null),
    CLOUDFLARE("1.1.1.1"),
    QUAD9("9.9.9.9"),
    GOOGLE("8.8.8.8");

    companion object {
        fun fromName(name: String?): LatencyTarget =
            entries.firstOrNull { it.name == name } ?: GATEWAY
    }
}

class AppPreferences(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var networkProbeEnabled: Boolean
        get() = BuildConfig.NETWORK_ENABLED && prefs.getBoolean(KEY_NETWORK_PROBE, false)
        set(value) = prefs.edit().putBoolean(KEY_NETWORK_PROBE, value).apply()

    var themeMode: ThemeMode
        get() = when (prefs.getString(KEY_THEME, ThemeMode.SYSTEM.name)) {
            ThemeMode.LIGHT.name -> ThemeMode.LIGHT
            ThemeMode.DARK.name -> ThemeMode.DARK
            else -> ThemeMode.SYSTEM
        }
        set(value) = prefs.edit().putString(KEY_THEME, value.name).apply()

    var backgroundMonitorEnabled: Boolean
        get() = prefs.getBoolean(KEY_BG_MONITOR, false)
        set(value) = prefs.edit().putBoolean(KEY_BG_MONITOR, value).apply()

    /** Which elevated-access tier the user opted into. Defaults to none. */
    var accessTier: AccessTier
        get() = AccessTier.fromName(prefs.getString(KEY_ACCESS_TIER, AccessTier.NONE.name))
        set(value) = prefs.edit().putString(KEY_ACCESS_TIER, value.name).apply()

    var latencyTarget: LatencyTarget
        get() = LatencyTarget.fromName(prefs.getString(KEY_LATENCY_TARGET, null))
        set(value) = prefs.edit().putString(KEY_LATENCY_TARGET, value.name).apply()

    /** Strip build fingerprint, bootloader and similar identifiers from exports. On by default. */
    var redactReports: Boolean
        get() = prefs.getBoolean(KEY_REDACT_REPORTS, true)
        set(value) = prefs.edit().putBoolean(KEY_REDACT_REPORTS, value).apply()

    /** Block screenshots and hide the app in Recents. */
    var secureScreens: Boolean
        get() = prefs.getBoolean(KEY_SECURE_SCREENS, true)
        set(value) = prefs.edit().putBoolean(KEY_SECURE_SCREENS, value).apply()

    /**
     * Whether battery, temperature and RAM samples are kept for the History
     * screen. On by default; off means nothing is written while the app is open.
     */
    var historyEnabled: Boolean
        get() = prefs.getBoolean(KEY_HISTORY, true)
        set(value) = prefs.edit().putBoolean(KEY_HISTORY, value).apply()

    /** Mask IP addresses, DNS servers and network names on screen until revealed. */
    var hideAddresses: Boolean
        get() = prefs.getBoolean(KEY_HIDE_ADDRESSES, true)
        set(value) = prefs.edit().putBoolean(KEY_HIDE_ADDRESSES, value).apply()

    /** On-demand internet speed test. Separate from the latency check; off by default. */
    var speedTestEnabled: Boolean
        get() = BuildConfig.NETWORK_ENABLED && prefs.getBoolean(KEY_SPEED_TEST, false)
        set(value) = prefs.edit().putBoolean(KEY_SPEED_TEST, value).apply()

    /**
     * Base URL of a self-hosted speed-test server speaking the same protocol
     * as Cloudflare's (GET /__down?bytes=N, POST /__up). Blank means Cloudflare.
     */
    var speedTestServer: String
        get() = prefs.getString(KEY_SPEED_SERVER, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_SPEED_SERVER, value.trim()).apply()

    /** Ask for the screen lock / biometrics when opening the app. */
    var appLock: Boolean
        get() = prefs.getBoolean(KEY_APP_LOCK, false)
        set(value) = prefs.edit().putBoolean(KEY_APP_LOCK, value).apply()

    /** Days of diagnostic log kept; older lines are deleted. */
    var logRetentionDays: Int
        get() = prefs.getInt(KEY_LOG_RETENTION, 7)
        set(value) = prefs.edit().putInt(KEY_LOG_RETENTION, value).apply()

    /**
     * Keep an (encrypted) record of which apps held which sensitive access at
     * the last audit, so the next audit can show what changed. Off by default:
     * it means storing a list of apps.
     */
    var permissionSnapshot: Boolean
        get() = prefs.getBoolean(KEY_PERMISSION_SNAPSHOT, false)
        set(value) = prefs.edit().putBoolean(KEY_PERMISSION_SNAPSHOT, value).apply()

    /** Shop mode: branding on certificates and a log of every phone tested. Off by default. */
    var shopMode: Boolean
        get() = prefs.getBoolean(KEY_SHOP_MODE, false)
        set(value) = prefs.edit().putBoolean(KEY_SHOP_MODE, value).apply()

    var shopName: String
        get() = prefs.getString(KEY_SHOP_NAME, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_SHOP_NAME, value.take(MAX_SHOP_TEXT)).apply()

    /** Phone, website or address line printed under the shop name. */
    var shopContact: String
        get() = prefs.getString(KEY_SHOP_CONTACT, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_SHOP_CONTACT, value.take(MAX_SHOP_TEXT)).apply()

    /**
     * Opt-in check for a newer release on GitHub (full build only). Off by
     * default: it is a connection to github.com.
     */
    var updateCheck: Boolean
        get() = BuildConfig.NETWORK_ENABLED && prefs.getBoolean(KEY_UPDATE_CHECK, false)
        set(value) = prefs.edit().putBoolean(KEY_UPDATE_CHECK, value).apply()

    /** Wall-clock time of the last automatic update check, to keep it to once a day. */
    var lastUpdateCheckMs: Long
        get() = prefs.getLong(KEY_LAST_UPDATE_CHECK, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_UPDATE_CHECK, value).apply()

    /** Newest release tag seen by the update check, e.g. "v1.8.0"; blank when none newer. */
    var latestReleaseTag: String
        get() = prefs.getString(KEY_LATEST_RELEASE, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_LATEST_RELEASE, value).apply()

    /** A release the user dismissed on the Overview banner. */
    var dismissedReleaseTag: String
        get() = prefs.getString(KEY_DISMISSED_RELEASE, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_DISMISSED_RELEASE, value).apply()

    companion object {
        private const val KEY_DISMISSED_RELEASE = "dismissed_release_tag"
        const val MAX_SHOP_TEXT = 80
        private const val KEY_SHOP_MODE = "shop_mode"
        private const val KEY_SHOP_NAME = "shop_name"
        private const val KEY_SHOP_CONTACT = "shop_contact"
        private const val KEY_UPDATE_CHECK = "update_check"
        private const val KEY_LAST_UPDATE_CHECK = "last_update_check"
        private const val KEY_LATEST_RELEASE = "latest_release_tag"
        val LOG_RETENTION_CHOICES = listOf(1, 7, 30)
        private const val KEY_SPEED_TEST = "speed_test_enabled"
        private const val KEY_SPEED_SERVER = "speed_test_server"
        private const val KEY_APP_LOCK = "app_lock"
        private const val KEY_LOG_RETENTION = "log_retention_days"
        private const val KEY_PERMISSION_SNAPSHOT = "permission_snapshot"
        private const val PREFS_NAME = "phone_diagnostic_prefs"
        private const val KEY_NETWORK_PROBE = "network_probe_enabled"
        private const val KEY_THEME = "theme_mode"
        private const val KEY_BG_MONITOR = "background_monitor_enabled"
        private const val KEY_ACCESS_TIER = "elevated_access_tier"
        private const val KEY_LATENCY_TARGET = "latency_target"
        private const val KEY_REDACT_REPORTS = "redact_reports"
        private const val KEY_SECURE_SCREENS = "secure_screens"
        private const val KEY_HISTORY = "history_enabled"
        private const val KEY_HIDE_ADDRESSES = "hide_addresses"
    }
}
