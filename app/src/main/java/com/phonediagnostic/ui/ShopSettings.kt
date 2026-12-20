package com.phonediagnostic.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.phonediagnostic.R
import com.phonediagnostic.data.AppPreferences

/** Shop mode settings: on/off, name, contact line and logo for certificates. */
@Composable
fun ShopSettings(
    shopMode: Boolean,
    shopName: String,
    shopContact: String,
    hasLogo: Boolean,
    onShopModeChange: (Boolean) -> Unit,
    onShopNameChange: (String) -> Unit,
    onShopContactChange: (String) -> Unit,
    onPickLogo: () -> Unit,
    onClearLogo: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.shop_mode_title), style = MaterialTheme.typography.bodyLarge)
                Text(
                    stringResource(R.string.shop_mode_description),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = shopMode, onCheckedChange = onShopModeChange)
        }
        if (shopMode) {
            // Local text state so typing is not round-tripped through
            // preferences on every keystroke; saved as it changes.
            var name by remember { mutableStateOf(shopName) }
            var contact by remember { mutableStateOf(shopContact) }
            LaunchedEffect(name) { if (name != shopName) onShopNameChange(name) }
            LaunchedEffect(contact) { if (contact != shopContact) onShopContactChange(contact) }
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(AppPreferences.MAX_SHOP_TEXT) },
                label = { Text(stringResource(R.string.shop_name)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = contact,
                onValueChange = { contact = it.take(AppPreferences.MAX_SHOP_TEXT) },
                label = { Text(stringResource(R.string.shop_contact)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.shop_logo), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        stringResource(if (hasLogo) R.string.shop_logo_set else R.string.shop_logo_none),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (hasLogo) TextButton(onClick = onClearLogo) { Text(stringResource(R.string.shop_logo_remove)) }
                OutlinedButton(onClick = onPickLogo) {
                    Text(stringResource(if (hasLogo) R.string.shop_logo_change else R.string.shop_logo_pick))
                }
            }
        }
    }
}

/** Opt-in update check, with a "Check now" button and the last result. */
@Composable
fun UpdateCheckSetting(
    enabled: Boolean,
    status: DeviceViewModel.UpdateStatus,
    latestTag: String?,
    onEnabledChange: (Boolean) -> Unit,
    onCheckNow: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.update_check_title), style = MaterialTheme.typography.bodyLarge)
                Text(
                    stringResource(R.string.update_check_description),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = enabled, onCheckedChange = onEnabledChange)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(
                onClick = onCheckNow,
                enabled = status != DeviceViewModel.UpdateStatus.CHECKING
            ) { Text(stringResource(R.string.update_check_now)) }
            val note = when (status) {
                DeviceViewModel.UpdateStatus.CHECKING -> stringResource(R.string.update_checking)
                DeviceViewModel.UpdateStatus.UP_TO_DATE -> stringResource(R.string.update_up_to_date)
                DeviceViewModel.UpdateStatus.FAILED -> stringResource(R.string.update_failed)
                DeviceViewModel.UpdateStatus.AVAILABLE ->
                    stringResource(R.string.update_available, latestTag.orEmpty().removePrefix("v"))
                DeviceViewModel.UpdateStatus.IDLE -> null
            }
            if (note != null) {
                Text(
                    note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 12.dp)
                )
            }
        }
    }
}
