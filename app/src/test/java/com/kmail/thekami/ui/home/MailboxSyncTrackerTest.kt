package com.kmail.thekami.ui.home

import com.kmail.thekami.domain.mail.MailError
import org.junit.Assert.assertEquals
import org.junit.Test

class MailboxSyncTrackerTest {
    @Test fun lateFailureDoesNotChangeTheCurrentFoldersProgressOrResult() {
        val tracker = MailboxSyncTracker()
        val old = tracker.begin()
        tracker.clear()
        val current = tracker.begin()

        tracker.finish(old, MailError.Network())
        assertEquals(MailboxSyncStatus(running = true), tracker.status.value)
        tracker.finish(current, null)
        tracker.finish(old, MailError.Timeout())
        assertEquals(MailboxSyncStatus(), tracker.status.value)
    }
}
