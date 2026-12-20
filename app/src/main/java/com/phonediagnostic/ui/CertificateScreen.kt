package com.phonediagnostic.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.phonediagnostic.R
import com.phonediagnostic.data.CheckupResults
import com.phonediagnostic.data.CheckupTest
import com.phonediagnostic.data.ShopLogEntry
import com.phonediagnostic.data.cert.VerificationCheck
import com.phonediagnostic.data.cert.VerificationResult
import com.phonediagnostic.data.cert.Verdict
import java.text.DateFormat
import java.util.Date

private val Good = Color(0xFF2E7D32)
private val Warn = Color(0xFFB26A00)
private val Bad = Color(0xFFC62828)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CertificateScreen(
    hasReport: Boolean,
    checkup: CheckupResults,
    bundle: CertificateBundle?,
    busy: Boolean,
    verification: VerificationResult?,
    shopMode: Boolean,
    shopEntries: List<ShopLogEntry>,
    onCreate: (label: String) -> Unit,
    onShare: () -> Unit,
    onSavePdf: () -> Unit,
    onSaveFile: () -> Unit,
    onOpenCheckup: () -> Unit,
    onVerify: () -> Unit,
    onClearVerification: () -> Unit,
    onExportCsv: () -> Unit,
    onClearShopLog: () -> Unit,
    onBack: () -> Unit,
    onAddVerifiedToShopLog: (reference: String) -> Unit = {},
    onShareBranded: () -> Unit = {}
) {
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.cert_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CreateCard(hasReport, checkup, busy, onCreate, onOpenCheckup)
            if (bundle != null) ResultCard(bundle, onShare, onSavePdf, onSaveFile)
            VerifyCard(verification, onVerify, onClearVerification) { result ->
                if (shopMode && result.verdict != Verdict.INVALID) {
                    ShopActions(
                        alreadyListed = shopEntries.any { it.code == result.code },
                        onAdd = onAddVerifiedToShopLog,
                        onBranded = onShareBranded
                    )
                }
            }
            if (shopMode) ShopLogCard(shopEntries, onExportCsv, onClearShopLog)
            Spacer(Modifier.size(8.dp))
        }
    }
}

@Composable
private fun SectionCard(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
    }
}

@Composable
private fun Muted(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun CreateCard(
    hasReport: Boolean,
    checkup: CheckupResults,
    busy: Boolean,
    onCreate: (String) -> Unit,
    onOpenCheckup: () -> Unit
) {
    var label by rememberSaveable { mutableStateOf("") }
    val total = CheckupTest.entries.size
    val done = checkup.run
    SectionCard {
        Text(stringResource(R.string.cert_intro), style = MaterialTheme.typography.bodyMedium)
        Text(
            stringResource(R.string.cert_checkup_progress, done, total),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
        )
        if (done < total) {
            Muted(stringResource(R.string.cert_checkup_hint))
            OutlinedButton(onClick = onOpenCheckup) { Text(stringResource(R.string.cert_open_checkup)) }
        }
        OutlinedTextField(
            value = label,
            onValueChange = { label = it.take(60) },
            label = { Text(stringResource(R.string.cert_label)) },
            supportingText = { Text(stringResource(R.string.cert_label_hint)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth()
        )
        when {
            !hasReport -> Muted(stringResource(R.string.cert_no_report))
            busy -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(12.dp))
                Muted(stringResource(R.string.cert_creating))
            }
            else -> Button(onClick = { onCreate(label) }) { Text(stringResource(R.string.cert_create)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ResultCard(bundle: CertificateBundle, onShare: () -> Unit, onSavePdf: () -> Unit, onSaveFile: () -> Unit) {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (bundle.certificate != null) Icons.Filled.Verified else Icons.Filled.Warning,
                contentDescription = null,
                tint = if (bundle.certificate != null) Good else Warn
            )
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.cert_made), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
        val cert = bundle.certificate
        if (cert != null) {
            Text(
                stringResource(R.string.cert_code, cert.code),
                style = MaterialTheme.typography.titleMedium,
                fontFamily = FontFamily.Monospace
            )
            bundle.selfCheck?.let { CheckList(it, compact = true) }
            Muted(stringResource(R.string.cert_send_both))
        } else {
            Text(
                stringResource(R.string.cert_unsigned, bundle.signingError ?: stringResource(R.string.cert_unknown)),
                color = Warn,
                style = MaterialTheme.typography.bodySmall
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onShare) {
                Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.cert_share))
            }
            OutlinedButton(onClick = onSavePdf) {
                Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.cert_save_pdf))
            }
            if (cert != null) {
                OutlinedButton(onClick = onSaveFile) { Text(stringResource(R.string.cert_save_file)) }
            }
        }
    }
}

@Composable
private fun VerifyCard(
    result: VerificationResult?,
    onVerify: () -> Unit,
    onClear: () -> Unit,
    extra: @Composable (VerificationResult) -> Unit = {}
) {
    SectionCard {
        Text(stringResource(R.string.cert_verify_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Muted(stringResource(R.string.cert_verify_intro))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onVerify) {
                Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.cert_verify_open))
            }
            if (result != null) TextButton(onClick = onClear) { Text(stringResource(R.string.cert_verify_clear)) }
        }
        if (result != null) {
            VerificationDetail(result)
            extra(result)
        }
    }
}

