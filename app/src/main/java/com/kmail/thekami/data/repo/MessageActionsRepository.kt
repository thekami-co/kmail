package com.kmail.thekami.data.repo

import com.kmail.thekami.data.db.FolderDao
import com.kmail.thekami.data.db.FolderEntity
import com.kmail.thekami.data.db.MessageDao
import com.kmail.thekami.data.db.MessageEntity
import com.kmail.thekami.domain.mail.MailError
import com.kmail.thekami.domain.mail.MailResult
import com.kmail.thekami.domain.mail.ProviderSource
import com.kmail.thekami.domain.model.FolderRole
import com.kmail.thekami.domain.model.RemoteFolder
import javax.inject.Inject
import javax.inject.Singleton

sealed interface MessageActionResult {
    data object Ok : MessageActionResult
    data class NoTargetFolder(val role: FolderRole) : MessageActionResult
    /** [error] is null when the account no longer exists. */
    data class Failed(val error: MailError?) : MessageActionResult
    data class Partial(
        val completed: Int,
        val total: Int,
        val error: MailError? = null,
        val missingRole: FolderRole? = null,
        val missingMessages: Int = 0,
    ) : MessageActionResult
    data class Missing(val count: Int) : MessageActionResult
}

/**
 * Applies an action on the server first and changes the local cache only after the server accepted it.
 * Moved messages are hidden locally. They appear in the target folder at its next sync.
 */
