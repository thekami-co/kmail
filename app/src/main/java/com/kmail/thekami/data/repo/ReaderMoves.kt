package com.kmail.thekami.data.repo

import javax.inject.Inject
import javax.inject.Singleton

/**
 * Archive and delete asked for inside the reader. The reader closes at once and leaves the request here.
 * The inbox picks it up, hides the message and offers Undo, exactly like a swipe.
 */
@Singleton
class ReaderMoves @Inject constructor() {
    class Move(val id: Long, val archive: Boolean)

    private val pending = ArrayDeque<Move>()

    @Synchronized
    fun post(id: Long, archive: Boolean) {
        pending.addLast(Move(id, archive))
    }

    @Synchronized
    fun take(): List<Move> {
        val all = pending.toList()
        pending.clear()
        return all
    }
}
