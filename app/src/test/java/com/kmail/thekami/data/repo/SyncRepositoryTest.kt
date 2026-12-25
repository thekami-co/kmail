package com.kmail.thekami.data.repo

import com.kmail.thekami.data.db.AddressSuggestion
import com.kmail.thekami.data.db.FolderDao
import com.kmail.thekami.data.db.FolderUnread
import com.kmail.thekami.data.db.FolderEntity
import com.kmail.thekami.data.db.MessageDao
import com.kmail.thekami.data.db.MessageEntity
import com.kmail.thekami.domain.mail.MailError
import com.kmail.thekami.domain.mail.MailProvider
import com.kmail.thekami.domain.mail.MailResult
import com.kmail.thekami.domain.mail.ProviderCapabilities
import com.kmail.thekami.domain.mail.ProviderSource
import com.kmail.thekami.domain.model.FolderRole
import com.kmail.thekami.domain.model.FolderSnapshot
import com.kmail.thekami.domain.model.RemoteFlags
import com.kmail.thekami.domain.model.RemoteFolder
import com.kmail.thekami.domain.model.RemoteMessageHeader
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal class FakeFolderDao : FolderDao {
    val rows = mutableListOf<FolderEntity>()
    private var nextId = 1L
    override fun observeByAccount(accountId: String) = flowOf(rows.filter { it.accountId == accountId })
    override suspend fun find(accountId: String, remoteName: String) =
        rows.firstOrNull { it.accountId == accountId && it.remoteName == remoteName }
    override suspend fun insert(folder: FolderEntity): Long {
        val id = nextId++
        rows += folder.copy(id = id)
        return id
    }
    override suspend fun update(folder: FolderEntity) {
        rows[rows.indexOfFirst { it.id == folder.id }] = folder
    }
    override suspend fun getById(id: Long) = rows.firstOrNull { it.id == id }
    override fun observeAll() = flowOf(rows.toList())
    override suspend fun listByAccount(accountId: String) = rows.filter { it.accountId == accountId }
    override suspend fun deleteById(id: Long) {
        rows.removeAll { it.id == id }
    }
}

internal class FakeMessageDao : MessageDao {
    val rows = mutableListOf<MessageEntity>()
    private var nextId = 1L
    private fun same(a: MessageEntity, b: MessageEntity) =
        a.accountId == b.accountId && a.folderId == b.folderId && a.uidValidity == b.uidValidity && a.uid == b.uid

