package com.phonediagnostic.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phonediagnostic.BuildConfig
import com.phonediagnostic.R
import com.phonediagnostic.data.NetworkActivity
import com.phonediagnostic.data.NetworkActivityLog
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Every connection the app has opened since it started. Memory only. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NetworkActivityScreen(onBack: () -> Unit) {
    val entries by NetworkActivityLog.entries.collectAsStateWithLifecycle()
    val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.netlog_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    IconButton(onClick = { NetworkActivityLog.clear() }, enabled = entries.isNotEmpty()) {
                        Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.netlog_clear))
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Text(
                    text = stringResource(
                        if (BuildConfig.NETWORK_ENABLED) R.string.netlog_intro else R.string.offline_build_network
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (entries.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.netlog_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                }
            } else {
                val sent = entries.sumOf { it.bytesSent }
                val received = entries.sumOf { it.bytesReceived }
                item {
                    Text(
                        text = stringResource(R.string.netlog_totals, entries.size, mb(sent), mb(received)),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
                items(entries.asReversed()) { e -> EntryCard(e, timeFmt.format(Date(e.timestampMs))) }
            }
        }
    }
}

private fun mb(bytes: Long) = bytes / (1024.0 * 1024.0)

@Composable
private fun EntryCard(e: NetworkActivity, time: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = "$time  ·  " + stringResource(
                    when (e.purpose) {
                        NetworkActivity.Purpose.LATENCY -> R.string.netlog_purpose_latency
                        NetworkActivity.Purpose.SPEED_TEST -> R.string.netlog_purpose_speed
                        NetworkActivity.Purpose.UPDATE_CHECK -> R.string.netlog_purpose_update
                    }
                ) + (e.note?.let { " ($it)" } ?: ""),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(text = e.host, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
            Text(
                text = stringResource(
                    if (e.ok) R.string.netlog_bytes_ok else R.string.netlog_bytes_failed,
                    mb(e.bytesSent), mb(e.bytesReceived)
                ),
                style = MaterialTheme.typography.bodySmall,
                color = if (e.ok) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
            )
        }
    }
}
