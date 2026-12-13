package com.kmail.thekami.mail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImapUidWindowTest {
    @Test fun missingAnchorCanCatchUpAcrossLargeGapsWithoutSkippingTheFirstNewUid() {
        val uids = listOf(5L, 10L, 100_000L, 4_294_967_295L)
        assertEquals(3, firstSequenceAfterUid(uids.size, 11L) { uids[it - 1] })
        assertEquals(4, firstSequenceAfterUid(uids.size, 100_000L) { uids[it - 1] })
        assertNull(firstSequenceAfterUid(uids.size, uids.last()) { uids[it - 1] })
    }

    @Test fun lookupCostDependsOnMailboxSizeNotUidDistance() {
        var calls = 0
        val first = firstSequenceAfterUid(1_000_000, 500_000_999L) { sequence ->
            calls++
            sequence * 1_000L
        }
        assertEquals(500_001, first)
        assertTrue(calls <= 21)
        assertNull(firstSequenceAfterUid(0, 1L) { error("empty mailbox") })
    }
}