    override fun observeFolder(folderId: Long, uidValidity: Long, limit: Int) =
        flowOf(rows.filter { it.folderId == folderId && it.uidValidity == uidValidity })
    override suspend fun findByKey(accountId: String, folderId: Long, uidValidity: Long, uid: Long) =
        rows.firstOrNull {
            it.accountId == accountId && it.folderId == folderId && it.uidValidity == uidValidity && it.uid == uid
        }
    override suspend fun insertIgnoringDuplicates(messages: List<MessageEntity>): List<Long> =
        messages.map { m ->
            if (rows.any { same(it, m) }) {
                -1L
            } else {
                val id = nextId++
                rows += m.copy(id = id)
                id
            }
        }
    override suspend fun updateFlags(id: Long, isRead: Boolean, isStarred: Boolean) {
        val i = rows.indexOfFirst { it.id == id }
        if (i >= 0) rows[i] = rows[i].copy(isRead = isRead || rows[i].openedReadPending, isStarred = isStarred)
    }
    override suspend fun queueOpenedRead(id: Long): Int {
        val i = rows.indexOfFirst { it.id == id && !it.isRead && it.removedAtMillis == null }
        if (i < 0) return 0
        rows[i] = rows[i].copy(isRead = true, openedReadPending = true)
        return 1
    }
    override suspend fun acknowledgeOpenedRead(id: Long) {
        val i = rows.indexOfFirst { it.id == id }
        if (i >= 0) rows[i] = rows[i].copy(openedReadPending = false)
    }
    override suspend fun applyUserFlags(id: Long, isRead: Boolean?, isStarred: Boolean?) {
        val i = rows.indexOfFirst { it.id == id }
        if (i >= 0) rows[i] = rows[i].let {
            it.copy(isRead = isRead ?: it.isRead, isStarred = isStarred ?: it.isStarred,
                openedReadPending = isRead == null && it.openedReadPending)
        }
    }
    override suspend fun markRemoved(ids: List<Long>, nowMillis: Long) {
        for (i in rows.indices) if (rows[i].id in ids) rows[i] = rows[i].copy(removedAtMillis = nowMillis)
    }
    override suspend fun deleteStaleValidity(folderId: Long, currentUidValidity: Long) {
        rows.removeAll { it.folderId == folderId && it.uidValidity != currentUidValidity }
    }
    override suspend fun deleteByFolder(folderId: Long) {
        rows.removeAll { it.folderId == folderId }
    }
    override suspend fun maxUid(folderId: Long, uidValidity: Long): Long? =
        rows.filter { it.folderId == folderId && it.uidValidity == uidValidity }.maxOfOrNull { it.uid }
    override fun observeInFolder(folderId: Long, limit: Int) = flowOf(emptyList<MessageEntity>())
    override fun observeUnifiedInbox(limit: Int) = flowOf(emptyList<MessageEntity>())
    override fun observeStarred(limit: Int) = flowOf(emptyList<MessageEntity>())
    override fun observeUnreadInbox(limit: Int) = flowOf(emptyList<MessageEntity>())
    override suspend fun mailboxSlice(
        folderId: Long?, starredMailbox: Boolean, unreadMailbox: Boolean,
        q: String, filter: String, sort: String, limit: Int, skip: Int,
    ) = emptyList<MessageEntity>()
    override fun observeUnreadCounts() = flowOf(emptyList<FolderUnread>())
    override fun searchUnifiedInbox(q: String, limit: Int) = flowOf(emptyList<MessageEntity>())
    override fun searchStarred(q: String, limit: Int) = flowOf(emptyList<MessageEntity>())
    override fun searchUnreadInbox(q: String, limit: Int) = flowOf(emptyList<MessageEntity>())
    override fun searchFolder(folderId: Long, q: String, limit: Int) = flowOf(emptyList<MessageEntity>())
    override suspend fun threadCandidates(accountId: String, fromMillis: Long, toMillis: Long): List<MessageEntity> = emptyList()
    override suspend fun olderThan(folderId: Long, uidValidity: Long, time: Long, uid: Long): Long? = null
    override suspend fun newerThan(folderId: Long, uidValidity: Long, time: Long, uid: Long): Long? = null
    override suspend fun getById(id: Long): MessageEntity? = rows.firstOrNull { it.id == id }
    override suspend fun getByIds(ids: List<Long>): List<MessageEntity> = rows.filter { it.id in ids }
    override suspend fun suggestSenders(q: String, limit: Int): List<AddressSuggestion> = emptyList()
    override suspend fun maxId(): Long = rows.maxOfOrNull { it.id } ?: 0L
    override suspend fun minUid(folderId: Long, uidValidity: Long): Long? =
        rows.filter { it.folderId == folderId && it.uidValidity == uidValidity }.minOfOrNull { it.uid }
    override suspend fun listNewestLive(folderId: Long, uidValidity: Long, limit: Int): List<MessageEntity> =
        rows.filter { it.folderId == folderId && it.uidValidity == uidValidity && it.removedAtMillis == null }
            .sortedWith(compareByDescending<MessageEntity> { it.receivedAtMillis }.thenByDescending { it.uid })
            .take(limit)
    override suspend fun listLiveAfter(folderId: Long, uidValidity: Long, afterUid: Long, limit: Int): List<MessageEntity> =
        rows.filter {
            it.folderId == folderId && it.uidValidity == uidValidity &&
                it.removedAtMillis == null && it.uid > afterUid
        }.sortedBy { it.uid }.take(limit)
    override suspend fun newUnreadInbox(afterId: Long): List<MessageEntity> =
        rows.filter { it.id > afterId && !it.isRead && it.removedAtMillis == null }
    override suspend fun updateSnippet(id: Long, snippet: String, searchSnippet: String) {
        val i = rows.indexOfFirst { it.id == id }
        if (i >= 0) rows[i] = rows[i].copy(snippet = snippet, searchSnippet = searchSnippet)
    }
    override suspend fun setVerificationCode(id: Long, code: String?) {
        val i = rows.indexOfFirst { it.id == id }
        if (i >= 0) rows[i] = rows[i].copy(verificationCode = code, verificationScanned = true)
    }
    override suspend fun listUnscannedForVerification(folderId: Long, uidValidity: Long, limit: Int) =
        rows.filter {
            it.folderId == folderId && it.uidValidity == uidValidity &&
                !it.verificationScanned && it.removedAtMillis == null
        }.take(limit)
}

