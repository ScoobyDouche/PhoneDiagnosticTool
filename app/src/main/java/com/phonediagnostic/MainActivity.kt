package com.phonediagnostic

import android.Manifest
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.app.StatusBarManager
import android.content.ComponentName
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.annotation.RequiresApi
import androidx.annotation.StringRes
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.outlined.BatteryFull
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phonediagnostic.data.FullDeviceReport
import com.phonediagnostic.data.HealthScore
import com.phonediagnostic.data.MetricHistory
import com.phonediagnostic.data.ReportExporter
import com.phonediagnostic.data.ThermalState
import com.phonediagnostic.data.ThemeMode
import com.phonediagnostic.ui.AboutScreen
import com.phonediagnostic.ui.BenchmarksScreen
import com.phonediagnostic.ui.LockScreen
import com.phonediagnostic.ui.QuickActions
import com.phonediagnostic.ui.NetworkActivityScreen
import com.phonediagnostic.data.AppPreferences
import android.app.KeyguardManager
import com.phonediagnostic.ui.AppScreen
import com.phonediagnostic.ui.BatteryScreen
import com.phonediagnostic.ui.CheckupScreen
import com.phonediagnostic.ui.CodecsScreen
import com.phonediagnostic.ui.CpuScreen
import com.phonediagnostic.ui.DashboardScreen
import com.phonediagnostic.ui.DeviceViewModel
import com.phonediagnostic.ui.HardwareScreen
import com.phonediagnostic.ui.HealthCard
import com.phonediagnostic.ui.HistoryScreen
import com.phonediagnostic.ui.MoreScreen
import com.phonediagnostic.ui.NetworkScreen
import com.phonediagnostic.ui.PrivacyScreen
import com.phonediagnostic.ui.RamDetailScreen
import com.phonediagnostic.ui.SensorDetailScreen
import com.phonediagnostic.ui.SensorsScreen
import com.phonediagnostic.ui.SettingsScreen
import com.phonediagnostic.ui.StabilityScreen
import com.phonediagnostic.ui.StorageDetailScreen
import com.phonediagnostic.ui.ThermalsScreen
import com.phonediagnostic.ui.ToolsScreen
import com.phonediagnostic.ui.isMainTab
import com.phonediagnostic.ui.theme.PhoneDiagnosticTheme
import java.io.File
import com.phonediagnostic.service.QuickTileService

class MainActivity : ComponentActivity() {

    /** Content queued for the document picker, consumed when it returns a target. */
    private var pendingExport: String? = null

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

