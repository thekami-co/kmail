package com.kmail.thekami.mail

import com.kmail.thekami.domain.model.ConnectionSecurity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainAutoconfigTest {
    private val domain = "example.org"
    private val email = "reader@example.org"
    private val xml = """
        <clientConfig><emailProvider id="example.org"><domain>example.org</domain>
          <incomingServer type="imap"><hostname>mail.example.org</hostname><port>993</port>
            <socketType>SSL</socketType><authentication>password-cleartext</authentication>
            <username>%EMAILADDRESS%</username></incomingServer>
          <outgoingServer type="smtp"><hostname>smtp.example.org</hostname><port>587</port>
            <socketType>STARTTLS</socketType><authentication>password-cleartext</authentication>
            <username>%EMAILLOCALPART%</username></outgoingServer>
        </emailProvider></clientConfig>
    """.trimIndent()

    @Test fun requestsOnlyDomainOwnedHttpsWithoutAddressOrQuery() {
        val urls = discoveryUrls(domain)
        assertEquals(listOf(
            "https://example.org/.well-known/autoconfig/mail/config-v1.1.xml",
            "https://autoconfig.example.org/mail/config-v1.1.xml",
        ), urls)
        assertTrue(discoveryUrls("example.org/path").isEmpty())
        assertTrue(discoveryUrls("127.0.0.1").isEmpty())
    }

    @Test fun substitutesUsernamesLocallyAndKeepsStrictTls() {
        val settings = parseDomainAutoconfig(xml, domain, email)
        assertNotNull(settings)
        assertEquals(email, settings!!.imap.username)
        assertEquals("reader", settings.smtp.username)
        assertEquals(ConnectionSecurity.SSL_TLS, settings.imap.security)
        assertEquals(ConnectionSecurity.STARTTLS, settings.smtp.security)
    }

    @Test fun ignoresCrossDomainInsecureOrUnsupportedConfigurations() {
        assertNull(parseDomainAutoconfig(xml.replace("mail.example.org", "mail.notexample.org"), domain, email))
        assertNull(parseDomainAutoconfig(xml.replace("STARTTLS", "plain"), domain, email))
        assertNull(parseDomainAutoconfig(xml.replace("password-cleartext", "OAuth2"), domain, email))
        assertNull(parseDomainAutoconfig(xml.replace("<domain>example.org", "<domain>wrong.org"), domain, email))
    }
}