internal class FakeProvider : MailProvider {
    override val capabilities = ProviderCapabilities(supportsPush = false, supportsCategories = false)
    var folders: MailResult<List<RemoteFolder>> = MailResult.Success(emptyList())
    val fetchCalls = mutableListOf<Long?>()
    val flagCalls = mutableListOf<List<Long>>()
    var onFetch: (Long?) -> MailResult<FolderSnapshot> = { MailResult.Success(FolderSnapshot(1, 1, emptyList())) }

    override suspend fun appendMessage(folder: RemoteFolder, rawMime: ByteArray, isRead: Boolean) = MailResult.Success(Unit)
    var flags: MailResult<List<RemoteFlags>>? = null
    var onFetchFlags: suspend (RemoteFolder, List<Long>) -> MailResult<List<RemoteFlags>> = { _, requested ->
        when (val result = flags) {
            null -> MailResult.Success(requested.map { RemoteFlags(it, false, false) })
            is MailResult.Failure -> result
            is MailResult.Success -> MailResult.Success(result.value.filter { it.uid in requested })
        }
    }
    var older: MailResult<List<RemoteMessageHeader>> = MailResult.Success(emptyList())
    override suspend fun fetchFlags(folder: RemoteFolder, uidValidity: Long, uids: List<Long>): MailResult<List<RemoteFlags>> {
        flagCalls += uids
        return onFetchFlags(folder, uids)
    }
    var onUpdateFlags: suspend (List<Long>, Boolean?, Boolean?) -> MailResult<Set<Long>> = { uids, _, _ ->
        MailResult.Success(uids.toSet())
    }
    override suspend fun fetchOlder(folder: RemoteFolder, uidValidity: Long, beforeUid: Long, limit: Int) = older

    var batch: MailResult<Map<Long, ByteArray>> = MailResult.Success(emptyMap())
    val batchCalls = mutableListOf<List<Long>>()
    override suspend fun fetchRawBatch(folder: RemoteFolder, uidValidity: Long, uids: List<Long>, maxBytesEach: Long): MailResult<Map<Long, ByteArray>> {
        batchCalls += uids
        return batch
    }
    override suspend fun testConnection() = MailResult.Success(Unit)
    override suspend fun listFolders() = folders
    override suspend fun fetchHeaders(folder: RemoteFolder, afterUid: Long?, limit: Int): MailResult<FolderSnapshot> {
        fetchCalls += afterUid
        return onFetch(afterUid)
    }
    override suspend fun fetchRawMessage(folder: RemoteFolder, uidValidity: Long, uid: Long) =
        MailResult.Failure(MailError.Unsupported())
    override suspend fun updateFlags(
        folder: RemoteFolder, uidValidity: Long, uids: List<Long>, isRead: Boolean?, isStarred: Boolean?,
    ) = onUpdateFlags(uids, isRead, isStarred)
    override suspend fun moveMessages(
        folder: RemoteFolder, uidValidity: Long, uids: List<Long>, destination: RemoteFolder,
    ) = MailResult.Success(Unit)
    override suspend fun send(rawMime: ByteArray, envelopeFrom: String, recipients: List<String>) =
        MailResult.Success(Unit)
}

class SyncRepositoryTest {
    private val folders = FakeFolderDao()
    private val messages = FakeMessageDao()
    private val provider = FakeProvider()
    private val operations = FolderOperationCoordinator()
    private val repo = SyncRepository(
        object : ProviderSource {
            override suspend fun forAccount(accountId: String): MailProvider = provider
        },
        folders,
        messages,
        operations,
    )

    private fun h(uid: Long) = RemoteMessageHeader(
        uid = uid, messageIdHeader = null, subject = "s$uid", fromName = null, fromAddress = "a@b.com",
        snippet = "", receivedAtMillis = uid * 1000, isRead = false, isStarred = false,
        hasAttachments = false, sizeBytes = 0,
    )