@Singleton
class MessageActionsRepository @Inject constructor(
    private val providers: ProviderSource,
    private val folderDao: FolderDao,
    private val messageDao: MessageDao,
    private val operations: FolderOperationCoordinator,
) {
    private class Batch(val folder: FolderEntity, val uidValidity: Long, val messages: List<MessageEntity>)

    suspend fun setRead(ids: List<Long>, read: Boolean) = flags(ids, isRead = read, isStarred = null)

    suspend fun syncOpenedRead(id: Long) {
        val batch = batches(listOf(id)).singleOrNull() ?: return
        operations.withFolderLock(batch.folder.id) {
            val current = currentBatch(batch) ?: return@withFolderLock
            val message = current.messages.singleOrNull()?.takeIf { it.openedReadPending } ?: return@withFolderLock
            val provider = providers.forAccount(current.folder.accountId) ?: return@withFolderLock
            val updated = provider.updateFlags(remote(current.folder), current.uidValidity, listOf(message.uid), true, null)
            if (updated is MailResult.Success && message.uid in updated.value) messageDao.acknowledgeOpenedRead(id)
        }
    }

    suspend fun setStarred(ids: List<Long>, starred: Boolean) = flags(ids, isRead = null, isStarred = starred)

    suspend fun moveToRole(ids: List<Long>, role: FolderRole): MessageActionResult {
        val now = System.currentTimeMillis()
        val batches = batches(ids)
        val total = batches.sumOf { it.messages.size }
        var completed = 0
        for (batch in batches) {
            val result = operations.withFolderLock(batch.folder.id) {
                val current = currentBatch(batch) ?: return@withFolderLock BatchResult(0)
                if (current.folder.role == role) return@withFolderLock BatchResult(current.messages.size)
                val target = folderDao.listByAccount(current.folder.accountId).firstOrNull { it.role == role }
                    ?: return@withFolderLock BatchResult(0, missingRole = role)
                val provider = providers.forAccount(current.folder.accountId)
                    ?: return@withFolderLock BatchResult(0, error = MailError.Unknown("account_unavailable"))
                when (val r = provider.moveMessages(
                    remote(current.folder), current.uidValidity, current.messages.map { it.uid }, remote(target),
                )) {
                    is MailResult.Failure -> BatchResult(0, error = r.error)
                    is MailResult.Success -> {
                        messageDao.markRemoved(current.messages.map { it.id }, now)
                        BatchResult(current.messages.size)
                    }
                }
            }
            if (result.error != null || result.missingRole != null) {
                return partial(completed, total, result.error, result.missingRole)
            }
            completed += result.completed
        }
        return MessageActionResult.Ok
    }

    /** Moves to a folder the user picked. All messages must belong to the target folder's account. */
    suspend fun moveToFolder(ids: List<Long>, target: FolderEntity): MessageActionResult {
        val now = System.currentTimeMillis()
        val batches = batches(ids)
        val total = batches.sumOf { it.messages.size }
        var completed = 0
        for (batch in batches) {
            val result = operations.withFolderLock(batch.folder.id) {
                val current = currentBatch(batch) ?: return@withFolderLock BatchResult(0)
                if (current.folder.id == target.id) return@withFolderLock BatchResult(current.messages.size)
                if (current.folder.accountId != target.accountId) {
                    return@withFolderLock BatchResult(0, error = MailError.Unsupported("different_account"))
                }
                val provider = providers.forAccount(target.accountId)
                    ?: return@withFolderLock BatchResult(0, error = MailError.Unknown("account_unavailable"))
                when (val r = provider.moveMessages(
                    remote(current.folder), current.uidValidity, current.messages.map { it.uid }, remote(target),
                )) {
                    is MailResult.Failure -> BatchResult(0, error = r.error)
                    is MailResult.Success -> {
                        messageDao.markRemoved(current.messages.map { it.id }, now)
                        BatchResult(current.messages.size)
                    }
                }
            }
            if (result.error != null) return partial(completed, total, result.error)
            completed += result.completed
        }
        return MessageActionResult.Ok
    }

    private suspend fun flags(ids: List<Long>, isRead: Boolean?, isStarred: Boolean?): MessageActionResult {
        val batches = batches(ids)
        val total = batches.sumOf { it.messages.size }
        var completed = 0
        var missing = 0
        for (batch in batches) {
            val result = operations.withFolderLock(batch.folder.id) {
                val current = currentBatch(batch) ?: return@withFolderLock BatchResult(0)
                val provider = providers.forAccount(current.folder.accountId)
                    ?: return@withFolderLock BatchResult(0, error = MailError.Unknown("account_unavailable"))
                when (val r = provider.updateFlags(
                    remote(current.folder), current.uidValidity, current.messages.map { it.uid }, isRead, isStarred,
                )) {
                    is MailResult.Failure -> BatchResult(0, error = r.error)
                    is MailResult.Success -> {
                        val applied = r.value.intersect(current.messages.mapTo(HashSet()) { it.uid })
                        val appliedMessages = current.messages.filter { it.uid in applied }
                        appliedMessages.forEach {
                            messageDao.applyUserFlags(it.id, isRead, isStarred)
                        }
                        val missingMessages = current.messages.filterNot { it.uid in applied }
                        if (missingMessages.isNotEmpty()) {
                            messageDao.markRemoved(missingMessages.map { it.id }, System.currentTimeMillis())
                        }
                        BatchResult(appliedMessages.size, missing = missingMessages.size)
                    }
                }
            }
            if (result.error != null) return partial(completed, total, result.error, missingMessages = missing)
            completed += result.completed
            missing += result.missing
        }
        return when {
            missing == 0 -> MessageActionResult.Ok
            completed == 0 -> MessageActionResult.Missing(missing)
            else -> MessageActionResult.Partial(completed, total, missingMessages = missing)
        }
    }

    private data class BatchResult(
        val completed: Int,
        val error: MailError? = null,
        val missingRole: FolderRole? = null,
        val missing: Int = 0,
    )

    /** Re-read after acquiring the folder lock; sync may have removed or invalidated the snapshot. */
    private suspend fun currentBatch(batch: Batch): Batch? {
        val folder = folderDao.getById(batch.folder.id) ?: return null
        if (folder.accountId != batch.folder.accountId || folder.uidValidity != batch.uidValidity) return null
        val ids = batch.messages.map { it.id }
        val idSet = ids.toHashSet()
        val current = messageDao.getByIds(ids).filter {
            it.id in idSet && it.folderId == folder.id && it.accountId == folder.accountId &&
                it.uidValidity == batch.uidValidity && it.removedAtMillis == null
        }
        return current.takeIf { it.isNotEmpty() }?.let { Batch(folder, batch.uidValidity, it) }
    }

    // Bound both SQLite IN lists (including the timestamp bind on UPDATE) and IMAP UID sets.
    private suspend fun batches(ids: List<Long>): List<Batch> = buildList {
        for (chunk in ids.distinct().chunked(400)) {
            val groups = messageDao.getByIds(chunk).groupBy { it.folderId to it.uidValidity }
            for ((key, list) in groups) {
                val folder = folderDao.getById(key.first)?.takeIf { it.uidValidity == key.second } ?: continue
                val live = list.filter { it.removedAtMillis == null }
                if (live.isNotEmpty()) add(Batch(folder, key.second, live))
            }
        }
    }

    private fun remote(f: FolderEntity) = RemoteFolder(f.remoteName, f.displayName, f.role)

    private fun partial(
        completed: Int,
        total: Int,
        error: MailError? = null,
        missingRole: FolderRole? = null,
        missingMessages: Int = 0,
    ): MessageActionResult = if (completed == 0) {
        if (missingMessages > 0 && error == null && missingRole == null) MessageActionResult.Missing(missingMessages)
        else if (missingRole != null) MessageActionResult.NoTargetFolder(missingRole)
        else if (missingMessages > 0) MessageActionResult.Partial(completed, total, error, missingRole, missingMessages)
        else MessageActionResult.Failed(error)
    } else {
        MessageActionResult.Partial(completed, total, error, missingRole, missingMessages)
    }
}
