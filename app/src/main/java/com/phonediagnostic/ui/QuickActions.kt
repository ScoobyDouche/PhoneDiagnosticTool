package com.phonediagnostic.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FactCheck
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.phonediagnostic.R

/** Shortcuts on the Overview tab to the things people come to the app for. */
@Composable
fun QuickActions(
    onCheckup: () -> Unit,
    onSpeedTests: () -> Unit,
    onPrivacy: () -> Unit,
    onNetwork: () -> Unit
) {
    Row(
        modifier = Modifier
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Chip(Icons.AutoMirrored.Filled.FactCheck, stringResource(R.string.quick_checkup), onCheckup)
        Chip(Icons.Filled.Speed, stringResource(R.string.quick_speed), onSpeedTests)
        Chip(Icons.Filled.Shield, stringResource(R.string.quick_privacy), onPrivacy)
        Chip(Icons.Filled.Wifi, stringResource(R.string.quick_network), onNetwork)
    }
}

@Composable
private fun Chip(icon: ImageVector, label: String, onClick: () -> Unit) {
    AssistChip(
        onClick = onClick,
        label = { Text(label) },
        leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)) }
    )
}