    private suspend fun addInbox() = folders.insert(
        FolderEntity(accountId = "a", remoteName = "INBOX", displayName = "INBOX", role = FolderRole.INBOX),
    )

    @Test
    fun firstSyncFetchesNewestAndStoresValidity() = runTest {
        val id = addInbox()
        provider.onFetch = { MailResult.Success(FolderSnapshot(5, 4, listOf(h(1), h(2), h(3)))) }
        assertNull(repo.syncFolder(id))
        assertEquals(listOf<Long?>(null), provider.fetchCalls)
        assertEquals(3, messages.rows.size)
        val f = folders.getById(id)!!
        assertEquals(5L, f.uidValidity)
        assertEquals(4L, f.uidNext)
        assertNotNull(f.lastSyncedAtMillis)
    }

    @Test
    fun secondSyncOnlyAsksForNewerUids() = runTest {
        val id = addInbox()
        provider.onFetch = { MailResult.Success(FolderSnapshot(5, 4, listOf(h(1), h(2), h(3)))) }
        repo.syncFolder(id)
        provider.fetchCalls.clear()
        provider.onFetch = { MailResult.Success(FolderSnapshot(5, 6, listOf(h(4), h(5)))) }
        assertNull(repo.syncFolder(id))
        assertEquals(listOf<Long?>(3L), provider.fetchCalls)
        assertEquals(5, messages.rows.size)
    }

    @Test
    fun changedUidValidityDropsOldRowsAndRefetches() = runTest {
        val id = addInbox()
        provider.onFetch = { MailResult.Success(FolderSnapshot(5, 4, listOf(h(1), h(2), h(3)))) }
        repo.syncFolder(id)
        provider.fetchCalls.clear()
        provider.onFetch = { after ->
            if (after != null) {
                MailResult.Success(FolderSnapshot(9, 3, emptyList()))
            } else {
                MailResult.Success(FolderSnapshot(9, 3, listOf(h(1), h(2))))
            }
        }
        assertNull(repo.syncFolder(id))
        assertEquals(listOf<Long?>(3L, null), provider.fetchCalls)
        assertEquals(2, messages.rows.size)
        assertEquals(setOf(9L), messages.rows.map { it.uidValidity }.toSet())
        assertEquals(9L, folders.getById(id)!!.uidValidity)
    }

    @Test
    fun failureIsReturnedAndNothingIsStored() = runTest {
        val id = addInbox()
        provider.onFetch = { MailResult.Failure(MailError.Network("x")) }
        assertEquals(MailError.Network("x"), repo.syncFolder(id))
        assertEquals(0, messages.rows.size)
    }

    @Test
    fun duplicateHeadersAreStoredOnce() = runTest {
        val id = addInbox()
        provider.onFetch = { MailResult.Success(FolderSnapshot(5, 2, listOf(h(1), h(1)))) }
        repo.syncFolder(id)
        assertEquals(1, messages.rows.size)
    }

    @Test
    fun syncAccountCreatesFoldersOnceAndSyncsOnlyTheInbox() = runTest {
        provider.folders = MailResult.Success(
            listOf(
                RemoteFolder("INBOX", "INBOX", FolderRole.INBOX),
                RemoteFolder("INBOX.Sent", "Sent", FolderRole.SENT),
            ),
        )
        provider.onFetch = { MailResult.Success(FolderSnapshot(5, 2, listOf(h(1)))) }
        assertNull(repo.syncAccount("a"))
        assertNull(repo.syncAccount("a"))
        assertEquals(2, folders.rows.size)
        assertEquals(2, messages.rows.size)
        assertEquals(listOf<Long?>(null, null, 1L, 1L), provider.fetchCalls)
    }

    @Test
    fun folderMustBeMissingFromThreeConsecutiveListingsBeforeCacheIsDeleted() = runTest {
        provider.folders = MailResult.Success(
            listOf(RemoteFolder("INBOX", "INBOX", FolderRole.INBOX)),
        )
        val staleId = folders.insert(
            FolderEntity(accountId = "a", remoteName = "Old", displayName = "Old", role = FolderRole.CUSTOM),
        )
        provider.onFetch = { MailResult.Success(FolderSnapshot(5, 2, emptyList())) }

        assertNull(repo.syncAccount("a"))
        assertEquals(1, folders.getById(staleId)?.remoteMissingCount)
        assertNull(repo.syncAccount("a"))
        assertEquals(2, folders.getById(staleId)?.remoteMissingCount)
        assertNull(repo.syncAccount("a"))
        assertNull(folders.getById(staleId))
        assertEquals(listOf("INBOX"), folders.listByAccount("a").map { it.remoteName })
    }

