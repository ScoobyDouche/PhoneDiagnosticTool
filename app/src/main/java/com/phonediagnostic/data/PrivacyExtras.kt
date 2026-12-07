package com.phonediagnostic.data

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import java.io.File

/**
 * Finds known advertising and analytics SDKs inside installed apps, entirely
 * on the phone. It looks at the component class names and manifest metadata
 * keys an SDK has to declare to work (the same signal the Exodus project uses
 * alongside code scanning), so it can miss SDKs that declare nothing. Nothing
 * is downloaded: the signature list ships in the app.
 */
object TrackerScan {

    /** Display name → class / metadata-key prefixes. */
    val SIGNATURES: Map<String, List<String>> = linkedMapOf(
        "Google Firebase Analytics" to listOf("com.google.firebase.analytics.", "com.google.android.gms.measurement."),
        "Google AdMob" to listOf("com.google.android.gms.ads.", "com.google.android.gms.ads.APPLICATION_ID"),
        "Google Crashlytics" to listOf("com.google.firebase.crashlytics.", "com.crashlytics."),
        "Google Tag Manager" to listOf("com.google.android.gms.tagmanager."),
        "Facebook SDK" to listOf(
            "com.facebook.ads.", "com.facebook.FacebookActivity", "com.facebook.CustomTabActivity",
            "com.facebook.FacebookContentProvider", "com.facebook.internal.", "com.facebook.sdk.ApplicationId"
        ),
        "AppsFlyer" to listOf("com.appsflyer."),
        "Adjust" to listOf("com.adjust.sdk."),
        "Branch" to listOf("io.branch."),
        "AppLovin" to listOf("com.applovin."),
        "Unity Ads" to listOf("com.unity3d.ads.", "com.unity3d.services."),
        "ironSource" to listOf("com.ironsource."),
        "Vungle / Liftoff" to listOf("com.vungle."),
        "Chartboost" to listOf("com.chartboost."),
        "InMobi" to listOf("com.inmobi."),
        "Pangle (ByteDance)" to listOf("com.bytedance.sdk.openadsdk."),
        "Mintegral" to listOf("com.mbridge.msdk."),
        "OneSignal" to listOf("com.onesignal."),
        "Amplitude" to listOf("com.amplitude."),
        "Mixpanel" to listOf("com.mixpanel."),
        "Braze" to listOf("com.braze.", "com.appboy."),
        "Sentry" to listOf("io.sentry."),
        "Huawei Analytics" to listOf("com.huawei.hms.analytics."),
        "Yandex AppMetrica" to listOf("com.yandex.metrica.", "io.appmetrica."),
        "Flurry" to listOf("com.flurry."),
        "CleverTap" to listOf("com.clevertap."),
        "Segment" to listOf("com.segment.analytics."),
        "Microsoft App Center" to listOf("com.microsoft.appcenter."),
        "Tapjoy" to listOf("com.tapjoy."),
        "Start.io" to listOf("com.startapp."),
        "MoPub" to listOf("com.mopub."),
        "Kochava" to listOf("com.kochava."),
        "Singular" to listOf("com.singular.sdk.")
    )

    data class AppTrackers(val packageName: String, val label: String, val trackers: List<String>)

    /** Pure matcher, separate so it can be tested. */
    fun match(names: Collection<String>): List<String> =
        SIGNATURES.filter { (_, prefixes) -> names.any { n -> prefixes.any { n.startsWith(it) } } }.keys.toList()