@Composable
private fun VerificationDetail(result: VerificationResult) {
    val (title, sub, color, icon) = when (result.verdict) {
        Verdict.TRUSTED -> Quad(R.string.cert_verdict_trusted, R.string.cert_verdict_trusted_sub, Good, Icons.Filled.Verified)
        Verdict.CAUTION -> Quad(R.string.cert_verdict_caution, R.string.cert_verdict_caution_sub, Warn, Icons.Filled.Warning)
        Verdict.INVALID -> Quad(R.string.cert_verdict_invalid, R.string.cert_verdict_invalid_sub, Bad, Icons.Filled.Error)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = color)
        Spacer(Modifier.width(8.dp))
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium, color = color, fontWeight = FontWeight.Bold)
    }
    Muted(stringResource(sub))
    val p = result.payload
    if (p != null && result.verdict != Verdict.INVALID) {
        result.code?.let {
            Text(stringResource(R.string.cert_code, it), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.titleSmall)
        }
        Text(
            stringResource(R.string.cert_summary_device, p.manufacturer, p.model, p.androidVersion),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold
        )
        Muted(stringResource(R.string.cert_summary_made, DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(p.createdAtMs))))
        Text(
            stringResource(
                R.string.cert_summary_score,
                p.healthScore,
                p.batteryHealthPercent?.let { "$it%" } ?: stringResource(R.string.cert_unknown),
                p.checkupPassed,
                p.checkupFailed
            ),
            style = MaterialTheme.typography.bodySmall
        )
        p.shopName?.let { Muted(stringResource(R.string.cert_summary_shop, it)) }
        p.label?.let { Muted(stringResource(R.string.cert_summary_label, it)) }
    }
    CheckList(result, compact = false)
    if (result.verdict != Verdict.INVALID) Muted(stringResource(R.string.cert_revocation_note))
}

private data class Quad(val title: Int, val sub: Int, val color: Color, val icon: androidx.compose.ui.graphics.vector.ImageVector)

@Composable
private fun CheckList(result: VerificationResult, compact: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        result.checks
            .filter { !compact || it.kind !in setOf(VerificationCheck.Kind.FORMAT, VerificationCheck.Kind.CHALLENGE) }
            .forEach { check ->
                val label = when (check.kind) {
                    VerificationCheck.Kind.FORMAT -> R.string.cert_check_format
                    VerificationCheck.Kind.SIGNATURE -> R.string.cert_check_signature
                    VerificationCheck.Kind.CHAIN -> R.string.cert_check_chain
                    VerificationCheck.Kind.GOOGLE_ROOT -> R.string.cert_check_root
                    VerificationCheck.Kind.CHALLENGE -> R.string.cert_check_challenge
                    VerificationCheck.Kind.HARDWARE_KEY -> R.string.cert_check_hardware
                    VerificationCheck.Kind.VERIFIED_BOOT -> R.string.cert_check_boot
                    VerificationCheck.Kind.BOOTLOADER_LOCKED -> R.string.cert_check_locked
                    VerificationCheck.Kind.GENUINE_APP ->
                        if (check.detail == "DEVELOPMENT") R.string.cert_check_app_dev else R.string.cert_check_app
                }
                val (icon, tint) = when (check.ok) {
                    true -> Icons.Filled.CheckCircle to Good
                    false -> Icons.Filled.Error to if (check.kind == VerificationCheck.Kind.GENUINE_APP && check.detail == "DEVELOPMENT") Warn else Bad
                    null -> Icons.AutoMirrored.Filled.HelpOutline to MaterialTheme.colorScheme.onSurfaceVariant
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(label) + if (check.ok == null) " — " + stringResource(R.string.cert_check_unknown) else "",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
    }
}

@Composable
private fun ShopLogCard(entries: List<ShopLogEntry>, onExport: () -> Unit, onClear: () -> Unit) {
    var confirm by rememberSaveable { mutableStateOf(false) }
    SectionCard {
        Text(
            stringResource(R.string.shop_log_title, entries.size),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        if (entries.isEmpty()) {
            Muted(stringResource(R.string.shop_log_empty))
        } else {
            val fmt = DateFormat.getDateInstance(DateFormat.SHORT)
            entries.takeLast(5).reversed().forEach { e ->
                Text(
                    stringResource(
                        R.string.shop_log_row,
                        e.label.ifBlank { "${e.manufacturer} ${e.model}" },
                        e.healthScore,
                        fmt.format(Date(e.createdAtMs))
                    ),
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onExport) {
                    Icon(Icons.Filled.TableChart, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.shop_log_export))
                }
                OutlinedButton(onClick = { confirm = true }) { Text(stringResource(R.string.shop_log_clear)) }
            }
        }
        Muted(stringResource(R.string.shop_log_privacy))
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            text = { Text(stringResource(R.string.shop_log_clear_confirm, entries.size)) },
            confirmButton = {
                TextButton(onClick = { confirm = false; onClear() }) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }
}

/**
 * Shop mode on the shop's phone: keep a customer's checked certificate in
 * this phone's list, and re-issue the PDF under the shop's own branding.
 */
@Composable
private fun ShopActions(alreadyListed: Boolean, onAdd: (String) -> Unit, onBranded: () -> Unit) {
    var reference by rememberSaveable { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.shop_verified_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        if (alreadyListed) {
            Muted(stringResource(R.string.shop_verified_listed))
        } else {
            OutlinedTextField(
                value = reference,
                onValueChange = { reference = it.take(60) },
                label = { Text(stringResource(R.string.shop_verified_reference)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Button(onClick = { onAdd(reference) }) { Text(stringResource(R.string.shop_verified_add)) }
        }
        OutlinedButton(onClick = onBranded) {
            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.shop_verified_branded))
        }
        Muted(stringResource(R.string.shop_verified_branded_note))
    }
}