    @Test
    fun aFolderListingThatRecoversResetsTheAbsenceCounter() = runTest {
        provider.folders = MailResult.Success(listOf(RemoteFolder("INBOX", "INBOX", FolderRole.INBOX)))
        val staleId = folders.insert(
            FolderEntity(accountId = "a", remoteName = "Old", displayName = "Old", role = FolderRole.CUSTOM),
        )

        assertNull(repo.syncAccount("a"))
        assertEquals(1, folders.getById(staleId)?.remoteMissingCount)
        provider.folders = MailResult.Success(
            listOf(
                RemoteFolder("INBOX", "INBOX", FolderRole.INBOX),
                RemoteFolder("Old", "Old", FolderRole.CUSTOM),
            ),
        )
        assertNull(repo.syncAccount("a"))
        assertEquals(0, folders.getById(staleId)?.remoteMissingCount)
    }

    @Test
    fun reconcileHidesServerDeletedMessagesAndCopiesFlags() = runTest {
        val id = addInbox()
        provider.onFetch = { MailResult.Success(FolderSnapshot(5, 5, listOf(h(1), h(2), h(3)))) }
        provider.flags = MailResult.Success(listOf(RemoteFlags(2, true, false), RemoteFlags(3, false, true)))
        assertNull(repo.syncFolder(id))
        assertNotNull(messages.rows.first { it.uid == 1L }.removedAtMillis)
        assertNull(messages.rows.first { it.uid == 2L }.removedAtMillis)
        assertTrue(messages.rows.first { it.uid == 2L }.isRead)
        assertTrue(messages.rows.first { it.uid == 3L }.isStarred)
    }

    @Test
    fun openingUnreadPersistsUntilTheServerAcknowledgesIt() = runTest {
        val id = addInbox()
        provider.onFetch = { MailResult.Success(FolderSnapshot(5, 2, listOf(h(1)))) }
        assertNull(repo.syncFolder(id))
        val messageId = messages.rows.single().id
        assertEquals(1, messages.queueOpenedRead(messageId))
        assertTrue(messages.rows.single().isRead)
        provider.onUpdateFlags = { _, _, _ -> MailResult.Failure(MailError.Network()) }
        assertNull(repo.syncFolder(id))
        assertTrue(messages.rows.single().isRead)
        assertTrue(messages.rows.single().openedReadPending)

        provider.onUpdateFlags = { ids, read, star ->
            assertEquals(listOf(1L), ids)
            assertEquals(true, read)
            assertNull(star)
            MailResult.Success(ids.toSet())
        }
        assertNull(repo.syncFolder(id))
        assertTrue(messages.rows.single().isRead)
        assertTrue(!messages.rows.single().openedReadPending)

        // The server is authoritative again after acknowledgment (e.g. another client marks unread).
        assertNull(repo.syncFolder(id))
        assertTrue(!messages.rows.single().isRead)
    }

    @Test
    fun reconciliationRequestsOnlyCachedUidsIncludingSparseUidSets() = runTest {
        val id = addInbox()
        provider.onFetch = { MailResult.Success(FolderSnapshot(5, 1001, listOf(h(2), h(1000)))) }
        provider.flags = MailResult.Success(listOf(RemoteFlags(2, true, false), RemoteFlags(1000, false, true)))

        assertNull(repo.syncFolder(id))

        assertEquals(listOf(listOf(2L, 1000L)), provider.flagCalls)
        assertTrue(messages.rows.first { it.uid == 2L }.isRead)
        assertTrue(messages.rows.first { it.uid == 1000L }.isStarred)
    }

    @Test
    fun reconciliationRunsInBoundedUidBatches() = runTest {
        val id = addInbox()
        provider.onFetch = { MailResult.Success(FolderSnapshot(5, 251, (1L..250L).map(::h))) }

        assertNull(repo.syncFolder(id))

        assertEquals(listOf(200, 50), provider.flagCalls.map { it.size })
        assertEquals((1L..250L).toList(), provider.flagCalls.flatten())
    }

