package com.phonediagnostic.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phonediagnostic.BuildConfig
import com.phonediagnostic.R
import com.phonediagnostic.data.HealthScore
import com.phonediagnostic.data.MetricHistory
import com.phonediagnostic.data.ThermalState

/**
 * The unlocked app: bottom bar, back handling and the screen router. Each
 * screen gets its state from [viewModel] and reaches the platform through [host].
 */
@Composable
fun AppContent(viewModel: DeviceViewModel, host: AppHost) {
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val secureScreens by viewModel.secureScreens.collectAsStateWithLifecycle()
    val latencyTarget by viewModel.latencyTarget.collectAsStateWithLifecycle()
    val redactReports by viewModel.redactReports.collectAsStateWithLifecycle()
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
    val certificate by viewModel.certificate.collectAsStateWithLifecycle()
    val certificateBusy by viewModel.certificateBusy.collectAsStateWithLifecycle()
    val verification by viewModel.verification.collectAsStateWithLifecycle()
    val shopMode by viewModel.shopMode.collectAsStateWithLifecycle()
    val shopName by viewModel.shopName.collectAsStateWithLifecycle()
    val shopContact by viewModel.shopContact.collectAsStateWithLifecycle()
    val shopHasLogo by viewModel.shopHasLogo.collectAsStateWithLifecycle()
    val shopEntries by viewModel.shopEntries.collectAsStateWithLifecycle()
    val updateCheck by viewModel.updateCheck.collectAsStateWithLifecycle()
    val updateStatus by viewModel.updateStatus.collectAsStateWithLifecycle()
    val availableUpdate by viewModel.availableUpdate.collectAsStateWithLifecycle()
    val drainPerHour by viewModel.drainPerHour.collectAsStateWithLifecycle()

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
                // Main tabs sit above the bottom bar, which handles the system
                // navigation bar itself. Detail screens have no bottom bar, so
                // without this their last buttons (the checkup's Skip, for one)
                // ended up underneath the system navigation bar.
                .then(if (screen.isMainTab()) Modifier else Modifier.navigationBarsPadding())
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
                                androidx.compose.foundation.layout.Column {
                                    availableUpdate?.let { tag ->
                                        UpdateBanner(
                                            tag = tag,
                                            onDownload = { host.openUrl(com.phonediagnostic.data.UpdateChecker.RELEASES_PAGE) },
                                            onDismiss = { viewModel.dismissUpdate() }
                                        )
                                    }
                                    QuickActions(
                                        onCheckup = { viewModel.openCheckup() },
                                        onSpeedTests = { viewModel.openBenchmarks() },
                                        onPrivacy = { viewModel.openPrivacy() },
                                        onNetwork = { viewModel.openNetwork() }
                                    )
                                }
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
                            onOpenCertificate = { viewModel.openCertificate() },
                            onOpenTools = { viewModel.openTools() },
                            onOpenBenchmarks = { viewModel.openBenchmarks() },
                            onOpenNetworkActivity = { viewModel.openNetworkActivity() },
                            onOpenSettings = { viewModel.openSettings() },
                            onOpenAbout = { viewModel.openAbout() },
                            onShareText = { host.shareText() },
                            onShareJson = { host.shareJson() },
                            onShareFile = { host.shareFile() },
                            onSaveText = { host.saveText() },
                            onSaveJson = { host.saveJson() },
                            onCopyText = { host.copyText() }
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
                                    host.requestNotificationThenStartMonitor()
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
                            onAddQuickTile = host.addQuickTileAction(),
                            onOpenNetworkActivity = { viewModel.openNetworkActivity() },
                            onLogRetentionChange = { viewModel.setLogRetention(it) },
                            onPermissionSnapshotChange = { viewModel.setPermissionSnapshot(it) },
                            onWipeAll = {
                                viewModel.wipeAllData()
                                host.toast(R.string.settings_wipe_done)
                            },
                            shop = ShopSettingsState(
                                shopMode = shopMode,
                                shopName = shopName,
                                shopContact = shopContact,
                                hasLogo = shopHasLogo,
                                onShopModeChange = { viewModel.setShopMode(it) },
                                onShopNameChange = { viewModel.setShopName(it) },
                                onShopContactChange = { viewModel.setShopContact(it) },
                                onPickLogo = { host.pickShopLogo() },
                                onClearLogo = { viewModel.clearShopLogo() }
                            ),
                            update = UpdateSettingsState(
                                enabled = updateCheck,
                                status = updateStatus,
                                latestTag = availableUpdate,
                                onEnabledChange = { viewModel.setUpdateCheck(it) },
                                onCheckNow = { viewModel.checkForUpdates(force = true) }
                            )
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
                            onOpenSource = { host.openSourceRepository() },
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
                            onRequestPermission = { host.openUsageAccessSettings() },
                            onOpenAppInfo = { host.openAppInfo(it) },
                            onUninstallApp = { host.uninstallApp(it) }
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
                            onShareLog = { host.shareLog() },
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
                            onBack = { viewModel.navigateBack() },
                            drainPerHour = drainPerHour,
                            onDrainMeasured = { viewModel.setDrainPerHour(it) }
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
                            onOpenAppInfo = { host.openAppInfo(it) }
                        )
                    }
                    AppScreen.CERTIFICATE -> {
                        CertificateScreen(
                            hasReport = report != null,
                            checkup = checkup,
                            bundle = certificate,
                            busy = certificateBusy,
                            verification = verification,
                            shopMode = shopMode,
                            shopEntries = shopEntries,
                            onCreate = { viewModel.createCertificate(it) },
                            onShare = { certificate?.let { host.shareCertificate(it) } },
                            onSavePdf = { certificate?.let { host.saveCertificatePdf(it) } },
                            onSaveFile = { certificate?.let { host.saveCertificateFile(it) } },
                            onOpenCheckup = { viewModel.openCheckup() },
                            onVerify = { host.pickCertificateToVerify() },
                            onClearVerification = { viewModel.clearVerification() },
                            onExportCsv = { host.exportShopCsv() },
                            onClearShopLog = { viewModel.clearShopLog() },
                            onBack = { viewModel.navigateBack() },
                            onAddVerifiedToShopLog = { ref ->
                                if (viewModel.addVerifiedToShopLog(ref)) host.toast(R.string.shop_verified_added)
                            },
                            onShareBranded = { host.shareBrandedCertificate() }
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
    }}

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
