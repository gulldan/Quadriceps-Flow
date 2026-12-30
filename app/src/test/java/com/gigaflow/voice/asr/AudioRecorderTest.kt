package com.gigaflow.voice.asr

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class AudioRecorderTest {
    @Test
    fun `accept and cancel both unblock the hardware reader before returning`() = runBlocking(Dispatchers.IO) {
        for (keep in listOf(false, true)) {
            val end = CompletableDeferred<Boolean>()
            val blocked = CompletableDeferred<Unit>()
            val stopped = CountDownLatch(1)
            var firstRead = true
            val capture = async {
                readPcm(end, 5_000, read = { buffer, _ ->
                    if (firstRead) {
                        firstRead = false
                        buffer[0] = 8192
                        1
                    } else {
                        blocked.complete(Unit)
                        check(stopped.await(3, TimeUnit.SECONDS))
                        -3 // The in-flight AudioRecord.read was interrupted by stop().
                    }
                }, onLevel = {}, stop = stopped::countDown)
            }
            withTimeout(3_000) { blocked.await() }
            end.complete(keep)
            val chunks = withTimeout(3_000) { capture.await() }
            if (keep) assertArrayEquals(shortArrayOf(8192), chunks!!.single()) else assertNull(chunks)
            assertEquals(0L, stopped.count)
        }
    }

    @Test
    fun `five minutes of continuous audio stops at the exact sample limit`() = runBlocking(Dispatchers.IO) {
        val stops = AtomicInteger()
        val result = readPcm(CompletableDeferred(), 300_000, read = { _, requested -> requested },
            onLevel = {}, stop = { stops.incrementAndGet() })
        assertEquals(4_800_000, result!!.sumOf { it.size })
        assertEquals(1, stops.get())
    }

    @Test
    fun `the wall clock limit also stops a microphone that delivers no samples`() = runBlocking(Dispatchers.IO) {
        val stopped = CountDownLatch(1)
        val result = withTimeout(3_000) {
            readPcm(CompletableDeferred(), 150, read = { _, _ ->
                check(stopped.await(2, TimeUnit.SECONDS))
                -3
            }, onLevel = {}, stop = stopped::countDown)
        }
        assertTrue(result!!.isEmpty())
        assertEquals(0L, stopped.count)
    }

    @Test
    fun `a dead microphone stops once without spinning or leaking the reader`() {
        var stopped = false
        assertThrows<IllegalStateException> {
            runBlocking(Dispatchers.IO) {
                readPcm(CompletableDeferred(), 5_000, read = { _, _ -> -6 }, onLevel = {}, stop = { stopped = true })
            }
        }
        assertTrue(stopped)
    }
}
