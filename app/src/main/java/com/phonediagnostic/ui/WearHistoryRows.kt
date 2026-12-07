package com.phonediagnostic.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.phonediagnostic.R
import com.phonediagnostic.data.StorageWearHistory
import com.phonediagnostic.ui.components.InfoRow
import java.text.DateFormat
import java.util.Date

/** Earlier flash-wear readings, oldest first, when the reading has changed over time. */
@Composable
fun WearHistoryRows() {
    val context = LocalContext.current
    val entries = remember { StorageWearHistory.load(context) }
    if (entries.size < 2) {
        entries.firstOrNull()?.let {
            InfoRow(
                stringResource(R.string.label_wear_tracked_since),
                DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(it.timestampMs))
            )
        }
        return
    }
    val fmt = DateFormat.getDateInstance(DateFormat.MEDIUM)
    entries.takeLast(4).forEach { e ->
        InfoRow(
            stringResource(R.string.label_wear_on, fmt.format(Date(e.timestampMs))),
            e.lifeUsed
        )
    }
}
