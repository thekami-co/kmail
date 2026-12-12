package com.kmail.thekami.mail

import jakarta.mail.Session
import jakarta.mail.internet.MimeMessage
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Properties

class MessageMapperTest {
    @Test
    fun headerMappingRetainsRfcThreadingHeaders() {
        val message = MimeMessage(Session.getInstance(Properties())).apply {
            setHeader("Message-ID", "<reply@example.com>")
            setHeader("In-Reply-To", "<parent@example.com>")
            setHeader("References", "<root@example.com> <parent@example.com>")
        }

        val header = MessageMapper.toHeader(1, message)

        assertEquals("<reply@example.com>", header.messageIdHeader)
        assertEquals("<parent@example.com>", header.inReplyToHeader)
        assertEquals("<root@example.com> <parent@example.com>", header.referencesHeader)
    }
}
