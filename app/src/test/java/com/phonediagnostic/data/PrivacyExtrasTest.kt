package com.phonediagnostic.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivacyExtrasTest {

    @Test
    fun trackerMatchByPrefix() {
        val found = TrackerScan.match(
            listOf(
                "com.example.MainActivity",
                "com.google.android.gms.ads.AdActivity",
                "com.appsflyer.SingleInstallBroadcastReceiver",
                "io.sentry.android.core.SentryInitProvider"
            )
        )
        assertEquals(listOf("Google AdMob", "AppsFlyer", "Sentry"), found)
        assertTrue(TrackerScan.match(listOf("com.example.Foo")).isEmpty())
    }

    private fun app(pkg: String, vararg access: SensitiveAccess) =
        AppPrivacyEntry(pkg, pkg, false, access.toSet())

    @Test
    fun snapshotDiff() {
        val old = mapOf(
            "a" to setOf(SensitiveAccess.CAMERA),
            "b" to setOf(SensitiveAccess.LOCATION, SensitiveAccess.CONTACTS),
            "gone" to setOf(SensitiveAccess.SMS)
        )
        val now = listOf(
            app("a", SensitiveAccess.CAMERA, SensitiveAccess.MICROPHONE),
            app("b", SensitiveAccess.LOCATION),
            app("new", SensitiveAccess.ACCESSIBILITY)
        )
        val d = PermissionSnapshot.diff(old, now, 1L)
        val byPkg = d.changes.associateBy { it.packageName }
        assertEquals(setOf(SensitiveAccess.MICROPHONE), byPkg["a"]!!.gained)
        assertEquals(setOf(SensitiveAccess.CONTACTS), byPkg["b"]!!.lost)
        assertTrue(byPkg["new"]!!.newApp)
        assertEquals(listOf("gone"), d.removedApps)
    }
}
