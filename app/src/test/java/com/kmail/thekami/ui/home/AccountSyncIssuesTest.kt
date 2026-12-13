package com.kmail.thekami.ui.home

import com.kmail.thekami.domain.mail.MailError
import com.kmail.thekami.domain.model.Account
import com.kmail.thekami.domain.model.AccountSettings
import com.kmail.thekami.domain.model.ServerEndpoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountSyncIssuesTest {
    private fun account(id: String) = Account(
        id = id,
        emailAddress = "$id@example.com",
        displayName = id,
        colorArgb = 0,
        settings = AccountSettings(
            imap = ServerEndpoint("imap.$id.example", 993, com.kmail.thekami.domain.model.ConnectionSecurity.SSL_TLS, com.kmail.thekami.domain.model.AuthMethod.NORMAL_PASSWORD, id),
            smtp = ServerEndpoint("smtp.$id.example", 465, com.kmail.thekami.domain.model.ConnectionSecurity.SSL_TLS, com.kmail.thekami.domain.model.AuthMethod.NORMAL_PASSWORD, id),
        ),
        createdAtMillis = 0,
    )

    @Test
    fun failuresKeepTheAccountTheyBelongToAndSuccessfulAccountsStayUsable() {
        val accounts = listOf(account("work"), account("personal"), account("archive"))
        val issues = accountSyncIssues(
            accounts,
            listOf(MailError.Network("timeout"), null, MailError.Authentication("expired")),
        )

        assertEquals(listOf("work", "archive"), issues.map { it.accountId })
        assertEquals("work@example.com", issues.first().emailAddress)
        assertTrue(issues.first().error is MailError.Network)
        assertTrue(issues.last().error is MailError.Authentication)
    }

    @Test
    fun noFailuresProducesNoBanners() {
        assertEquals(emptyList<AccountSyncIssue>(), accountSyncIssues(listOf(account("work")), listOf(null)))
    }
}
