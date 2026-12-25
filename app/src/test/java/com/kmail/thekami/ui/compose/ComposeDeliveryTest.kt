package com.kmail.thekami.ui.compose

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ComposeDeliveryTest {
    @Test fun cannotSendAnIncompleteOrAlreadySubmittedMessage() {
        val ready = ComposeUiState(loading = false)
        assertTrue(ready.canSend)
        assertFalse(ready.copy(loading = true).canSend)
        assertFalse(ready.copy(addingAttachments = true).canSend)
        assertFalse(ready.copy(sending = true).canSend)
        assertFalse(ready.copy(savingDraft = true).canSend)
        assertFalse(ready.copy(sent = true).canSend)
        assertFalse(ready.copy(closeRequested = true).canSend)
    }
}
