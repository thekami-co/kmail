package com.kmail.thekami.mail

import com.kmail.thekami.domain.mail.MailError
import com.kmail.thekami.data.diagnostics.AppDiagnostics
import com.kmail.thekami.domain.mail.MailResult
import kotlinx.coroutines.CancellationException

/** Only failures after calling the submission API can represent a lost delivery acknowledgment. */
internal inline fun <T> smtpSubmission(prepare: () -> T, submit: (T) -> Unit): MailResult<Unit> {
    var submitting = false
    return try {
        val request = prepare()
        submitting = true
        submit(request)
        MailResult.Success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        MailResult.Failure(if (submitting) MailError.DeliveryUncertain().also(AppDiagnostics::mailFailed) else e.toMailError())
    }
}
