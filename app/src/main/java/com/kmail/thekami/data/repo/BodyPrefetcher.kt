package com.kmail.thekami.data.repo

import com.kmail.thekami.data.db.FolderDao
import com.kmail.thekami.data.db.MessageDao
import com.kmail.thekami.domain.mail.MailResult
import com.kmail.thekami.domain.mail.ProviderSource
import com.kmail.thekami.domain.model.FolderRole
import com.kmail.thekami.domain.model.RemoteFolder
import com.kmail.thekami.mail.MimeParser
import com.kmail.thekami.mail.VerificationCode
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Downloads the newest inbox messages in one connection, so they open instantly. Also fills list
 * previews and caches one-time codes found on this device, for mail already synced or just synced.
 */
@Singleton
class BodyPrefetcher @Inject constructor(
    private val providers: ProviderSource,
    private val folderDao: FolderDao,
    private val messageDao: MessageDao,
    private val bodies: BodyStore,
) {
    private val mutex = Mutex()

    suspend fun prefetchInbox(accountId: String) = mutex.withLock {
        val folder = folderDao.listByAccount(accountId).firstOrNull { it.role == FolderRole.INBOX } ?: return@withLock
        val validity = folder.uidValidity ?: return@withLock
        val newest = messageDao.listNewestLive(folder.id, validity, NETWORK_LIMIT)
        val toFetch = withContext(Dispatchers.IO) { newest.filter { !bodies.has(it.id) } }
        val fetched = if (toFetch.isEmpty()) {
            emptyMap()
        } else {
            val provider = providers.forAccount(accountId) ?: return@withLock
            val remote = RemoteFolder(folder.remoteName, folder.displayName, folder.role)
            (provider.fetchRawBatch(remote, validity, toFetch.map { it.uid }, MAX_EACH) as? MailResult.Success)
                ?.value ?: emptyMap()
        }
        // Already-synced mail is examined from the on-disk body without another download. Rows whose
        // body is still missing keep their place for a later refresh instead of blocking older mail.
        val unscanned = messageDao.listUnscannedForVerification(folder.id, validity, SCAN_WINDOW)
        val scan = withContext(Dispatchers.IO) {
            (newest + unscanned).distinctBy { it.id }
                .filter { bodies.has(it.id) || fetched.containsKey(it.uid) }
                .take(SCAN_LIMIT)
        }
        for (message in scan) {
            val downloaded = fetched[message.uid]
            if (downloaded != null) bodies.put(message.id, downloaded)
            if (message.verificationScanned && message.snippet.isNotBlank()) continue
            val raw = downloaded ?: bodies.get(message.id) ?: continue
            val (preview, code) = withContext(Dispatchers.Default) {
                try {
                    val parsed = MimeParser.parse(raw)
                    val preview = if (message.snippet.isBlank()) parsed.previewText() else ""
                    val code = if (message.verificationScanned) null else VerificationCode.find(parsed)
                    preview to code
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
            } ?: continue
            if (preview.isNotBlank()) messageDao.updateSnippet(message.id, preview)
            if (!message.verificationScanned) messageDao.setVerificationCode(message.id, code)
        }
    }

    private companion object {
        const val NETWORK_LIMIT = 15
        const val SCAN_WINDOW = 200
        const val SCAN_LIMIT = 40
        const val MAX_EACH = 2L * 1024 * 1024
    }
}
