package com.kmail.thekami.mail

import com.kmail.thekami.domain.mail.MailError
import com.kmail.thekami.domain.mail.MailResult
import java.net.SocketTimeoutException
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertTrue
import org.junit.Test

class SmtpSubmissionTest {
    @Test fun timeoutBeforeSubmissionIsAnOrdinaryFailure() {
        val result = smtpSubmission<Unit>(prepare = { throw SocketTimeoutException() }) {
            error("Submission must not run if setup failed")
        }
        assertTrue((result as MailResult.Failure).error is MailError.Timeout)
    }

    @Test fun timeoutAfterAcceptingMessageDoesNotClaimSendFailed() {
        var submissions = 0
        val result = smtpSubmission(prepare = { Unit }) {
            submissions++
            throw SocketTimeoutException()
        }
        assertTrue((result as MailResult.Failure).error is MailError.DeliveryUncertain)
        assertTrue(submissions == 1)
    }

    @Test fun acknowledgedSubmissionSucceeds() {
        assertTrue(smtpSubmission(prepare = { Unit }) {} is MailResult.Success)
    }

    @Test(expected = CancellationException::class)
    fun cancellationStillPropagates() {
        smtpSubmission(prepare = { Unit }) { throw CancellationException() }
    }
}
