package com.kmail.thekami.ui.compose

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import com.kmail.thekami.ui.components.AppIcons
import android.Manifest
import android.content.pm.PackageManager
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import com.kmail.thekami.ui.theme.rememberReducedMotion
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import com.kmail.thekami.ui.components.KmailSpinner
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import com.kmail.thekami.ui.components.MailNotice
import com.kmail.thekami.ui.components.readablePane
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kmail.thekami.R
import com.kmail.thekami.data.contacts.Suggestion
import com.kmail.thekami.ui.settings.RichOps
import com.kmail.thekami.ui.setup.messageRes

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ComposeScreen(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    vm: ComposeViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showDiscard by remember { mutableStateOf(false) }
    var fromMenu by remember { mutableStateOf(false) }
    var moreMenu by remember { mutableStateOf(false) }
    var showSchedule by rememberSaveable { mutableStateOf(false) }
    var confirmRetry by rememberSaveable { mutableStateOf(false) }
    var retryScheduledAt by rememberSaveable { mutableStateOf<Long?>(null) }
    var subjectFocused by remember { mutableStateOf(false) }
    var body by remember { mutableStateOf(TextFieldValue()) }
    val sentMessage = stringResource(R.string.compose_sent)
    val contactsPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.refreshSuggestions() }
    val focusField = { kind: RecipientKind ->
        vm.onFocusField(kind)
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED && vm.takeContactsPrompt()) {
            contactsPermission.launch(Manifest.permission.READ_CONTACTS)
        }
    }
    // The page eases in once the draft is ready.
    val reduced = rememberReducedMotion()
    val appear by animateFloatAsState(
        targetValue = if (state.loading) 0f else 1f,
        animationSpec = tween(if (reduced) 0 else 200),
        label = "compose-appear",
    )

    // Put the cursor at the top of the prefilled body, above the quote.
    LaunchedEffect(state.loading) {
        if (!state.loading) body = TextFieldValue(state.body, TextRange.Zero)
    }
    LaunchedEffect(state.sent) {
        if (state.sent) {
            val at = state.scheduledAt
            val text = if (at == null) {
                sentMessage
            } else {
                context.getString(
                    R.string.compose_scheduled,
                    android.text.format.DateUtils.formatDateTime(
                        context, at,
                        android.text.format.DateUtils.FORMAT_SHOW_DATE or android.text.format.DateUtils.FORMAT_SHOW_TIME,
                    ),
                )
            }
            Toast.makeText(context, text, Toast.LENGTH_LONG).show()
            onClose()
        }
    }
    LaunchedEffect(state.closeRequested) {
        if (state.closeRequested) {
            if (state.draftUnavailable) Toast.makeText(context, R.string.draft_unavailable, Toast.LENGTH_LONG).show()
            onClose()
        }
    }

    val attachLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) vm.addAttachments(uris)
    }
    // Leaving keeps the draft: it is autosaved and listed under "Unsent drafts".
    val leave = vm::leave
    val busy = state.sending || state.savingDraft || state.addingAttachments
    BackHandler { if (!busy) leave() }
    // While the message is on its way nothing can be typed, so nothing typed can be lost.
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    LaunchedEffect(state.sending) { if (state.sending) focusManager.clearFocus() }
    val canSend = state.canSend
    val editorScroll = rememberScrollState()
    LaunchedEffect(state.error, state.deliveryUncertain, state.omission) {
        if (state.error != null || state.deliveryUncertain || state.omission != null) {
            if (reduced) editorScroll.scrollTo(0) else editorScroll.animateScrollTo(0)
        }
    }

    Scaffold(
        modifier = modifier.readablePane(800.dp),
        topBar = {
            TopAppBar(
                title = { ModeTitle(state.mode, canSend, vm::switchMode) },
                navigationIcon = {
                    IconButton(onClick = leave, enabled = !busy) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.settings_navigate_up))
                    }
                },
                actions = {
                    IconButton(
                        onClick = { attachLauncher.launch(arrayOf("*/*")) },
                        enabled = canSend,
                    ) {
                        if (state.addingAttachments) KmailSpinner(size = 20.dp)
                        else Icon(AppIcons.Attachment, contentDescription = stringResource(R.string.compose_attach))
                    }
                    IconButton(onClick = {
                        if (state.deliveryUncertain) {
                            retryScheduledAt = null
                            confirmRetry = true
                        } else vm.send()
                    }, enabled = canSend) {
                        if (state.sending || state.savingDraft || state.switchingMode) KmailSpinner(size = 20.dp)
                        else Icon(
                            AppIcons.Send,
                            contentDescription = stringResource(R.string.compose_send),
                            tint = if (canSend) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                            },
                        )
                    }
                    Box {
                        IconButton(onClick = { moreMenu = true }, enabled = !busy && !state.loading) {
                            Icon(AppIcons.More, contentDescription = stringResource(R.string.home_more_options))
                        }
                        DropdownMenu(expanded = moreMenu, onDismissRequest = { moreMenu = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.compose_schedule)) },
                                enabled = canSend,
                                leadingIcon = { Icon(AppIcons.Schedule, contentDescription = null) },
                                onClick = { moreMenu = false; showSchedule = true },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.compose_discard_confirm)) },
                                onClick = {
                                    moreMenu = false
                                    showDiscard = true
                                },
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        if (state.loading) {
            Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) { KmailSpinner() }
            return@Scaffold
        }
        if (state.originalUnavailable) {
            com.kmail.thekami.ui.components.ErrorState(
                title = stringResource(R.string.reader_body_failed),
                message = stringResource(R.string.mail_content_incomplete),
                retryLabel = stringResource(R.string.connecting_retry),
                onRetry = vm::retryOriginal,
                modifier = Modifier.padding(padding),
            )
            return@Scaffold
        }
        Column(
            Modifier
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
                .fillMaxSize()
                .graphicsLayer { this.alpha = appear }
                .then(
                    if (state.sending || state.savingDraft) {
                        Modifier.pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                                }
                            }
                        }
                    } else {
                        Modifier
                    },
                )
                .verticalScroll(editorScroll),
        ) {
            if (state.fromId == null) {
                MailNotice(stringResource(R.string.compose_error_no_account), Modifier.padding(16.dp))
            }
            (state.omission ?: state.error)?.let { error ->
                val text = when (error) {
                    ComposeError.SourceLoadFailed -> stringResource(R.string.reader_body_failed)
                    ComposeError.NoRecipient -> stringResource(R.string.compose_error_no_recipient)
                    is ComposeError.InvalidRecipient -> stringResource(R.string.compose_error_invalid_recipient, error.text)
                    ComposeError.AttachmentTooLarge -> stringResource(R.string.compose_error_too_large)
                    ComposeError.DraftSaveFailed -> stringResource(R.string.compose_error_draft_save)
                    is ComposeError.AttachmentsOmitted -> {
                        val reason = when (error.reason) {
                            AttachmentOmissionReason.UNREADABLE -> stringResource(R.string.compose_attachment_unreadable)
                            AttachmentOmissionReason.TOO_LARGE -> stringResource(R.string.compose_attachment_size_limit)
                            AttachmentOmissionReason.MIXED -> stringResource(R.string.compose_attachment_mixed_failure)
                        }
                        stringResource(
                            R.string.compose_error_attachments_omitted,
                            error.names.joinToString(", "),
                            reason,
                        )
                    }
                    is ComposeError.SendFailed -> error.error?.let {
                        stringResource(R.string.compose_error_send, stringResource(it.messageRes()))
                    } ?: stringResource(R.string.compose_error_no_account)
                }
                MailNotice(text, Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    onDismiss = if (state.omission != null) vm::acknowledgeOmission else null)
            }
            if (state.deliveryUncertain) {
                MailNotice(stringResource(R.string.mail_delivery_uncertain), Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            }
            if (state.incompleteOriginal) {
                MailNotice(stringResource(R.string.mail_content_incomplete), Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            }

            // From
            val canSwitch = state.accounts.size > 1 || (state.fromId == null && state.accounts.isNotEmpty())
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clickable(enabled = canSwitch) { fromMenu = true }
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FieldLabel(R.string.compose_from)
                Box(Modifier.weight(1f)) {
                    val selected = state.accounts.firstOrNull { it.id == state.fromId }
                    Text(
                        selected?.emailAddress ?: stringResource(R.string.choose_sender),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        softWrap = true,
                    )
                    DropdownMenu(expanded = fromMenu, onDismissRequest = { fromMenu = false }) {
                        state.accounts.forEach { account ->
                            DropdownMenuItem(
                                text = { Text(account.emailAddress) },
                                onClick = {
                                    fromMenu = false
                                    vm.onFrom(account.id)
                                },
                            )
                        }
                    }
                }
                if (canSwitch) {
                    Icon(
                        AppIcons.ChevronDown,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            FieldDivider()

            RecipientRow(R.string.compose_to, state.to, vm::onTo, onFocus = { focusField(RecipientKind.TO) }) {
                if (!state.showCcBcc) {
                    Text(
                        stringResource(R.string.compose_show_cc),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clickable(onClick = vm::showCcBcc)
                            .padding(horizontal = 8.dp, vertical = 12.dp),
                    )
                }
            }
            AnimatedVisibility(
                visible = state.showCcBcc,
                enter = if (reduced) EnterTransition.None else expandVertically(tween(240)) + fadeIn(tween(240)),
                exit = if (reduced) ExitTransition.None else shrinkVertically(tween(200)) + fadeOut(tween(160)),
            ) {
                Column {
                    RecipientRow(R.string.compose_cc, state.cc, vm::onCc, onFocus = { focusField(RecipientKind.CC) })
                    RecipientRow(R.string.compose_bcc, state.bcc, vm::onBcc, onFocus = { focusField(RecipientKind.BCC) })
                }
            }
            SuggestionPanel(state.suggestions, vm::pickSuggestion)

            // Subject
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FlatInput(
                    value = state.subject,
                    onChange = vm::onSubject,
                    modifier = Modifier.weight(1f).onFocusChanged { subjectFocused = it.isFocused },
                    placeholder = stringResource(R.string.compose_subject),
                    textStyle = MaterialTheme.typography.titleMedium,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
            }
            FieldDivider(subjectFocused)

            // Attachments, as chips
            AnimatedVisibility(
                visible = state.attachments.isNotEmpty(),
                enter = if (reduced) EnterTransition.None else expandVertically(tween(240)) + fadeIn(tween(240)),
                exit = if (reduced) ExitTransition.None else shrinkVertically(tween(200)) + fadeOut(tween(160)),
            ) {
                Column {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        state.attachments.forEach { attachment ->
                            AttachmentChip(attachment, enabled = !state.sending) { vm.removeAttachment(attachment) }
                        }
                    }
                    FieldDivider()
                }
            }

            // Body: no box, the page itself is the writing surface.
            BasicTextField(
                value = body,
                onValueChange = {
                    body = it
                    vm.onBody(it.text)
                },
                enabled = !state.loading && !state.sending && !state.savingDraft,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                minLines = if (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 600) 4 else 8,
                decorationBox = { inner ->
                    Box {
                        if (body.text.isEmpty()) {
                            Text(
                                stringResource(R.string.compose_body_hint),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            )
                        }
                        inner()
                    }
                },
            )

            // The signature of the From address. It is added when the message is sent.
            Crossfade(targetState = state.signatureHtml, animationSpec = tween(if (reduced) 0 else 220), label = "signature") { html ->
                SignaturePreview(html)
            }
            if (state.mode == "forward") {
                BasicTextField(
                    value = state.quote, onValueChange = vm::editForward,
                    enabled = !busy && !state.originalUnavailable,
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                )
            } else QuoteBlock(state.quote, vm::removeQuote)
        }
    }

    if (showSchedule) {
        ScheduleDialog(
            onDismiss = { showSchedule = false },
            onPick = { at ->
                showSchedule = false
                if (state.deliveryUncertain) {
                    retryScheduledAt = at
                    confirmRetry = true
                } else vm.schedule(at)
            },
        )
    }

    if (confirmRetry) {
        AlertDialog(
            onDismissRequest = { confirmRetry = false },
            title = { Text(stringResource(R.string.connecting_retry)) },
            text = { Text(stringResource(R.string.mail_delivery_uncertain)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmRetry = false
                    vm.retryUncertainDelivery(retryScheduledAt)
                }) { Text(stringResource(R.string.connecting_retry)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmRetry = false }) { Text(stringResource(R.string.settings_cancel)) }
            },
        )
    }

    if (showDiscard) {
        AlertDialog(
            onDismissRequest = { showDiscard = false },
            title = { Text(stringResource(R.string.compose_discard_title)) },
            confirmButton = {
                TextButton(onClick = {
                    showDiscard = false
                    vm.discard()
                }) { Text(stringResource(R.string.compose_discard_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { showDiscard = false }) {
                    Text(stringResource(R.string.compose_discard_keep))
                }
            },
        )
    }
}

/** The signature as it will look in the sent mail, below a thin line. It is not editable here. */
@Composable
private fun SignaturePreview(html: String) {
    if (html.isBlank()) return
    val linkColor = MaterialTheme.colorScheme.primary
    val styled = remember(html, linkColor) {
        val doc = RichOps.fromHtml(html)
        val text = doc.text.trimEnd()
        RichOps.annotate(text, doc.spans, linkColor)
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 32.dp)) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
        Text(
            stringResource(R.string.settings_signature_title),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
        )
        Text(
            styled,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** A file that will be sent: name and size, with a small cross to take it off. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AttachmentChip(attachment: ComposeAttachment, enabled: Boolean, onRemove: () -> Unit) {
    val context = LocalContext.current
    var details by remember(attachment) { mutableStateOf(false) }
    if (details) {
        AlertDialog(
            onDismissRequest = { details = false },
            title = { Text(stringResource(R.string.home_attachment)) },
            text = {
                Text("${attachment.name}\n${attachment.mimeType}\n${Formatter.formatShortFileSize(context, attachment.bytes.size.toLong())}",
                    Modifier.verticalScroll(rememberScrollState()))
            },
            confirmButton = { TextButton(onClick = { details = false }) { Text(stringResource(R.string.credentials_help_close)) } },
        )
    }
    InputChip(
        selected = false,
        enabled = enabled,
        onClick = { details = true },
        label = {
            Text(
                "${attachment.name} · ${Formatter.formatShortFileSize(context, attachment.bytes.size.toLong())}",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 200.dp),
            )
        },
        leadingIcon = {
            Icon(AppIcons.Attachment, contentDescription = null, modifier = Modifier.size(18.dp))
        },
        trailingIcon = {
            Icon(
                AppIcons.Close,
                contentDescription = stringResource(R.string.compose_remove_attachment, attachment.name),
                modifier = Modifier.size(40.dp).clip(CircleShape).clickable(enabled = enabled, onClick = onRemove).padding(10.dp),
            )
        },
    )
}

/** A thin line under each field. It turns to the main color while that field has focus. */
@Composable
private fun FieldDivider(active: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    val color by animateColorAsState(
        targetValue = if (active) scheme.primary else scheme.outlineVariant.copy(alpha = 0.6f),
        animationSpec = tween(if (rememberReducedMotion()) 0 else 180),
        label = "divider",
    )
    HorizontalDivider(color = color)
}

@Composable
private fun FieldLabel(labelRes: Int) {
    Text(
        stringResource(labelRes),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        modifier = Modifier.widthIn(min = 72.dp),
    )
}

/** A borderless single field: just text on the page. */
@Composable
private fun FlatInput(
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
) {
    BasicTextField(
        value = value,
        onValueChange = onChange,
        modifier = modifier,
        singleLine = true,
        textStyle = textStyle.copy(color = MaterialTheme.colorScheme.onSurface),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        keyboardOptions = keyboardOptions,
        decorationBox = { inner ->
            Box(Modifier.padding(vertical = 12.dp)) {
                if (value.isEmpty() && placeholder != null) {
                    Text(
                        placeholder,
                        style = textStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    )
                }
                inner()
            }
        },
    )
}

@Composable
private fun RecipientRow(
    labelRes: Int,
    value: String,
    onChange: (String) -> Unit,
    onFocus: () -> Unit = {},
    trailing: @Composable () -> Unit = {},
) {
    var focused by remember { mutableStateOf(false) }
    val stack = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 360 ||
        androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.25f
    val editor: @Composable (Modifier) -> Unit = { fieldModifier ->
        RecipientChips(
            value = value,
            onChange = onChange,
            modifier = fieldModifier,
            onFocusChange = { isFocused ->
                focused = isFocused
                if (isFocused) onFocus()
            },
        )
    }
    val row = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp)
    if (stack) {
        Column(row) {
            Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(labelRes), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                trailing()
            }
            editor(Modifier.fillMaxWidth().heightIn(min = 44.dp))
        }
    } else {
        Row(row.heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
            FieldLabel(labelRes)
            editor(Modifier.weight(1f))
            trailing()
        }
    }
    FieldDivider(focused)
}

@Composable
private fun SuggestionPanel(suggestions: List<Suggestion>, onPick: (Suggestion) -> Unit) {
    if (suggestions.isEmpty()) return
    Column(Modifier.fillMaxWidth()) {
        suggestions.forEach { s ->
            Column(
                Modifier.fillMaxWidth().clickable { onPick(s) }.padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                Text(s.name ?: s.address, style = MaterialTheme.typography.bodyMedium)
                if (s.name != null) {
                    Text(
                        s.address,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            FieldDivider()
        }
    }
}
