package com.kmail.thekami.data.repo

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Archive and delete asked for inside the reader. The reader closes at once and leaves the request here.
 * The inbox picks it up, hides the message and offers Undo, exactly like a swipe.
 */
@Singleton
class ReaderMoves @Inject constructor(
    @ApplicationContext context: Context,
) {
    class Move(val id: Long, val archive: Boolean)

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val pending = ArrayDeque<Move>().apply {
        prefs.getString(KEY_PENDING, null).orEmpty().split(';').forEach { encoded ->
            val parts = encoded.split(',')
            val id = parts.getOrNull(0)?.toLongOrNull()
            val archive = parts.getOrNull(1)?.toBooleanStrictOrNull()
            if (id != null && id > 0L && archive != null) add(Move(id, archive))
        }
    }

    @Synchronized
    fun post(id: Long, archive: Boolean) {
        pending.addLast(Move(id, archive))
        persist()
    }

    @Synchronized
    fun take(): List<Move> {
        val all = pending.toList()
        pending.clear()
        persist()
        return all
    }

    private fun persist() {
        prefs.edit().putString(
            KEY_PENDING,
            pending.joinToString(";") { "${it.id},${it.archive}" },
        ).apply()
    }

    private companion object {
        const val PREFS = "kmail_reader_moves"
        const val KEY_PENDING = "pending"
    }
}
