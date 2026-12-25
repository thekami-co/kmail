package com.kmail.thekami.ui.home

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kmail.thekami.data.db.FolderDao
import com.kmail.thekami.data.db.FolderEntity
import com.kmail.thekami.data.db.MessageDao
import com.kmail.thekami.data.db.MessageEntity
import com.kmail.thekami.data.db.normalizeMailboxSearch
import com.kmail.thekami.data.diagnostics.AppDiagnostics
import com.kmail.thekami.data.repo.AccountRepository
import com.kmail.thekami.data.repo.BodyPrefetcher
import com.kmail.thekami.data.repo.MessageActionResult
import com.kmail.thekami.data.repo.MessageActionsRepository
import com.kmail.thekami.data.repo.ReaderMoves
import com.kmail.thekami.data.repo.SyncRepository
import com.kmail.thekami.domain.mail.MailError
import com.kmail.thekami.domain.model.Account
import com.kmail.thekami.domain.model.FolderRole
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface MailboxSelection {
    data object Unified : MailboxSelection
    data object Starred : MailboxSelection
    data object Unread : MailboxSelection
    data class Folder(val id: Long) : MailboxSelection
}

data class MessageItem(
    val id: Long,
    val sender: String,
    val subject: String,
    val snippet: String,
    val receivedAtMillis: Long,
    val isRead: Boolean,
    val isStarred: Boolean,
    val hasAttachments: Boolean,
    val accountId: String = "",
    val accountColor: Int = 0,
    val senderKey: String = "",
    /** Detected on this device from the stored body; null when absent or unclear. */
    val verificationCode: String? = null,
)

data class SidebarAccount(val account: Account, val folders: List<FolderEntity>)

enum class UndoKind { ARCHIVE, DELETE }

data class UndoEvent(val token: Long, val kind: UndoKind, val count: Int)

/** A refresh failure tied to the account it came from, so another account's success stays visible. */
data class AccountSyncIssue(val accountId: String, val emailAddress: String, val error: MailError)

internal fun accountSyncIssues(accounts: List<Account>, errors: List<MailError?>): List<AccountSyncIssue> =
    accounts.zip(errors).mapNotNull { (account, error) ->
        error?.let { AccountSyncIssue(account.id, account.emailAddress, it) }
    }

data class HomeUiState(
    val selection: MailboxSelection = MailboxSelection.Unified,
    val sidebar: List<SidebarAccount> = emptyList(),
    val messages: List<MessageItem> = emptyList(),
    val query: String = "",
    val loadingMailbox: Boolean = true,
    val refreshing: Boolean = false,
    /** True only while the user pulled to refresh. Automatic syncs show the thin progress bar instead. */
    val manualRefresh: Boolean = false,
    val error: MailError? = null,
    val accountErrors: List<AccountSyncIssue> = emptyList(),
    val selectedIds: Set<Long> = emptySet(),
    val notice: MessageActionResult? = null,
    val options: ListOptions = ListOptions(),
    val unread: Map<Long, Int> = emptyMap(),
    /** True when every folder that could hold older mail has been read to its start. */
    val noMoreOlder: Boolean = false,
    val hasMoreCached: Boolean = false,
)

private data class Extras(
    val selected: Set<Long> = emptySet(),
    val notice: MessageActionResult? = null,
    val accountErrors: List<AccountSyncIssue> = emptyList(),
    val options: ListOptions = ListOptions(),
    /** Messages the user archived or deleted, hidden at once while the undo window is open. */
    val hidden: Set<Long> = emptySet(),
    val manual: Boolean = false,
    val noMoreOlder: Boolean = false,
)

private data class Chrome(
    val selection: MailboxSelection,
    val query: String,
    val refreshing: Boolean,
    val error: MailError?,
    val extras: Extras,
)

private data class Data(
    val accounts: List<Account>,
    val folders: List<FolderEntity>,
    val messagePage: MessagePage,
    val unread: Map<Long, Int>,
)

