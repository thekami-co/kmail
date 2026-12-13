package com.kmail.thekami.ui.reader

import android.content.Context
import android.content.res.Configuration
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kmail.thekami.data.db.FolderDao
import com.kmail.thekami.data.db.FolderEntity
import com.kmail.thekami.data.db.MessageDao
import com.kmail.thekami.data.prefs.ImagePrefs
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
        setPages(window.advance(direction))
        next.activate()
        // The preview may already know both of its neighbors.
        next.state.value.takeIf { it.openedId == next.messageId }?.let {
            onNeighborsLoaded(next.messageId, it.olderId, it.newerId)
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
        keep.filter { it !== window.current }.forEach { it.preload() }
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
    private var preloadJob: Job? = null
    private var bodyJob: Job? = null
    private var openedRead = false
    private var activated = false

    /** Starts dark when the app is dark, so the email does not flash white first. */
    private var darkView = isDarkNow()
    private val parsed = mutableMapOf<Long, ParsedMessage>()

    private val _state = MutableStateFlow(ReaderUiState(darkView = darkView))
    val state: StateFlow<ReaderUiState> = _state.asStateFlow()

    fun close() = pageScope.cancel()

    private fun isDarkNow(): Boolean = when (appearanceStore.state.value.mode) {
        ThemeMode.Dark -> true
        ThemeMode.Light -> false
        ThemeMode.System ->
            (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    }

    fun preload() {
        if (preloadJob != null) return
        preloadJob = pageScope.launch {
            val entity = messageDao.getById(messageId)?.takeIf { it.removedAtMillis == null }
            val folder = entity?.let { folderDao.getById(it.folderId) }
            if (entity == null || folder == null) {
                _state.update { it.copy(missing = true) }
                return@launch
            }
            val own = accountRepository.getAccount(entity.accountId)?.emailAddress.orEmpty()
            val candidates = messageDao.threadCandidates(
                entity.accountId,
                entity.receivedAtMillis - ThreadBuilder.LOOKBACK_MILLIS,
                entity.receivedAtMillis + ThreadBuilder.LOOKBACK_MILLIS,
            )
            val olderId = messageDao.olderThan(
                entity.folderId, entity.uidValidity, entity.receivedAtMillis, entity.uid,
            )
            val newerId = messageDao.newerThan(
                entity.folderId, entity.uidValidity, entity.receivedAtMillis, entity.uid,
            )
            val folders = folderDao.listByAccount(entity.accountId)
            val thread = ThreadBuilder.build(entity, candidates, own)
            _state.update {
                it.copy(
                    subject = entity.subject,
                    thread = thread.map { item ->
                        if (openedRead && item.id == messageId) item.copy(isRead = true) else item
                    },
                    openedId = entity.id,
                    openedFolder = folder,
                    expanded = setOf(entity.id),
                    loadingBodies = setOf(entity.id),
                    starred = entity.isStarred,
                    ownEmail = own,
                    folders = folders,
                    olderId = olderId,
                    newerId = newerId,
                )
            }
            onNeighborsLoaded(entity.id, olderId, newerId)
            // Disk/memory only. A cache miss leaves the header/snippet ready to drag into view.
            readCachedBody(entity.id)?.let { parseBody(entity.id, it) }
        }
    }

    fun activate() {
        activated = true
        // Persist only after settlement (even if the body fails or the user immediately swipes again).
        readerScope.launch { markRead(messageId) }
        preload()
        if (state.value.error == null) loadOpenedBody()
    }

    fun load() = loadOpenedBody()

    private fun loadOpenedBody() {
        if (bodyJob?.isActive == true) return
        bodyJob = pageScope.launch {
            preloadJob?.join()
            val current = state.value
            if (current.missing) return@launch
            current.bodies[messageId]?.let { body ->
                // Do not contact even trusted remote image hosts before this page is opened.
                if (!body.allowRemote && imagePrefs.allowFor(body.message.from?.address)) {
                    renderBody(messageId, body.message, allowRemote = true)
                }
                return@launch
            }
            _state.update { it.copy(error = null, loadingBodies = it.loadingBodies + messageId) }
            when (val r = loadBody(messageId)) {
                is BodyLoad.Failed -> {
                    _state.update { it.copy(error = r.error, loadingBodies = it.loadingBodies - messageId) }
                    return@launch
                }
                BodyLoad.Ok -> Unit
            }
            parsed[messageId]?.let { message ->
                if (state.value.thread.firstOrNull { it.id == messageId }?.snippet.isNullOrBlank()) {
                    messageDao.updateSnippet(messageId, message.previewText())
                }
            }
        }
    }

    private suspend fun readCachedBody(id: Long): ByteArray? =
        cache.get(id) ?: bodies.get(id)?.also { cache.put(id, it) }

    private suspend fun loadBody(id: Long): BodyLoad {
        readCachedBody(id)?.let { return parseBody(id, it) }
        val entity = messageDao.getById(id) ?: return BodyLoad.Failed(MailError.Unknown("missing"))
        val folder = folderDao.getById(entity.folderId) ?: return BodyLoad.Failed(MailError.Unknown("missing"))
        val provider = providers.forAccount(entity.accountId) ?: return BodyLoad.Failed(MailError.Unknown("missing"))
        val remote = RemoteFolder(folder.remoteName, folder.displayName, folder.role)
        val raw = when (val r = provider.fetchRawMessage(remote, entity.uidValidity, entity.uid)) {
            is MailResult.Failure -> return BodyLoad.Failed(r.error)
            is MailResult.Success -> r.value.also {
                cache.put(id, it)
                bodies.put(id, it)
            }
        }
        return parseBody(id, raw)
    }

    private suspend fun parseBody(id: Long, raw: ByteArray): BodyLoad {
        val message = try {
            withContext(Dispatchers.Default) { MimeParser.parse(raw) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return BodyLoad.Failed(MailError.Unknown("parse_failed"))
        }
        parsed[id] = message
        renderBody(id, message, allowRemote = activated && imagePrefs.allowFor(message.from?.address))
        return BodyLoad.Ok
    }

    private suspend fun renderBody(id: Long, message: ParsedMessage, allowRemote: Boolean) {
        val dark = darkView
        val (sanitized, code) = withContext(Dispatchers.Default) {
            HtmlSanitizer.render(message, allowRemote, dark) to VerificationCode.find(message)
        }
        // Keep the inbox chip consistent for a message opened before any background scan.
        if (code != null) messageDao.setVerificationCode(id, code)
        _state.update {
            it.copy(
                bodies = it.bodies + (id to LoadedBody(message, sanitized.html, sanitized.blockedRemoteCount, allowRemote, code)),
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
            _state.update { it.copy(expanded = it.expanded - id) }
            return
        }
        _state.update { it.copy(expanded = it.expanded + id) }
        if (id !in s.bodies) retryBody(id) else pageScope.launch { markRead(id) }
    }

    fun retryBody(id: Long) {
        if (id == messageId) {
            load()
            return
        }
        if (id in state.value.loadingBodies) return
        _state.update { it.copy(loadingBodies = it.loadingBodies + id, failedBodies = it.failedBodies - id) }
        pageScope.launch {
            markRead(id)
            when (val r = loadBody(id)) {
                is BodyLoad.Failed -> _state.update {
                    it.copy(loadingBodies = it.loadingBodies - id, failedBodies = it.failedBodies + (id to r.error))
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
        if (queued) readerScope.launch { actions.syncOpenedRead(id) }
    }

    fun setAllowRemote(id: Long, allow: Boolean) {
        val message = parsed[id] ?: return
        if (allow) message.from?.address?.let { imagePrefs.trust(it) }
        pageScope.launch { renderBody(id, message, allow) }
    }

    fun setDarkView(on: Boolean) {
        darkView = on
        pageScope.launch {
            parsed.toMap().forEach { (id, message) ->
                renderBody(id, message, _state.value.bodies[id]?.allowRemote ?: false)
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
