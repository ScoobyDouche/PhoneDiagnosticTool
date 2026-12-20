package com.phonediagnostic.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.phonediagnostic.R
import com.phonediagnostic.data.ChargingTester
import com.phonediagnostic.data.CpuBenchmark
import com.phonediagnostic.data.RamSpeedTester
import com.phonediagnostic.data.StorageSpeedResult
import com.phonediagnostic.data.StorageSpeedTester
import com.phonediagnostic.ui.components.InfoCard
import com.phonediagnostic.ui.components.InfoRow
import com.phonediagnostic.ui.components.Sparkline
import kotlinx.coroutines.launch

/**
 * On-device speed tests. Each card runs on its own; only one at a time, since
 * running two together would make both figures wrong. Results stay on screen
 * and are not saved. The internet speed test lives on the Network screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BenchmarksScreen(
    loadTesting: Boolean,
    onBack: () -> Unit,
    onOpenNetwork: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf<String?>(null) }

    var cpu by remember { mutableStateOf<CpuBenchmark.Result?>(null) }
    var ram by remember { mutableStateOf<RamSpeedTester.Result?>(null) }
    var storage by remember { mutableStateOf<StorageSpeedResult?>(null) }
    var storageError by remember { mutableStateOf<String?>(null) }
    var chargeSamples by remember { mutableStateOf(listOf<ChargingTester.Sample>()) }
    var chargeSecond by remember { mutableStateOf(0) }
    var charge by remember { mutableStateOf<ChargingTester.Result?>(null) }
    var chargeError by remember { mutableStateOf<String?>(null) }

    var gpuFps by remember { mutableStateOf(listOf<Float>()) }
    var gpu by remember { mutableStateOf<com.phonediagnostic.data.GpuStressTester.Result?>(null) }
    var gpuError by remember { mutableStateOf<String?>(null) }

    val idle = busy == null && !loadTesting

    fun runTest(name: String, block: suspend () -> Unit) {
        busy = name
        scope.launch {
            try {
                block()
            } finally {
                busy = null
            }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.bench_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Hint(stringResource(R.string.bench_intro))
            }

            item(key = "cpu") {
                InfoCard(title = stringResource(R.string.bench_cpu_title)) {
                    Column {
                        Hint(stringResource(R.string.bench_cpu_body))
                        cpu?.let { r ->
                            Spacer(Modifier.height(8.dp))
                            InfoRow(stringResource(R.string.bench_cpu_single), r.singleCore.toString())
                            InfoRow(stringResource(R.string.bench_cpu_multi), stringResource(R.string.bench_cpu_multi_value, r.multiCore, r.threads))
                            InfoRow(stringResource(R.string.bench_cpu_scaling), stringResource(R.string.bench_cpu_scaling_value, r.scaling))
                        }
                        Spacer(Modifier.height(12.dp))
                        RunButton(busy == "cpu", idle) {
                            runTest("cpu") { cpu = CpuBenchmark.run() }
                        }
                    }
                }
            }

            item(key = "ram") {
                InfoCard(title = stringResource(R.string.tools_ram_title)) {
                    Column {
                        Hint(stringResource(R.string.tools_ram_body))
                        ram?.let { r ->
                            Spacer(Modifier.height(8.dp))
                            InfoRow(stringResource(R.string.tools_ram_copy), stringResource(R.string.tools_ram_gbps, r.copyGBps))
                        }
                        Spacer(Modifier.height(12.dp))
                        RunButton(busy == "ram", idle) {
                            runTest("ram") {
                                ram = try { RamSpeedTester.run() } catch (_: OutOfMemoryError) { null }
                            }
                        }
                    }
                }
            }

            item(key = "storage") {
                InfoCard(title = stringResource(R.string.tools_storage_title)) {
                    Column {
                        Hint(stringResource(R.string.tools_storage_body, StorageSpeedTester.SAMPLE_MB))
                        storage?.let { r ->
                            Spacer(Modifier.height(8.dp))
                            InfoRow(stringResource(R.string.tools_storage_write), stringResource(R.string.tools_storage_mbps, r.writeMbPerSec))
                            InfoRow(stringResource(R.string.tools_storage_read), stringResource(R.string.tools_storage_mbps, r.readMbPerSec))
                            r.randomWriteIops?.let {
                                InfoRow(stringResource(R.string.tools_storage_random_write), stringResource(R.string.tools_storage_iops, it))
                            }
                        }
                        storageError?.let { ErrorText(it) }
                        Spacer(Modifier.height(12.dp))
                        RunButton(busy == "storage", idle) {
                            storageError = null
                            runTest("storage") {
                                try {
                                    storage = StorageSpeedTester.run(context)
                                } catch (e: StorageSpeedTester.InsufficientSpace) {
                                    storageError = context.getString(R.string.tools_storage_no_space, e.freeMb)
                                } catch (e: kotlinx.coroutines.CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    storageError = context.getString(
                                        R.string.tools_storage_failed, e.message ?: e.javaClass.simpleName
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item(key = "charging") {
                InfoCard(title = stringResource(R.string.bench_charge_title)) {
                    Column {
                        Hint(stringResource(R.string.bench_charge_body, ChargingTester.DURATION_SEC))
                        if (busy == "charging") {
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = { chargeSecond / ChargingTester.DURATION_SEC.toFloat() },
                                modifier = Modifier.fillMaxWidth()
                            )
                            chargeSamples.lastOrNull()?.let {
                                Spacer(Modifier.height(6.dp))
                                InfoRow(stringResource(R.string.bench_charge_now), stringResource(R.string.bench_watts, it.watts))
                            }
                        }
                        if (chargeSamples.size >= 2) {
                            Spacer(Modifier.height(6.dp))
                            Sparkline(
                                values = chargeSamples.map { it.watts.toFloat() },
                                minValue = 0f,
                                modifier = Modifier.fillMaxWidth().height(56.dp)
                            )
                        }
                        charge?.let { r ->
                            Spacer(Modifier.height(8.dp))
                            InfoRow(stringResource(R.string.label_average), stringResource(R.string.bench_watts, r.avgWatts))
                            InfoRow(stringResource(R.string.label_min), stringResource(R.string.bench_watts, r.minWatts))
                            InfoRow(stringResource(R.string.label_max), stringResource(R.string.bench_watts, r.maxWatts))
                            Spacer(Modifier.height(4.dp))
                            Hint(
                                stringResource(
                                    when {
                                        r.stoppedCharging -> R.string.bench_charge_unplugged
                                        r.variation > 0.5 -> R.string.bench_charge_unstable
                                        r.avgWatts < 5 -> R.string.bench_charge_slow
                                        else -> R.string.bench_charge_ok
                                    }
                                )
                            )
                        }
                        chargeError?.let { ErrorText(it) }
                        Spacer(Modifier.height(12.dp))
                        RunButton(busy == "charging", idle) {
                            chargeError = null
                            charge = null
                            chargeSamples = emptyList()
                            chargeSecond = 0
                            if (!ChargingTester.isCharging(context)) {
                                chargeError = context.getString(R.string.bench_charge_plug_in)
                            } else {
                                runTest("charging") {
                                    charge = ChargingTester.run(context) { sample, second ->
                                        chargeSamples = chargeSamples + sample
                                        chargeSecond = second
                                    }
                                    if (charge == null) chargeError = context.getString(R.string.bench_charge_no_data)
                                }
                            }
                        }
                    }
                }
            }

            item(key = "gpu") {
                InfoCard(title = stringResource(R.string.bench_gpu_title)) {
                    Column {
                        Hint(stringResource(R.string.bench_gpu_body))
                        if (gpuFps.size >= 2) {
                            Spacer(Modifier.height(6.dp))
                            Sparkline(values = gpuFps, minValue = 0f, modifier = Modifier.fillMaxWidth().height(56.dp))
                        }
                        if (busy == "gpu") {
                            gpuFps.lastOrNull()?.let {
                                InfoRow(stringResource(R.string.bench_gpu_now), stringResource(R.string.bench_gpu_fps, it))
                            }
                        }
                        gpu?.let { r ->
                            Spacer(Modifier.height(8.dp))
                            InfoRow(stringResource(R.string.bench_gpu_peak), stringResource(R.string.bench_gpu_fps, r.peakFps))
                            InfoRow(stringResource(R.string.bench_gpu_end), stringResource(R.string.bench_gpu_fps, r.endFps))
                            InfoRow(stringResource(R.string.bench_gpu_sustained), "${r.sustainedPercent}%")
                            if (r.startTempC != null && r.endTempC != null) {
                                InfoRow(stringResource(R.string.bench_gpu_temp), String.format(java.util.Locale.getDefault(), "%.1f → %.1f °C", r.startTempC, r.endTempC))
                            }
                            Hint(stringResource(if (r.sustainedPercent >= 70) R.string.bench_gpu_ok else R.string.bench_gpu_throttled))
                        }
                        gpuError?.let { ErrorText(it) }
                        Spacer(Modifier.height(12.dp))
                        RunButton(busy == "gpu", idle) {
                            gpuError = null; gpu = null; gpuFps = emptyList()
                            runTest("gpu") {
                                try {
                                    gpu = com.phonediagnostic.data.GpuStressTester.run(
                                        durationSec = 60,
                                        batteryTempC = {
                                            context.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
                                                ?.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
                                                ?.takeIf { it != Int.MIN_VALUE }?.div(10f)
                                        },
                                        onSecond = { _, fps -> gpuFps = gpuFps + fps }
                                    )
                                } catch (e: kotlinx.coroutines.CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    gpuError = e.message ?: e.javaClass.simpleName
                                }
                            }
                        }
                    }
                }
            }

            item(key = "internet") {
                OutlinedButton(onClick = onOpenNetwork, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.bench_open_internet))
                }
            }
        }
    }
}

@Composable
private fun RunButton(running: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(if (running) R.string.tools_storage_running else R.string.bench_run))
    }
}

@Composable
private fun Hint(text: String) {
    Text(text = text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun ErrorText(text: String) {
    Spacer(Modifier.height(8.dp))
    Text(text = text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
}
