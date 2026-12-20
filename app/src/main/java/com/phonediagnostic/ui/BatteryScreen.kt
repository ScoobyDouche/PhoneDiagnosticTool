package com.phonediagnostic.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.phonediagnostic.R
import com.phonediagnostic.data.BatteryInfo
import com.phonediagnostic.data.ThermalZone
import com.phonediagnostic.ui.components.ElevatedTag
import com.phonediagnostic.ui.components.InfoCard
import com.phonediagnostic.ui.components.InfoRow
import com.phonediagnostic.ui.components.UsageBar
import java.util.Locale
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BatteryScreen(
    battery: BatteryInfo?,
    thermals: List<ThermalZone>,
    isLive: Boolean,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onOpenThermals: () -> Unit,
    onOpenHistory: () -> Unit,
    /** %/hour over the latest unplugged stretch of history, when there is enough of it. */
    drainRatePerHour: Float? = null
) {
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.battery_title))
                        Text(
                            text = if (isLive) {
                                stringResource(R.string.battery_live_status)
                            } else {
                                stringResource(R.string.state_paused)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isLive) Color(0xFF4CAF50) else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onRefresh, enabled = !isRefreshing) {
                        Icon(
                            Icons.Filled.Refresh,
                            contentDescription = stringResource(R.string.action_refresh)
                        )
                    }
                }
            )
        }
    ) { padding ->
        if (battery == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(stringResource(R.string.battery_collecting))
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            item {
                InfoCard(title = stringResource(R.string.battery_section_charge)) {
                    Column {
                        UsageBar(
                            label = stringResource(R.string.label_level),
                            percent = battery.level.coerceIn(0, 100),
                            detail = "${battery.level}%"
                        )
                        InfoRow(stringResource(R.string.label_status), battery.status)
                        InfoRow(stringResource(R.string.label_power_source), battery.powerSource)
                        battery.chargerMaxWatts?.let { watts ->
                            InfoRow(
                                stringResource(R.string.label_charger_rating),
                                String.format(Locale.US, "%.1f W", watts)
                            )
                        }
                        if (drainRatePerHour != null && !battery.isCharging) {
                            InfoRow(
                                stringResource(R.string.label_drain_rate),
                                String.format(Locale.US, "%.1f%%/h", drainRatePerHour)
                            )
                            if (battery.level > 0 && drainRatePerHour > 0f) {
                                val hours = battery.level / drainRatePerHour
                                InfoRow(
                                    stringResource(R.string.label_time_left),
                                    stringResource(
                                        R.string.battery_time_left_value,
                                        hours.toInt(),
                                        ((hours - hours.toInt()) * 60).toInt()
                                    )
                                )
                            }
                        }
                        battery.chargeTimeRemainingMs?.let { ms ->
                            val minutes = (ms / 60_000L).toInt()
                            InfoRow(
                                stringResource(R.string.label_time_to_full),
                                stringResource(R.string.battery_time_left_value, minutes / 60, minutes % 60)
                            )
                        }
                        battery.energyMwh?.let {
                            InfoRow(
                                stringResource(R.string.label_energy_left),
                                String.format(Locale.US, "%.1f Wh", it / 1000f)
                            )
                        }
                        InfoRow(
                            stringResource(R.string.label_battery_saver),
                            stringResource(if (battery.powerSaveMode) R.string.radio_on else R.string.radio_off)
                        )
                        InfoRow(stringResource(R.string.label_health), battery.health)
                        InfoRow(stringResource(R.string.label_technology), battery.technology)
                    }
                }
            }

            item {
                InfoCard(title = stringResource(R.string.battery_section_electrical)) {
                    Column {
                        InfoRow(
                            stringResource(R.string.label_temperature),
                            String.format(Locale.US, "%.1f °C", battery.temperature)
                        )
                        InfoRow(stringResource(R.string.label_voltage), "${battery.voltage} mV")
                        InfoRow(
                            stringResource(R.string.label_current_now),
                            battery.currentNowMa?.let { formatCurrentMa(it) }
                                ?: stringResource(R.string.unavailable)
                        )
                        InfoRow(
                            stringResource(R.string.label_current_avg),
                            battery.currentAvgMa?.let { formatCurrentMa(it) }
                                ?: stringResource(R.string.unavailable)
                        )
                        // Volts x amps, which is the number people actually want
                        // when asking whether a charger or cable is doing its job.
                        val watts = battery.powerWatts
                        if (watts != null) {
                            InfoRow(
                                stringResource(R.string.label_power_draw),
                                stringResource(
                                    if (watts >= 0f) R.string.battery_watts_charging
                                    else R.string.battery_watts_discharging,
                                    abs(watts)
                                )
                            )
                        }
                        if (battery.capacityMah != null) {
                            InfoRow(
                                stringResource(R.string.label_design_capacity),
                                "${battery.capacityMah} mAh"
                            )
                        }
                        if (battery.chargeCounterUah != null) {
                            val mah = battery.chargeCounterUah / 1000.0
                            InfoRow(
                                stringResource(R.string.label_charge_counter),
                                String.format(Locale.US, "%.0f mAh", mah)
                            )
                        }
                    }
                }
            }

            item {
                InfoCard(
                    title = stringResource(R.string.section_trends),
                    subtitle = stringResource(R.string.history_chevron),
                    onClick = onOpenHistory
                ) {
                    Text(
                        text = stringResource(R.string.battery_trends_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item {
                InfoCard(title = stringResource(R.string.battery_section_health)) {
                    Column {
                        val health = battery.capacityHealthPercent
                        val full = battery.fullChargeMah
                        val design = battery.designChargeMah
                        val cycles = battery.cycleCount

                        if (health != null) {
                            UsageBar(
                                label = stringResource(R.string.label_capacity_health),
                                percent = health,
                                detail = stringResource(R.string.battery_health_percent, health)
                            )
                            if (full != null && design != null) {
                                InfoRow(
                                    stringResource(R.string.label_full_charge),
                                    stringResource(R.string.battery_health_of, full, design)
                                )
                            }
                        }
                        // Measured over a real charge: works on phones whose gauge
                        // nodes are locked, so it often fills the gap above.
                        val measured = battery.measuredCapacity
                        val designRef = design ?: battery.capacityMah
                        if (measured != null) {
                            InfoRow(
                                stringResource(R.string.label_measured_capacity),
                                if (designRef != null && designRef > 0) stringResource(
                                    R.string.battery_measured_of_design,
                                    measured.fullMah,
                                    (measured.fullMah * 100 / designRef).coerceAtMost(100),
                                    designRef
                                ) else stringResource(R.string.battery_mah, measured.fullMah)
                            )
                            Text(
                                text = stringResource(R.string.battery_measured_note, measured.spanPercent),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            CapacityTrend(battery.capacityHistory, designRef)
                        } else if (battery.chargeCounterUah != null) {
                            Text(
                                text = stringResource(R.string.battery_measured_pending),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        // Cycles come from a different source than the wear
                        // percentage, so either can be present without the other.
                        if (cycles != null) {
                            InfoRow(
                                stringResource(R.string.label_cycle_count),
                                cycles.toString()
                            )
                        }

                        val note = when {
                            health != null -> R.string.battery_health_note
                            cycles != null -> R.string.battery_health_no_percent
                            else -> R.string.battery_health_unavailable
                        }
                        Text(
                            text = stringResource(note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (cycles != null) {
                            Text(
                                text = stringResource(R.string.battery_cycles_note),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        // Mark whichever figure was only readable via elevated access.
                        ElevatedTag(battery.healthSource ?: battery.cycleSource)
                    }
                }
            }

            item {
                InfoCard(
                    title = stringResource(R.string.battery_section_thermals),
                    subtitle = stringResource(R.string.thermals_all_zones),
                    onClick = onOpenThermals
                ) {
                    Column {
                        InfoRow(
                            stringResource(R.string.label_zones),
                            thermals.size.toString()
                        )
                        if (thermals.isEmpty()) {
                            Text(
                                text = stringResource(R.string.thermals_none),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            thermals.take(6).forEach { zone ->
                                val label = zone.type.ifBlank { zone.name }
                                InfoRow(
                                    label.take(28),
                                    String.format(Locale.US, "%.1f °C", zone.tempC)
                                )
                            }
                            if (thermals.size > 6) {
                                Text(
                                    text = stringResource(R.string.thermals_tap_all, thermals.size),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(top = 6.dp)
                                )
                            }
                        }
                    }
                }
            }

            item(key = "app_activity") { AppActivityCard() }
        }
    }
}


/** Formats a signed mA reading with direction for the electrical section. */
private fun formatCurrentMa(ma: Int): String {
    // Sign follows the Linux power-supply convention used by most devices:
    // positive while charging, negative while discharging.
    val direction = when {
        ma > 0 -> "charging"
        ma < 0 -> "discharging"
        else -> ""
    }
    return if (direction.isEmpty()) "$ma mA" else "$ma mA ($direction)"
}

/**
 * Measured capacity across charges: a sparkline and first → latest, so slow
 * wear over months is visible. Needs two charges with a measurement.
 */
@Composable
private fun CapacityTrend(history: List<com.phonediagnostic.data.MeasuredCapacity>, design: Int?) {
    if (history.size < 2) return
    val first = history.first()
    val last = history.last()
    val fmt = java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM)
    Column(modifier = Modifier.padding(top = 8.dp)) {
        Text(
            text = stringResource(R.string.battery_trend_title, history.size),
            style = MaterialTheme.typography.labelLarge
        )
        com.phonediagnostic.ui.components.Sparkline(
            values = history.map { it.fullMah.toFloat() },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(vertical = 4.dp),
            minValue = 0f,
            maxValue = (design ?: history.maxOf { it.fullMah }).toFloat() * 1.05f
        )
        Text(
            text = stringResource(
                R.string.battery_trend_range,
                first.fullMah, fmt.format(java.util.Date(first.measuredAtMs)),
                last.fullMah, fmt.format(java.util.Date(last.measuredAtMs))
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
