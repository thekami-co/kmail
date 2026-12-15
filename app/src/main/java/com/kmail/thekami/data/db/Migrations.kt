package com.kmail.thekami.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Adds provider and Gmail ID mapping for legacy databases. */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE accounts ADD COLUMN providerType TEXT NOT NULL DEFAULT 'IMAP'")
        db.execSQL("CREATE TABLE IF NOT EXISTS `gmail_ids` (`accountId` TEXT NOT NULL, `uid` INTEGER NOT NULL, `gmailId` TEXT NOT NULL, PRIMARY KEY(`accountId`, `uid`), FOREIGN KEY(`accountId`) REFERENCES `accounts`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_gmail_ids_accountId_gmailId` ON `gmail_ids` (`accountId`, `gmailId`)")
    }
}

/** Deletes legacy Gmail API accounts (cascading credentials/folders/messages) and drops ID mappings. */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS removed_legacy_accounts (id TEXT NOT NULL PRIMARY KEY)")
        db.execSQL("INSERT OR IGNORE INTO removed_legacy_accounts SELECT id FROM accounts WHERE providerType = 'GMAIL'")
        db.execSQL("DELETE FROM accounts WHERE providerType = 'GMAIL'")
        db.execSQL("DROP TABLE IF EXISTS gmail_ids")
    }
}

/** Persists RFC 5322 threading headers for accurate conversation grouping. */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE messages ADD COLUMN inReplyToHeader TEXT")
        db.execSQL("ALTER TABLE messages ADD COLUMN referencesHeader TEXT")
    }
}

/** Tracks repeated omissions so one inconsistent LIST response cannot purge cached mail. */
val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE folders ADD COLUMN remoteMissingCount INTEGER NOT NULL DEFAULT 0")
    }
}

val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE messages ADD COLUMN openedReadPending INTEGER NOT NULL DEFAULT 0")
    }
}

/** Caches a verified one-time code found on this device, so the inbox can show it later. */
val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE messages ADD COLUMN verificationCode TEXT")
        db.execSQL("ALTER TABLE messages ADD COLUMN verificationScanned INTEGER NOT NULL DEFAULT 0")
    }
}

/** Backfill the Unicode search keys for cached mail, including when upgrading offline. */
val MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE messages ADD COLUMN searchHeaders TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE messages ADD COLUMN searchSnippet TEXT NOT NULL DEFAULT ''")
        var afterId = Long.MIN_VALUE
        db.compileStatement("UPDATE messages SET searchHeaders = ?, searchSnippet = ? WHERE id = ?").use { update ->
            while (true) {
                val batch = db.query(
                    "SELECT id, subject, fromAddress, fromName, snippet FROM messages WHERE id > ? ORDER BY id LIMIT 250",
                    arrayOf(afterId),
                ).use { cursor ->
                    buildList {
                        while (cursor.moveToNext()) {
                            val senderName = if (cursor.isNull(3)) null else cursor.getString(3)
                            val headers = mailboxSearchHeaders(cursor.getString(1), cursor.getString(2), senderName)
                            val snippet = normalizeMailboxSearch(cursor.getString(4))
                            add(Triple(cursor.getLong(0), headers, snippet))
                        }
                    }
                }
                if (batch.isEmpty()) break
                for ((id, headers, snippet) in batch) {
                    update.bindString(1, headers)
                    update.bindString(2, snippet)
                    update.bindLong(3, id)
                    update.executeUpdateDelete()
                }
                afterId = batch.last().first
            }
        }
    }
}
