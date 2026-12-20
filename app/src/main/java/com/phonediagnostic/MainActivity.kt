package com.phonediagnostic

import android.Manifest
import android.app.KeyguardManager
import android.app.StatusBarManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.annotation.RequiresApi
import androidx.annotation.StringRes
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phonediagnostic.data.AppPreferences
import com.phonediagnostic.data.FullDeviceReport
import com.phonediagnostic.data.ReportExporter
import com.phonediagnostic.data.ThemeMode
import com.phonediagnostic.service.QuickTileService
import com.phonediagnostic.ui.AppContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.phonediagnostic.ui.AppHost
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import com.phonediagnostic.ui.CertificateBundle
import com.phonediagnostic.ui.DeviceViewModel
import com.phonediagnostic.ui.LockScreen
import com.phonediagnostic.ui.theme.PhoneDiagnosticTheme

class MainActivity : ComponentActivity(), AppHost {

    private val exports = ReportExports(this)

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                viewModel.setBackgroundMonitorEnabled(true)
            } else {
                Toast.makeText(
                    this,
                    getString(R.string.toast_notification_permission_needed),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

    private val viewModel: DeviceViewModel by viewModels()

    /** App lock: true while the user still has to unlock. Compose state, so the UI follows. */
    private var locked by mutableStateOf(false)

    private val unlockLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) unlock()
        }

    private fun appLockActive(): Boolean {
        if (!AppPreferences(this).appLock) return false
        // If the screen lock was removed since, there is nothing to check against.
        return getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true
    }

    private fun unlock() {
        locked = false
        unlockedInProcess = true
    }

    override fun onStart() {
        super.onStart()
        if (appLockActive() && lastStopAt > 0 &&
            SystemClock.elapsedRealtime() - lastStopAt > LOCK_AFTER_MS
        ) {
            locked = true
            unlockedInProcess = false
        }
    }

    override fun onStop() {
        super.onStop()
        // A rotation is not leaving the app.
        if (!isChangingConfigurations) lastStopAt = SystemClock.elapsedRealtime()
    }

    private fun authenticate() {
        if (!appLockActive()) {
            unlock()
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val prompt = android.hardware.biometrics.BiometricPrompt.Builder(this)
                .setTitle(getString(R.string.lock_prompt_title))
                .setAllowedAuthenticators(
                    android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK or
                        android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL
                )
                .build()
            prompt.authenticate(
                android.os.CancellationSignal(),
                mainExecutor,
                object : android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(
                        result: android.hardware.biometrics.BiometricPrompt.AuthenticationResult?
                    ) {
                        unlock()
                    }
                }
            )
        } else {
            val km = getSystemService(KeyguardManager::class.java)
            @Suppress("DEPRECATION")
            val intent = km?.createConfirmDeviceCredentialIntent(getString(R.string.lock_prompt_title), null)
            if (intent == null) {
                unlock()
            } else {
                unlockLauncher.launch(intent)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) ReportExports.clearSharedFiles(this)
        applySecureFlag(viewModel.secureScreens.value)
        // Per process, not per saved state: after the system kills the app in
        // the background, a restored activity must ask again.
        locked = appLockActive() && !unlockedInProcess

        setContent {
            val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
            val secureScreens by viewModel.secureScreens.collectAsStateWithLifecycle()
            LaunchedEffect(secureScreens) { applySecureFlag(secureScreens) }
            val darkTheme = when (themeMode) {
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }

            PhoneDiagnosticTheme(darkTheme = darkTheme) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    if (locked) {
                        LockScreen(onUnlock = { authenticate() })
                    } else {
                        AppContent(viewModel = viewModel, host = this@MainActivity)
                    }
                }
            }
        }
    }

    /** The checkup's button test takes the volume keys while it is open. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (isVolumeKey(keyCode) && viewModel.onVolumeKey(keyCode)) return true
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (isVolumeKey(keyCode) && viewModel.captureVolumeKeys) return true
        return super.onKeyUp(keyCode, event)
    }

    private fun isVolumeKey(code: Int) =
        code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN

    override fun requestNotificationThenStartMonitor() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        viewModel.setBackgroundMonitorEnabled(true)
    }

    override fun openUsageAccessSettings() {
        try {
            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        } catch (_: Exception) {
            Toast.makeText(this, R.string.toast_no_usage_access_settings, Toast.LENGTH_SHORT).show()
        }
    }

    override fun openAppInfo(packageName: String) {
        try {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", packageName, null)
                }
            )
        } catch (_: Exception) {
            Toast.makeText(this, R.string.toast_no_app_info, Toast.LENGTH_SHORT).show()
        }
    }

    override fun openSourceRepository() {
        val url = getString(R.string.about_source_link)
        try {
            // Deliberately no FLAG_ACTIVITY_NEW_TASK: launching into this task
            // is what makes Back come straight back to About. The flag would
            // hand the browser its own task and send Back to the launcher.
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            // A device with no browser is unusual but real (kiosk builds, some
            // AOSP images). Copying the URL is more use than a dead tap.
            copyUrlToClipboard(url, R.string.toast_no_browser)
        }
    }

    /**
     * Ask the system to offer the Quick Settings tile in one tap.
     *
     * Third-party tiles are not added automatically: without this the user has
     * to open the shade's edit screen and find ours among the inactive tiles,
     * which is exactly the step people miss. Android 13 added this prompt; the
     * caller passes null below that, and Settings shows directions instead.
     *
     * The result callback is deliberately empty — the system dialog already
     * tells the user what happened, and a toast on top of it would be noise.
     */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun requestAddQuickTile() {
        val statusBar = getSystemService(StatusBarManager::class.java)
        if (statusBar == null) {
            Toast.makeText(this, R.string.toast_tile_request_failed, Toast.LENGTH_SHORT).show()
            return
        }
        try {
            statusBar.requestAddTileService(
                ComponentName(this, QuickTileService::class.java),
                getString(R.string.app_name),
                Icon.createWithResource(this, R.drawable.ic_qs_diagnostic),
                mainExecutor,
                { _ -> }
            )
        } catch (_: Exception) {
            Toast.makeText(this, R.string.toast_tile_request_failed, Toast.LENGTH_SHORT).show()
        }
    }

    override fun addQuickTileAction(): (() -> Unit)? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            { requestAddQuickTile() }
        } else null

    override fun toast(@StringRes message: Int) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun copyUrlToClipboard(url: String, @StringRes message: Int) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        if (clipboard == null) {
            Toast.makeText(this, R.string.toast_clipboard_unavailable, Toast.LENGTH_SHORT).show()
            return
        }
        clipboard.setPrimaryClip(ClipData.newPlainText(url, url))
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    override fun uninstallApp(packageName: String) {
        try {
            startActivity(
                Intent(Intent.ACTION_DELETE).apply {
                    data = Uri.parse("package:$packageName")
                }
            )
        } catch (_: Exception) {
            Toast.makeText(this, R.string.toast_no_uninstall, Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * FLAG_SECURE blocks screenshots and screen recording and blanks the app's
     * thumbnail in Recents, for people who show their phone to others.
     */
    private fun applySecureFlag(secure: Boolean) {
        if (secure) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    private fun redactExports(): Boolean = viewModel.redactReports.value

    private fun currentReport(): FullDeviceReport? {
        val report = viewModel.report.value
        if (report == null) {
            Toast.makeText(this, R.string.toast_no_report_yet, Toast.LENGTH_SHORT).show()
        }
        return report
    }

    private fun reportText(report: FullDeviceReport) =
        ReportExporter.toShareText(report, redactExports(), viewModel.checkup.value)

    private fun reportJson(report: FullDeviceReport) =
        ReportExporter.toJson(report, redactExports(), viewModel.checkup.value)

    // ------------------------------------------------------------------- exports

    override fun shareText() {
        val report = currentReport() ?: return
        exports.shareText(
            reportText(report), ReportExports.MIME_TEXT,
            getString(R.string.report_subject), getString(R.string.chooser_share_report)
        )
    }

    override fun shareJson() {
        val report = currentReport() ?: return
        exports.shareText(
            reportJson(report), ReportExports.MIME_JSON,
            getString(R.string.report_subject_json), getString(R.string.chooser_share_json)
        )
    }

    override fun shareLog() {
        val lines = viewModel.logLines.value
        if (lines.isEmpty()) {
            Toast.makeText(this, R.string.toast_log_empty, Toast.LENGTH_SHORT).show()
            return
        }
        exports.shareText(
            lines.joinToString("\n"), ReportExports.MIME_TEXT,
            getString(R.string.log_subject), getString(R.string.chooser_share_log)
        )
    }

    override fun shareFile() {
        val report = currentReport() ?: return
        exports.shareFiles(
            listOf(ReportExporter.suggestedFileName(report, "txt") to reportText(report).toByteArray()),
            ReportExports.MIME_TEXT,
            getString(R.string.report_subject),
            getString(R.string.chooser_share_file)
        )
    }

    override fun saveText() {
        val report = currentReport() ?: return
        exports.save(
            reportText(report).toByteArray(), ReportExports.MIME_TEXT,
            ReportExporter.suggestedFileName(report, "txt")
        )
    }

    override fun saveJson() {
        val report = currentReport() ?: return
        exports.save(
            reportJson(report).toByteArray(), ReportExports.MIME_JSON,
            ReportExporter.suggestedFileName(report, "json")
        )
    }

    override fun copyText() {
        val report = currentReport() ?: return
        exports.copySensitive(reportText(report))
    }

    // -------------------------------------------------------------- certificate

    override fun openUrl(url: String) {
        try {
            // No FLAG_ACTIVITY_NEW_TASK: Back from the browser returns here.
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            copyUrlToClipboard(url, R.string.toast_no_browser)
        }
    }

    override fun shareCertificate(bundle: CertificateBundle) {
        val files = buildList {
            add(bundle.pdfName to bundle.pdf)
            bundle.certificate?.let { add(bundle.certificateName to it.toFileJson().toByteArray()) }
        }
        exports.shareFiles(
            files,
            if (files.size == 1) ReportExports.MIME_PDF else "*/*",
            getString(R.string.cert_share_subject),
            getString(R.string.cert_share_chooser)
        )
    }

    override fun saveCertificatePdf(bundle: CertificateBundle) {
        exports.save(bundle.pdf, ReportExports.MIME_PDF, bundle.pdfName)
    }

    override fun saveCertificateFile(bundle: CertificateBundle) {
        val cert = bundle.certificate ?: return
        exports.save(cert.toFileJson().toByteArray(), ReportExports.MIME_JSON, bundle.certificateName)
    }

    override fun pickCertificateToVerify() {
        // Downloaded or messaged files often lose their type, so accept any.
        exports.open(arrayOf("application/json", "text/plain", "application/octet-stream", "*/*")) { bytes ->
            if (bytes == null) {
                toast(R.string.cert_file_unreadable)
            } else {
                viewModel.verifyCertificate(bytes)
            }
        }
    }

    override fun exportShopCsv() {
        val stamp = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())
        exports.save(viewModel.shopCsv().toByteArray(), ReportExports.MIME_CSV, "tested-phones-$stamp.csv")
    }

    override fun shareBrandedCertificate() {
        lifecycleScope.launch {
            val bundle = viewModel.brandedBundle()
            if (bundle == null) toast(R.string.cert_file_unreadable) else shareCertificate(bundle)
        }
    }

    override fun pickShopLogo() {
        exports.open(arrayOf("image/*")) { bytes ->
            if (bytes != null && !viewModel.setShopLogo(bytes)) toast(R.string.shop_logo_bad)
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        exports.onWindowFocusChanged(hasFocus)
    }

    private companion object {
        /** Away longer than this and the app lock asks again. */
        const val LOCK_AFTER_MS = 30_000L
        /** Survive activity recreation within one process; reset when the process dies. */
        var unlockedInProcess = false
        var lastStopAt = 0L
    }
}
