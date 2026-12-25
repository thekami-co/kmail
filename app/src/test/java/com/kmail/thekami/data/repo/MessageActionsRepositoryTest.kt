package com.kmail.thekami.data.repo

import com.kmail.thekami.data.db.FolderEntity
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
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class RecordingProvider : MailProvider {
    override val capabilities = ProviderCapabilities(supportsPush = false, supportsCategories = false)
    var flagResult: MailResult<Set<Long>>? = null
    var moveResult: MailResult<Unit> = MailResult.Success(Unit)
    var flagFailureOnCall: Int? = null
    val flagCalls = mutableListOf<List<Long>>()
    val moveCalls = mutableListOf<Pair<List<Long>, String>>()

    override suspend fun fetchOlder(folder: RemoteFolder, uidValidity: Long, beforeUid: Long, limit: Int): MailResult<List<RemoteMessageHeader>> =
        MailResult.Success(emptyList())
    override suspend fun fetchFlags(folder: RemoteFolder, uidValidity: Long, uids: List<Long>): MailResult<List<RemoteFlags>> =
        MailResult.Success(emptyList())
    override suspend fun fetchRawBatch(folder: RemoteFolder, uidValidity: Long, uids: List<Long>, maxBytesEach: Long): MailResult<Map<Long, ByteArray>> =
        MailResult.Success(emptyMap())
    override suspend fun testConnection(): MailResult<Unit> = MailResult.Success(Unit)
    override suspend fun listFolders(): MailResult<List<RemoteFolder>> = MailResult.Success(emptyList())
    override suspend fun fetchHeaders(folder: RemoteFolder, afterUid: Long?, limit: Int): MailResult<FolderSnapshot> =
        MailResult.Failure(MailError.Unsupported())
    override suspend fun fetchRawMessage(folder: RemoteFolder, uidValidity: Long, uid: Long): MailResult<ByteArray> =
        MailResult.Failure(MailError.Unsupported())
    override suspend fun updateFlags(
        folder: RemoteFolder, uidValidity: Long, uids: List<Long>, isRead: Boolean?, isStarred: Boolean?,
    ): MailResult<Set<Long>> {
        flagCalls += uids
        if (flagFailureOnCall == flagCalls.size) return MailResult.Failure(MailError.Network("x"))
        return flagResult ?: MailResult.Success(uids.toSet())
    }
    override suspend fun moveMessages(
        folder: RemoteFolder, uidValidity: Long, uids: List<Long>, destination: RemoteFolder,
    ): MailResult<Unit> {
        moveCalls += uids to destination.remoteName
        return moveResult
    }
    override suspend fun send(rawMime: ByteArray, envelopeFrom: String, recipients: List<String>): MailResult<Unit> =
        MailResult.Success(Unit)
    override suspend fun appendMessage(folder: RemoteFolder, rawMime: ByteArray, isRead: Boolean): MailResult<Unit> =
        MailResult.Success(Unit)
}

class MessageActionsRepositoryTest {
    private val folders = FakeFolderDao()
    private val messages = FakeMessageDao()
    private val provider = RecordingProvider()
    private val operations = FolderOperationCoordinator()
    private val repo = MessageActionsRepository(
        object : ProviderSource {
            override suspend fun forAccount(accountId: String): MailProvider = provider
        },
        folders,
        messages,
        operations,
    )

    private suspend fun folder(name: String, role: FolderRole) =
        folders.insert(FolderEntity(accountId = "a", remoteName = name, displayName = name, role = role, uidValidity = 5))

    private fun msg(folderId: Long, uid: Long) = MessageEntity(
        accountId = "a", folderId = folderId, uidValidity = 5, uid = uid, subject = "s",
        fromAddress = "x@y.com", snippet = "", receivedAtMillis = uid,
    )

    @Test fun largeSelectionMovesEachUidOnceInBoundedGroups() = runTest {
        val inbox = folder("INBOX", FolderRole.INBOX)
        folder("Archive", FolderRole.ARCHIVE)
        val ids = messages.insertIgnoringDuplicates((1L..1001L).map { msg(inbox, it) })
        assertEquals(MessageActionResult.Ok, repo.moveToRole(ids + ids.first(), FolderRole.ARCHIVE))
        assertTrue(provider.moveCalls.all { it.first.size <= 400 })
        assertEquals((1L..1001L).toList(), provider.moveCalls.flatMap { it.first }.sorted())
    }

    private suspend fun seed(): Triple<Long, Long, Long> {
        val inbox = folder("INBOX", FolderRole.INBOX)
        val archive = folder("Archive", FolderRole.ARCHIVE)
        val trash = folder("Trash", FolderRole.TRASH)
        messages.insertIgnoringDuplicates(listOf(msg(inbox, 10), msg(inbox, 11)))
        return Triple(inbox, archive, trash)
    }

