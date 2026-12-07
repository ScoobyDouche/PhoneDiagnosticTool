package com.phonediagnostic.ui

import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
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
import com.phonediagnostic.data.AppActivity
import com.phonediagnostic.ui.components.InfoCard
import com.phonediagnostic.ui.components.UsageBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Screen time per app over the last day, the usual reason a battery drains
 * fast. Read only when the user taps; nothing is kept.
 */
@Composable
fun AppActivityCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var entries by remember { mutableStateOf<List<AppActivity.Entry>?>(null) }
    var loading by remember { mutableStateOf(false) }
    var noAccess by remember { mutableStateOf(false) }

    InfoCard(title = stringResource(R.string.activity_title)) {
        Column {
            Text(
                text = stringResource(R.string.activity_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            entries?.let { list ->
                Spacer(Modifier.height(8.dp))
                if (list.isEmpty()) {
                    Text(stringResource(R.string.activity_none), style = MaterialTheme.typography.bodySmall)
                } else {
                    val top = list.first().foregroundMs.coerceAtLeast(1)
                    list.forEach { e ->
                        UsageBar(
                            label = e.label,
                            percent = ((e.foregroundMs * 100) / top).toInt(),
                            detail = formatDuration(e.foregroundMs)
                        )
                    }
                }
            }
            if (noAccess) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.activity_needs_access),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
                Spacer(Modifier.height(6.dp))
                OutlinedButton(
                    onClick = {
                        runCatching { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(R.string.activity_open_access)) }
            }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = {
                    if (!hasUsageAccess(context)) {
                        noAccess = true
                    } else {
                        noAccess = false
                        loading = true
                        scope.launch {
                            entries = withContext(Dispatchers.IO) { AppActivity.top(context) }.orEmpty()
                            loading = false
                        }
                    }
                },
                enabled = !loading,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(if (loading) R.string.tools_storage_running else R.string.activity_show))
            }
        }
    }
}

private fun formatDuration(ms: Long): String {
    val minutes = ms / 60_000
    return if (minutes >= 60) "${minutes / 60} h ${minutes % 60} min" else "$minutes min"
}

private fun hasUsageAccess(context: Context): Boolean {
    val ops = context.getSystemService(AppOpsManager::class.java) ?: return false
    val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
    } else {
        @Suppress("DEPRECATION")
        ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
    }
    return mode == AppOpsManager.MODE_ALLOWED
}
