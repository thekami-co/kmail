package com.kmail.thekami.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LinkOpenerTest {
    @Test
    fun linksNeedAnExplicitSchemeAndScriptingSchemesAreRejected() {
        assertNull(LinkOpener.normalizedLink("javascript:alert(1)"))
        assertNull(LinkOpener.normalizedLink("  INTENT://scan/#Intent;scheme=zxing;end"))
        assertNull(LinkOpener.normalizedLink("example.com"))
        assertNull(LinkOpener.normalizedLink(""))
    }

    @Test
    fun ordinaryLinksKeepTheirTextAndScheme() {
        assertEquals("https://example.com/a?b=1", LinkOpener.normalizedLink(" https://example.com/a?b=1 "))
        assertEquals("mailto:person@example.com", LinkOpener.normalizedLink("mailto:person@example.com"))
    }
}
