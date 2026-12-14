package com.kmail.thekami.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.PersistableBundle
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kmail.thekami.R
import com.kmail.thekami.data.diagnostics.AppDiagnostics
import com.kmail.thekami.data.diagnostics.DiagnosticEntry
import com.kmail.thekami.data.diagnostics.LogLevel
import com.kmail.thekami.ui.components.AppIcons
import java.io.File
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun AdvancedSettingsPage(developerMode: Boolean, onDeveloperMode: (Boolean) -> Unit, onLogs: () -> Unit) {
    ListItem(
        headlineContent = { Text(stringResource(R.string.settings_developer_mode)) },
        supportingContent = { Text(stringResource(R.string.developer_mode_hint)) },
        trailingContent = { Switch(checked = developerMode, onCheckedChange = null) },
        modifier = Modifier.toggleable(value = developerMode, role = Role.Switch, onValueChange = onDeveloperMode),
    )
    if (developerMode) {
        SettingsGroup(null, listOf(SettingsEntry(AppIcons.Info, stringResource(R.string.settings_logs), onClick = onLogs)))
    }
}

@Composable
internal fun DiagnosticLogsPage() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val revision by AppDiagnostics.changes.collectAsStateWithLifecycle()
    var records by remember { mutableStateOf<List<DiagnosticEntry>>(emptyList()) }
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val visible = remember(records, filter) { records.filter { filter == null || it.level.name == filter } }
    fun toast(text: Int) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    LaunchedEffect(revision) {
        val result = withContext(Dispatchers.IO) { runCatching { AppDiagnostics.read() } }
        result.onSuccess { records = it }.onFailure { toast(R.string.logs_action_failed) }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            FilterChip(selected = filter == null, onClick = { filter = null }, label = { Text(stringResource(R.string.logs_all)) })
            LogLevel.entries.forEach { level ->
                val label = when (level) {
                    LogLevel.INFO -> R.string.logs_info
                    LogLevel.WARN -> R.string.logs_warning
                    LogLevel.ERROR -> R.string.logs_error
                }
                FilterChip(
                    selected = filter == level.name,
                    onClick = { filter = level.name },
                    label = { Text(stringResource(label)) },
                )
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp)) {
            TextButton(enabled = !busy && visible.isNotEmpty(), onClick = {
                val text = buildString {
                    // Leave headroom for Android's clipboard Binder transaction. Share exports all filtered entries.
                    for (entry in visible) {
                        val line = entry.formatted()
                        if (length + line.length + 1 > 64 * 1024) break
                        appendLine(line)
                    }
                }
                val manager = context.getSystemService(ClipboardManager::class.java)
                runCatching {
                    val clip = ClipData.newPlainText(context.getString(R.string.settings_logs), text)
                    clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
                    checkNotNull(manager).setPrimaryClip(clip)
                }.onFailure { toast(R.string.logs_action_failed) }
            }) { Text(stringResource(R.string.logs_copy)) }
            TextButton(enabled = !busy && visible.isNotEmpty(), onClick = {
                busy = true
                scope.launch {
                    try {
                        val file = withContext(Dispatchers.IO) { runCatching { exportLogs(context, visible) } }
                        file.mapCatching { output ->
                            val uri = FileProvider.getUriForFile(context, "${context.packageName}.diagnostics", output)
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                clipData = ClipData.newRawUri(output.name, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(intent, context.getString(R.string.logs_share)))
                        }.onFailure { toast(R.string.logs_action_failed) }
                    } finally {
                        busy = false
                    }
                }
            }) { Text(stringResource(R.string.logs_share)) }
            TextButton(enabled = !busy, onClick = { confirmClear = true }) { Text(stringResource(R.string.logs_clear)) }
        }
        HorizontalDivider()
        if (visible.isEmpty()) {
            Text(stringResource(R.string.logs_empty), Modifier.padding(16.dp))
        } else {
            LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                items(visible) { entry ->
                    Text(entry.formatted(), Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        style = MaterialTheme.typography.bodySmall)
                    HorizontalDivider()
                }
            }
        }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.logs_clear_title)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    busy = true
                    scope.launch {
                        try {
                            val result = withContext(Dispatchers.IO) { runCatching { AppDiagnostics.clear(context) } }
                            result.onFailure { toast(R.string.logs_action_failed) }
                        } finally {
                            busy = false
                        }
                    }
                }) { Text(stringResource(R.string.logs_clear)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text(stringResource(android.R.string.cancel)) }
            },
        )
    }
}

private fun DiagnosticEntry.formatted() = "${Instant.ofEpochMilli(time)}  ${level.name}  $text"

private fun exportLogs(context: Context, entries: List<DiagnosticEntry>): File {
    val dir = File(context.cacheDir, "diagnostics-export")
    check(dir.isDirectory || dir.mkdirs())
    val file = File(dir, "kmail-diagnostics.txt")
    file.bufferedWriter().use { writer ->
        entries.forEach { writer.appendLine(it.formatted()) }
    }
    return file
}
