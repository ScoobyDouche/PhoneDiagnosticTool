package com.phonediagnostic.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.material3.OutlinedButton
import com.phonediagnostic.R
import com.phonediagnostic.BuildConfig
import com.phonediagnostic.data.AppPreferences
import com.phonediagnostic.data.NetworkSpeedTester
import android.app.KeyguardManager
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import com.phonediagnostic.data.DiagnosticLog
import com.phonediagnostic.data.LatencyTarget
import com.phonediagnostic.data.ThemeMode
import com.phonediagnostic.data.elevated.AccessTier
import com.phonediagnostic.data.elevated.ElevatedStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    networkProbeEnabled: Boolean,
    backgroundMonitorEnabled: Boolean,
    themeMode: ThemeMode,
    latencyTarget: LatencyTarget,
    redactReports: Boolean,
    secureScreens: Boolean,
    historyEnabled: Boolean,
    hideAddresses: Boolean,
    elevatedStatus: ElevatedStatus,
    onNetworkProbeChange: (Boolean) -> Unit,
    onLatencyTargetChange: (LatencyTarget) -> Unit,
    onRedactReportsChange: (Boolean) -> Unit,
    onSecureScreensChange: (Boolean) -> Unit,
    onHistoryEnabledChange: (Boolean) -> Unit,
    onHideAddressesChange: (Boolean) -> Unit,
    onBackgroundMonitorChange: (Boolean) -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    onAccessTierChange: (AccessTier) -> Unit,
    onRequestShizuku: () -> Unit,
    onRefreshElevated: () -> Unit,
    onBack: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenTools: () -> Unit,
    onAddQuickTile: (() -> Unit)?,
    onOpenNetworkActivity: () -> Unit = {},
    onLogRetentionChange: (Int) -> Unit = {},
    onPermissionSnapshotChange: (Boolean) -> Unit = {},
    onWipeAll: () -> Unit = {},
    shop: ShopSettingsState? = null,
    update: UpdateSettingsState? = null
) {
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            SettingsSection(stringResource(R.string.settings_section_security)) {
                AppLockSetting()
                SettingSwitch(
                    title = stringResource(R.string.settings_secure_title),
                    description = stringResource(R.string.settings_secure_description),
                    checked = secureScreens,
                    onCheckedChange = onSecureScreensChange
                )
                SettingSwitch(
                    title = stringResource(R.string.settings_hide_addresses_title),
                    description = stringResource(R.string.settings_hide_addresses_description),
                    checked = hideAddresses,
                    onCheckedChange = onHideAddressesChange
                )
                SettingSwitch(
                    title = stringResource(R.string.settings_redact_title),
                    description = stringResource(R.string.settings_redact_description),
                    checked = redactReports,
                    onCheckedChange = onRedactReportsChange
                )
            }

            SettingsSection(stringResource(R.string.settings_network_heading)) {
                Text(
                    text = stringResource(
                        if (BuildConfig.NETWORK_ENABLED) R.string.settings_network_intro else R.string.offline_build_network
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (BuildConfig.NETWORK_ENABLED) {
                    SettingSwitch(
                        title = stringResource(R.string.settings_latency_title),
                        description = stringResource(R.string.settings_latency_description),
                        checked = networkProbeEnabled,
                        onCheckedChange = onNetworkProbeChange
                    )
                    if (networkProbeEnabled) {
                        Column {
                            Text(
                                text = stringResource(R.string.settings_latency_target),
                                style = MaterialTheme.typography.labelLarge
                            )
                            LatencyTarget.entries.forEach { target ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .selectable(
                                            selected = latencyTarget == target,
                                            onClick = { onLatencyTargetChange(target) },
                                            role = Role.RadioButton
                                        )
                                        .padding(vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    RadioButton(selected = latencyTarget == target, onClick = null)
                                    Text(
                                        text = stringResource(
                                            when (target) {
                                                LatencyTarget.CLOUDFLARE -> R.string.latency_target_cloudflare
                                                LatencyTarget.QUAD9 -> R.string.latency_target_quad9
                                                LatencyTarget.GOOGLE -> R.string.latency_target_google
                                                LatencyTarget.GATEWAY -> R.string.latency_target_gateway
                                            }
                                        ),
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.padding(start = 8.dp)
                                    )
                                }
                            }
                        }
                    }
                    SpeedTestSettings()
                }
                if (BuildConfig.NETWORK_ENABLED && update != null) {
                    UpdateCheckSetting(
                        enabled = update.enabled,
                        status = update.status,
                        latestTag = update.latestTag,
                        onEnabledChange = update.onEnabledChange,
                        onCheckNow = update.onCheckNow
                    )
                }
                LinkRow(stringResource(R.string.settings_netlog_link), onOpenNetworkActivity)
            }

            SettingsSection(stringResource(R.string.settings_section_data)) {
                SettingSwitch(
                    title = stringResource(R.string.settings_history_title),
                    description = stringResource(R.string.settings_history_description),
                    checked = historyEnabled,
                    onCheckedChange = onHistoryEnabledChange
                )
                DataSettings(
                    onLogRetentionChange = onLogRetentionChange,
                    onPermissionSnapshotChange = onPermissionSnapshotChange,
                    onWipeAll = onWipeAll
                )
            }

            if (shop != null) {
                SettingsSection(stringResource(R.string.settings_section_shop)) {
                    ShopSettings(
                        shopMode = shop.shopMode,
                        shopName = shop.shopName,
                        shopContact = shop.shopContact,
                        hasLogo = shop.hasLogo,
                        onShopModeChange = shop.onShopModeChange,
                        onShopNameChange = shop.onShopNameChange,
                        onShopContactChange = shop.onShopContactChange,
                        onPickLogo = shop.onPickLogo,
                        onClearLogo = shop.onClearLogo
                    )
                }
            }

            SettingsSection(stringResource(R.string.settings_section_background)) {
                SettingSwitch(
                    title = stringResource(R.string.settings_monitor_title),
                    description = stringResource(R.string.settings_monitor_description, DiagnosticLog.MAX_ENTRIES),
                    checked = backgroundMonitorEnabled,
                    onCheckedChange = onBackgroundMonitorChange
                )
                Column {
                    Text(
                        text = stringResource(R.string.settings_tile_title),
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Text(
                        text = stringResource(R.string.settings_tile_description),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Box(modifier = Modifier.height(8.dp))
                    // Android 13 can prompt to add the tile in one tap. Below that the
                    // user has to go and find it, so say where it is rather than
                    // offering a button that cannot work.
                    if (onAddQuickTile != null) {
                        OutlinedButton(onClick = onAddQuickTile) {
                            Text(stringResource(R.string.settings_tile_add))
                        }
                    } else {
                        Text(
                            text = stringResource(R.string.settings_tile_manual),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            SettingsSection(stringResource(R.string.settings_appearance_heading)) {
                Column {
                    ThemeMode.entries.forEach { mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectable(
                                    selected = themeMode == mode,
                                    onClick = { onThemeModeChange(mode) },
                                    role = Role.RadioButton
                                )
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = themeMode == mode, onClick = null)
                            Text(
                                text = stringResource(
                                    when (mode) {
                                        ThemeMode.SYSTEM -> R.string.theme_system
                                        ThemeMode.LIGHT -> R.string.theme_light
                                        ThemeMode.DARK -> R.string.theme_dark
                                    }
                                ),
                                modifier = Modifier.padding(start = 8.dp)
                            )
                        }
                    }
                }
            }

            SettingsSection(stringResource(R.string.settings_elevated_heading)) {
                Column {
                    ElevatedAccessSection(
                        status = elevatedStatus,
                        onAccessTierChange = onAccessTierChange,
                        onRequestShizuku = onRequestShizuku,
                        onRefreshElevated = onRefreshElevated
                    )
                }
            }

            SettingsSection(stringResource(R.string.settings_section_more)) {
                LinkRow(stringResource(R.string.settings_tools_link), onOpenTools)
                LinkRow(stringResource(R.string.settings_about_link), onOpenAbout)
            }
        }
    }
}

/** Shop mode values and callbacks, grouped so SettingsScreen's signature stays readable. */
data class ShopSettingsState(
    val shopMode: Boolean,
    val shopName: String,
    val shopContact: String,
    val hasLogo: Boolean,
    val onShopModeChange: (Boolean) -> Unit,
    val onShopNameChange: (String) -> Unit,
    val onShopContactChange: (String) -> Unit,
    val onPickLogo: () -> Unit,
    val onClearLogo: () -> Unit
)

data class UpdateSettingsState(
    val enabled: Boolean,
    val status: DeviceViewModel.UpdateStatus,
    val latestTag: String?,
    val onEnabledChange: (Boolean) -> Unit,
    val onCheckNow: () -> Unit
)

/** A titled card holding one group of settings. */
@Composable
private fun SettingsSection(title: String, content: @Composable () -> Unit) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)
        )
        androidx.compose.material3.Card(
            modifier = Modifier.fillMaxWidth(),
            colors = androidx.compose.material3.CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            )
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) { content() }
        }
    }
}

