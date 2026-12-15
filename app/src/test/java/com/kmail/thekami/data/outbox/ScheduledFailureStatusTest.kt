package com.kmail.thekami.data.outbox

import com.kmail.thekami.domain.mail.MailError
import org.junit.Assert.assertEquals
import org.junit.Test

class ScheduledFailureStatusTest {
    @Test fun knownPreSubmissionFailuresAreNotTreatedAsUncertain() {
        listOf(MailError.Authentication(), MailError.Tls(), MailError.Network(), MailError.Timeout()).forEach { error ->
            assertEquals(ScheduledSends.Status.FAILED, scheduledFailureStatus(error))
        }
    }

    @Test fun unconfirmedSubmissionRemainsUncertain() {
        assertEquals(ScheduledSends.Status.UNCERTAIN, scheduledFailureStatus(MailError.DeliveryUncertain()))
    }
}
