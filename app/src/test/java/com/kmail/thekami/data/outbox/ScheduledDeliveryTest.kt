package com.kmail.thekami.data.outbox

import com.kmail.thekami.data.outbox.ScheduledSends.Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScheduledDeliveryTest {
    @Test fun currentQueuedWorkCanClaimDelivery() {
        assertEquals(Status.SENDING, claimStatus(Status.QUEUED, true, false))
    }

    @Test fun workCannotSendAgainAfterInterruption() {
        assertEquals(Status.UNCERTAIN, claimStatus(Status.SENDING, true, false))
        assertEquals(Status.UNCERTAIN, claimStatus(Status.QUEUED, true, true))
    }

    @Test fun staleWorkAndTerminalRecordsCannotClaimDelivery() {
        assertNull(claimStatus(Status.QUEUED, false, false))
        assertNull(claimStatus(Status.FAILED, true, false))
        assertNull(claimStatus(Status.UNCERTAIN, true, false))
    }
}