    @Test
    fun markReadUpdatesServerThenLocalRows() = runTest {
        seed()
        assertEquals(MessageActionResult.Ok, repo.setRead(listOf(1, 2), true))
        assertEquals(listOf(listOf(10L, 11L)), provider.flagCalls)
        assertTrue(messages.rows.all { it.isRead })
    }

    @Test
    fun serverFailureLeavesLocalRowsUntouched() = runTest {
        seed()
        provider.flagResult = MailResult.Failure(MailError.Network("x"))
        assertEquals(MessageActionResult.Failed(MailError.Network("x")), repo.setStarred(listOf(1), true))
        assertTrue(messages.rows.none { it.isStarred })
    }

    @Test
    fun partialUidResponseUpdatesOnlyConfirmedMessagesAndHidesMissingOnes() = runTest {
        seed()
        provider.flagResult = MailResult.Success(setOf(10L, 999L))

        val result = repo.setRead(listOf(1, 2), true)

        assertEquals(MessageActionResult.Partial(1, 2, missingMessages = 1), result)
        assertTrue(messages.rows.first { it.uid == 10L }.isRead)
        val missing = messages.rows.first { it.uid == 11L }
        assertTrue(!missing.isRead)
        assertNotNull(missing.removedAtMillis)
    }

    @Test
    fun emptyUidResponseDoesNotUpdateFlagsAndMarksRowsMissing() = runTest {
        seed()
        provider.flagResult = MailResult.Success(emptySet())

        val result = repo.setRead(listOf(1, 2), true)

        assertEquals(MessageActionResult.Missing(2), result)
        assertTrue(messages.rows.all { !it.isRead && it.removedAtMillis != null })
    }

    @Test
    fun archiveMovesToArchiveFolderAndHidesMessages() = runTest {
        seed()
        assertEquals(MessageActionResult.Ok, repo.moveToRole(listOf(1, 2), FolderRole.ARCHIVE))
        assertEquals(listOf(listOf(10L, 11L) to "Archive"), provider.moveCalls)
        assertTrue(messages.rows.all { it.removedAtMillis != null })
    }

    @Test
    fun deleteMovesToTrash() = runTest {
        seed()
        repo.moveToRole(listOf(1), FolderRole.TRASH)
        assertEquals(listOf(listOf(10L) to "Trash"), provider.moveCalls)
        assertNotNull(messages.rows.first { it.id == 1L }.removedAtMillis)
        assertNull(messages.rows.first { it.id == 2L }.removedAtMillis)
    }

    @Test
    fun missingTargetFolderIsReportedWithoutTouchingTheServer() = runTest {
        val inbox = folder("INBOX", FolderRole.INBOX)
        messages.insertIgnoringDuplicates(listOf(msg(inbox, 10)))
        assertEquals(MessageActionResult.NoTargetFolder(FolderRole.ARCHIVE), repo.moveToRole(listOf(1), FolderRole.ARCHIVE))
        assertTrue(provider.moveCalls.isEmpty())
        assertNull(messages.rows[0].removedAtMillis)
    }

    @Test
    fun messagesAlreadyInTheTargetFolderAreSkipped() = runTest {
        val (_, archive, _) = seed()
        messages.insertIgnoringDuplicates(listOf(msg(archive, 20)))
        assertEquals(MessageActionResult.Ok, repo.moveToRole(listOf(3), FolderRole.ARCHIVE))
        assertTrue(provider.moveCalls.isEmpty())
    }

    @Test
    fun moveToFolderMovesAndHidesMessages() = runTest {
        val (_, archive, _) = seed()
        val target = folders.getById(archive)!!
        assertEquals(MessageActionResult.Ok, repo.moveToFolder(listOf(1, 2), target))
        assertEquals(listOf(listOf(10L, 11L) to "Archive"), provider.moveCalls)
        assertTrue(messages.rows.all { it.removedAtMillis != null })
    }

    @Test
    fun moveToFolderRejectsAnotherAccountWithoutTouchingTheServer() = runTest {
        seed()
        val other = FolderEntity(id = 99, accountId = "b", remoteName = "X", displayName = "X", role = FolderRole.CUSTOM)
        assertTrue(repo.moveToFolder(listOf(1), other) is MessageActionResult.Failed)
        assertTrue(provider.moveCalls.isEmpty())
        assertTrue(messages.rows.all { it.removedAtMillis == null })
    }

    @Test
    fun partialBatchResultReportsCompletedMessagesAndLeavesFailedBatchUnchanged() = runTest {
        val (_, archive, _) = seed()
        messages.insertIgnoringDuplicates(listOf(msg(archive, 20)))
        provider.flagFailureOnCall = 2

        val result = repo.setRead(listOf(1, 2, 3), true)

        assertEquals(
            MessageActionResult.Partial(2, 3, MailError.Network("x")),
            result,
        )
        assertTrue(messages.rows.filter { it.id < 3 }.all { it.isRead })
        assertTrue(!messages.rows.first { it.id == 3L }.isRead)
    }
}
