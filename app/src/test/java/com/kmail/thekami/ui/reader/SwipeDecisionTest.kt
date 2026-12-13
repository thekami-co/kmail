package com.kmail.thekami.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipeDecisionTest {
    private val pages = ReaderPages(current = 2L, older = 1L, newer = 3L)

    @Test
    fun rtlMirrorsPhysicalDirectionWithoutChangingLogicalOrder() {
        assertEquals(SwipeDirection.NEXT, SwipeDecision.settle(-300f, false, 200f, pages))
        assertEquals(SwipeDirection.PREVIOUS, SwipeDecision.settle(300f, false, 200f, pages))
        assertEquals(SwipeDirection.NEXT, SwipeDecision.settle(300f, true, 200f, pages))
        assertEquals(SwipeDirection.PREVIOUS, SwipeDecision.settle(-300f, true, 200f, pages))
        assertEquals(listOf(-1 to 3L, 0 to 2L, 1 to 1L), pages.slots())
    }

    @Test
    fun shortOrDiagonalOrVerticalMovesDoNothing() {
        assertNull(SwipeDecision.settle(-100f, false, 200f, pages))
        assertFalse(SwipeDecision.isHorizontal(-300f, 200f, 16f))
        assertFalse(SwipeDecision.isHorizontal(10f, 600f, 16f))
        assertFalse(SwipeDecision.isHorizontal(0f, 0f, 16f))
        assertTrue(SwipeDecision.isHorizontal(-30f, 4f, 16f))
    }

    @Test
    fun boundariesResistAndCannotSettle() {
        val oldest = ReaderPages(current = 1L, newer = 2L)
        val newest = ReaderPages(current = 3L, older = 2L)
        assertNull(SwipeDecision.settle(-300f, false, 100f, oldest))
        assertNull(SwipeDecision.settle(300f, false, 100f, newest))
        assertNull(SwipeDecision.settle(300f, true, 100f, oldest))
        assertTrue(SwipeDecision.offset(-1f, false) in -0.12f..-0.01f)
        assertEquals(-0.35f, SwipeDecision.offset(-0.35f, true), 0f)
        assertEquals(0f, SwipeDecision.offset(0f, false), 0f)
        assertSame(oldest, oldest.advance(SwipeDirection.NEXT))
    }

    @Test
    fun previewKeepsTheSamePageInstanceWhenPromoted() {
        val open = Any()
        val older = Any()
        val newer = Any()
        val window = ReaderPages(open, older, newer)
        assertSame(open, window.current)
        assertSame(older, window.neighbor(SwipeDirection.NEXT))
        val settled = window.advance(SwipeDirection.NEXT)
        assertSame(older, settled.current)
        assertSame(open, settled.neighbor(SwipeDirection.PREVIOUS))
        assertSame(newer, window.advance(SwipeDirection.PREVIOUS).current)
    }
}
