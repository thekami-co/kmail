package com.kmail.thekami.data.repo

import com.kmail.thekami.data.db.FolderEntity
import com.kmail.thekami.data.db.MessageEntity
import com.kmail.thekami.domain.mail.MailError
import com.kmail.thekami.domain.mail.MailProvider
import com.kmail.thekami.domain.mail.MailResult
import com.kmail.thekami.domain.mail.ProviderSource
import com.kmail.thekami.domain.model.FolderRole
import java.nio.file.Files
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BodyPrefetcherTest {
    private val folders = FakeFolderDao()
    private val messages = FakeMessageDao()
    private val provider = FakeProvider()
    private val store = BodyStore(Files.createTempDirectory("bodies").toFile(), FakeCipher(), 10_000_000)
    private val prefetcher = BodyPrefetcher(
        object : ProviderSource {
            override suspend fun forAccount(accountId: String): MailProvider = provider
        },
        folders,
        messages,
        store,
    )

    private fun raw(text: String) = "From: a@b.com\r\nContent-Type: text/plain\r\n\r\n$text\r\n".toByteArray()

    private fun htmlRaw(html: String) = (
        "From: a@b.com\r\nSubject: Confirm Email\r\nContent-Type: text/html; charset=utf-8\r\n\r\n" +
            html + "\r\n"
        ).toByteArray()

    private suspend fun seed(count: Long = 3): Long {
        val inbox = folders.insert(
            FolderEntity(accountId = "a", remoteName = "INBOX", displayName = "INBOX", role = FolderRole.INBOX, uidValidity = 5),
        )
        messages.insertIgnoringDuplicates(
            (1L..count).map {
                MessageEntity(
                    accountId = "a", folderId = inbox, uidValidity = 5, uid = it * 10, subject = "s",
                    fromAddress = "a@b.com", snippet = "", receivedAtMillis = it,
                )
            },
        )
        return inbox
    }

    @Test
    fun storesBodiesAndFillsPreviews() = runTest {
        seed()
        provider.batch = MailResult.Success(mapOf(10L to raw("one"), 20L to raw("two  words"), 30L to raw("three")))
        prefetcher.prefetchInbox("a")
        assertTrue((1L..3L).all { store.has(it) })
        assertEquals(listOf("one", "two words", "three"), messages.rows.sortedBy { it.id }.map { it.snippet })
    }

    @Test
    fun skipsMessagesThatAreAlreadyStored() = runTest {
        seed()
        store.put(3, raw("old"))
        provider.batch = MailResult.Success(mapOf(10L to raw("one"), 20L to raw("two")))
        prefetcher.prefetchInbox("a")
        assertEquals(1, provider.batchCalls.size)
        assertEquals(setOf(10L, 20L), provider.batchCalls[0].toSet())
    }

    @Test
    fun requestsOnlyTheNewestFifteenLiveMessages() = runTest {
        seed(count = 30)
        messages.markRemoved(listOf(30L), 1L)

        prefetcher.prefetchInbox("a")

        assertEquals((29L downTo 15L).map { it * 10 }, provider.batchCalls.single())
    }

    @Test
    fun findsACodeInMailThatWasAlreadySynced() = runTest {
        seed(count = 2)
        store.put(2, htmlRaw("<div>Enter this confirmation code:</div><div>731904</div>"))
        provider.batch = MailResult.Success(emptyMap())

        prefetcher.prefetchInbox("a")

        val synced = messages.rows.first { it.id == 2L }
        assertEquals("731904", synced.verificationCode)
        assertTrue(synced.verificationScanned)
        assertTrue(messages.listUnscannedForVerification(synced.folderId, 5, 10).none { it.id == 2L })
    }

    @Test
    fun leavesUnclearMailWithoutACode() = runTest {
        seed(count = 1)
        store.put(1, htmlRaw("<div>Your order number is 731904.</div>"))
        provider.batch = MailResult.Success(emptyMap())

        prefetcher.prefetchInbox("a")

        assertEquals(null, messages.rows.single().verificationCode)
        assertTrue(messages.rows.single().verificationScanned)
    }

    @Test
    fun fillsMissingPreviewWithoutReScanningAnIndexedCode() = runTest {
        seed(count = 1)
        messages.setVerificationCode(1, "731904")
        store.put(1, raw("Cached body"))

        prefetcher.prefetchInbox("a")

        val message = messages.rows.single()
        assertEquals("Cached body", message.snippet)
        assertEquals("731904", message.verificationCode)
    }

    @Test
    fun aFailedDownloadStoresNothing() = runTest {
        seed()
        provider.batch = MailResult.Failure(MailError.Network("x"))
        prefetcher.prefetchInbox("a")
        assertFalse(store.has(1))
        assertTrue(messages.rows.all { it.snippet.isEmpty() })
    }
}
