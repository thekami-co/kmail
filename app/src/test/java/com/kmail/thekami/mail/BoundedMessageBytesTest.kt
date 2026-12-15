package com.kmail.thekami.mail

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class BoundedMessageBytesTest {
    @Test fun acceptsExactlyTheLimitAcrossWriteMethods() {
        val result = readBoundedMessage(3) {
            it.write(1)
            it.write(byteArrayOf(9, 2, 3, 9), 1, 2)
        }
        assertArrayEquals(byteArrayOf(1, 2, 3), result)
    }

    @Test fun rejectsAnOversizedChunkAndAnExtraSingleByte() {
        assertThrows(MessageTooLargeException::class.java) {
            readBoundedMessage(3) { it.write(ByteArray(4)) }
        }
        assertThrows(MessageTooLargeException::class.java) {
            readBoundedMessage(3) { it.write(ByteArray(3)); it.write(1) }
        }
    }
}
