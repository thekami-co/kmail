package com.kmail.thekami.ui.compose

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ComposeDeliveryTest {
    @Test fun cannotSendAnIncompleteOrAlreadySubmittedMessage() {
        val ready = ComposeUiState(loading = false, fromId = "account")
        assertFalse(ready.copy(fromId = null).canSend)
        assertFalse(ready.copy(originalUnavailable = true).canSend)
        assertFalse(ready.copy(switchingMode = true).canSend)
        assertFalse(ready.copy(omission = ComposeError.AttachmentsOmitted(listOf("a"), AttachmentOmissionReason.TOO_LARGE)).canSend)
        assertTrue(ready.canSend)
        assertFalse(ready.copy(loading = true).canSend)
        assertFalse(ready.copy(addingAttachments = true).canSend)
        assertFalse(ready.copy(sending = true).canSend)
        assertFalse(ready.copy(savingDraft = true).canSend)
        assertFalse(ready.copy(sent = true).canSend)
        assertFalse(ready.copy(closeRequested = true).canSend)
    }

    @Test fun onlyExplicitAttachmentsSurviveReturningToReply() {
        val user = ComposeAttachment("file", "text/plain", byteArrayOf(1))
        val original = com.kmail.thekami.mail.ParsedAttachment("file", "text/plain", byteArrayOf(2))
        val forward = modeAttachments(listOf(user), listOf(original))
        org.junit.Assert.assertEquals(2, forward.size)
        org.junit.Assert.assertEquals(listOf(user), modeAttachments(forward, emptyList()))
        org.junit.Assert.assertEquals(2, modeAttachments(forward, listOf(original)).size)
    }
}