@Composable
private fun LinkRow(text: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f)
        )
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SettingSwitch(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun ElevatedAccessSection(
    status: ElevatedStatus,
    onAccessTierChange: (AccessTier) -> Unit,
    onRequestShizuku: () -> Unit,
    onRefreshElevated: () -> Unit
) {
    Box(modifier = Modifier.height(4.dp))
    Text(
        text = stringResource(R.string.settings_elevated_intro),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Box(modifier = Modifier.height(8.dp))

    AccessTier.entries.forEach { tier ->
        val selected = status.preferredTier == tier
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .selectable(
                    selected = selected,
                    onClick = { onAccessTierChange(tier) },
                    role = Role.RadioButton
                )
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RadioButton(selected = selected, onClick = { onAccessTierChange(tier) })
            Column(modifier = Modifier.padding(start = 8.dp)) {
                Text(
                    text = stringResource(
                        when (tier) {
                            AccessTier.NONE -> R.string.elevated_tier_off
                            AccessTier.SHIZUKU -> R.string.elevated_tier_shizuku
                            AccessTier.ROOT -> R.string.elevated_tier_root
                        }
                    ),
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    text = stringResource(
                        when (tier) {
                            AccessTier.NONE -> R.string.elevated_tier_off_desc
                            AccessTier.SHIZUKU -> R.string.elevated_tier_shizuku_desc
                            AccessTier.ROOT -> R.string.elevated_tier_root_desc
                        }
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    // Live status for the chosen tier, so the user knows why it is or is not working.
    when (status.preferredTier) {
        AccessTier.NONE -> Unit
        AccessTier.SHIZUKU -> {
            val active = status.activeTier == AccessTier.SHIZUKU
            val (msgRes, isError) = when {
                active -> R.string.elevated_active to false
                !status.shizukuInstalled -> R.string.elevated_shizuku_not_installed to true
                !status.shizukuRunning -> R.string.elevated_shizuku_not_running to true
                !status.shizukuPermission -> R.string.elevated_shizuku_needs_permission to false
                else -> R.string.elevated_shizuku_needs_permission to false
            }
            Box(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(msgRes),
                style = MaterialTheme.typography.bodySmall,
                color = if (isError) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (status.shizukuRunning && !status.shizukuPermission) {
                Box(modifier = Modifier.height(8.dp))
                Button(onClick = onRequestShizuku) {
                    Text(stringResource(R.string.elevated_shizuku_grant))
                }
            }
        }
        AccessTier.ROOT -> {
            val active = status.activeTier == AccessTier.ROOT
            Box(modifier = Modifier.height(4.dp))
            if (active) {
                Text(
                    text = stringResource(R.string.elevated_active),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else if (!status.rootAvailable) {
                Text(
                    text = stringResource(R.string.elevated_root_unavailable),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
            Box(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.elevated_root_warning),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
    }

    if (status.preferredTier != AccessTier.NONE) {
        Box(modifier = Modifier.height(8.dp))
        OutlinedButton(onClick = onRefreshElevated) {
            Text(stringResource(R.string.elevated_refresh))
        }
    }
}

/** Speed-test switch and optional self-hosted server. Reads and writes prefs directly. */
@Composable
private fun SpeedTestSettings() {
    val context = LocalContext.current
    val prefs = remember { AppPreferences(context) }
    var enabled by remember { mutableStateOf(prefs.speedTestEnabled) }
    var server by remember { mutableStateOf(prefs.speedTestServer) }
    val valid = NetworkSpeedTester.normaliseServer(server) != null

    SettingSwitch(
        title = stringResource(R.string.settings_speed_title),
        description = stringResource(R.string.settings_speed_description),
        checked = enabled,
        onCheckedChange = {
            enabled = it
            prefs.speedTestEnabled = it
        }
    )
    if (enabled) {
        Box(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = server,
            onValueChange = {
                server = it
                if (NetworkSpeedTester.normaliseServer(it) != null) prefs.speedTestServer = it
            },
            label = { Text(stringResource(R.string.settings_speed_server)) },
            placeholder = { Text(NetworkSpeedTester.DEFAULT_SERVER) },
            singleLine = true,
            isError = !valid,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            supportingText = {
                Text(
                    stringResource(
                        if (valid) R.string.settings_speed_server_hint else R.string.settings_speed_server_invalid
                    )
                )
            },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** App lock switch; refuses to turn on without a screen lock to check against. */
@Composable
private fun AppLockSetting() {
    val context = LocalContext.current
    val prefs = remember { AppPreferences(context) }
    var appLock by remember { mutableStateOf(prefs.appLock) }
    var lockError by remember { mutableStateOf(false) }
    Column {
        SettingSwitch(
            title = stringResource(R.string.settings_lock_title),
            description = stringResource(R.string.settings_lock_description),
            checked = appLock,
            onCheckedChange = { on ->
                val secure = context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true
                if (on && !secure) {
                    lockError = true
                } else {
                    lockError = false
                    appLock = on
                    prefs.appLock = on
                }
            }
        )
        if (lockError) {
            Text(
                text = stringResource(R.string.settings_lock_no_screen_lock),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}

@Composable
private fun DataSettings(
    onLogRetentionChange: (Int) -> Unit,
    onPermissionSnapshotChange: (Boolean) -> Unit,
    onWipeAll: () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { AppPreferences(context) }
    var retention by remember { mutableStateOf(prefs.logRetentionDays) }
    var snapshot by remember { mutableStateOf(prefs.permissionSnapshot) }
    var confirmWipe by remember { mutableStateOf(false) }

    SettingSwitch(
        title = stringResource(R.string.settings_snapshot_title),
        description = stringResource(R.string.settings_snapshot_description),
        checked = snapshot,
        onCheckedChange = {
            snapshot = it
            onPermissionSnapshotChange(it)
        }
    )

    Column {
        Text(text = stringResource(R.string.settings_retention_title), style = MaterialTheme.typography.bodyLarge)
        Text(
            text = stringResource(R.string.settings_retention_description),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(modifier = Modifier.fillMaxWidth()) {
            AppPreferences.LOG_RETENTION_CHOICES.forEach { days ->
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .selectable(
                            selected = retention == days,
                            onClick = {
                                retention = days
                                onLogRetentionChange(days)
                            },
                            role = Role.RadioButton
                        )
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = retention == days, onClick = null)
                    Text(
                        text = stringResource(R.string.settings_retention_days, days),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(start = 6.dp)
                    )
                }
            }
        }
    }

    OutlinedButton(onClick = { confirmWipe = true }, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.settings_wipe_button), color = MaterialTheme.colorScheme.error)
    }
    if (confirmWipe) {
        AlertDialog(
            onDismissRequest = { confirmWipe = false },
            title = { Text(stringResource(R.string.settings_wipe_title)) },
            text = { Text(stringResource(R.string.settings_wipe_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmWipe = false
                    onWipeAll()
                }) { Text(stringResource(R.string.settings_wipe_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmWipe = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }
}
