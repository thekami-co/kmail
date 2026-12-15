package com.kmail.thekami.mail

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream

internal class MessageTooLargeException : IOException()

/** Enforce the limit while writing; a reported IMAP size is only a hint. */
internal fun readBoundedMessage(maxBytes: Long, write: (OutputStream) -> Unit): ByteArray {
    require(maxBytes >= 0)
    val buffer = ByteArrayOutputStream()
    write(object : OutputStream() {
        private fun checkLimit(length: Int) {
            if (length > maxBytes - buffer.size()) throw MessageTooLargeException()
        }

        override fun write(value: Int) {
            checkLimit(1)
            buffer.write(value)
        }

        override fun write(bytes: ByteArray, offset: Int, length: Int) {
            checkLimit(length)
            buffer.write(bytes, offset, length)
        }
    })
    return buffer.toByteArray()
}