    private val saveTextLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument(MIME_TEXT)) { uri ->
            writePendingExport(uri)
        }

    private val saveJsonLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument(MIME_JSON)) { uri ->
            writePendingExport(uri)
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
        if (savedInstanceState == null) clearSharedReports()
        applySecureFlag(viewModel.secureScreens.value)
        // Per process, not per saved state: after the system kills the app in
        // the background, a restored activity must ask again.
        locked = appLockActive() && !unlockedInProcess

        setContent {
            val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
            val secureScreens by viewModel.secureScreens.collectAsStateWithLifecycle()
            LaunchedEffect(secureScreens) { applySecureFlag(secureScreens) }
            val latencyTarget by viewModel.latencyTarget.collectAsStateWithLifecycle()
            val redactReports by viewModel.redactReports.collectAsStateWithLifecycle()
            val darkTheme = when (themeMode) {
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }

            PhoneDiagnosticTheme(darkTheme = darkTheme) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    if (locked) {
                        LockScreen(onUnlock = { authenticate() })
                        return@Surface
                    }
                    val report by viewModel.report.collectAsStateWithLifecycle()
                    val isLive by viewModel.isLive.collectAsStateWithLifecycle()
                    val lastUpdated by viewModel.lastUpdated.collectAsStateWithLifecycle()
                    val screen by viewModel.screen.collectAsStateWithLifecycle()
                    val canGoBack by viewModel.canNavigateBack.collectAsStateWithLifecycle()
                    val networkProbe by viewModel.networkProbeEnabled.collectAsStateWithLifecycle()
                    val bgMonitor by viewModel.backgroundMonitorEnabled.collectAsStateWithLifecycle()
                    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
                    val errorMessage by viewModel.errorMessage.collectAsStateWithLifecycle()
                    val processRam by viewModel.processRam.collectAsStateWithLifecycle()
                    val processRamLoading by viewModel.processRamLoading.collectAsStateWithLifecycle()
                    val appStorage by viewModel.appStorage.collectAsStateWithLifecycle()
                    val appStorageLoading by viewModel.appStorageLoading.collectAsStateWithLifecycle()
                    val hasUsageStats by viewModel.hasUsageStats.collectAsStateWithLifecycle()
                    val usageAccessRestricted by viewModel.usageAccessRestricted.collectAsStateWithLifecycle()
                    val logLines by viewModel.logLines.collectAsStateWithLifecycle()
                    val loadTesting by viewModel.loadTesting.collectAsStateWithLifecycle()
                    val loadProgress by viewModel.loadProgress.collectAsStateWithLifecycle()
                    val lastLoadResult by viewModel.lastLoadResult.collectAsStateWithLifecycle()
                    val metricHistory by viewModel.metricHistory.collectAsStateWithLifecycle()
                    val networkDetail by viewModel.networkDetail.collectAsStateWithLifecycle()
                    val networkDetailLoading by
                        viewModel.networkDetailLoading.collectAsStateWithLifecycle()
                    val latencyStats by viewModel.latencyStats.collectAsStateWithLifecycle()
                    val latencyRunning by viewModel.latencyRunning.collectAsStateWithLifecycle()
                    val selectedSensor by viewModel.selectedSensor.collectAsStateWithLifecycle()
                    val screenStates = rememberSaveableStateHolder()
                    val privacyAudit by viewModel.privacyAudit.collectAsStateWithLifecycle()
                    val privacyLoading by viewModel.privacyLoading.collectAsStateWithLifecycle()
                    // A detail screen popped off the back stack reopens at the top
                    // rather than where it was last left.
                    var shownScreen by remember { mutableStateOf(screen) }
                    LaunchedEffect(screen) {
                        val left = shownScreen
                        if (left != screen && !left.isMainTab() && !viewModel.isOnBackStack(left)) {
                            screenStates.removeState(left.name)
                        }
                        shownScreen = screen
                    }
                    val elevatedStatus by viewModel.elevatedStatus.collectAsStateWithLifecycle()
                    val historyEnabled by viewModel.historyEnabled.collectAsStateWithLifecycle()
                    val hideAddresses by viewModel.hideAddresses.collectAsStateWithLifecycle()
                    val stability by viewModel.stability.collectAsStateWithLifecycle()
                    val checkup by viewModel.checkup.collectAsStateWithLifecycle()
                    val baseline by viewModel.baseline.collectAsStateWithLifecycle()
                    val volumeKeysSeen by viewModel.volumeKeysSeen.collectAsStateWithLifecycle()
                    val stabilityLoading by viewModel.stabilityLoading.collectAsStateWithLifecycle()

                    // Back used to leave the app from every detail screen. Intercept
                    // while there is somewhere to return to, and hold it entirely
                    // during a load test so a stray gesture cannot abandon the run.
                    BackHandler(enabled = canGoBack || loadTesting) {
                        if (!loadTesting) {
                            viewModel.navigateBack()
                        }
                    }

                    val lifecycleOwner = LocalLifecycleOwner.current
                    DisposableEffect(lifecycleOwner) {
                        val observer = LifecycleEventObserver { _, event ->
                            when (event) {
                                Lifecycle.Event.ON_START -> viewModel.setInForeground(true)
                                Lifecycle.Event.ON_STOP -> viewModel.setInForeground(false)
                                else -> Unit
                            }
                            if (event == Lifecycle.Event.ON_RESUME) {
                                viewModel.refreshUsagePermission()
                                viewModel.refreshLog()
                                if (viewModel.screen.value == AppScreen.STORAGE_DETAIL &&
                                    viewModel.hasUsageStats.value
                                ) {
                                    viewModel.loadAppStorage()
                                }
                                if (viewModel.screen.value == AppScreen.HISTORY) {
                                    viewModel.refreshHistory()
                                }
                            }
                        }
                        lifecycleOwner.lifecycle.addObserver(observer)
                        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                    }

                    Scaffold(
                        contentWindowInsets = WindowInsets(0, 0, 0, 0),
                        bottomBar = {
                            if (screen.isMainTab()) {
                                MainBottomBar(
                                    current = screen,
                                    onSelect = { viewModel.selectMainTab(it) }
                                )
                            }
                        }
                    ) { innerPadding ->
                        Surface(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        ) {
                            // Each screen's scroll position (rememberLazyListState /
                            // rememberScrollState are saveable) is kept per screen, so
                            // backing out of a submenu returns to where the list was.
                            screenStates.SaveableStateProvider(screen.name) {
                                when (screen) {
                                    AppScreen.DASHBOARD -> {
                                        DashboardScreen(
                                            report = report,
                                            isLive = isLive,
                                            lastUpdated = lastUpdated,
                                            isRefreshing = isRefreshing,
                                            errorMessage = errorMessage,
                                            versionName = BuildConfig.VERSION_NAME,
                                            onToggleLive = { viewModel.toggleLive() },
                                            onRefresh = { viewModel.refreshNow() },
                                            onOpenRamDetail = { viewModel.openRamDetail() },
                                            onOpenStorageDetail = { viewModel.openStorageDetail() },
                                            onOpenNetwork = { viewModel.openNetwork() },
                                            onOpenHistory = { viewModel.openHistory() },
                                            healthSlot = {
                                                val r = report
                                                if (r != null) {
                                                    val health = remember(r, checkup) { HealthScore.compute(r, checkup) }
                                                    HealthCard(
                                                        health = health,
                                                        baseline = baseline,
                                                        currentBatteryHealth = HealthScore.batteryHealthPercent(r.battery),
                                                        currentCycles = r.battery.cycleCount,
                                                        currentStorageUsedGb = r.storage.usedInternalGb,
                                                        currentLoadScore = lastLoadResult?.score,
                                                        onSaveBaseline = { viewModel.saveBaseline() },
                                                        onClearBaseline = { viewModel.clearBaseline() }
                                                    )
                                                }
                                            },
                                            quickActions = {
                                                QuickActions(
                                                    onCheckup = { viewModel.openCheckup() },
                                                    onSpeedTests = { viewModel.openBenchmarks() },
                                                    onPrivacy = { viewModel.openPrivacy() },
                                                    onNetwork = { viewModel.openNetwork() }
                                                )
                                            }
                                        )
                                    }
                                    AppScreen.CPU -> {
                                        CpuScreen(
                                            cpu = report?.cpu,
                                            isLive = isLive,
                                            isRefreshing = isRefreshing,
                                            onRefresh = { viewModel.refreshNow() }
                                        )
                                    }
                                    AppScreen.BATTERY -> {
                                        BatteryScreen(
                                            battery = report?.battery,
                                            thermals = report?.thermals.orEmpty(),
                                            isLive = isLive,
                                            isRefreshing = isRefreshing,
                                            onRefresh = { viewModel.refreshNow() },
                                            onOpenThermals = { viewModel.openThermals() },
                                            onOpenHistory = { viewModel.openHistory() },
                                            drainRatePerHour = MetricHistory.drainRatePerHour(metricHistory)
                                        )
                                    }
                                    AppScreen.SENSORS -> {
                                        SensorsScreen(
                                            sensors = report?.sensors.orEmpty(),
                                            cameras = report?.cameras.orEmpty(),
                                            isRefreshing = isRefreshing,
                                            onBack = null,
                                            onRefresh = { viewModel.refreshNow() },
                                            onOpenSensor = { viewModel.openSensorDetail(it.key) }
                                        )
                                    }
                                    AppScreen.MORE -> {
                                        MoreScreen(
                                            report = report,
                                            versionName = BuildConfig.VERSION_NAME,
                                            historySamples = metricHistory.size,
                                            onOpenRam = { viewModel.openRamDetail() },
                                            onOpenStorage = { viewModel.openStorageDetail() },
                                            onOpenNetwork = { viewModel.openNetwork() },
                                            onOpenHistory = { viewModel.openHistory() },
                                            onOpenThermals = { viewModel.openThermals() },
                                            onOpenPrivacy = { viewModel.openPrivacy() },
                                            onOpenCodecs = { viewModel.openCodecs() },
                                            onOpenHardware = { viewModel.openHardware() },
                                            onOpenStability = { viewModel.openStability() },
                                            onOpenCheckup = { viewModel.openCheckup() },
                                            onOpenTools = { viewModel.openTools() },
                                            onOpenBenchmarks = { viewModel.openBenchmarks() },
                                            onOpenNetworkActivity = { viewModel.openNetworkActivity() },
                                            onOpenSettings = { viewModel.openSettings() },
                                            onOpenAbout = { viewModel.openAbout() },
                                            onShareText = { shareText() },
                                            onShareJson = { shareJson() },
                                            onShareFile = { shareAsFile() },
                                            onSaveText = { saveText() },
                                            onSaveJson = { saveJson() },
                                            onCopyText = { copyText() }
                                        )
                                    }
                                    AppScreen.SETTINGS -> {
                                        // Grants may have changed in the Shizuku app while we
                                        // were away; recheck each time Settings comes up.
                                        LaunchedEffect(Unit) { viewModel.refreshElevatedStatus() }
                                        SettingsScreen(
                                            networkProbeEnabled = networkProbe,
                                            backgroundMonitorEnabled = bgMonitor,
                                            themeMode = themeMode,
                                            latencyTarget = latencyTarget,
                                            redactReports = redactReports,
                                            secureScreens = secureScreens,
                                            historyEnabled = historyEnabled,
                                            hideAddresses = hideAddresses,
                                            elevatedStatus = elevatedStatus,
                                            onNetworkProbeChange = { viewModel.setNetworkProbeEnabled(it) },
                                            onLatencyTargetChange = { viewModel.setLatencyTarget(it) },
                                            onRedactReportsChange = { viewModel.setRedactReports(it) },
                                            onSecureScreensChange = { viewModel.setSecureScreens(it) },
                                            onHistoryEnabledChange = { viewModel.setHistoryEnabled(it) },
                                            onHideAddressesChange = { viewModel.setHideAddresses(it) },
                                            onBackgroundMonitorChange = { enabled ->
                                                if (enabled) {
                                                    requestNotificationThenStartMonitor()
                                                } else {
                                                    viewModel.setBackgroundMonitorEnabled(false)
                                                }
                                            },
                                            onThemeModeChange = { viewModel.setThemeMode(it) },
                                            onAccessTierChange = { viewModel.setAccessTier(it) },
                                            onRequestShizuku = { viewModel.requestShizukuPermission() },
                                            onRefreshElevated = { viewModel.refreshElevatedStatus() },
                                            onBack = { viewModel.navigateBack() },
                                            onOpenAbout = { viewModel.openAbout() },
                                            onOpenTools = { viewModel.openTools() },
                                            onAddQuickTile = if (
                                                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                                            ) {
                                                { requestAddQuickTile() }
                                            } else null,
                                            onOpenNetworkActivity = { viewModel.openNetworkActivity() },
                                            onLogRetentionChange = { viewModel.setLogRetention(it) },
                                            onPermissionSnapshotChange = { viewModel.setPermissionSnapshot(it) },
                                            onWipeAll = {
                                                viewModel.wipeAllData()
                                                Toast.makeText(this@MainActivity, R.string.settings_wipe_done, Toast.LENGTH_SHORT).show()
                                            }
                                        )
                                    }
                                    AppScreen.BENCHMARKS -> {
                                        BenchmarksScreen(
                                            loadTesting = loadTesting,
                                            onBack = { viewModel.navigateBack() },
                                            onOpenNetwork = { viewModel.openNetwork() }
                                        )
                                    }
                                    AppScreen.NETWORK_ACTIVITY -> {
                                        NetworkActivityScreen(onBack = { viewModel.navigateBack() })
                                    }
                                    AppScreen.ABOUT -> {
                                        AboutScreen(
                                            versionName = BuildConfig.VERSION_NAME,
                                            onOpenSource = { openSourceRepository() },
                                            onBack = { viewModel.navigateBack() }
                                        )
                                    }
                                    AppScreen.RAM_DETAIL -> {
                                        RamDetailScreen(
                                            memory = report?.memory,
                                            entries = processRam,
                                            isLoading = processRamLoading,
                                            onBack = { viewModel.navigateBack() },
                                            onRefresh = { viewModel.loadProcessRam() }
                                        )
                                    }
                                    AppScreen.STORAGE_DETAIL -> {
                                        StorageDetailScreen(
                                            storageOverview = report?.storage,
                                            entries = appStorage,
                                            isLoading = appStorageLoading,
                                            hasPermission = hasUsageStats,
                                            usageAccessRestricted = usageAccessRestricted,
                                            onBack = { viewModel.navigateBack() },
                                            onRefresh = {
                                                viewModel.refreshNow()
                                                viewModel.loadAppStorage()
                                            },
                                            onRequestPermission = { openUsageAccessSettings() },
                                            onOpenAppInfo = { openAppInfo(it) },
                                            onUninstallApp = { uninstallApp(it) }
                                        )
                                    }
                                    AppScreen.TOOLS -> {
                                        ToolsScreen(
                                            logLines = logLines,
                                            loadTesting = loadTesting,
                                            loadProgress = loadProgress,
                                            lastLoadResult = lastLoadResult,
                                            onBack = { viewModel.navigateBack() },
                                            onRefreshLog = { viewModel.refreshLog() },
                                            onClearLog = { viewModel.clearLog() },
                                            onShareLog = { shareLog() },
                                            onRunLoadTest = { durationSec, thermal ->
                                                viewModel.runLoadTest(durationSec, thermal)
                                            },
                                            onCancelLoadTest = { viewModel.cancelLoadTest() },
                                            onOpenBenchmarks = { viewModel.openBenchmarks() }
                                        )
                                    }
                                    AppScreen.THERMALS -> {
                                        ThermalsScreen(
                                            thermals = report?.thermals.orEmpty(),
                                            isLive = isLive,
                                            isRefreshing = isRefreshing,
                                            onBack = { viewModel.navigateBack() },
                                            onRefresh = { viewModel.refreshNow() },
                                            thermalState = report?.thermalState ?: ThermalState()
                                        )
                                    }
                                    AppScreen.HISTORY -> {
                                        HistoryScreen(
                                            samples = metricHistory,
                                            monitorEnabled = bgMonitor,
                                            historyEnabled = historyEnabled,
                                            onBack = { viewModel.navigateBack() },
                                            onRefresh = { viewModel.refreshHistory() },
                                            onClear = { viewModel.clearHistory() }
                                        )
                                    }
                                    AppScreen.NETWORK -> {
                                        NetworkScreen(
                                            network = report?.network,
                                            detail = networkDetail,
                                            isLoading = networkDetailLoading,
                                            probeEnabled = networkProbe,
                                            latency = latencyStats,
                                            latencyRunning = latencyRunning,
                                            hideAddresses = hideAddresses,
                                            onBack = { viewModel.navigateBack() },
                                            onRefresh = { viewModel.loadNetworkDetail() },
                                            onRunLatency = { viewModel.runLatencyTest() }
                                        )
                                    }
                                    AppScreen.CODECS -> {
                                        CodecsScreen(
                                            codecs = report?.mediaCodecs.orEmpty(),
                                            onBack = { viewModel.navigateBack() }
                                        )
                                    }
                                    AppScreen.CHECKUP -> {
                                        CheckupScreen(
                                            results = checkup,
                                            volumeKeysSeen = volumeKeysSeen,
                                            onResult = { test, status -> viewModel.setCheckupResult(test, status) },
                                            onCaptureVolumeKeys = { viewModel.setCaptureVolumeKeys(it) },
                                            onReset = { viewModel.resetCheckup() },
                                            onBack = { viewModel.navigateBack() }
                                        )
                                    }
                                    AppScreen.STABILITY -> {
                                        StabilityScreen(
                                            report = stability,
                                            isLoading = stabilityLoading,
                                            onBack = { viewModel.navigateBack() },
                                            onRefresh = { viewModel.loadStability() }
                                        )
                                    }
                                    AppScreen.HARDWARE -> {
                                        HardwareScreen(
                                            hardware = report?.hardware,
                                            onBack = { viewModel.navigateBack() }
                                        )
                                    }
                                    AppScreen.PRIVACY -> {
                                        PrivacyScreen(
                                            audit = privacyAudit,
                                            isLoading = privacyLoading,
                                            onBack = { viewModel.navigateBack() },
                                            onRefresh = { viewModel.loadPrivacyAudit() },
                                            onOpenAppInfo = { openAppInfo(it) }
                                        )
                                    }
                                    AppScreen.SENSOR_DETAIL -> {
                                        SensorDetailScreen(
                                            sensorKey = selectedSensor,
                                            entry = report?.sensors?.firstOrNull { it.key == selectedSensor },
                                            onBack = { viewModel.navigateBack() }
                                        )
                                    }
                                }
                            }
                        }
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

    private fun requestNotificationThenStartMonitor() {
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

    private fun openUsageAccessSettings() {
        try {
            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        } catch (_: Exception) {
            Toast.makeText(this, R.string.toast_no_usage_access_settings, Toast.LENGTH_SHORT).show()
        }
    }

    private fun openAppInfo(packageName: String) {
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

    private fun openSourceRepository() {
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

    private fun copyUrlToClipboard(url: String, @StringRes message: Int) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        if (clipboard == null) {
            Toast.makeText(this, R.string.toast_clipboard_unavailable, Toast.LENGTH_SHORT).show()
            return
        }
        clipboard.setPrimaryClip(ClipData.newPlainText(url, url))
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun uninstallApp(packageName: String) {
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

    // ------------------------------------------------------------------- sharing

    private fun shareText() {
        val report = currentReport() ?: return
        startChooser(
            text = ReportExporter.toShareText(report, redactExports(), viewModel.checkup.value),
            mimeType = MIME_TEXT,
            subject = getString(R.string.report_subject),
            title = getString(R.string.chooser_share_report)
        )
    }

    private fun shareJson() {
        val report = currentReport() ?: return
        startChooser(
            text = ReportExporter.toJson(report, redactExports(), viewModel.checkup.value),
            mimeType = MIME_JSON,
            subject = getString(R.string.report_subject_json),
            title = getString(R.string.chooser_share_json)
        )
    }

    private fun shareLog() {
        val lines = viewModel.logLines.value
        if (lines.isEmpty()) {
            Toast.makeText(this, R.string.toast_log_empty, Toast.LENGTH_SHORT).show()
            return
        }
        startChooser(
            text = lines.joinToString("\n"),
            mimeType = MIME_TEXT,
            subject = getString(R.string.log_subject),
            title = getString(R.string.chooser_share_log)
        )
    }

    private fun startChooser(text: String, mimeType: String, subject: String, title: String) {
        try {
            startActivity(
                Intent.createChooser(
                    Intent(Intent.ACTION_SEND).apply {
                        type = mimeType
                        putExtra(Intent.EXTRA_SUBJECT, subject)
                        putExtra(Intent.EXTRA_TEXT, text)
                    },
                    title
                )
            )
        } catch (_: Exception) {
            Toast.makeText(this, R.string.toast_no_share_app, Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * Shares the report as a real attachment. A full report is large enough that
     * some targets silently truncate or drop `EXTRA_TEXT`, so this route writes a
     * file and hands over a content URI instead.
     */
    /**
     * A report shared as a file stays in the cache so the receiving app can
     * read it. Drop it on the next fresh launch instead of keeping a copy of
     * the last report around until the user happens to share again.
     */
    private fun clearSharedReports() {
        runCatching { File(cacheDir, SHARE_DIR).listFiles()?.forEach { it.delete() } }
    }

    private fun shareAsFile() {
        val report = currentReport() ?: return
        val name = ReportExporter.suggestedFileName(report, "txt")
        val uri = try {
            val dir = File(cacheDir, SHARE_DIR).apply { mkdirs() }
            // One file per share keeps this from growing without bound.
            clearSharedReports()
            val file = File(dir, name)
            file.writeText(ReportExporter.toShareText(report, redactExports(), viewModel.checkup.value))
            FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        } catch (e: Exception) {
            Toast.makeText(
                this,
                getString(
                    R.string.toast_prepare_file_failed,
                    e.message ?: e.javaClass.simpleName
                ),
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        try {
            startActivity(
                Intent.createChooser(
                    Intent(Intent.ACTION_SEND).apply {
                        type = MIME_TEXT
                        putExtra(Intent.EXTRA_SUBJECT, getString(R.string.report_subject))
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    },
                    getString(R.string.chooser_share_file)
                )
            )
        } catch (_: Exception) {
            Toast.makeText(this, R.string.toast_no_share_app, Toast.LENGTH_SHORT).show()
        }
    }

    // ------------------------------------------------------------------- saving

    private fun saveText() {
        val report = currentReport() ?: return
        pendingExport = ReportExporter.toShareText(report, redactExports(), viewModel.checkup.value)
        launchSave(saveTextLauncher, ReportExporter.suggestedFileName(report, "txt"))
    }

    private fun saveJson() {
        val report = currentReport() ?: return
        pendingExport = ReportExporter.toJson(report, redactExports(), viewModel.checkup.value)
        launchSave(saveJsonLauncher, ReportExporter.suggestedFileName(report, "json"))
    }

    private fun launchSave(
        launcher: androidx.activity.result.ActivityResultLauncher<String>,
        fileName: String
    ) {
        try {
            launcher.launch(fileName)
        } catch (_: Exception) {
            pendingExport = null
            Toast.makeText(this, R.string.toast_no_file_picker, Toast.LENGTH_SHORT).show()
        }
    }

    private fun writePendingExport(uri: Uri?) {
        val content = pendingExport
        pendingExport = null
        if (uri == null || content == null) return
        try {
            contentResolver.openOutputStream(uri)?.use { stream ->
                stream.write(content.toByteArray())
            } ?: throw IllegalStateException(getString(R.string.error_open_selected_file))
            Toast.makeText(this, R.string.toast_report_saved, Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(
                this,
                getString(R.string.toast_save_failed, e.message ?: e.javaClass.simpleName),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun copyText() {
        val report = currentReport() ?: return
        val text = ReportExporter.toShareText(report, redactExports(), viewModel.checkup.value)
        // The application's service, so the delayed clear does not pin this activity.
        val clipboard = applicationContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        if (clipboard == null) {
            Toast.makeText(this, R.string.toast_clipboard_unavailable, Toast.LENGTH_SHORT).show()
            return
        }
        val clip = ClipData.newPlainText(CLIP_LABEL, text).apply {
            // Android 13+ hides sensitive clips from the copy preview and keyboard suggestions.
            description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        clipboard.setPrimaryClip(clip)
        scheduleClipboardClear(clipboard)
        // Android 13+ shows its own copy confirmation; a toast would duplicate it.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(this, R.string.toast_report_copied, Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * Clears the copied report after [CLIPBOARD_CLEAR_MS] if it is still on the
     * clipboard. Only our own clip is touched; anything copied since is left alone.
     *
     * Android 10+ hides the clipboard from apps that are not in front, so once
     * the user has switched away the label check reads null and we cannot tell
     * whether our report is still there. Clearing blind could wipe something
     * copied since, so in that case the clear is deferred to [onResume], where
     * the clipboard is readable again.
     */
    private fun scheduleClipboardClear(clipboard: ClipboardManager) {
        clipCopiedAt = SystemClock.elapsedRealtime()
        clipboardHandler.removeCallbacksAndMessages(null)
        clipboardHandler.postDelayed({ clearOwnClip(clipboard) }, CLIPBOARD_CLEAR_MS)
    }

    /** Returns true once the pending clear is settled (cleared, or our clip is gone). */
    private fun clearOwnClip(clipboard: ClipboardManager): Boolean {
        if (clipCopiedAt == 0L) return true
        return try {
            val description = clipboard.primaryClipDescription
            when {
                description == null && !clipboard.hasPrimaryClip() && hasWindowFocusSafe() -> {
                    clipCopiedAt = 0L
                    true
                }
                description == null -> false // unreadable from the background; retry on resume
                description.label == CLIP_LABEL -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        clipboard.clearPrimaryClip()
                    } else {
                        clipboard.setPrimaryClip(ClipData.newPlainText("", ""))
                    }
                    clipCopiedAt = 0L
                    true
                }
                else -> {
                    clipCopiedAt = 0L
                    true
                }
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun hasWindowFocusSafe(): Boolean = runCatching { hasWindowFocus() }.getOrDefault(false)

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // The clipboard only becomes readable once we hold window focus, so the
        // deferred clear runs here rather than in onResume.
        if (hasFocus && clipCopiedAt != 0L &&
            SystemClock.elapsedRealtime() - clipCopiedAt >= CLIPBOARD_CLEAR_MS
        ) {
            val clipboard = applicationContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            if (clipboard != null) clearOwnClip(clipboard)
        }
    }

    private companion object {
        /** Away longer than this and the app lock asks again. */
        const val LOCK_AFTER_MS = 30_000L
        /** Survive activity recreation within one process; reset when the process dies. */
        var unlockedInProcess = false
        var lastStopAt = 0L
        const val MIME_TEXT = "text/plain"
        const val MIME_JSON = "application/json"
        const val SHARE_DIR = "reports"
        const val CLIP_LABEL = "Phone diagnostic report"
        const val CLIPBOARD_CLEAR_MS = 60_000L
        val clipboardHandler = Handler(Looper.getMainLooper())

        /** elapsedRealtime of the last report copy still awaiting its clear; 0 when none. */
        @Volatile
        var clipCopiedAt = 0L
    }
}

private data class TabItem(
    val screen: AppScreen,
    @StringRes val label: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

@Composable
private fun MainBottomBar(
    current: AppScreen,
    onSelect: (AppScreen) -> Unit
) {
    val tabs = listOf(
        TabItem(
            AppScreen.DASHBOARD, R.string.tab_overview,
            Icons.Filled.Dashboard, Icons.Outlined.Dashboard
        ),
        TabItem(AppScreen.CPU, R.string.tab_cpu, Icons.Filled.Memory, Icons.Outlined.Memory),
        TabItem(
            AppScreen.BATTERY, R.string.tab_battery,
            Icons.Filled.BatteryFull, Icons.Outlined.BatteryFull
        ),
        TabItem(AppScreen.SENSORS, R.string.tab_sensors, Icons.Filled.Sensors, Icons.Outlined.Sensors),
        TabItem(AppScreen.MORE, R.string.tab_more, Icons.Filled.MoreHoriz, Icons.Outlined.MoreHoriz)
    )

    NavigationBar {
        tabs.forEach { tab ->
            val selected = current == tab.screen
            val label = stringResource(tab.label)
            NavigationBarItem(
                selected = selected,
                onClick = { onSelect(tab.screen) },
                icon = {
                    Icon(
                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                        contentDescription = label
                    )
                },
                label = { Text(label) }
            )
        }
    }
}
