package com.kmail.thekami.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MessageDao {
    @Query(
        "SELECT * FROM messages " +
            "WHERE folderId = :folderId AND uidValidity = :uidValidity AND removedAtMillis IS NULL " +
            "ORDER BY receivedAtMillis DESC LIMIT :limit",
    )
    fun observeFolder(folderId: Long, uidValidity: Long, limit: Int): Flow<List<MessageEntity>>

    @Query(
        "SELECT * FROM messages " +
            "WHERE accountId = :accountId AND folderId = :folderId " +
            "AND uidValidity = :uidValidity AND uid = :uid",
    )
    suspend fun findByKey(
        accountId: String,
        folderId: Long,
        uidValidity: Long,
        uid: Long,
    ): MessageEntity?

    /** Duplicates (same account, folder, UIDVALIDITY, UID) are ignored by the unique index. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnoringDuplicates(messages: List<MessageEntity>): List<Long>

    @Query("UPDATE messages SET isRead = CASE WHEN openedReadPending THEN 1 ELSE :isRead END, isStarred = :isStarred WHERE id = :id")
    suspend fun updateFlags(id: Long, isRead: Boolean, isStarred: Boolean)

    @Query("UPDATE messages SET isRead = 1, openedReadPending = 1 WHERE id = :id AND isRead = 0 AND removedAtMillis IS NULL")
    suspend fun queueOpenedRead(id: Long): Int

    @Query("UPDATE messages SET openedReadPending = 0 WHERE id = :id AND openedReadPending = 1")
    suspend fun acknowledgeOpenedRead(id: Long)

    @Query("UPDATE messages SET isRead = COALESCE(:isRead, isRead), isStarred = COALESCE(:isStarred, isStarred), " +
        "openedReadPending = CASE WHEN :isRead IS NULL THEN openedReadPending ELSE 0 END WHERE id = :id")
    suspend fun applyUserFlags(id: Long, isRead: Boolean?, isStarred: Boolean?)

    @Query("UPDATE messages SET removedAtMillis = :nowMillis WHERE id IN (:ids)")
    suspend fun markRemoved(ids: List<Long>, nowMillis: Long)

    /** Called when the server reports a new UIDVALIDITY: old UIDs no longer identify anything. */
    @Query("DELETE FROM messages WHERE folderId = :folderId AND uidValidity != :currentUidValidity")
    suspend fun deleteStaleValidity(folderId: Long, currentUidValidity: Long)

    @Query("DELETE FROM messages WHERE folderId = :folderId")
    suspend fun deleteByFolder(folderId: Long)

    @Query("SELECT MAX(uid) FROM messages WHERE folderId = :folderId AND uidValidity = :uidValidity")
    suspend fun maxUid(folderId: Long, uidValidity: Long): Long?

    @Query(
        "SELECT m.* FROM messages m JOIN folders f ON f.id = m.folderId " +
            "WHERE m.folderId = :folderId AND m.uidValidity = f.uidValidity AND m.removedAtMillis IS NULL " +
            "ORDER BY m.receivedAtMillis DESC, m.uid DESC, m.id DESC LIMIT :limit",
    )
    fun observeInFolder(folderId: Long, limit: Int): Flow<List<MessageEntity>>

    @Query(
        "SELECT m.* FROM messages m JOIN folders f ON f.id = m.folderId " +
            "WHERE f.role = 'INBOX' AND m.uidValidity = f.uidValidity AND m.removedAtMillis IS NULL " +
            "ORDER BY m.receivedAtMillis DESC, m.uid DESC, m.id DESC LIMIT :limit",
    )
    fun observeUnifiedInbox(limit: Int): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE id = :id")
    suspend fun getById(id: Long): MessageEntity?

    @Query("UPDATE messages SET snippet = :snippet, searchSnippet = :searchSnippet WHERE id = :id")
    suspend fun updateSnippet(id: Long, snippet: String, searchSnippet: String = normalizeMailboxSearch(snippet))

    /** Null clears a stale code. Also records that the body was examined. */
    @Query("UPDATE messages SET verificationCode = :code, verificationScanned = 1 WHERE id = :id")
    suspend fun setVerificationCode(id: Long, code: String?)

    @Query(
        "SELECT * FROM messages WHERE folderId = :folderId AND uidValidity = :uidValidity " +
            "AND removedAtMillis IS NULL AND verificationScanned = 0 " +
            "ORDER BY receivedAtMillis DESC, uid DESC LIMIT :limit",
    )
    suspend fun listUnscannedForVerification(folderId: Long, uidValidity: Long, limit: Int): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE id IN (:ids)")
    suspend fun getByIds(ids: List<Long>): List<MessageEntity>

    @Query("SELECT COALESCE(MAX(id), 0) FROM messages")
    suspend fun maxId(): Long

    @Query(
        "SELECT m.* FROM messages m JOIN folders f ON f.id = m.folderId " +
            "WHERE f.role = 'INBOX' AND m.id > :afterId AND m.isRead = 0 AND m.removedAtMillis IS NULL " +
            "AND m.uidValidity = f.uidValidity ORDER BY m.receivedAtMillis DESC",
    )
    suspend fun newUnreadInbox(afterId: Long): List<MessageEntity>

    @Query("SELECT MIN(uid) FROM messages WHERE folderId = :folderId AND uidValidity = :uidValidity")
    suspend fun minUid(folderId: Long, uidValidity: Long): Long?

    @Query(
        "SELECT * FROM messages WHERE folderId = :folderId AND uidValidity = :uidValidity " +
            "AND removedAtMillis IS NULL ORDER BY receivedAtMillis DESC, uid DESC LIMIT :limit",
    )
    suspend fun listNewestLive(folderId: Long, uidValidity: Long, limit: Int): List<MessageEntity>

    /** One bounded page of live rows, ordered by UID, for reconciliation without loading everything. */
    @Query(
        "SELECT * FROM messages WHERE folderId = :folderId AND uidValidity = :uidValidity " +
            "AND removedAtMillis IS NULL AND uid > :afterUid ORDER BY uid ASC LIMIT :limit",
    )
    suspend fun listLiveAfter(folderId: Long, uidValidity: Long, afterUid: Long, limit: Int): List<MessageEntity>

    @Query(
        "SELECT fromAddress AS address, MAX(fromName) AS name FROM messages " +
            "WHERE fromAddress LIKE '%' || :q || '%' OR fromName LIKE '%' || :q || '%' " +
            "GROUP BY fromAddress ORDER BY COUNT(*) DESC LIMIT :limit",
    )
    suspend fun suggestSenders(q: String, limit: Int): List<AddressSuggestion>

    @Query(
        "SELECT m.* FROM messages m JOIN folders f ON f.id = m.folderId " +
            "WHERE m.isStarred = 1 AND m.uidValidity = f.uidValidity AND m.removedAtMillis IS NULL " +
            "AND f.role NOT IN ('TRASH', 'SPAM') ORDER BY m.receivedAtMillis DESC, m.uid DESC, m.id DESC LIMIT :limit",
    )
    fun observeStarred(limit: Int): Flow<List<MessageEntity>>

    @Query(
        "SELECT m.* FROM messages m JOIN folders f ON f.id = m.folderId " +
            "WHERE f.role = 'INBOX' AND m.isRead = 0 AND m.uidValidity = f.uidValidity AND m.removedAtMillis IS NULL " +
            "ORDER BY m.receivedAtMillis DESC, m.uid DESC, m.id DESC LIMIT :limit",
    )
    fun observeUnreadInbox(limit: Int): Flow<List<MessageEntity>>

    @Query(
        "SELECT m.folderId AS folderId, COUNT(*) AS count FROM messages m " +
            "JOIN folders f ON f.id = m.folderId " +
            "WHERE f.role = 'INBOX' AND m.uidValidity = f.uidValidity " +
            "AND m.isRead = 0 AND m.removedAtMillis IS NULL GROUP BY m.folderId",
    )
    fun observeUnreadCounts(): Flow<List<FolderUnread>>

    // Apply options before LIMIT so a sparse filter or oldest-first order can reach the
    // entire cache. Keep the indexed, simple newest-first queries for the default path.
    @Query(
        """
        SELECT m.* FROM messages m JOIN folders f ON f.id = m.folderId
        WHERE m.uidValidity = f.uidValidity AND m.removedAtMillis IS NULL
          AND ((:folderId IS NOT NULL AND m.folderId = :folderId)
            OR (:folderId IS NULL AND :starredMailbox = 1 AND m.isStarred = 1 AND f.role NOT IN ('TRASH', 'SPAM'))
            OR (:folderId IS NULL AND :starredMailbox = 0 AND f.role = 'INBOX' AND (:unreadMailbox = 0 OR m.isRead = 0)))
          AND (:q = '' OR instr(m.searchHeaders, :q) > 0 OR instr(m.searchSnippet, :q) > 0)
          AND (:filter != 'UNREAD' OR m.isRead = 0)
          AND (:filter != 'STARRED' OR m.isStarred = 1)
          AND (:filter != 'ATTACHMENTS' OR m.hasAttachments = 1)
        ORDER BY CASE :sort WHEN 'UNREAD_FIRST' THEN m.isRead WHEN 'READ_FIRST' THEN 1 - m.isRead ELSE 0 END,
                 CASE WHEN :sort = 'OLDEST' THEN m.receivedAtMillis END ASC,
                 m.receivedAtMillis DESC, m.uid DESC, m.id DESC
        LIMIT :limit OFFSET :skip
        """,
    )
    suspend fun mailboxSlice(
        folderId: Long?, starredMailbox: Boolean, unreadMailbox: Boolean,
        q: String, filter: String, sort: String, limit: Int, skip: Int,
    ): List<MessageEntity>

    // Search runs in Room over every cached row, not only the newest list page.
    @Query(
        "SELECT m.* FROM messages m JOIN folders f ON f.id = m.folderId " +
            "WHERE f.role = 'INBOX' AND m.uidValidity = f.uidValidity AND m.removedAtMillis IS NULL " +
            "AND (instr(m.searchHeaders, :q) > 0 OR instr(m.searchSnippet, :q) > 0) " +
            "ORDER BY m.receivedAtMillis DESC, m.uid DESC, m.id DESC LIMIT :limit",
    )
    fun searchUnifiedInbox(q: String, limit: Int): Flow<List<MessageEntity>>

    @Query(
        "SELECT m.* FROM messages m JOIN folders f ON f.id = m.folderId " +
            "WHERE m.isStarred = 1 AND m.uidValidity = f.uidValidity AND m.removedAtMillis IS NULL " +
            "AND f.role NOT IN ('TRASH', 'SPAM') " +
            "AND (instr(m.searchHeaders, :q) > 0 OR instr(m.searchSnippet, :q) > 0) " +
            "ORDER BY m.receivedAtMillis DESC, m.uid DESC, m.id DESC LIMIT :limit",
    )
    fun searchStarred(q: String, limit: Int): Flow<List<MessageEntity>>

    @Query(
        "SELECT m.* FROM messages m JOIN folders f ON f.id = m.folderId " +
            "WHERE f.role = 'INBOX' AND m.isRead = 0 AND m.uidValidity = f.uidValidity AND m.removedAtMillis IS NULL " +
            "AND (instr(m.searchHeaders, :q) > 0 OR instr(m.searchSnippet, :q) > 0) " +
            "ORDER BY m.receivedAtMillis DESC, m.uid DESC, m.id DESC LIMIT :limit",
    )
    fun searchUnreadInbox(q: String, limit: Int): Flow<List<MessageEntity>>

    @Query(
        "SELECT m.* FROM messages m JOIN folders f ON f.id = m.folderId " +
            "WHERE m.folderId = :folderId AND m.uidValidity = f.uidValidity AND m.removedAtMillis IS NULL " +
            "AND (instr(m.searchHeaders, :q) > 0 OR instr(m.searchSnippet, :q) > 0) " +
            "ORDER BY m.receivedAtMillis DESC, m.uid DESC, m.id DESC LIMIT :limit",
    )
    fun searchFolder(folderId: Long, q: String, limit: Int): Flow<List<MessageEntity>>

    @Query(
        "SELECT m.* FROM messages m JOIN folders f ON f.id = m.folderId " +
            "WHERE m.accountId = :accountId AND m.receivedAtMillis BETWEEN :fromMillis AND :toMillis " +
            "AND m.uidValidity = f.uidValidity AND m.removedAtMillis IS NULL " +
            "AND f.role NOT IN ('TRASH', 'SPAM', 'DRAFTS') " +
            "ORDER BY m.receivedAtMillis DESC LIMIT 500",
    )
    suspend fun threadCandidates(accountId: String, fromMillis: Long, toMillis: Long): List<MessageEntity>

    @Query(
        "SELECT id FROM messages WHERE folderId = :folderId AND uidValidity = :uidValidity AND removedAtMillis IS NULL " +
            "AND (receivedAtMillis < :time OR (receivedAtMillis = :time AND uid < :uid)) " +
            "ORDER BY receivedAtMillis DESC, uid DESC LIMIT 1",
    )
    suspend fun olderThan(folderId: Long, uidValidity: Long, time: Long, uid: Long): Long?

    @Query(
        "SELECT id FROM messages WHERE folderId = :folderId AND uidValidity = :uidValidity AND removedAtMillis IS NULL " +
            "AND (receivedAtMillis > :time OR (receivedAtMillis = :time AND uid > :uid)) " +
            "ORDER BY receivedAtMillis ASC, uid ASC LIMIT 1",
    )
    suspend fun newerThan(folderId: Long, uidValidity: Long, time: Long, uid: Long): Long?
}
