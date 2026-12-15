package com.kmail.thekami.ui.home

import com.kmail.thekami.domain.mail.MailError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class MailboxSyncStatus(val running: Boolean = false, val error: MailError? = null)

/** Main-thread-owned status for the selected mailbox, separate from account-wide refresh. */
internal class MailboxSyncTracker {
    private var request = 0L
    private val _status = MutableStateFlow(MailboxSyncStatus())
    val status = _status.asStateFlow()

    fun clear() {
        request++
        _status.value = MailboxSyncStatus()
    }

    fun begin(): Long {
        val token = ++request
        _status.value = MailboxSyncStatus(running = true)
        return token
    }

    fun isCurrent(token: Long): Boolean = token == request

    fun finish(token: Long, error: MailError?) {
        if (isCurrent(token)) _status.value = MailboxSyncStatus(error = error)
    }
}
