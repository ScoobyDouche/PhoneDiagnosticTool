package com.phonediagnostic.ui

import androidx.annotation.StringRes

/**
 * What the screens need from the activity: anything that starts another app,
 * opens a system picker or talks to the clipboard. Keeping it behind this
 * interface leaves MainActivity with lifecycle and app-lock work only, and
 * lets [AppContent] route screens without holding an Activity.
 */
interface AppHost {
    fun shareText()
    fun shareJson()
    fun shareFile()
    fun saveText()
    fun saveJson()
    fun copyText()
    fun shareLog()
    fun openUsageAccessSettings()
    fun openAppInfo(packageName: String)
    fun uninstallApp(packageName: String)
    fun openSourceRepository()
    fun requestNotificationThenStartMonitor()

    /** Null below Android 13, where the system has no add-tile prompt. */
    fun addQuickTileAction(): (() -> Unit)?

    fun toast(@StringRes message: Int)

    fun openUrl(url: String)
    fun shareCertificate(bundle: CertificateBundle)
    fun saveCertificatePdf(bundle: CertificateBundle)
    fun saveCertificateFile(bundle: CertificateBundle)
    fun pickCertificateToVerify()
    fun exportShopCsv()
    fun pickShopLogo()
    fun shareBrandedCertificate()
}
