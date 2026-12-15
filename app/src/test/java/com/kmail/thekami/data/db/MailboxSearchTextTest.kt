package com.kmail.thekami.data.db

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MailboxSearchTextTest {
    @Test fun normalizesAccentedCaseAndEquivalentUnicodeEncodings() {
        assertEquals("überblick", normalizeMailboxSearch("U\u0308BERBLICK"))
        val headers = mailboxSearchHeaders("ÜBERBLICK", "user@example.org", "Élodie")
        assertTrue(normalizeMailboxSearch("überblick") in headers)
        assertTrue(normalizeMailboxSearch("ÉLODIE") in headers)
    }

    @Test fun handlesCommonGermanAndGreekCaseVariants() {
        assertEquals(normalizeMailboxSearch("STRASSE"), normalizeMailboxSearch("Straße"))
        assertEquals(normalizeMailboxSearch("ΟΣ"), normalizeMailboxSearch("οσ"))
    }
}
