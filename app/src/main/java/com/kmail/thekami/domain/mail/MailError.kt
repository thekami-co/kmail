package com.kmail.thekami.domain.mail

/**
 * Provider-independent failure categories.
 * [detail] must never contain credentials, tokens or message content.
 */
sealed interface MailError {
    val detail: String?

    data class Network(override val detail: String? = null) : MailError
    data class Timeout(override val detail: String? = null) : MailError
    data class Authentication(override val detail: String? = null) : MailError
    data class Tls(override val detail: String? = null) : MailError
    data class Protocol(override val detail: String? = null) : MailError
    data class Unsupported(override val detail: String? = null) : MailError
    /** A non-atomic server operation may have applied only some of its steps. */
    data class Indeterminate(override val detail: String? = null) : MailError
    /** Submission began but the server did not confirm the outcome. Do not retry automatically. */
    data class DeliveryUncertain(override val detail: String? = null) : MailError
    data class Unknown(override val detail: String? = null) : MailError
}
