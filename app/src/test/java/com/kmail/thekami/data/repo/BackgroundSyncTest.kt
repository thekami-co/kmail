package com.kmail.thekami.data.repo

import com.kmail.thekami.domain.mail.MailResult
import com.kmail.thekami.domain.model.Account
import com.kmail.thekami.domain.model.AccountSettings
import com.kmail.thekami.domain.model.AuthMethod
import com.kmail.thekami.domain.model.ConnectionSecurity
import com.kmail.thekami.domain.model.FolderRole
import com.kmail.thekami.domain.model.FolderSnapshot
import com.kmail.thekami.domain.model.RemoteFlags
import com.kmail.thekami.domain.model.RemoteFolder
import com.kmail.thekami.domain.model.ServerEndpoint
import com.kmail.thekami.sync.BackgroundSync
import com.kmail.thekami.sync.NewMailNotifier
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackgroundSyncTest {
    @Test
    fun backgroundRunReconcilesRemoteReadAndStarChanges() = runTest {
        val folders = FakeFolderDao()
        val messages = FakeMessageDao()
        val provider = FakeProvider()
        val folderId = folders.insert(
            com.kmail.thekami.data.db.FolderEntity(
                accountId = "a",
                remoteName = "INBOX",
                displayName = "INBOX",
                role = FolderRole.INBOX,
                uidValidity = 5,
                lastSyncedAtMillis = 10,
            ),
        )
        messages.insertIgnoringDuplicates(
            listOf(
                com.kmail.thekami.data.db.MessageEntity(
                    accountId = "a",
                    folderId = folderId,
                    uidValidity = 5,
                    uid = 7,
                    subject = "cached",
                    fromAddress = "sender@example.com",
                    snippet = "",
                    receivedAtMillis = 7,
                    isRead = false,
                    isStarred = false,
                ),
            ),
        )
        provider.folders = MailResult.Success(listOf(RemoteFolder("INBOX", "INBOX", FolderRole.INBOX)))
        provider.onFetch = { MailResult.Success(FolderSnapshot(5, 8, emptyList())) }
        provider.flags = MailResult.Success(listOf(RemoteFlags(uid = 7, isRead = true, isStarred = true)))
        val operations = FolderOperationCoordinator()
        val sync = SyncRepository(
            object : com.kmail.thekami.domain.mail.ProviderSource {
                override suspend fun forAccount(accountId: String) = provider
            },
            folders,
            messages,
            operations,
        )
        val background = BackgroundSync(
            sync,
            folders,
            messages,
            object : NewMailNotifier {
                override fun notifyNew(
                    messages: List<com.kmail.thekami.data.db.MessageEntity>,
                    accounts: List<Account>,
                ) = Unit
            },
        )
        val endpoint = ServerEndpoint("mail.example.com", 993, ConnectionSecurity.SSL_TLS, AuthMethod.NORMAL_PASSWORD, "a")
        val account = Account("a", "a@example.com", "A", 0, AccountSettings(endpoint, endpoint), 0)

        assertTrue(background.run(listOf(account), notificationsEnabled = false))

        val updated = messages.rows.single()
        assertEquals(true, updated.isRead)
        assertEquals(true, updated.isStarred)

        provider.flags = MailResult.Success(listOf(RemoteFlags(uid = 7, isRead = false, isStarred = false)))
        assertTrue(background.run(listOf(account), notificationsEnabled = false))
        assertEquals(false, messages.rows.single().isRead)
        assertEquals(false, messages.rows.single().isStarred)
    }
}