    @Test
    fun flagActionWaitsForReconciliationSnapshotBeforeWriting() = runTest {
        val id = addInbox()
        provider.onFetch = { MailResult.Success(FolderSnapshot(5, 2, listOf(h(1)))) }
        val snapshotTaken = CompletableDeferred<Unit>()
        val releaseSnapshot = CompletableDeferred<Unit>()
        provider.onFetchFlags = { _, _ ->
            snapshotTaken.complete(Unit)
            releaseSnapshot.await()
            MailResult.Success(listOf(RemoteFlags(1, isRead = false, isStarred = false)))
        }
        var remoteWrite = false
        provider.onUpdateFlags = { uids, _, _ ->
            remoteWrite = true
            MailResult.Success(uids.toSet())
        }
        assertNull(repo.syncFolder(id, reconcile = false))

        val syncJob = async { repo.syncFolder(id) }
        snapshotTaken.await()
        val actions = MessageActionsRepository(
            object : ProviderSource { override suspend fun forAccount(accountId: String) = provider },
            folders,
            messages,
            operations,
        )
        val actionJob = launch { actions.setRead(listOf(1), true) }
        runCurrent()
        assertTrue(!remoteWrite)

        releaseSnapshot.complete(Unit)
        syncJob.await()
        actionJob.join()

        assertTrue(remoteWrite)
        assertTrue(messages.rows.single().isRead)
    }

    @Test
    fun anotherFolderCanSyncWhileOneFoldersReconciliationIsWaiting() = runTest {
        val firstId = addInbox()
        val secondId = folders.insert(
            FolderEntity(accountId = "a", remoteName = "Archive", displayName = "Archive", role = FolderRole.ARCHIVE),
        )
        provider.onFetch = { MailResult.Success(FolderSnapshot(5, 2, listOf(h(1)))) }
        assertNull(repo.syncFolder(firstId, reconcile = false))
        assertNull(repo.syncFolder(secondId, reconcile = false))
        val firstSnapshotTaken = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()
        provider.onFetchFlags = { folder, uids ->
            if (folder.remoteName == "INBOX") {
                firstSnapshotTaken.complete(Unit)
                releaseFirst.await()
            }
            MailResult.Success(uids.map { RemoteFlags(it, false, false) })
        }

        val firstSync = async { repo.syncFolder(firstId) }
        firstSnapshotTaken.await()
        assertNull(repo.syncFolder(secondId))
        releaseFirst.complete(Unit)
        assertNull(firstSync.await())
    }

    @Test
    fun reconcileFailureOrSkippingKeepsEverything() = runTest {
        val id = addInbox()
        provider.onFetch = { MailResult.Success(FolderSnapshot(5, 4, listOf(h(1), h(2)))) }
        provider.flags = MailResult.Failure(MailError.Network("flags"))
        assertEquals(MailError.Network("flags"), repo.syncFolder(id))
        assertTrue(messages.rows.all { it.removedAtMillis == null })
        provider.flags = MailResult.Success(emptyList())
        assertNull(repo.syncFolder(id, reconcile = false))
        assertTrue(messages.rows.all { it.removedAtMillis == null })
    }

    @Test
    fun loadOlderAddsEarlierMessagesAndReportsTheEnd() = runTest {
        val id = addInbox()
        provider.onFetch = { MailResult.Success(FolderSnapshot(5, 12, listOf(h(10), h(11)))) }
        repo.syncFolder(id)
        provider.older = MailResult.Success(listOf(h(8), h(9)))
        val result = repo.loadOlder(id)
        assertNull(result.error)
        assertTrue(result.noMore)
        assertEquals(listOf(8L, 9L, 10L, 11L), messages.rows.map { it.uid }.sorted())
    }

    @Test
    fun loadOlderReportsFailure() = runTest {
        val id = addInbox()
        provider.onFetch = { MailResult.Success(FolderSnapshot(5, 12, listOf(h(10)))) }
        repo.syncFolder(id)
        provider.older = MailResult.Failure(MailError.Network("x"))
        assertEquals(MailError.Network("x"), repo.loadOlder(id).error)
    }
}
