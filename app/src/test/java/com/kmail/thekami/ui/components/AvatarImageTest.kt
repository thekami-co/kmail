package com.kmail.thekami.ui.components

import java.io.ByteArrayInputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AvatarImageTest {
    @Test fun exactLimitSucceedsAndEmptyDataIsIgnored() {
        val image = ByteArray(8193) { it.toByte() }
        assertArrayEquals(image, image.inputStream().readAvatar(image.size))
        assertNull(ByteArray(0).inputStream().readAvatar(100))
    }

    @Test fun oversizedResponseStopsAtFirstExcessByte() {
        val input = ByteArrayInputStream(ByteArray(100_000))
        assertNull(input.readAvatar(9000))
        assertEquals(100_000 - 9001, input.available())
    }
}
