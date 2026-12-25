package com.kmail.thekami.ui.compose

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.text.format.DateUtils
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kmail.thekami.data.db.FolderDao
import com.kmail.thekami.data.db.MessageDao
import com.kmail.thekami.data.db.MessageEntity
import com.kmail.thekami.data.contacts.ContactSuggester
import com.kmail.thekami.data.contacts.RecentRecipients
import com.kmail.thekami.data.contacts.Suggestion
import com.kmail.thekami.data.drafts.DraftStore
import com.kmail.thekami.data.outbox.ScheduledSends
import com.kmail.thekami.data.share.IncomingShare
import com.kmail.thekami.sync.SyncPrefs
import com.kmail.thekami.data.prefs.SignatureStore
import com.kmail.thekami.data.repo.AccountRepository
import com.kmail.thekami.data.repo.BodyStore
import com.kmail.thekami.data.repo.MessageBodyCache
import com.kmail.thekami.domain.mail.MailError
import com.kmail.thekami.domain.mail.MailResult
import com.kmail.thekami.domain.mail.ProviderSource
import com.kmail.thekami.domain.model.Account
import com.kmail.thekami.domain.model.Draft
import com.kmail.thekami.domain.model.DraftAttachment
import com.kmail.thekami.domain.model.FolderRole
import com.kmail.thekami.domain.model.Recipients
import com.kmail.thekami.domain.model.RemoteFolder
import com.kmail.thekami.mail.Mailbox
import com.kmail.thekami.mail.MimeBuilder
import com.kmail.thekami.mail.MimeParser
import com.kmail.thekami.mail.ParsedMessage
import com.kmail.thekami.mail.ReplyBuilder
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ComposeAttachment(val name: String, val mimeType: String, val bytes: ByteArray, val fromForward: Boolean = false)

internal fun modeAttachments(current: List<ComposeAttachment>, original: List<com.kmail.thekami.mail.ParsedAttachment>) =
    current.filterNot { it.fromForward } + original.map { ComposeAttachment(it.fileName, it.mimeType, it.bytes, fromForward = true) }

sealed interface ComposeError {
    data object NoRecipient : ComposeError
    data object SourceLoadFailed : ComposeError
    data class InvalidRecipient(val text: String) : ComposeError
    data object AttachmentTooLarge : ComposeError
    data object DraftSaveFailed : ComposeError
    data class AttachmentsOmitted(val names: List<String>, val reason: AttachmentOmissionReason) : ComposeError
    /** [error] is null when the account no longer exists. */
    data class SendFailed(val error: MailError?) : ComposeError
}

enum class AttachmentOmissionReason { UNREADABLE, TOO_LARGE, MIXED }

private sealed interface AttachmentRead {
    data class Loaded(val attachment: ComposeAttachment) : AttachmentRead
    data class Failed(val name: String, val tooLarge: Boolean) : AttachmentRead
}

data class ComposeUiState(
    /** new, reply, replyall, forward or draft. A reply can be switched to reply all or forward. */
    val mode: String = "new",
    /** Set when the message was scheduled instead of sent. */
    val scheduledAt: Long? = null,
    val accounts: List<Account> = emptyList(),
    val fromId: String? = null,
    val to: String = "",
    val cc: String = "",
    val bcc: String = "",
    val showCcBcc: Boolean = false,
    val subject: String = "",
    val body: String = "",
    /** The message being replied to, kept apart from what you type. Added under your text when sending. */
    val quote: String = "",
    /** The signature of the From address as HTML. Shown under the text and added when sending. */
    val signatureHtml: String = "",
    val attachments: List<ComposeAttachment> = emptyList(),
    val incompleteOriginal: Boolean = false,
    val deliveryUncertain: Boolean = false,
    val loading: Boolean = true,
    val addingAttachments: Boolean = false,
    val originalUnavailable: Boolean = false,
    val switchingMode: Boolean = false,
    val omission: ComposeError.AttachmentsOmitted? = null,
    val draftUnavailable: Boolean = false,
    val sending: Boolean = false,
    val savingDraft: Boolean = false,
    val dirty: Boolean = false,
    val error: ComposeError? = null,
    val sent: Boolean = false,
    val closeRequested: Boolean = false,
    val suggestions: List<Suggestion> = emptyList(),
) {
    val canSend: Boolean get() = fromId != null && !switchingMode && !originalUnavailable && omission == null &&
        !loading && !addingAttachments && !sending && !savingDraft && !sent && !closeRequested
}

