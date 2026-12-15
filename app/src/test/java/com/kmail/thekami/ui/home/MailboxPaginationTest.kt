package com.kmail.thekami.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MailboxPaginationTest {
    @Test fun revealsCachedMailBeyondThePrevious500MessageLimit() {
        val cached = (1..501).toList()
        val limit = 500
        val rows = cached.take(mailboxQueryLimit(limit))
        assertEquals(500, rows.take(limit).size)
        assertTrue(hasMoreCachedMail(rows.size, limit))

        val expanded = nextMailboxLimit(limit)
        assertEquals(501, cached.take(expanded).last())
        assertFalse(hasMoreCachedMail(cached.size, expanded))
    }

    @Test fun exactlyOneFullPageDoesNotClaimMoreCachedMail() {
        assertFalse(hasMoreCachedMail(MAILBOX_PAGE_SIZE, MAILBOX_PAGE_SIZE))
    }
}
