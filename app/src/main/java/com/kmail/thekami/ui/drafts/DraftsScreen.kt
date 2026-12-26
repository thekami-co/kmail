package com.kmail.thekami.ui.drafts

import com.kmail.thekami.ui.components.readablePane
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import com.kmail.thekami.ui.components.AppIcons
import android.text.format.DateUtils
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kmail.thekami.R
import com.kmail.thekami.ui.components.KmailSpinner
import com.kmail.thekami.ui.components.MailNotice
import com.kmail.thekami.data.drafts.DraftStore
import com.kmail.thekami.data.outbox.ScheduledSends
import com.kmail.thekami.domain.model.DraftSummary
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class DraftsViewModel @Inject constructor(
    private val store: DraftStore,
    private val scheduled: ScheduledSends,
) : ViewModel() {
    val drafts: StateFlow<List<DraftSummary>> = store.summaries
    val recovery = scheduled.recoverable.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy
    private val _failed = MutableStateFlow(false)
    val failed: StateFlow<Boolean> = _failed
    fun delete(id: String) = store.deleteDetached(id)

    fun retry(id: String) = recover { scheduled.retry(id) }
    fun discard(id: String) = recover { scheduled.discard(id) }
    fun export(id: String, uri: Uri) = recover { scheduled.export(id, uri) }

    private fun recover(action: suspend () -> Boolean) {
        if (_busy.value) return
        _busy.value = true
        _failed.value = false
        viewModelScope.launch {
            try {
                _failed.value = !action()
            } finally {
                _busy.value = false
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DraftsScreen(
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
    vm: DraftsViewModel = hiltViewModel(),
) {
    val drafts by vm.drafts.collectAsStateWithLifecycle()
    val recovery by vm.recovery.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val failed by vm.failed.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var retryId by rememberSaveable { mutableStateOf<String?>(null) }
    var discardId by rememberSaveable { mutableStateOf<String?>(null) }
    var draftDiscardId by rememberSaveable { mutableStateOf<String?>(null) }
    var exportId by rememberSaveable { mutableStateOf<String?>(null) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("message/rfc822")) { uri ->
        val id = exportId
        exportId = null
        if (uri != null && id != null) vm.export(id, uri)
    }
    val confirmId = retryId ?: discardId ?: draftDiscardId
    if (confirmId != null) {
        val retrying = retryId != null
        val deletingDraft = draftDiscardId != null
        val body = when {
            retrying -> R.string.outbox_retry_confirm
            deletingDraft -> R.string.drafts_delete_confirmation
            else -> R.string.outbox_discard_confirm
        }
        val dismiss = { retryId = null; discardId = null; draftDiscardId = null }
        AlertDialog(
            onDismissRequest = dismiss,
            title = { Text(stringResource(if (retrying) R.string.connecting_retry else R.string.drafts_delete)) },
            text = { Text(stringResource(body)) },
            confirmButton = {
                TextButton(onClick = {
                    dismiss()
                    when {
                        retrying -> vm.retry(confirmId)
                        deletingDraft -> vm.delete(confirmId)
                        else -> vm.discard(confirmId)
                    }
                }) { Text(stringResource(if (retrying) R.string.connecting_retry else R.string.drafts_delete)) }
            },
            dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.reader_link_cancel)) } },
        )
    }
    Scaffold(
        modifier = modifier.readablePane(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.drafts_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.settings_navigate_up))
                    }
                },
            )
        },
    ) { padding ->
        if (drafts.isEmpty() && recovery == null) {
            Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
                KmailSpinner()
            }
        } else if (drafts.isEmpty() && recovery.orEmpty().isEmpty() && !failed) {
            Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.drafts_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(Modifier.padding(padding).fillMaxSize()) {
                if (failed) {
                    item {
                        MailNotice(
                            stringResource(R.string.outbox_action_failed),
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
                if (!recovery.isNullOrEmpty()) {
                    item {
                        Text(stringResource(R.string.outbox_recovery_title), style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(16.dp))
                    }
                }
                items(recovery.orEmpty(), key = { "scheduled-${it.id}" }, contentType = { "scheduled" }) { mail ->
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Text(mail.recipients.joinToString(), style = MaterialTheme.typography.bodyLarge,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(mail.from, style = MaterialTheme.typography.bodyMedium)
                        Text(DateUtils.getRelativeTimeSpanString(context, mail.atMillis, true).toString(),
                            style = MaterialTheme.typography.labelSmall)
                        MailNotice(stringResource(if (mail.status == ScheduledSends.Status.UNCERTAIN) R.string.outbox_uncertain else R.string.outbox_failed),
                            Modifier.padding(top = 8.dp))
                        FlowRow {
                            TextButton(enabled = !busy, onClick = { retryId = mail.id }) { Text(stringResource(R.string.connecting_retry)) }
                            TextButton(enabled = !busy, onClick = {
                                exportId = mail.id
                                export.launch("scheduled-message.eml")
                            }) { Text(stringResource(R.string.outbox_export)) }
                            TextButton(enabled = !busy, onClick = { discardId = mail.id }) { Text(stringResource(R.string.drafts_delete)) }
                        }
                    }
                    HorizontalDivider()
                }
                if (!recovery.isNullOrEmpty() && drafts.isNotEmpty()) {
                    item(key = "draft-heading") {
                        Text(stringResource(R.string.drafts_title), style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(16.dp))
                    }
                }
                items(drafts, key = { it.id }, contentType = { "draft" }) { draft ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onOpen(draft.id) }.padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                draft.to.ifEmpty { stringResource(R.string.drafts_no_recipient) },
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                draft.subject.ifEmpty { stringResource(R.string.home_no_subject) },
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (draft.preview.isNotEmpty()) {
                                Text(
                                    draft.preview,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                DateUtils.getRelativeTimeSpanString(context, draft.updatedAtMillis, true).toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = { draftDiscardId = draft.id }) { Text(stringResource(R.string.drafts_delete)) }
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}
