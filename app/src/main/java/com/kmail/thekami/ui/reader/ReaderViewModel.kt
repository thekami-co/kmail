package com.kmail.thekami.ui.reader

import android.content.Context
import android.content.res.Configuration
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kmail.thekami.data.db.FolderDao
import com.kmail.thekami.data.db.FolderEntity
import com.kmail.thekami.data.db.MessageDao
import com.kmail.thekami.data.db.MessageEntity
import com.kmail.thekami.data.diagnostics.AppDiagnostics
import com.kmail.thekami.data.prefs.ImagePrefs
import com.kmail.thekami.data.prefs.ImageMode
import com.kmail.thekami.data.repo.ReaderMoves
import com.kmail.thekami.data.repo.AccountRepository
import com.kmail.thekami.data.repo.BodyStore
import com.kmail.thekami.data.repo.MessageActionResult
import com.kmail.thekami.data.repo.MessageActionsRepository
import com.kmail.thekami.data.repo.MessageBodyCache
import com.kmail.thekami.domain.mail.MailError
import com.kmail.thekami.domain.mail.MailResult
import com.kmail.thekami.domain.mail.ProviderSource
import com.kmail.thekami.domain.model.FolderRole
import com.kmail.thekami.domain.model.RemoteFolder
import com.kmail.thekami.mail.HtmlSanitizer
import com.kmail.thekami.mail.MimeParser
import com.kmail.thekami.mail.ParsedMessage
import com.kmail.thekami.mail.VerificationCode
import com.kmail.thekami.ui.theme.AppearanceStore
import com.kmail.thekami.ui.theme.ThemeMode
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class LoadedBody(
    val message: ParsedMessage,
    val html: String,
    val blockedRemote: Int,
    val allowRemote: Boolean,
    /** A one-time code found across the full body, or null when the body is unclear. */
    val verificationCode: String?,
)

data class ReaderUiState(
    val missing: Boolean = false,
    /** Error of the opened message only. Other thread messages report through [failedBodies]. */
    val error: MailError? = null,
    val subject: String = "",
    val thread: List<ThreadItem> = emptyList(),
    val openedId: Long = -1,
    val openedFolder: FolderEntity? = null,
    val expanded: Set<Long> = emptySet(),
    val bodies: Map<Long, LoadedBody> = emptyMap(),
    val loadingBodies: Set<Long> = emptySet(),
    val failedBodies: Map<Long, MailError> = emptyMap(),
    val ownEmail: String = "",
    val darkView: Boolean = false,
    val starred: Boolean = false,
    /** Set after archive, delete or move succeeded: the screen should close. */
    val finished: Boolean = false,
    val notice: MessageActionResult? = null,
    val folders: List<FolderEntity> = emptyList(),
    val olderId: Long? = null,
    val newerId: Long? = null,
    val previewSnippet: String = "",
)

private sealed interface BodyLoad {
    data object Ok : BodyLoad
    data class Failed(val error: MailError) : BodyLoad
}