private data class MailboxQuery(val selection: MailboxSelection, val search: String, val options: ListOptions)
private data class MessagePage(val request: MailboxQuery, val limit: Int, val rows: List<MessageEntity>)

private fun mailboxQuery(selection: MailboxSelection, text: String, options: ListOptions) =
    MailboxQuery(selection, normalizeMailboxSearch(text.trim()), options)

internal const val MAILBOX_PAGE_SIZE = 100
internal fun mailboxQueryLimit(visibleLimit: Int): Int = visibleLimit + 1
internal fun hasMoreCachedMail(rowCount: Int, visibleLimit: Int): Boolean = rowCount > visibleLimit
internal fun nextMailboxLimit(visibleLimit: Int): Int = visibleLimit + MAILBOX_PAGE_SIZE
private const val UNDO_MS = 6_000L

private fun roleOrder(role: FolderRole) = when (role) {
    FolderRole.INBOX -> 0
    FolderRole.SENT -> 1
    FolderRole.DRAFTS -> 2
    FolderRole.ARCHIVE -> 3
    FolderRole.SPAM -> 4
    FolderRole.TRASH -> 5
    FolderRole.CUSTOM -> 6
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    @ApplicationContext context: Context,
    private val accountRepository: AccountRepository,
    folderDao: FolderDao,
    messageDao: MessageDao,
    private val sync: SyncRepository,
    private val actions: MessageActionsRepository,
    private val prefetcher: BodyPrefetcher,
    private val readerMoves: ReaderMoves,
) : ViewModel() {

    private val inboxPrefs = InboxPrefs.get(context)

    private val selection = MutableStateFlow<MailboxSelection>(MailboxSelection.Unified)
    private val query = MutableStateFlow("")
    val searchText: StateFlow<String> = query
    private val pendingStars = MutableStateFlow<Map<Long, Boolean>>(emptyMap())
    val starChanges: StateFlow<Map<Long, Boolean>> = pendingStars
    private val visibleLimit = MutableStateFlow(MAILBOX_PAGE_SIZE)
    private val accountRefreshing = MutableStateFlow(false)
    private val mailboxSync = MailboxSyncTracker()
    private var mailboxJob: Job? = null
    private val extras = MutableStateFlow(
        Extras(options = ListOptions(inboxPrefs.sortOrder.value, inboxPrefs.listFilter.value)),
    )

    private val options = extras.map { it.options }.distinctUntilChanged()
    private val messages = combine(selection, query, visibleLimit, options) { sel, text, limit, opts ->
        mailboxQuery(sel, text, opts) to limit
    }
        .distinctUntilChanged()
        .flatMapLatest { (request, limit) ->
            val (sel, q) = request
            val queryLimit = mailboxQueryLimit(limit)
            val rows = if (request.options != ListOptions()) {
                messageDao.observeFilteredMailbox(
                    (sel as? MailboxSelection.Folder)?.id, sel == MailboxSelection.Starred,
                    sel == MailboxSelection.Unread, q, request.options.filter.name, request.options.sort.name, queryLimit,
                )
            } else if (q.isEmpty()) {
                when (sel) {
                    MailboxSelection.Unified -> messageDao.observeUnifiedInbox(queryLimit)
                    MailboxSelection.Starred -> messageDao.observeStarred(queryLimit)
                    MailboxSelection.Unread -> messageDao.observeUnreadInbox(queryLimit)
                    is MailboxSelection.Folder -> messageDao.observeInFolder(sel.id, queryLimit)
                }
            } else {
                when (sel) {
                    MailboxSelection.Unified -> messageDao.searchUnifiedInbox(q, queryLimit)
                    MailboxSelection.Starred -> messageDao.searchStarred(q, queryLimit)
                    MailboxSelection.Unread -> messageDao.searchUnreadInbox(q, queryLimit)
                    is MailboxSelection.Folder -> messageDao.searchFolder(sel.id, q, queryLimit)
                }
            }
            rows.map { MessagePage(request, limit, it) }
        }

    private val data = combine(
        accountRepository.observeAccounts(),
        folderDao.observeAll(),
        messages,
        messageDao.observeUnreadCounts(),
    ) { accounts, folders, page, counts ->
        Data(accounts, folders, page, counts.associate { it.folderId to it.count })
    }
    private val chrome = combine(selection, query, accountRefreshing, mailboxSync.status, extras) { s, q, r, sync, x ->
        Chrome(s, q, r || sync.running, sync.error, x)
    }

    val uiState: StateFlow<HomeUiState> = combine(data, chrome) { d, c ->
        val byAccount = d.folders.groupBy { it.accountId }
        val colors = d.accounts.associate { it.id to it.colorArgb }
        val sidebar = d.accounts.map { account ->
            SidebarAccount(
                account,
                (byAccount[account.id] ?: emptyList())
                    .sortedWith(compareBy({ roleOrder(it.role) }, { it.displayName.lowercase() })),
            )
        }
        // Room emits asynchronously when a search or mailbox changes. Never show the previous
        // result under the new label or let Select All include rows from that result.
        val currentPage = d.messagePage.takeIf { it.request == mailboxQuery(c.selection, c.query, c.extras.options) }
        val hasMoreCached = currentPage?.let { hasMoreCachedMail(it.rows.size, it.limit) } == true
        val items = currentPage?.let { page ->
            page.rows.asSequence().take(page.limit)
                .filterNot { it.id in c.extras.hidden }
                .map { it.toItem(colors[it.accountId] ?: 0) }.toList()
        }.orEmpty()
        HomeUiState(
            selection = c.selection,
            sidebar = sidebar,
            messages = items,
            query = c.query,
            loadingMailbox = currentPage == null,
            refreshing = c.refreshing,
            manualRefresh = c.extras.manual,
            error = c.error,
            accountErrors = c.extras.accountErrors,
            // Messages that disappeared (moved, deleted) cannot stay selected.
            selectedIds = if (c.extras.selected.isEmpty()) emptySet() else
                items.mapNotNullTo(mutableSetOf()) { it.id.takeIf(c.extras.selected::contains) },
            notice = c.extras.notice,
            options = c.extras.options,
            unread = d.unread,
            noMoreOlder = c.extras.noMoreOlder && !hasMoreCached,
            hasMoreCached = hasMoreCached,
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    private val _undo = MutableSharedFlow<UndoEvent>(extraBufferCapacity = 8)
    val undoEvents: SharedFlow<UndoEvent> = _undo.asSharedFlow()
    private val undoJobs = mutableMapOf<Long, Job>()
    private val undoIds = mutableMapOf<Long, List<Long>>()
    private var nextToken = 0L
    private val exhausted = mutableSetOf<Long>()

    init {
        refresh()
    }

    fun onQuery(value: String) {
        if (query.value != value) clearSelection()
        if (normalizeMailboxSearch(value.trim()) != normalizeMailboxSearch(query.value.trim())) {
            visibleLimit.value = MAILBOX_PAGE_SIZE
        }
        query.value = value
    }

    fun select(sel: MailboxSelection) {
        if (selection.value == sel) return
        mailboxSync.clear()
        mailboxJob?.cancel()
        visibleLimit.value = MAILBOX_PAGE_SIZE
        selection.value = sel
        extras.update { it.copy(selected = emptySet(), notice = null, noMoreOlder = false) }
        if (sel is MailboxSelection.Folder) {
            runMailboxSync { sync.syncFolder(sel.id) }
        }
    }

    fun refresh(manual: Boolean = false) {
        if (accountRefreshing.value) {
            if (manual) viewModelScope.launch {
                extras.update { it.copy(manual = true) }
                accountRefreshing.first { !it }
                extras.update { it.copy(manual = false) }
            }
            return
        }
        viewModelScope.launch {
            extras.update { it.copy(manual = manual) }
            accountRefreshing.value = true
            extras.update { it.copy(accountErrors = emptyList()) }
            if (!mailboxSync.status.value.running) mailboxSync.clear()
            if (manual) {
                exhausted.clear()
                extras.update { it.copy(noMoreOlder = false) }
            }
            var accounts = emptyList<Account>()
            try {
                accounts = accountRepository.observeAccounts().first()
                val errors = coroutineScope {
                    accounts.map { async { sync.syncAccount(it.id) } }.awaitAll()
                }
                extras.update { it.copy(accountErrors = accountSyncIssues(accounts, errors)) }
                (selection.value as? MailboxSelection.Folder)?.let { folder ->
                    if (!mailboxSync.status.value.running) runMailboxSync { sync.syncFolder(folder.id) }
                    mailboxJob?.join()
                }
            } finally {
                accountRefreshing.value = false
                extras.update { it.copy(manual = false) }
            }
            // Newest messages are downloaded after the list is shown, so they open instantly later.
            accounts.forEach { prefetcher.prefetchInbox(it.id) }
        }
    }

    /** Loads the next older page of the shown folder, or of every inbox in the unified view. */
    fun loadMore() {
        val state = uiState.value
        if (state.loadingMailbox || state.selection != selection.value || state.query != query.value ||
            state.options != extras.value.options
        ) return
        if (state.hasMoreCached) {
            visibleLimit.update(::nextMailboxLimit)
            return
        }
        if (accountRefreshing.value || mailboxSync.status.value.running) return
        val ids = loadMoreTargets().filter { it !in exhausted }
        if (ids.isEmpty()) {
            extras.update { it.copy(noMoreOlder = true) }
            return
        }
        runMailboxSync { token ->
            val results = ids.map { it to sync.loadOlder(it) }
            if (mailboxSync.isCurrent(token)) {
                results.filter { it.second.noMore }.forEach { exhausted += it.first }
                extras.update { it.copy(noMoreOlder = loadMoreTargets().all { target -> target in exhausted }) }
            }
            results.firstNotNullOfOrNull { it.second.error }
        }
    }

    private fun runMailboxSync(work: suspend (Long) -> MailError?) {
        val token = mailboxSync.begin()
        mailboxJob = viewModelScope.launch {
            var failure: MailError? = null
            try {
                failure = work(token)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                failure = MailError.Unknown().also(AppDiagnostics::syncFailed)
            } finally {
                mailboxSync.finish(token, failure)
            }
        }
    }

    private fun loadMoreTargets(): List<Long> = when (val sel = selection.value) {
        MailboxSelection.Unified, MailboxSelection.Unread -> uiState.value.sidebar.flatMap { it.folders }
            .filter { it.role == FolderRole.INBOX }.map { it.id }
        is MailboxSelection.Folder -> listOf(sel.id)
        MailboxSelection.Starred -> emptyList()
    }

    // ---- selection mode ----

    fun toggleSelect(id: Long) = extras.update {
        it.copy(selected = if (id in it.selected) it.selected - id else it.selected + id, notice = null)
    }

    fun clearSelection() = extras.update { it.copy(selected = emptySet()) }

    fun selectAll() {
        val shown = uiState.value
        if (shown.loadingMailbox || mailboxQuery(shown.selection, shown.query, shown.options) !=
            mailboxQuery(selection.value, query.value, extras.value.options)
        ) return
        extras.update { it.copy(selected = shown.messages.map { m -> m.id }.toSet()) }
    }

    fun dismissNotice() = extras.update { it.copy(notice = null) }

    fun setSort(sort: SortOrder) {
        if (extras.value.options.sort != sort) visibleLimit.value = MAILBOX_PAGE_SIZE
        inboxPrefs.setSortOrder(sort)
        extras.update {
            it.copy(options = it.options.copy(sort = sort), selected = if (it.options.sort == sort) it.selected else emptySet())
        }
    }

    fun setFilter(filter: ListFilter) {
        if (extras.value.options.filter != filter) visibleLimit.value = MAILBOX_PAGE_SIZE
        inboxPrefs.setListFilter(filter)
        extras.update {
            it.copy(
                options = it.options.copy(filter = filter),
                selected = if (it.options.filter == filter) it.selected else emptySet(),
            )
        }
    }

    private fun act(block: suspend (List<Long>) -> MessageActionResult) {
        val ids = (extras.value.selected intersect uiState.value.selectedIds).toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            val result = block(ids)
            extras.update {
                it.copy(selected = emptySet(), notice = result.takeIf { r -> r != MessageActionResult.Ok })
            }
        }
    }

    fun markRead(read: Boolean) = act { actions.setRead(it, read) }
    fun setStarred(starred: Boolean) = act { actions.setStarred(it, starred) }
    fun moveSelected(target: FolderEntity) = act { actions.moveToFolder(it, target) }

    fun toggleRead(id: Long, read: Boolean) {
        viewModelScope.launch {
            val result = actions.setRead(listOf(id), read)
            if (result != MessageActionResult.Ok) extras.update { it.copy(notice = result) }
        }
    }

    fun toggleStar(id: Long, starred: Boolean) {
        if (id in pendingStars.value) return
        pendingStars.update { it + (id to starred) }
        viewModelScope.launch {
            try {
                val result = actions.setStarred(listOf(id), starred)
                if (result != MessageActionResult.Ok) extras.update { it.copy(notice = result) }
            } finally {
                pendingStars.update { it - id }
            }
        }
    }

    // ---- archive and delete, with undo ----

    fun archive() = moveSelectedWithUndo(UndoKind.ARCHIVE)
    fun delete() = moveSelectedWithUndo(UndoKind.DELETE)
    fun archiveOne(id: Long) = moveWithUndo(listOf(id), UndoKind.ARCHIVE)
    fun deleteOne(id: Long) = moveWithUndo(listOf(id), UndoKind.DELETE)

    private fun moveSelectedWithUndo(kind: UndoKind) {
        val ids = (extras.value.selected intersect uiState.value.selectedIds).toList()
        extras.update { it.copy(selected = emptySet()) }
        moveWithUndo(ids, kind)
    }

    /** The rows disappear at once. The server is asked after the undo window, unless the user undoes it. */
    private fun moveWithUndo(ids: List<Long>, kind: UndoKind) {
        if (ids.isEmpty()) return
        val token = ++nextToken
        extras.update { it.copy(hidden = it.hidden + ids) }
        undoIds[token] = ids
        _undo.tryEmit(UndoEvent(token, kind, ids.size))
        undoJobs[token] = viewModelScope.launch {
            delay(UNDO_MS)
            // From here the move is on its way, so Undo can no longer cancel it half way.
            undoJobs.remove(token)
            undoIds.remove(token)
            val role = if (kind == UndoKind.ARCHIVE) FolderRole.ARCHIVE else FolderRole.TRASH
            val result = actions.moveToRole(ids, role)
            // On success the rows stay hidden (they are gone locally too). On failure they come back.
            if (result != MessageActionResult.Ok) {
                extras.update { it.copy(hidden = it.hidden - ids.toSet(), notice = result) }
            }
        }
    }

    /** Archive or delete done inside the reader: hide the row now and offer Undo, like a swipe does. */
    fun takeReaderMoves() {
        readerMoves.take().forEach { move ->
            moveWithUndo(listOf(move.id), if (move.archive) UndoKind.ARCHIVE else UndoKind.DELETE)
        }
    }

    fun undo(token: Long) {
        undoJobs.remove(token)?.cancel()
        val ids = undoIds.remove(token) ?: return
        extras.update { it.copy(hidden = it.hidden - ids.toSet()) }
    }

    private fun MessageEntity.toItem(color: Int) = MessageItem(
        id = id,
        sender = fromName?.takeIf { it.isNotBlank() } ?: fromAddress,
        subject = subject,
        snippet = snippet,
        receivedAtMillis = receivedAtMillis,
        isRead = isRead,
        isStarred = isStarred,
        hasAttachments = hasAttachments,
        accountId = accountId,
        accountColor = color,
        senderKey = fromAddress,
        verificationCode = verificationCode,
    )
}
