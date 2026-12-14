package com.kmail.thekami.ui.reader

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class ReaderWorkTest {
    @Test
    fun aRenderFailureIsReportedWithoutEscapingTheReaderJob() = runTest {
        val failure = IllegalStateException()
        val reported = mutableListOf<Exception>()

        val result = readerWork<Unit>(onFailure = { reported.add(it) }) { throw failure }

        assertNull(result)
        assertEquals(listOf(failure), reported)
    }

    @Test
    fun cancellationIsNotReportedAsALoadError() = runTest {
        val cancellation = CancellationException()
        val result = runCatching {
            readerWork<Unit>(onFailure = { error("Cancellation must not be reported") }) { throw cancellation }
        }

        assertSame(cancellation, result.exceptionOrNull())
    }
}
