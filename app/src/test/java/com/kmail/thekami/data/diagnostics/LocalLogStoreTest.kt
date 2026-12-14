package com.kmail.thekami.data.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalLogStoreTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun hidesCompleteAddressesBeforeStorage() {
        val file = temp.newFile()
        LocalLogStore(file).append(0, LogLevel.WARN,
            "From <Name+test@example.org>, to বাংলা@উদাহরণ.বাংলা and \"quoted name\"@[127.0.0.1].")
        assertEquals("From <[email hidden]>, to [email hidden] and [email hidden].", LocalLogStore(file).read().single().text)
        assertFalse(file.readText().contains("@"))
    }

    @Test fun crashSummaryDoesNotIncludeExceptionMessagesOrFrameFilenames() {
        val cause = IllegalArgumentException("token=private and subject=private").apply {
            stackTrace = arrayOf(StackTraceElement("com.kmail.thekami.Reader", "open", "private.java", 12))
        }
        val text = DiagnosticText.crashSummary(IllegalStateException("password=private", cause))
        assertTrue(text.contains("Reader.open:12"))
        assertFalse(text.contains("private"))
    }

    @Test fun retainsNewestCompleteEntriesWithinUtf8ByteCapAfterReopen() {
        val file = temp.newFile()
        val cap = 1024
        val store = LocalLogStore(file, cap)
        val body = "éব🙂".repeat(10)
        repeat(100) { i ->
            store.append(i.toLong(), LogLevel.ERROR, "$i:$body", sync = true)
            assertTrue(file.length() <= cap)
        }
        val reopened = LocalLogStore(file, cap)
        val records = reopened.read()
        assertEquals(99L, records.first().time)
        assertTrue(records.size > 1)
        assertTrue(records.last().time > 0)
        assertTrue(records.all { it.text == "${it.time}:$body" && it.level == LogLevel.ERROR })
        reopened.clear()
        assertTrue(LocalLogStore(file, cap).read().isEmpty())
    }

    @Test fun capsEvenAnOversizedSingleEntry() {
        val file = temp.newFile()
        LocalLogStore(file, 256).append(1, LogLevel.INFO, "𐐀".repeat(5000))
        assertTrue(file.length() <= 256)
        assertEquals(1, LocalLogStore(file, 256).read().size)
    }
}
