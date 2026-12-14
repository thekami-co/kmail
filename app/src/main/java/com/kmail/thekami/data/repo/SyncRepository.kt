package com.kmail.thekami.data.repo

import com.kmail.thekami.data.diagnostics.AppDiagnostics

import com.kmail.thekami.data.db.FolderDao
import com.kmail.thekami.data.db.FolderEntity
import com.kmail.thekami.data.db.MessageDao
import com.kmail.thekami.data.db.MessageEntity
import com.kmail.thekami.domain.mail.MailError
import com.kmail.thekami.domain.mail.MailProvider
import com.kmail.thekami.domain.mail.MailResult
import com.kmail.thekami.domain.mail.ProviderSource
import com.kmail.thekami.domain.model.FolderRole
import com.kmail.thekami.domain.model.RemoteFolder
import com.kmail.thekami.domain.model.RemoteMessageHeader
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class OlderResult(val error: MailError?, val noMore: Boolean)

/**
 * Header sync with a local cache. Sync functions return null on success or the failure.
 * Per-account and per-folder locks stop two syncs of the same thing from racing.
 *
 * With [reconcile] on, a sync also compares the cached messages with the server: messages that
 * were deleted or moved elsewhere are hidden, and read or star changes are copied. Flag checks request
 * only UIDs already present in the local cache, including during background sync.
 */
