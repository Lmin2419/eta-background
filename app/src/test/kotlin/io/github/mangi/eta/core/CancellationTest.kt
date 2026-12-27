package io.github.mangi.eta.core

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test

class CancellationTest {
    @Test fun suspendedCallCannotContinueWithFallbackAfterCancellation() {
        val stop = CancellationException("stop")
        val caught = assertThrows(CancellationException::class.java) {
            runBlocking {
                catchUnlessCancelled<Int> {
                    yield()
                    throw stop
                }.getOrDefault(1)
            }
        }
        assertSame(stop, caught)
    }

    @Test fun optionalReadStillKeepsTheOriginalErrorAndTheFallback() {
        val error = IOException("offline")
        val result = catchUnlessCancelled<Int> { throw error }
        assertSame(error, result.exceptionOrNull())
        assertEquals(7, result.getOrDefault(7))
        assertEquals(3, catchUnlessCancelled { 3 }.getOrThrow())
    }
}