@HiltViewModel
class ReaderViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    @ApplicationContext context: Context,
    messageDao: MessageDao,
    folderDao: FolderDao,
    providers: ProviderSource,
    cache: MessageBodyCache,
    bodies: BodyStore,
    actions: MessageActionsRepository,
    appearanceStore: AppearanceStore,
    accountRepository: AccountRepository,
    imagePrefs: ImagePrefs,
    readerMoves: ReaderMoves,
) : ViewModel() {
    private val initialId = savedStateHandle.get<Long>("readerSettledId")
        ?: savedStateHandle.get<Long>("messageId") ?: -1L
    private val retained = mutableMapOf<Long, ReaderPage>()
    private val createPage: (Long) -> ReaderPage = { id ->
        ReaderPage(
            id, viewModelScope, context, messageDao, folderDao, providers, cache, bodies, actions,
            appearanceStore, accountRepository, imagePrefs, readerMoves, ::onNeighborsLoaded,
        )
    }
    private fun page(id: Long): ReaderPage = retained.getOrPut(id) { createPage(id) }

    private val _pages = MutableStateFlow(ReaderPages(page(initialId)))
    internal val pages = _pages.asStateFlow()

    init {
        _pages.value.current.activate()
    }

    internal fun settle(from: Long, direction: SwipeDirection) {
        val window = _pages.value
        if (window.current.messageId != from) return
        val next = window.neighbor(direction) ?: return
        savedStateHandle["readerSettledId"] = next.messageId
        window.current.deactivate()
        setPages(window.advance(direction))
        next.activate()
        // A page visited earlier already has its neighbors' IDs.
        if (next.threadLoaded) {
            val state = next.state.value
            onNeighborsLoaded(next.messageId, state.olderId, state.newerId)
        }
    }

    private fun onNeighborsLoaded(id: Long, olderId: Long?, newerId: Long?) {
        val current = _pages.value.current
        if (current.messageId != id) return
        setPages(ReaderPages(current, olderId?.let(::page), newerId?.let(::page)))
    }

    private fun setPages(window: ReaderPages<ReaderPage>) {
        _pages.value = window
        val keep = window.slots().map { it.second }.toSet()
        retained.values.retainAll { candidate ->
            (candidate in keep).also { if (!it) candidate.close() }
        }
        keep.filter { it !== window.current }.forEach { it.loadPreview() }
    }
}