private const val MAX_ATTACHMENT_BYTES = 15L * 1024 * 1024
private const val AUTOSAVE_MS = 1_500L

@OptIn(FlowPreview::class)
@HiltViewModel
class ComposeViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @ApplicationContext private val context: Context,
    private val accountRepository: AccountRepository,
    private val messageDao: MessageDao,
    private val folderDao: FolderDao,
    private val providers: ProviderSource,
    private val cache: MessageBodyCache,
    private val bodies: BodyStore,
    private val draftStore: DraftStore,
    private val signatureStore: SignatureStore,
    private val contactSuggester: ContactSuggester,
    private val recentRecipients: RecentRecipients,
    private val syncPrefs: SyncPrefs,
    private val scheduledSends: ScheduledSends,
    private val incomingShare: IncomingShare,
) : ViewModel() {

    val mode: String = savedStateHandle["mode"] ?: "new"
    private val sourceId: Long = savedStateHandle["messageId"] ?: -1L
    private val openedDraftId: String? = savedStateHandle.get<String>("draft")?.takeIf { DraftStore.isValidId(it) }
    private val draftId: String = openedDraftId ?: UUID.randomUUID().toString().replace("-", "")

    private val _state = MutableStateFlow(ComposeUiState())
    val state: StateFlow<ComposeUiState> = _state.asStateFlow()

    private var inReplyTo: String? = null
    private var references: List<String> = emptyList()
    private val saveLock = Mutex()
    /** Set once the message was sent or discarded, so autosave can never bring the draft back. */
    private var finished = false
    private var leaveRequested = false

    init {
        viewModelScope.launch {
            prepare()
            _state.filter { it.dirty && !it.loading && !it.sending && !it.sent }
                .debounce(AUTOSAVE_MS)
                .collect {
                    if (!finished && !leaveRequested && !_state.value.sending) {
                        val saved = saveLock.withLock {
                            val latest = _state.value
                            if (finished || leaveRequested || latest.sending || !latest.dirty) return@collect
                            draftStore.save(snapshot(latest))
                        }
                        _state.update { current ->
                            current.copy(error = if (saved && current.error == ComposeError.DraftSaveFailed) null
                            else if (!saved) ComposeError.DraftSaveFailed else current.error)
                        }
                    }
                }
        }
    }

    // ---- prefill ----

    fun retryOriginal() {
        if (!_state.value.originalUnavailable || _state.value.loading || leaveRequested) return
        _state.update { it.copy(loading = true) }
        viewModelScope.launch { prepare() }
    }

    private suspend fun prepare() {
        val accounts = accountRepository.observeAccounts().first()

        val saved = openedDraftId?.let { draftStore.load(it) }
        // A temporarily unreadable draft must never be overwritten by an empty composer.
        if (openedDraftId != null && saved == null) {
            finished = true
            _state.update { it.copy(closeRequested = true, draftUnavailable = true) }
            return
        }
        if (saved != null) {
            inReplyTo = saved.inReplyTo
            references = saved.references
            val savedFrom = saved.accountId?.takeIf { id -> accounts.any { it.id == id } }
            _state.value = ComposeUiState(
                mode = mode,
                accounts = accounts,
                fromId = savedFrom,
                to = saved.to,
                cc = saved.cc,
                bcc = saved.bcc,
                showCcBcc = saved.cc.isNotBlank() || saved.bcc.isNotBlank(),
                subject = saved.subject,
                body = saved.body,
                signatureHtml = signatureStore.htmlFor(savedFrom),
                attachments = saved.attachments.map { ComposeAttachment(it.name, it.mimeType, it.bytes) },
                deliveryUncertain = saved.deliveryUncertain,
                loading = false,
            )
            return
        }

        var fromId = accounts.firstOrNull()?.id
        var to = ""
        var cc = ""
        var subject = ""
        var quote = ""
        var attachments = emptyList<ComposeAttachment>()
        var shareText = ""
        var shareAttachmentError: ComposeError.AttachmentsOmitted? = null
        var incompleteOriginal = false

        // Shared from another app, a mailto: link or a picked contact.
        if (mode == "share") {
            incomingShare.take()?.let { share ->
                to = share.to.joinToString("") { "$it, " }
                cc = share.cc.joinToString("") { "$it, " }
                subject = share.subject
                shareText = share.text
                var total = 0L
                val list = mutableListOf<ComposeAttachment>()
                val failures = mutableListOf<AttachmentRead.Failed>()
                for (uri in share.uris) {
                    when (val result = withContext(Dispatchers.IO) { readUri(uri, MAX_ATTACHMENT_BYTES - total) }) {
                        is AttachmentRead.Loaded -> {
                            total += result.attachment.bytes.size
                            list += result.attachment
                        }
                        is AttachmentRead.Failed -> failures += result
                    }
                }
                attachments = list
                shareAttachmentError = failures.toOmissionError()
            }
        }

        val source = if (mode == "reply" || mode == "replyall" || mode == "forward") messageDao.getById(sourceId) else null
        var originalUnavailable = source == null && mode in setOf("reply", "replyall", "forward")
        if (source != null) {
            fromId = source.accountId
            val own = accounts.firstOrNull { it.id == fromId }?.emailAddress.orEmpty()
            val parsed = loadParsed(source)
            if (parsed != null) {
                val draft = buildReply(parsed, own, mode)
                // A trailing comma makes each address a chip right away.
                to = draft.to.joinToString("") { "$it, " }
                cc = draft.cc.joinToString("") { "$it, " }
                subject = draft.subject
                quote = draft.body
                inReplyTo = draft.inReplyTo
                references = draft.references
                attachments = modeAttachments(emptyList(), draft.attachments)
                incompleteOriginal = mode == "forward" && parsed.incompleteContent
            } else if (mode == "forward") {
                originalUnavailable = true
                subject = ReplyBuilder.forwardSubject(source.subject)
            } else {
                // Never silently turn Reply All into a single-recipient reply.
                originalUnavailable = mode == "replyall" || source.fromAddress.equals(own, ignoreCase = true)
                incompleteOriginal = true
                to = source.fromAddress + ", "
                subject = ReplyBuilder.replySubject(source.subject)
            }
        }

        if (leaveRequested) return
        _state.value = ComposeUiState(
            mode = mode,
            accounts = accounts,
            fromId = fromId,
            to = to,
            cc = cc,
            showCcBcc = cc.isNotBlank(),
            subject = subject,
            body = shareText,
            quote = quote,
            originalUnavailable = originalUnavailable,
            signatureHtml = signatureStore.htmlFor(fromId),
            attachments = attachments,
            incompleteOriginal = incompleteOriginal,
            loading = false,
            omission = shareAttachmentError,
        )
    }

    private suspend fun loadParsed(entity: MessageEntity): ParsedMessage? {
        val folder = folderDao.getById(entity.folderId) ?: return null
        val raw = cache.get(entity.id) ?: bodies.get(entity.id) ?: run {
            val provider = providers.forAccount(entity.accountId) ?: return null
            val remote = RemoteFolder(folder.remoteName, folder.displayName, folder.role)
            when (val r = provider.fetchRawMessage(remote, entity.uidValidity, entity.uid)) {
                is MailResult.Failure -> return null
                is MailResult.Success -> r.value.also { cache.put(entity.id, it) }
            }
        }
        return try {
            withContext(Dispatchers.Default) { MimeParser.parse(raw) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    private suspend fun buildReply(parsed: ParsedMessage, own: String, mode: String) =
        withContext(Dispatchers.Default) {
            if (mode == "forward") ReplyBuilder.forward(parsed, forwardHeader(parsed))
            else ReplyBuilder.reply(parsed, own, mode == "replyall", quoteHeader(parsed))
        }

    private fun formatDate(millis: Long?) = millis?.let {
        DateUtils.formatDateTime(
            context, it,
            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_YEAR,
        )
    }.orEmpty()

    private fun quoteHeader(m: ParsedMessage) = context.getString(
        com.kmail.thekami.R.string.compose_quote_header,
        formatDate(m.dateMillis),
        m.from?.display() ?: "",
    )

    private fun forwardHeader(m: ParsedMessage): String {
        return listOf(
            context.getString(com.kmail.thekami.R.string.compose_forward_header),
            context.getString(com.kmail.thekami.R.string.compose_forward_from, m.from?.display() ?: ""),
            context.getString(com.kmail.thekami.R.string.compose_forward_date, formatDate(m.dateMillis)),
            context.getString(com.kmail.thekami.R.string.compose_forward_subject, m.subject),
            context.getString(com.kmail.thekami.R.string.compose_forward_to, m.to.joinToString(", ") { it.display() }),
        ).joinToString("\n")
    }

    // ---- editing ----

    private fun edit(transform: (ComposeUiState) -> ComposeUiState) {
        _state.update {
            if (it.sending || it.savingDraft || it.closeRequested || it.sent) it
            else transform(it).copy(dirty = true, error = null)
        }
    }

    /** Switching the From address also switches the signature shown under the text. */
    fun onFrom(accountId: String) = edit { it.copy(fromId = accountId, signatureHtml = signatureStore.htmlFor(accountId)) }
    fun onTo(value: String) {
        edit { it.copy(to = value) }
        requestSuggestions(RecipientKind.TO, value)
    }
    fun onCc(value: String) {
        edit { it.copy(cc = value) }
        requestSuggestions(RecipientKind.CC, value)
    }
    fun onBcc(value: String) {
        edit { it.copy(bcc = value) }
        requestSuggestions(RecipientKind.BCC, value)
    }
    fun onSubject(value: String) = edit { it.copy(subject = value) }
    fun onBody(value: String) = edit { it.copy(body = value) }
    fun acknowledgeOmission() = _state.update { it.copy(omission = null) }
    fun editForward(text: String) = edit { it.copy(quote = text) }
    fun removeQuote() = edit { it.copy(quote = "") }

    private var editedForward: String? = null

    /** Switches a reply to reply all or forward, and back, and keeps what was typed. */
    fun switchMode(newMode: String) {
        val current = _state.value
        if (!current.canSend || newMode == current.mode || sourceId < 0) return
        _state.update { it.copy(switchingMode = true) }
        viewModelScope.launch {
            try {
                changeMode(current, newMode)
            } finally {
                _state.update { it.copy(switchingMode = false) }
            }
        }
    }

    private suspend fun changeMode(current: ComposeUiState, newMode: String) {
        val source = messageDao.getById(sourceId)
        val own = current.accounts.firstOrNull { it.id == current.fromId }?.emailAddress.orEmpty()
        val parsed = source?.let { loadParsed(it) }
        if (parsed == null) {
            _state.update { it.copy(error = ComposeError.SourceLoadFailed) }
            return
        }
        val draft = buildReply(parsed, own, newMode)
        // An async fetch must never overwrite newly edited recipients or the subject.
        val latest = _state.value
        if (latest.sending || latest.savingDraft || latest.closeRequested || latest.sent ||
            latest.fromId != current.fromId || latest.to != current.to || latest.cc != current.cc ||
            latest.subject != current.subject || latest.bcc != current.bcc
        ) return
        val attachments = modeAttachments(latest.attachments, draft.attachments)
        if (attachments.sumOf { it.bytes.size.toLong() } > MAX_ATTACHMENT_BYTES) {
            _state.update { it.copy(error = ComposeError.AttachmentTooLarge) }
            return
        }
        if (latest.mode == "forward") editedForward = latest.quote
        inReplyTo = draft.inReplyTo
        references = draft.references
        suggestJob?.cancel()
        edit {
            val forward = newMode == "forward"
            it.copy(
                mode = newMode,
                to = draft.to.joinToString("") { a -> "$a, " },
                cc = draft.cc.joinToString("") { a -> "$a, " },
                showCcBcc = draft.cc.isNotEmpty() || it.showCcBcc,
                subject = draft.subject,
                bcc = "",
                suggestions = emptyList(),
                quote = if (forward) editedForward ?: draft.body else draft.body,
                incompleteOriginal = forward && parsed.incompleteContent,
                attachments = attachments,
            )
        }
    }
    fun showCcBcc() = _state.update { it.copy(showCcBcc = true) }
    fun removeAttachment(attachment: ComposeAttachment) {
        if (_state.value.sending || _state.value.loading) return
        edit { s -> s.copy(attachments = s.attachments.filterNot { it === attachment }) }
    }

    fun addAttachments(uris: List<Uri>) {
        if (!_state.value.canSend || uris.isEmpty()) return
        _state.update { it.copy(addingAttachments = true) }
        viewModelScope.launch {
            try {
                importAttachments(uris)
            } finally {
                _state.update { it.copy(addingAttachments = false) }
            }
        }
    }

    private suspend fun importAttachments(uris: List<Uri>) {
        val added = mutableListOf<ComposeAttachment>()
        val failures = mutableListOf<AttachmentRead.Failed>()
        var total = _state.value.attachments.sumOf { it.bytes.size.toLong() }
        for (uri in uris) {
            when (val result = withContext(Dispatchers.IO) { readUri(uri, MAX_ATTACHMENT_BYTES - total) }) {
                is AttachmentRead.Failed -> failures += result
                is AttachmentRead.Loaded -> {
                    total += result.attachment.bytes.size
                    added += result.attachment
                }
            }
        }
        if (added.isNotEmpty()) edit { it.copy(attachments = it.attachments + added) }
        if (failures.isNotEmpty()) _state.update { it.copy(omission = failures.toOmissionError()) }
    }

    private fun readUri(uri: Uri, limit: Long): AttachmentRead {
        val resolver = context.contentResolver
        val name = try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        } ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "attachment"
        return try {
            val type = resolver.getType(uri) ?: "application/octet-stream"
            val input = resolver.openInputStream(uri) ?: return AttachmentRead.Failed(name, tooLarge = false)
            val bytes = input.use {
                val buffer = java.io.ByteArrayOutputStream()
                val chunk = ByteArray(8192)
                while (true) {
                    val n = it.read(chunk)
                    if (n < 0) break
                    buffer.write(chunk, 0, n)
                    if (buffer.size() > limit) return AttachmentRead.Failed(name, tooLarge = true)
                }
                buffer.toByteArray()
            }
            AttachmentRead.Loaded(ComposeAttachment(name, type, bytes))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            AttachmentRead.Failed(name, tooLarge = false)
        }
    }

    private fun List<AttachmentRead.Failed>.toOmissionError(): ComposeError.AttachmentsOmitted? {
        if (isEmpty()) return null
        val hasLarge = any { it.tooLarge }
        val hasUnreadable = any { !it.tooLarge }
        val reason = attachmentOmissionReason(hasLarge, hasUnreadable)
        return ComposeError.AttachmentsOmitted(map { it.name }.distinct(), reason)
    }

    // ---- recipient suggestions ----

    private var activeField = RecipientKind.TO
    private var suggestJob: Job? = null

    private fun textOf(kind: RecipientKind) = when (kind) {
        RecipientKind.TO -> _state.value.to
        RecipientKind.CC -> _state.value.cc
        RecipientKind.BCC -> _state.value.bcc
    }

    fun onFocusField(kind: RecipientKind) = requestSuggestions(kind, textOf(kind))

    fun refreshSuggestions() = requestSuggestions(activeField, textOf(activeField))

    /** True only once, so the contacts permission is asked a single time. */
    fun takeContactsPrompt(): Boolean {
        if (syncPrefs.askedContactsPermission) return false
        syncPrefs.askedContactsPermission = true
        return true
    }

    private fun requestSuggestions(kind: RecipientKind, text: String) {
        activeField = kind
        suggestJob?.cancel()
        val token = RecipientToken.current(text)
        if (token.length < 2) {
            _state.update { it.copy(suggestions = emptyList()) }
            return
        }
        suggestJob = viewModelScope.launch {
            delay(150)
            val found = contactSuggester.suggest(token, taken = Recipients.parse(text).valid.toSet())
            _state.update { it.copy(suggestions = found) }
        }
    }

    fun pickSuggestion(suggestion: Suggestion) {
        when (activeField) {
            RecipientKind.TO -> edit { it.copy(to = RecipientToken.replace(it.to, suggestion.address)) }
            RecipientKind.CC -> edit { it.copy(cc = RecipientToken.replace(it.cc, suggestion.address)) }
            RecipientKind.BCC -> edit { it.copy(bcc = RecipientToken.replace(it.bcc, suggestion.address)) }
        }
        suggestJob?.cancel()
        _state.update { it.copy(suggestions = emptyList()) }
    }

    // ---- drafts ----

    private fun snapshot(s: ComposeUiState) = Draft(
        id = draftId,
        accountId = s.fromId,
        to = s.to,
        cc = s.cc,
        bcc = s.bcc,
        subject = s.subject,
        body = ComposeBody.withQuote(s.body, s.quote),
        inReplyTo = inReplyTo,
        references = references,
        attachments = s.attachments.map { DraftAttachment(it.name, it.mimeType, it.bytes) },
        updatedAtMillis = System.currentTimeMillis(),
        deliveryUncertain = s.deliveryUncertain,
    )

    /** Called when the user leaves the composer: the last edit is saved even if autosave has not run yet. */
    fun leave() {
        if (leaveRequested || _state.value.sending || _state.value.addingAttachments) return
        leaveRequested = true
        val s = _state.value
        if (!s.dirty || finished || s.sent) {
            _state.update { it.copy(closeRequested = true) }
            return
        }
        _state.update { it.copy(savingDraft = true, error = null) }
        viewModelScope.launch {
            val saved = saveLock.withLock { draftStore.save(snapshot(s)) }
            if (saved) {
                finished = true
                _state.update { it.copy(savingDraft = false, closeRequested = true) }
            } else {
                leaveRequested = false
                _state.update { it.copy(savingDraft = false, error = ComposeError.DraftSaveFailed) }
            }
        }
    }

    fun discard() {
        if (_state.value.sending || _state.value.savingDraft || _state.value.addingAttachments || finished) return
        finished = true
        _state.update { it.copy(dirty = false, savingDraft = true) }
        viewModelScope.launch {
            saveLock.withLock { draftStore.deleteDetached(draftId) }
            _state.update { it.copy(savingDraft = false, closeRequested = true) }
        }
    }

    // ---- send ----

    fun send() = deliver(null)

    /** Sends later: the message is kept on the phone and a background job sends it at [atMillis]. */
    fun schedule(atMillis: Long) = deliver(atMillis)

    fun retryUncertainDelivery(scheduleAt: Long?) = deliver(scheduleAt, confirmed = true)

    private fun deliver(scheduleAt: Long?, confirmed: Boolean = false) {
        val s = _state.value
        if (!s.canSend || finished) return
        if (s.deliveryUncertain && !confirmed) return
        val to = Recipients.parse(s.to)
        val cc = Recipients.parse(s.cc)
        val bcc = Recipients.parse(s.bcc)
        val invalid = to.invalid + cc.invalid + bcc.invalid
        if (invalid.isNotEmpty()) {
            _state.update { it.copy(error = ComposeError.InvalidRecipient(invalid.first())) }
            return
        }
        if (to.valid.isEmpty() && cc.valid.isEmpty() && bcc.valid.isEmpty()) {
            _state.update { it.copy(error = ComposeError.NoRecipient) }
            return
        }
        val account = s.accounts.firstOrNull { it.id == s.fromId }
        if (account == null) {
            _state.update { it.copy(error = ComposeError.SendFailed(null)) }
            return
        }
        _state.update { it.copy(sending = true, error = null) }
        viewModelScope.launch {
            saveLock.withLock { /* Wait for any earlier autosave before submission. */ }
            val provider = providers.forAccount(account.id)
            if (provider == null) {
                fail(ComposeError.SendFailed(null))
                return@launch
            }
            val name = signatureStore.displayNameFor(account.id)
                ?: account.displayName.takeIf { it.isNotBlank() && it != account.emailAddress }
            val signaturePlain = signatureStore.textFor(account.id)
            val signatureHtml = signatureStore.htmlFor(account.id)
            val raw = withContext(Dispatchers.Default) {
                MimeBuilder.build(
                    MimeBuilder.Draft(
                        from = Mailbox(name, account.emailAddress),
                        to = to.valid,
                        cc = cc.valid,
                        subject = s.subject,
                        body = ComposeBody.plain(s.body, signaturePlain, s.quote),
                        attachments = s.attachments.map { MimeBuilder.Attachment(it.name, it.mimeType, it.bytes) },
                        inReplyTo = inReplyTo,
                        references = references,
                        htmlBody = if (signatureHtml.isBlank() && s.quote.isBlank()) {
                            null
                        } else {
                            ComposeBody.html(s.body, signatureHtml, s.quote)
                        },
                    ),
                )
            }
            val recipients = (to.valid + cc.valid + bcc.valid).distinct()
            if (scheduleAt != null) {
                if (scheduledSends.schedule(account.id, account.emailAddress, recipients, raw, scheduleAt) == null) {
                    fail(ComposeError.SendFailed(null))
                    return@launch
                }
                finished = true
                recentRecipients.add(recipients)
                draftStore.deleteDetached(draftId)
                _state.update { it.copy(sending = false, sent = true, dirty = false, scheduledAt = scheduleAt) }
                return@launch
            }
            when (val r = provider.send(raw, account.emailAddress, recipients)) {
                is MailResult.Failure -> if (r.error is MailError.DeliveryUncertain) {
                    // Keep the message and its warning, including when opened later from Drafts.
                    val warning = s.copy(deliveryUncertain = true, dirty = true)
                    val saved = withContext(NonCancellable) { saveLock.withLock { draftStore.save(snapshot(warning)) } }
                    _state.value = warning.copy(error = if (saved) null else ComposeError.DraftSaveFailed)
                } else {
                    fail(ComposeError.SendFailed(r.error))
                }
                is MailResult.Success -> {
                    finished = true
                    recentRecipients.add(recipients)
                    draftStore.deleteDetached(draftId)
                    _state.update { it.copy(sending = false, sent = true, dirty = false) }
                    // SMTP has succeeded. A best-effort Sent copy must not trigger a resend or hold the UI open.
                    kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
                        try {
                            folderDao.listByAccount(account.id).firstOrNull { it.role == FolderRole.SENT }?.let { f ->
                                provider.appendMessage(RemoteFolder(f.remoteName, f.displayName, f.role), raw, isRead = true)
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            com.kmail.thekami.data.diagnostics.AppDiagnostics.mailFailed(MailError.Unknown())
                        }
                    }
                }
            }
        }
    }

    private fun fail(error: ComposeError) {
        _state.update { it.copy(sending = false, error = error) }
    }
}

internal fun attachmentOmissionReason(
    hasTooLarge: Boolean,
    hasUnreadable: Boolean,
): AttachmentOmissionReason = when {
    hasTooLarge && hasUnreadable -> AttachmentOmissionReason.MIXED
    hasTooLarge -> AttachmentOmissionReason.TOO_LARGE
    else -> AttachmentOmissionReason.UNREADABLE
}
