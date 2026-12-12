package com.kmail.thekami.ui.compose

import org.junit.Assert.assertEquals
import org.junit.Test

class AttachmentOmissionTest {
    @Test
    fun omissionReasonDistinguishesUnreadableOversizedAndMixedFiles() {
        assertEquals(
            AttachmentOmissionReason.UNREADABLE,
            attachmentOmissionReason(hasTooLarge = false, hasUnreadable = true),
        )
        assertEquals(
            AttachmentOmissionReason.TOO_LARGE,
            attachmentOmissionReason(hasTooLarge = true, hasUnreadable = false),
        )
        assertEquals(
            AttachmentOmissionReason.MIXED,
            attachmentOmissionReason(hasTooLarge = true, hasUnreadable = true),
        )
    }
}
