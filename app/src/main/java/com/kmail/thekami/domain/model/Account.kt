package com.kmail.thekami.domain.model

data class AccountSettings(
    val imap: ServerEndpoint,
    val smtp: ServerEndpoint,
)

/** Mail account connection type. */
enum class AccountProvider { IMAP }

data class Account(
    val id: String,
    val emailAddress: String,
    val displayName: String,
    val colorArgb: Int,
    val settings: AccountSettings,
    val createdAtMillis: Long,
    val provider: AccountProvider = AccountProvider.IMAP,
)
