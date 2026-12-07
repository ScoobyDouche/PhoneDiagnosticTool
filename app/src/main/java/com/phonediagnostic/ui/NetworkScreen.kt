package com.phonediagnostic.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.phonediagnostic.R
import com.phonediagnostic.data.Ipv6Status
import com.phonediagnostic.data.LatencyStats
import com.phonediagnostic.data.NetworkDetail
import com.phonediagnostic.data.NetworkInfo
import com.phonediagnostic.data.NetworkSpeedProgress
import com.phonediagnostic.data.NetworkSpeedResult
import com.phonediagnostic.data.NetworkSpeedTester
import com.phonediagnostic.data.AppPreferences
import com.phonediagnostic.BuildConfig
import com.phonediagnostic.ui.components.Sparkline
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import com.phonediagnostic.ui.components.InfoCard
import com.phonediagnostic.ui.components.InfoRow

private const val MASK = "••••••"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NetworkScreen(
    network: NetworkInfo?,
    detail: NetworkDetail?,
    isLoading: Boolean,
    probeEnabled: Boolean,
    latency: LatencyStats?,
    latencyRunning: Boolean,
    hideAddresses: Boolean = false,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onRunLatency: () -> Unit
) {
    // With "Hide network addresses" on, identifying values stay masked until
    // the eye is tapped, and are masked again each time the screen is opened.
    var revealed by remember { mutableStateOf(false) }
    // Held here rather than in the list items, so scrolling a running test
    // off screen does not cancel it.
    val speedState = remember { SpeedTestState() }
    val speedScope = rememberCoroutineScope()
    val wifiState = remember { WifiSignalState() }
    WifiSampler(wifiState)
    val masked = hideAddresses && !revealed
    fun shown(value: String) = if (masked) MASK else value

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.network_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                actions = {
                    if (hideAddresses) {
                        IconButton(onClick = { revealed = !revealed }) {
                            Icon(
                                imageVector = if (revealed) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = stringResource(
                                    if (revealed) R.string.network_hide_cd else R.string.network_reveal_cd
                                )
                            )
                        }
                    }
                    IconButton(onClick = onRefresh, enabled = !isLoading) {
                        Icon(
                            Icons.Filled.Refresh,
                            contentDescription = stringResource(R.string.action_refresh)
                        )
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            item(key = "connection") {
                InfoCard(title = stringResource(R.string.network_section_connection)) {
                    Column {
                        InfoRow(
                            stringResource(R.string.label_state),
                            if (network?.isConnected == true) {
                                stringResource(R.string.connection_connected)
                            } else {
                                stringResource(R.string.connection_disconnected)
                            }
                        )
                        InfoRow(
                            stringResource(R.string.label_transport),
                            network?.networkType ?: stringResource(R.string.unknown)
                        )
                        InfoRow(
                            stringResource(R.string.label_validated),
                            if (network?.validated == true) {
                                stringResource(R.string.yes)
                            } else {
                                stringResource(R.string.no)
                            }
                        )
                        InfoRow(
                            stringResource(R.string.label_metered),
                            if (network?.metered == true) {
                                stringResource(R.string.yes)
                            } else {
                                stringResource(R.string.no)
                            }
                        )
                        if (network?.downstreamMbps != null || network?.upstreamMbps != null) {
                            InfoRow(
                                stringResource(R.string.label_link_bandwidth),
                                "${network.downstreamMbps ?: "?"} down / " +
                                    "${network.upstreamMbps ?: "?"} up Mbps"
                            )
                        }
                        detail?.interfaceName?.takeIf { it.isNotBlank() }?.let {
                            InfoRow(stringResource(R.string.label_interface), it)
                        }
                    }
                }
            }

            if (isLoading && detail == null) {
                item(key = "loading") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
            }

            detail?.wifi?.let { wifi ->
                item(key = "wifi") {
                    InfoCard(title = stringResource(R.string.network_section_wifi)) {
                        Column {
                            InfoRow(stringResource(R.string.label_network_name), shown(wifi.ssid))
                            InfoRow(stringResource(R.string.label_band), wifi.band)
                            if (wifi.standard.isNotBlank()) {
                                InfoRow(stringResource(R.string.label_wifi_standard), wifi.standard)
                            }
                            wifi.frequencyMhz?.let {
                                InfoRow(stringResource(R.string.label_frequency), "$it MHz")
                            }
                            wifi.linkSpeedMbps?.let {
                                InfoRow(stringResource(R.string.label_link_speed), "$it Mbps")
                            }
                            wifi.txLinkSpeedMbps?.let {
                                InfoRow(stringResource(R.string.label_tx_rate), "$it Mbps")
                            }
                            wifi.rxLinkSpeedMbps?.let {
                                InfoRow(stringResource(R.string.label_rx_rate), "$it Mbps")
                            }
                            wifi.rssiDbm?.let {
                                InfoRow(
                                    stringResource(R.string.label_signal),
                                    "$it dBm (${wifi.signalLevel}/4)"
                                )
                            }
                        }
                    }
                }
            }

            detail?.cellular?.let { cell ->
                item(key = "cellular") {
                    InfoCard(title = stringResource(R.string.network_section_cellular)) {
                        Column {
                            InfoRow(stringResource(R.string.label_carrier), shown(cell.carrier))
                            if (cell.simOperator.isNotBlank()) {
                                InfoRow(
                                    stringResource(R.string.label_sim_operator),
                                    shown(cell.simOperator)
                                )
                            }
                            if (cell.countryIso.isNotBlank()) {
                                InfoRow(
                                    stringResource(R.string.label_country),
                                    cell.countryIso
                                )
                            }
                            InfoRow(stringResource(R.string.label_radio), cell.phoneType)
                            if (cell.generation.isNotBlank()) {
                                InfoRow(stringResource(R.string.label_generation), cell.generation)
                            }
                            cell.signalDbm?.let { dbm ->
                                InfoRow(
                                    stringResource(R.string.label_signal),
                                    "$dbm dBm (${cell.signalLevel ?: 0}/4)"
                                )
                            }
                            InfoRow(
                                stringResource(R.string.label_roaming),
                                if (cell.roaming) {
                                    stringResource(R.string.yes)
                                } else {
                                    stringResource(R.string.no)
                                }
                            )
                        }
                    }
                }
            }

            item(key = "latency") {
                InfoCard(title = stringResource(R.string.network_section_latency)) {
                    Column {
                        if (!probeEnabled) {
                            Text(
                                text = stringResource(R.string.network_latency_off),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            InfoRow(
                                stringResource(R.string.label_target),
                                latency?.target ?: network?.latencyTarget ?: "—"
                            )
                            if (latency != null) {
                                InfoRow(
                                    stringResource(R.string.label_samples),
                                    "${latency.samplesMs.size} of ${latency.attempts}"
                                )
                                InfoRow(
                                    stringResource(R.string.label_min),
                                    latency.minMs?.let { "$it ms" } ?: "—"
                                )
                                InfoRow(
                                    stringResource(R.string.label_average),
                                    latency.avgMs?.let { "$it ms" } ?: "—"
                                )
                                InfoRow(
                                    stringResource(R.string.label_max),
                                    latency.maxMs?.let { "$it ms" } ?: "—"
                                )
                                InfoRow(
                                    stringResource(R.string.label_jitter),
                                    latency.jitterMs?.let { "$it ms" } ?: "—"
                                )
                                InfoRow(
                                    stringResource(R.string.label_loss),
                                    "${latency.lossPercent}%"
                                )
                                latency.lastError?.let {
                                    InfoRow(stringResource(R.string.label_error), it)
                                }
                                if (latency.samplesMs.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = latency.samplesMs.joinToString(" · ") { "$it" } + " ms",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = FontFamily.Monospace,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            } else {
                                InfoRow(
                                    stringResource(R.string.label_last_single_probe),
                                    network?.latencyMs?.let { "$it ms" } ?: "—"
                                )
                                Text(
                                    text = stringResource(R.string.network_latency_burst_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            Button(
                                onClick = onRunLatency,
                                enabled = !latencyRunning,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    if (latencyRunning) {
                                        stringResource(R.string.network_measuring)
                                    } else {
                                        stringResource(R.string.network_run_probes)
                                    }
                                )
                            }
                        }
                    }
                }
            }

            item(key = "speed") {
                InfoCard(title = stringResource(R.string.network_section_speed)) {
                    SpeedTestPanel(speedState, speedScope)
                }
            }

            item(key = "wifi_signal") {
                InfoCard(title = stringResource(R.string.network_section_wifi_signal)) {
                    WifiSignalPanel(wifiState)
                }
            }

            if (detail != null) {
                item(key = "dns") {
                    InfoCard(title = stringResource(R.string.network_section_dns)) {
                        Column {
                            if (detail.dnsServers.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.network_no_dns),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                detail.dnsServers.forEachIndexed { index, server ->
                                    InfoRow(
                                        stringResource(R.string.label_server_n, index + 1),
                                        shown(server)
                                    )
                                }
                            }
                            InfoRow(
                                stringResource(R.string.label_private_dns),
                                when {
                                    // Strict mode with a hostname that never validated
                                    // means DNS is failing on this network.
                                    detail.privateDnsServer != null && !detail.privateDnsActive ->
                                        stringResource(
                                            R.string.private_dns_failing,
                                            shown(detail.privateDnsServer)
                                        )
                                    detail.privateDnsServer != null ->
                                        stringResource(
                                            R.string.private_dns_on_named,
                                            shown(detail.privateDnsServer)
                                        )
                                    detail.privateDnsActive ->
                                        stringResource(R.string.private_dns_on_auto)
                                    else -> stringResource(R.string.private_dns_off)
                                }
                            )
                            if (detail.domains.isNotBlank()) {
                                InfoRow(
                                    stringResource(R.string.label_search_domains),
                                    shown(detail.domains)
                                )
                            }
                        }
                    }
                }

                item(key = "checks") {
                    InfoCard(title = stringResource(R.string.network_section_checks)) {
                        Column {
                            detail.validated?.let { ok ->
                                InfoRow(
                                    stringResource(R.string.label_internet_verified),
                                    stringResource(if (ok) R.string.check_yes else R.string.check_no)
                                )
                            }
                            InfoRow(
                                stringResource(R.string.label_captive_portal),
                                stringResource(
                                    if (detail.captivePortal) R.string.captive_sign_in else R.string.check_no
                                )
                            )
                            InfoRow(
                                stringResource(R.string.label_ipv6),
                                stringResource(
                                    when (detail.ipv6) {
                                        Ipv6Status.WORKING -> R.string.ipv6_working
                                        Ipv6Status.ADDRESS_ONLY -> R.string.ipv6_address_only
                                        Ipv6Status.NONE -> R.string.ipv6_none
                                    }
                                )
                            )
                        }
                    }
                }

                item(key = "capabilities") {
                    InfoCard(title = stringResource(R.string.network_section_capabilities)) {
                        Column {
                            if (detail.capabilities.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.none_reported),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                Text(
                                    text = detail.capabilities.joinToString(" · "),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }
                }

                item(key = "interfaces_header") {
                    Text(
                        text = stringResource(
                            R.string.network_interfaces_header,
                            detail.interfaces.size
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                    )
                }

                items(
                    count = detail.interfaces.size,
                    key = { index -> "nif-${detail.interfaces[index].name}-$index" }
                ) { index ->
                    val nif = detail.interfaces[index]
                    InfoCard(
                        title = nif.name.ifBlank {
                            stringResource(R.string.interface_fallback)
                        }
                    ) {
                        Column {
                            if (nif.displayName.isNotBlank() && nif.displayName != nif.name) {
                                InfoRow(
                                    stringResource(R.string.label_description),
                                    nif.displayName
                                )
                            }
                            InfoRow(
                                stringResource(R.string.label_state),
                                if (nif.isUp) {
                                    stringResource(R.string.state_up)
                                } else {
                                    stringResource(R.string.state_down)
                                }
                            )
                            if (nif.mtu > 0) {
                                InfoRow(
                                    stringResource(R.string.label_mtu),
                                    nif.mtu.toString()
                                )
                            }
                            nif.addresses.forEach { address ->
                                val parts = address.split("  ", limit = 2)
                                InfoRow(
                                    parts.getOrElse(0) {
                                        stringResource(R.string.label_address)
                                    },
                                    shown(parts.getOrElse(1) { address })
                                )
                            }
                        }
                    }
                }

                item(key = "privacy_note") {
                    Text(
                        text = stringResource(R.string.network_privacy_note),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
                    )
                }
            }
        }
    }
}

/**
 * Download / upload test. State lives here, not in the ViewModel: leaving the
 * screen cancels a run in progress, which is what you want for something that
 * spends mobile data.
 */
class SpeedTestState {
    var running by mutableStateOf(false)
    var progress by mutableStateOf<NetworkSpeedProgress?>(null)
    var result by mutableStateOf<NetworkSpeedResult?>(null)
    var error by mutableStateOf<String?>(null)
    var confirmMetered by mutableStateOf(false)
}

class WifiSignalState {
    var samples by mutableStateOf(listOf<Int>())
    var running by mutableStateOf(false)
}

/**
 * Samples Wi-Fi RSSI once a second while [state] is running. Lives at screen
 * level, not inside a list item, so scrolling the card away does not stop it.
 */
@Composable
private fun WifiSampler(state: WifiSignalState) {
    val context = LocalContext.current
    LaunchedEffect(state.running) {
        if (!state.running) return@LaunchedEffect
        val wifi = context.applicationContext.getSystemService(android.net.wifi.WifiManager::class.java)
        while (isActive) {
            @Suppress("DEPRECATION")
            val rssi = runCatching { wifi?.connectionInfo?.rssi }.getOrNull()
            // -127 / Integer.MIN_VALUE mean "not connected".
            if (rssi != null && rssi > -127 && rssi < 0) {
                state.samples = (state.samples + rssi).takeLast(WIFI_WINDOW)
            }
            delay(1000)
        }
    }
}

@Composable
private fun SpeedTestPanel(state: SpeedTestState, scope: kotlinx.coroutines.CoroutineScope) {
    val context = LocalContext.current
    val prefs = remember { AppPreferences(context) }
    val enabled = remember { prefs.speedTestEnabled }
    val server = remember { prefs.speedTestServer }
    var running by state::running
    var progress by state::progress
    var result by state::result
    var error by state::error
    var confirmMetered by state::confirmMetered

    val cm = context.getSystemService(android.net.ConnectivityManager::class.java)
    val metered = cm?.isActiveNetworkMetered ?: true
    val (downMb, upMb) = NetworkSpeedTester.budgetsMb(metered)
    val serverLabel = if (server.isBlank()) NetworkSpeedTester.SERVER
        else runCatching { java.net.URI(server).host }.getOrNull() ?: server

    fun start() {
        error = null
        result = null
        progress = null
        running = true
        scope.launch {
            try {
                result = NetworkSpeedTester.run(
                    metered,
                    server.ifBlank { NetworkSpeedTester.DEFAULT_SERVER }
                ) { progress = it }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                error = context.getString(
                    R.string.network_speed_failed, e.message ?: e.javaClass.simpleName
                )
            } finally {
                running = false
                progress = null
            }
        }
    }

    Column {
        if (!BuildConfig.NETWORK_ENABLED) {
            HintLine(stringResource(R.string.offline_build_network))
            return@Column
        }
        if (!enabled) {
            HintLine(stringResource(R.string.network_speed_off))
            return@Column
        }
        HintLine(
            stringResource(
                if (metered) R.string.network_speed_body_metered else R.string.network_speed_body,
                serverLabel, downMb + upMb
            )
        )
        progress?.let { p ->
            Spacer(modifier = Modifier.height(8.dp))
            if (p.phase == NetworkSpeedProgress.Phase.LATENCY) {
                InfoRow(stringResource(R.string.network_speed_idle_latency), stringResource(R.string.network_measuring))
            } else {
                InfoRow(
                    stringResource(
                        if (p.phase == NetworkSpeedProgress.Phase.DOWNLOAD) R.string.network_speed_download
                        else R.string.network_speed_upload
                    ),
                    stringResource(R.string.network_speed_mbps, p.currentMbps)
                )
            }
        }
        result?.let { r ->
            Spacer(modifier = Modifier.height(8.dp))
            InfoRow(
                stringResource(R.string.network_speed_download),
                r.downloadMbps?.let { stringResource(R.string.network_speed_mbps, it) } ?: "—"
            )
            InfoRow(
                stringResource(R.string.network_speed_upload),
                r.uploadMbps?.let { stringResource(R.string.network_speed_mbps, it) } ?: "—"
            )
            InfoRow(
                stringResource(R.string.network_speed_idle_latency),
                r.idleLatencyMs?.let { "$it ms" } ?: "—"
            )
            InfoRow(
                stringResource(R.string.network_speed_loaded_latency),
                r.loadedLatencyMs?.let { "$it ms" } ?: "—"
            )
            InfoRow(
                stringResource(R.string.network_speed_bufferbloat),
                r.bufferbloatMs?.let { stringResource(R.string.network_speed_bufferbloat_value, it, r.bufferbloatGrade.toString()) } ?: "—"
            )
            InfoRow(
                stringResource(R.string.network_speed_data_used),
                stringResource(R.string.network_speed_mb, r.dataUsedMb)
            )
            Spacer(modifier = Modifier.height(4.dp))
            HintLine(stringResource(R.string.network_speed_bufferbloat_hint))
        }
        error?.let {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        if (confirmMetered && !running) {
            Text(
                text = stringResource(R.string.network_speed_confirm_metered, downMb + upMb),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
            Spacer(modifier = Modifier.height(6.dp))
        }
        Button(
            onClick = {
                if (metered && !confirmMetered) {
                    confirmMetered = true
                } else {
                    confirmMetered = false
                    start()
                }
            },
            enabled = !running,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                stringResource(
                    when {
                        running -> R.string.network_measuring
                        confirmMetered -> R.string.network_speed_run_anyway
                        else -> R.string.network_speed_run
                    }
                )
            )
        }
    }
}

/**
 * Live Wi-Fi signal strength while the card is on screen, once a second, for
 * walking around to find weak spots. Nothing is stored. Reading RSSI needs no
 * location permission; the network name and BSSID are not read.
 */
@Composable
private fun WifiSignalPanel(state: WifiSignalState) {
    val samples = state.samples
    var running by state::running

    Column {
        HintLine(stringResource(R.string.network_wifi_signal_hint))
        if (samples.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            val now = samples.last()
            InfoRow(stringResource(R.string.network_wifi_signal_now), stringResource(R.string.network_wifi_dbm, now, stringResource(wifiQuality(now))))
            InfoRow(stringResource(R.string.label_min), stringResource(R.string.network_wifi_dbm_plain, samples.min()))
            InfoRow(stringResource(R.string.label_max), stringResource(R.string.network_wifi_dbm_plain, samples.max()))
            Spacer(modifier = Modifier.height(6.dp))
            Sparkline(
                values = samples.map { it.toFloat() },
                minValue = -95f,
                maxValue = -30f,
                modifier = Modifier.fillMaxWidth().height(64.dp)
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Button(onClick = { running = !running }, modifier = Modifier.fillMaxWidth()) {
            Text(
                stringResource(
                    if (running) R.string.network_wifi_signal_stop else R.string.network_wifi_signal_start
                )
            )
        }
    }
}

private const val WIFI_WINDOW = 120

private fun wifiQuality(rssi: Int): Int = when {
    rssi >= -55 -> R.string.wifi_quality_excellent
    rssi >= -67 -> R.string.wifi_quality_good
    rssi >= -75 -> R.string.wifi_quality_fair
    rssi >= -85 -> R.string.wifi_quality_weak
    else -> R.string.wifi_quality_very_weak
}

@Composable
private fun HintLine(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}