@Singleton
class SyncRepository @Inject constructor(
    private val providers: ProviderSource,
    private val folderDao: FolderDao,
    private val messageDao: MessageDao,
    private val operations: FolderOperationCoordinator,
) {
    private val accountLocks = ConcurrentHashMap<String, Mutex>()

    /** Updates the folder list, then syncs the inbox. */
    suspend fun syncAccount(accountId: String, reconcile: Boolean = true, includeSent: Boolean = reconcile): MailError? =
        accountLocks.getOrPut(accountId) { Mutex() }.withLock {
            val provider = providers.forAccount(accountId) ?: return@withLock null
            val remote = when (val result = provider.listFolders()) {
                is MailResult.Failure -> return@withLock result.error.also(AppDiagnostics::syncFailed)
                is MailResult.Success -> result.value
            }
            val remoteNames = remote.mapTo(HashSet()) { it.remoteName }
            folderDao.listByAccount(accountId)
                .forEach { cached ->
                    if (cached.remoteName in remoteNames) {
                        if (cached.remoteMissingCount != 0) folderDao.update(cached.copy(remoteMissingCount = 0))
                    } else {
                        operations.withFolderLock(cached.id) {
                            // Keep cached content through transient/incomplete folder listings.
                            val current = folderDao.getById(cached.id)
                            if (current?.accountId == accountId && current.remoteName !in remoteNames) {
                                val misses = current.remoteMissingCount + 1
                                if (misses >= REMOTE_FOLDER_MISSES_TO_DELETE) {
                                    folderDao.deleteById(current.id)
                                } else {
                                    folderDao.update(current.copy(remoteMissingCount = misses))
                                }
                            }
                        }
                    }
                }
            for (rf in remote) {
                val existing = folderDao.find(accountId, rf.remoteName)
                if (existing == null) {
                    folderDao.insert(
                        FolderEntity(
                            accountId = accountId,
                            remoteName = rf.remoteName,
                            displayName = rf.displayName,
                            role = rf.role,
                        ),
                    )
                } else if (
                    existing.displayName != rf.displayName || existing.role != rf.role || existing.remoteMissingCount != 0
                ) {
                    folderDao.update(existing.copy(displayName = rf.displayName, role = rf.role, remoteMissingCount = 0))
                }
            }
            val inbox = folderDao.listByAccount(accountId).firstOrNull { it.role == FolderRole.INBOX }
            val inboxError = inbox?.let { syncFolder(it.id, reconcile) }
            val sent = if (includeSent) folderDao.listByAccount(accountId).firstOrNull { it.role == FolderRole.SENT } else null
            val sentError = sent?.let { syncFolder(it.id, reconcile = reconcile) }
            inboxError ?: sentError
        }

    suspend fun syncFolder(folderId: Long, reconcile: Boolean = true): MailError? =
        operations.withFolderLock(folderId) {
            val folder = folderDao.getById(folderId) ?: return@withFolderLock null
            val provider = providers.forAccount(folder.accountId) ?: return@withFolderLock null
            val remote = RemoteFolder(folder.remoteName, folder.displayName, folder.role)

            var known = folder.uidValidity
            var rounds = 0
            while (true) {
                var fetchedNewest = false
                val afterUid = known?.let { messageDao.maxUid(folder.id, it) }
                if (afterUid == null) fetchedNewest = true

                var snapshot = when (val r = provider.fetchHeaders(remote, afterUid, PAGE)) {
                    is MailResult.Failure -> return@withFolderLock r.error.also(AppDiagnostics::syncFailed)
                    is MailResult.Success -> r.value
                }
                if (known != null && snapshot.uidValidity != known) {
                    // The server reset its UIDs: cached rows no longer identify anything.
                    messageDao.deleteStaleValidity(folder.id, snapshot.uidValidity)
                    fetchedNewest = true
                    snapshot = when (val r = provider.fetchHeaders(remote, null, PAGE)) {
                        is MailResult.Failure -> return@withFolderLock r.error.also(AppDiagnostics::syncFailed)
                        is MailResult.Success -> r.value
                    }
                }

                messageDao.insertIgnoringDuplicates(
                    snapshot.headers.map { it.toEntity(folder, snapshot.uidValidity) },
                )
                known = snapshot.uidValidity
                folderDao.update(
                    folder.copy(
                        uidValidity = snapshot.uidValidity,
                        uidNext = snapshot.uidNext,
                        lastSyncedAtMillis = System.currentTimeMillis(),
                    ),
                )
                rounds++
                if (fetchedNewest || snapshot.headers.size < PAGE || rounds >= MAX_ROUNDS) break
            }
            if (reconcile) known?.let { reconcileWithServer(provider, remote, folder.id, it) } else null
        }

    /** Loads the next older page of a folder. */
    suspend fun loadOlder(folderId: Long): OlderResult =
        operations.withFolderLock(folderId) {
            val folder = folderDao.getById(folderId) ?: return@withFolderLock OlderResult(null, true)
            val validity = folder.uidValidity ?: return@withFolderLock OlderResult(null, true)
            val oldest = messageDao.minUid(folder.id, validity) ?: return@withFolderLock OlderResult(null, true)
            val provider = providers.forAccount(folder.accountId) ?: return@withFolderLock OlderResult(null, true)
            val remote = RemoteFolder(folder.remoteName, folder.displayName, folder.role)
            when (val r = provider.fetchOlder(remote, validity, oldest, PAGE)) {
                is MailResult.Failure -> OlderResult(r.error.also(AppDiagnostics::syncFailed), false)
                is MailResult.Success -> {
                    messageDao.insertIgnoringDuplicates(r.value.map { it.toEntity(folder, validity) })
                    OlderResult(null, r.value.size < PAGE)
                }
            }
        }

    private suspend fun reconcileWithServer(
        provider: MailProvider,
        remote: RemoteFolder,
        folderId: Long,
        uidValidity: Long,
    ): MailError? {
        // Bound both the cached rows and the flag response so a large history does not have to fit
        // in memory at once. Each batch is independent; a failure still never hides mail.
        var afterUid = 0L
        while (true) {
            val cached = messageDao.listLiveAfter(folderId, uidValidity, afterUid, RECONCILE_BATCH)
            if (cached.isEmpty()) return null
            val flags = when (val r = provider.fetchFlags(remote, uidValidity, cached.map { it.uid })) {
                is MailResult.Failure -> return r.error.also(AppDiagnostics::syncFailed)
                is MailResult.Success -> r.value
            }
            val byUid = flags.associateBy { it.uid }
            val gone = cached.filter { it.uid !in byUid }.map { it.id }
            if (gone.isNotEmpty()) messageDao.markRemoved(gone, System.currentTimeMillis())
            val pending = cached.filter { it.openedReadPending && byUid[it.uid]?.isRead == false }
            val confirmed = if (pending.isEmpty()) emptySet() else when (
                val result = provider.updateFlags(remote, uidValidity, pending.map { it.uid }, true, null)
            ) {
                is MailResult.Success -> result.value.toSet()
                is MailResult.Failure -> emptySet()
            }
            for (m in cached) {
                val f = byUid[m.uid] ?: continue
                val read = f.isRead || m.uid in confirmed
                if (read != m.isRead || f.isStarred != m.isStarred) {
                    messageDao.updateFlags(m.id, read, f.isStarred)
                }
                if (m.openedReadPending && read) messageDao.acknowledgeOpenedRead(m.id)
            }
            if (cached.size < RECONCILE_BATCH) return null
            afterUid = cached.last().uid
        }
    }

    private fun RemoteMessageHeader.toEntity(folder: FolderEntity, uidValidity: Long) = MessageEntity(
        accountId = folder.accountId,
        folderId = folder.id,
        uidValidity = uidValidity,
        uid = uid,
        messageIdHeader = messageIdHeader,
        inReplyToHeader = inReplyToHeader,
        referencesHeader = referencesHeader,
        subject = subject,
        fromName = fromName,
        fromAddress = fromAddress,
        snippet = snippet,
        receivedAtMillis = receivedAtMillis,
        isRead = isRead,
        isStarred = isStarred,
        hasAttachments = hasAttachments,
        sizeBytes = sizeBytes,
    )

    private companion object {
        const val PAGE = 50
        const val MAX_ROUNDS = 10
        const val RECONCILE_BATCH = 200
        const val REMOTE_FOLDER_MISSES_TO_DELETE = 3
    }
}