    /** Blocking; call from a background dispatcher. User-installed apps only. */
    fun scan(context: Context): List<AppTrackers> {
        val pm = context.packageManager
        val flags = PackageManager.GET_ACTIVITIES or PackageManager.GET_SERVICES or
            PackageManager.GET_RECEIVERS or PackageManager.GET_PROVIDERS or PackageManager.GET_META_DATA
        val apps = installed(pm).filter {
            it.flags and ApplicationInfo.FLAG_SYSTEM == 0 && it.packageName != context.packageName
        }
        return apps.mapNotNull { ai ->
            val info: PackageInfo = runCatching { packageInfo(pm, ai.packageName, flags) }.getOrNull()
                ?: return@mapNotNull null
            val names = buildList {
                info.activities?.forEach { add(it.name) }
                info.services?.forEach { add(it.name) }
                info.receivers?.forEach { add(it.name) }
                info.providers?.forEach { add(it.name) }
                info.applicationInfo?.metaData?.keySet()?.let { addAll(it) }
            }
            val found = match(names)
            if (found.isEmpty()) null
            else AppTrackers(ai.packageName, pm.getApplicationLabel(ai).toString(), found)
        }.sortedByDescending { it.trackers.size }
    }

    private fun installed(pm: PackageManager): List<ApplicationInfo> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getInstalledApplications(0)
        }

    private fun packageInfo(pm: PackageManager, pkg: String, flags: Int): PackageInfo =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(pkg, flags)
        }
}

/**
 * Remembers which apps held which sensitive access at the last audit, so the
 * next one can say what changed. Only kept while the user has switched it on
 * (off by default); stored encrypted, deleted when switched off.
 */
object PermissionSnapshot {
    private const val FILE = "permission_snapshot.txt"

    data class Change(
        val packageName: String,
        val label: String,
        val gained: Set<SensitiveAccess>,
        val lost: Set<SensitiveAccess>,
        val newApp: Boolean
    )

    data class Diff(val changes: List<Change>, val removedApps: List<String>, val previousTakenMs: Long?)

    fun encode(apps: List<AppPrivacyEntry>): Map<String, Set<SensitiveAccess>> =
        apps.associate { it.packageName to it.access }

    /** Pure comparison, separate so it can be tested. */
    fun diff(
        old: Map<String, Set<SensitiveAccess>>,
        now: List<AppPrivacyEntry>,
        previousTakenMs: Long?
    ): Diff {
        val changes = now.mapNotNull { app ->
            val before = old[app.packageName]
            when {
                before == null && app.access.isNotEmpty() ->
                    Change(app.packageName, app.label, app.access, emptySet(), newApp = true)
                before == null -> null
                else -> {
                    val gained = app.access - before
                    val lost = before - app.access
                    if (gained.isEmpty() && lost.isEmpty()) null
                    else Change(app.packageName, app.label, gained, lost, newApp = false)
                }
            }
        }.sortedByDescending { it.gained.size }
        val nowPkgs = now.map { it.packageName }.toSet()
        return Diff(changes, old.keys.filter { it !in nowPkgs }.sorted(), previousTakenMs)
    }

    fun load(context: Context): Pair<Map<String, Set<SensitiveAccess>>, Long>? {
        LocalCrypto.init(context)
        val f = File(context.filesDir, FILE)
        if (!f.exists()) return null
        val lines = runCatching { f.readLines() }.getOrNull()?.mapNotNull { LocalCrypto.decrypt(it) } ?: return null
        val taken = lines.firstOrNull()?.toLongOrNull() ?: return null
        val map = lines.drop(1).mapNotNull { line ->
            val parts = line.split('\t')
            if (parts.size != 2) return@mapNotNull null
            val access = parts[1].split(',').filter { it.isNotBlank() }
                .mapNotNull { n -> SensitiveAccess.entries.firstOrNull { it.name == n } }.toSet()
            parts[0] to access
        }.toMap()
        return map to taken
    }

    fun save(context: Context, apps: List<AppPrivacyEntry>, nowMs: Long = System.currentTimeMillis()) {
        LocalCrypto.init(context)
        val lines = listOf(nowMs.toString()) + encode(apps).map { (pkg, access) ->
            pkg + "\t" + access.joinToString(",") { it.name }
        }
        runCatching {
            File(context.filesDir, FILE).writeText(lines.joinToString("\n") { LocalCrypto.encrypt(it) } + "\n")
        }
    }

    fun delete(context: Context) {
        runCatching { File(context.filesDir, FILE).delete() }
    }
}