/** Per-page reader state. Previews never run the activation or network paths. */
internal class ReaderPage(
    val messageId: Long,
    private val readerScope: CoroutineScope,
    private val context: Context,
    private val messageDao: MessageDao,
    private val folderDao: FolderDao,
    private val providers: ProviderSource,
    private val cache: MessageBodyCache,
    private val bodies: BodyStore,
    private val actions: MessageActionsRepository,
    private val appearanceStore: AppearanceStore,
    private val accountRepository: AccountRepository,
    private val imagePrefs: ImagePrefs,
    private val readerMoves: ReaderMoves,
    private val onNeighborsLoaded: (Long, Long?, Long?) -> Unit,
) {
    private val pageScope = CoroutineScope(readerScope.coroutineContext + SupervisorJob(readerScope.coroutineContext[Job]))
    val imageMode = imagePrefs.mode
    var pendingAttachment: com.kmail.thekami.mail.ParsedAttachment? = null
    private var previewJob: Job? = null
    private var bodyScope: CoroutineScope? = null
    private var bodyJob: Job? = null
    private var threadJob: Job? = null
    private var openedRead = false
    var threadLoaded = false
        private set

    /** Starts dark when the app is dark, so the email does not flash white first. */
    private var darkView = isDarkNow()

    private val _state = MutableStateFlow(ReaderUiState(darkView = darkView))
    val state: StateFlow<ReaderUiState> = _state.asStateFlow()

    fun close() = pageScope.cancel()

    private fun isDarkNow(): Boolean = when (appearanceStore.state.value.mode) {
        ThemeMode.Dark -> true
        ThemeMode.Light -> false
        ThemeMode.System ->
            (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    }

    fun loadPreview() {
        if (previewJob != null || state.value.openedId == messageId) return
        previewJob = pageScope.launch {
            readerWork(onFailure = AppDiagnostics::readerFailed) {
                val entity = messageDao.getById(messageId) ?: return@readerWork
                _state.update { it.copy(subject = entity.subject, previewSnippet = entity.snippet) }
            }
        }
    }

    private fun showOpenedHeader(entity: MessageEntity) {
        _state.update { it.withOpenedHeader(entity, openedRead) }
    }

    private fun loadThread(scope: CoroutineScope, entity: MessageEntity, folder: FolderEntity? = null) {
        if (threadLoaded || threadJob?.isActive == true) return
        threadJob = scope.launch {
            readerWork(onFailure = AppDiagnostics::readerFailed) {
                val openedFolder = folder ?: folderDao.getById(entity.folderId) ?: return@readerWork
                buildThread(entity, openedFolder)
            }
        }
    }

    private suspend fun buildThread(entity: MessageEntity, folder: FolderEntity) {
        val own = accountRepository.getAccount(entity.accountId)?.emailAddress.orEmpty()
        val candidates = messageDao.threadCandidates(
            entity.accountId,
            entity.receivedAtMillis - ThreadBuilder.LOOKBACK_MILLIS,
            entity.receivedAtMillis + ThreadBuilder.LOOKBACK_MILLIS,
        )
        val olderId = messageDao.olderThan(folder.id, entity.uidValidity, entity.receivedAtMillis, entity.uid)
        val newerId = messageDao.newerThan(folder.id, entity.uidValidity, entity.receivedAtMillis, entity.uid)
        val folders = folderDao.listByAccount(entity.accountId)
        val thread = withContext(Dispatchers.Default) { ThreadBuilder.build(entity, candidates, own) }
        _state.update { current ->
            val readById = current.thread.associateBy { it.id }
            current.copy(
                thread = thread.map { item ->
                    val read = readById[item.id]?.isRead ?: item.isRead
                    item.copy(isRead = read || (openedRead && item.id == messageId))
                },
                openedFolder = folder,
                ownEmail = own,
                folders = folders,
                olderId = olderId,
                newerId = newerId,
            )
        }
        threadLoaded = true
        onNeighborsLoaded(entity.id, olderId, newerId)
    }

    fun activate() {
        if (bodyScope != null) return
        bodyScope = CoroutineScope(pageScope.coroutineContext + SupervisorJob(pageScope.coroutineContext[Job]))
        previewJob?.cancel()
        // Persist only after settlement (even if the body fails or the user immediately swipes again).
        readerScope.launch { readerWork(onFailure = AppDiagnostics::readerFailed) { markRead(messageId) } }
        loadOpenedBody()
    }

    fun deactivate() {
        bodyScope?.cancel()
        bodyScope = null
        bodyJob = null
        threadJob = null
        _state.update {
            it.copy(bodies = emptyMap(), loadingBodies = emptySet(), failedBodies = emptyMap(), expanded = setOf(messageId))
        }
    }

    fun load() = loadOpenedBody()

    private fun loadOpenedBody() {
        if (bodyJob?.isActive == true) return
        val scope = bodyScope ?: return
        bodyJob = scope.launch {
            _state.update { it.copy(error = null, loadingBodies = it.loadingBodies + messageId) }
            val result = readerWork(onFailure = AppDiagnostics::readerFailed) {
                val entity = messageDao.getById(messageId)?.takeIf { it.removedAtMillis == null }
                if (entity == null) {
                    _state.update { it.copy(missing = true, loadingBodies = it.loadingBodies - messageId) }
                    return@readerWork BodyLoad.Ok
                }
                if (_state.value.openedId != messageId) showOpenedHeader(entity)
                val cached = readCachedBody(messageId)
                if (cached != null) {
                    // A cached message can render before any conversation or folder lookup finishes.
                    loadThread(scope, entity)
                    presentBody(entity, cached)
                    return@readerWork BodyLoad.Ok
                }
                val folder = folderDao.getById(entity.folderId)
                    ?: return@readerWork BodyLoad.Failed(MailError.Unknown("missing"))
                loadThread(scope, entity, folder)
                fetchBody(entity, folder)
            } ?: BodyLoad.Failed(MailError.Unknown())
            if (result is BodyLoad.Failed) {
                _state.update { it.copy(error = result.error, loadingBodies = it.loadingBodies - messageId) }
            }
        }
    }

    private suspend fun readCachedBody(id: Long): ByteArray? =
        cache.get(id) ?: bodies.get(id)?.also { cache.put(id, it) }

    private suspend fun loadBody(entity: MessageEntity, folder: FolderEntity): BodyLoad {
        val id = entity.id
        val cached = readCachedBody(id)
        if (cached != null) {
            presentBody(entity, cached)
            return BodyLoad.Ok
        }
        return fetchBody(entity, folder)
    }

    private suspend fun fetchBody(entity: MessageEntity, folder: FolderEntity): BodyLoad {
        val id = entity.id
        val provider = providers.forAccount(entity.accountId) ?: return BodyLoad.Failed(MailError.Unknown("missing"))
        val remote = RemoteFolder(folder.remoteName, folder.displayName, folder.role)
        val raw = when (val r = provider.fetchRawMessage(remote, entity.uidValidity, entity.uid)) {
            is MailResult.Failure -> return BodyLoad.Failed(r.error)
            is MailResult.Success -> r.value
        }
        cache.put(id, raw)
        presentBody(entity, raw)
        bodyScope?.launch { readerWork(onFailure = AppDiagnostics::readerFailed) { bodies.put(id, raw) } }
        return BodyLoad.Ok
    }

    private suspend fun presentBody(entity: MessageEntity, raw: ByteArray) {
        val id = entity.id
        val message = withContext(Dispatchers.Default) { MimeParser.parse(raw) }
        renderBody(id, message, imagePrefs.allowFor(message.from?.address), entity.verificationCode)
        indexBody(entity, message)
    }

    private fun indexBody(entity: MessageEntity, message: ParsedMessage) {
        if (entity.verificationScanned && entity.snippet.isNotBlank()) return
        bodyScope?.launch {
            readerWork(onFailure = AppDiagnostics::readerFailed) {
                val (code, preview) = withContext(Dispatchers.Default) {
                    val code = if (entity.verificationScanned) entity.verificationCode else VerificationCode.find(message)
                    val preview = if (entity.snippet.isBlank()) message.previewText() else ""
                    code to preview
                }
                if (!entity.verificationScanned) {
                    _state.update { state ->
                        val body = state.bodies[entity.id] ?: return@update state
                        state.copy(bodies = state.bodies + (entity.id to body.copy(verificationCode = code)))
                    }
                    messageDao.setVerificationCode(entity.id, code)
                }
                if (preview.isNotBlank()) messageDao.updateSnippet(entity.id, preview)
            }
        }
    }

    private suspend fun renderBody(id: Long, message: ParsedMessage, allowRemote: Boolean, storedCode: String? = null) {
        val dark = darkView
        val allowed = allowRemote && imageMode.value != ImageMode.NEVER
        val sanitized = withContext(Dispatchers.Default) { HtmlSanitizer.render(message, allowed, dark) }
        if (darkView != dark || (allowed && imageMode.value == ImageMode.NEVER)) {
            renderBody(id, message, allowed, storedCode)
            return
        }
        _state.update {
            if (id != messageId && id !in it.expanded) return@update it.copy(loadingBodies = it.loadingBodies - id)
            val code = it.bodies[id]?.verificationCode ?: storedCode
            it.copy(
                bodies = it.bodies + (id to LoadedBody(message, sanitized.html, sanitized.blockedRemoteCount, allowed, code)),
                loadingBodies = it.loadingBodies - id,
                failedBodies = it.failedBodies - id,
                darkView = dark,
            )
        }
    }

    /** Opens or closes a message of the thread. Opening loads its body and marks it read. */
    fun toggle(id: Long) {
        val s = _state.value
        if (id in s.expanded) {
            _state.update { it.copy(expanded = it.expanded - id, bodies = if (id == messageId) it.bodies else it.bodies - id) }
            return
        }
        _state.update { it.copy(expanded = it.expanded + id) }
        if (id !in s.bodies) retryBody(id) else pageScope.launch {
            readerWork(onFailure = AppDiagnostics::readerFailed) { markRead(id) }
        }
    }

    fun retryBody(id: Long) {
        if (id == messageId) {
            load()
            return
        }
        if (id in state.value.loadingBodies) return
        _state.update { it.copy(loadingBodies = it.loadingBodies + id, failedBodies = it.failedBodies - id) }
        bodyScope?.launch {
            val result = readerWork(onFailure = AppDiagnostics::readerFailed) {
                val entity = messageDao.getById(id)?.takeIf { it.removedAtMillis == null }
                val folder = entity?.let { folderDao.getById(it.folderId) }
                if (entity == null || folder == null) BodyLoad.Failed(MailError.Unknown("missing"))
                else {
                    markRead(id)
                    loadBody(entity, folder)
                }
            } ?: BodyLoad.Failed(MailError.Unknown())
            when (result) {
                is BodyLoad.Failed -> _state.update {
                    it.copy(loadingBodies = it.loadingBodies - id, failedBodies = it.failedBodies + (id to result.error))
                }
                BodyLoad.Ok -> Unit
            }
        }
    }

    /** Persist the visible change locally before trying the network, without delaying cached mail. */
    private suspend fun markRead(id: Long) {
        if (id != messageId && state.value.thread.firstOrNull { it.id == id }?.isRead != false) return
        val queued = messageDao.queueOpenedRead(id) != 0
        if (id == messageId) openedRead = true
        _state.update { current ->
            current.copy(thread = current.thread.map { item ->
                if (item.id == id) item.copy(isRead = true) else item
            })
        }
        if (queued) readerScope.launch {
            readerWork(onFailure = AppDiagnostics::readerFailed) { actions.syncOpenedRead(id) }
        }
    }

    fun setAllowRemote(id: Long, allow: Boolean) {
        if (allow && imageMode.value == ImageMode.NEVER) return
        val message = state.value.bodies[id]?.message ?: return
        if (allow) message.from?.address?.let { imagePrefs.trust(it) }
        bodyScope?.launch { readerWork(onFailure = AppDiagnostics::readerFailed) { renderBody(id, message, allow) } }
    }

    fun setDarkView(on: Boolean) {
        darkView = on
        bodyScope?.launch {
            state.value.bodies.forEach { (id, body) ->
                readerWork(onFailure = AppDiagnostics::readerFailed) {
                    renderBody(id, body.message, state.value.bodies[id]?.allowRemote ?: false)
                }
            }
            _state.update { it.copy(darkView = on) }
        }
    }

    fun toggleStar() {
        val target = !_state.value.starred
        pageScope.launch {
            when (val r = actions.setStarred(listOf(messageId), target)) {
                MessageActionResult.Ok -> _state.update { it.copy(starred = target, notice = null) }
                else -> _state.update { it.copy(notice = r) }
            }
        }
    }

    fun markUnread() {
        pageScope.launch {
            when (val r = actions.setRead(listOf(messageId), false)) {
                MessageActionResult.Ok -> _state.update { it.copy(finished = true) }
                else -> _state.update { it.copy(notice = r) }
            }
        }
    }

    fun moveTo(target: FolderEntity) {
        pageScope.launch {
            when (val r = actions.moveToFolder(listOf(messageId), target)) {
                MessageActionResult.Ok -> _state.update { it.copy(finished = true) }
                else -> _state.update { it.copy(notice = r) }
            }
        }
    }

    fun archive() = move(FolderRole.ARCHIVE)
    fun delete() = move(FolderRole.TRASH)

    private fun move(role: FolderRole) {
        // Close at once. The inbox hides the message, offers Undo and does the server move after that.
        readerMoves.post(messageId, archive = role == FolderRole.ARCHIVE)
        _state.update { it.copy(finished = true) }
    }
}

/** Enough to show the message without waiting for its conversation to be assembled. */
internal fun ReaderUiState.withOpenedHeader(entity: MessageEntity, openedRead: Boolean): ReaderUiState = copy(
    subject = entity.subject,
    previewSnippet = entity.snippet,
    thread = listOf(entity.toThreadItem().copy(isRead = openedRead || entity.isRead)),
    openedId = entity.id,
    expanded = setOf(entity.id),
    starred = entity.isStarred,
)

/** Back or a page change cancels reader work; cancellation isn't a mail failure. */
internal suspend fun <T> readerWork(onFailure: (Exception) -> Unit, block: suspend () -> T): T? = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    onFailure(e)
    null
}
