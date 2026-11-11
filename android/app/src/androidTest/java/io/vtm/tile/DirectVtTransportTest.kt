package io.vtm.tile

import org.junit.Test
import org.junit.Assert.*
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class DirectVtTransportTest {
    @Test fun streamAttachmentFlushesMarkerAndCloseUnblocksReader() {
        val stopped = CountDownLatch(1)
        val flushed = CountDownLatch(1)
        val output = object : ByteArrayOutputStream() {
            override fun flush() { flushed.countDown() }
        }
        val input = object : java.io.InputStream() {
            override fun read(): Int { stopped.await(); return -1 }
            override fun close() { stopped.countDown() }
        }
        val connection = DirectVtConnection({}, { fail(it) }, {}, { "" })
        try {
            connection.start(input, java.io.BufferedOutputStream(output))
            assertTrue(flushed.await(5, TimeUnit.SECONDS))
            val marker = output.toByteArray()
            assertTrue(marker.size >= 14)
            assertEquals(255, marker[0].toInt() and 255)
            assertEquals(254, marker[13].toInt() and 255)
        } finally { connection.close() }
        assertEquals(0, stopped.count.toInt())
    }
    @Test fun malformedAuthenticatedStreamFailsClosed() {
        val failed = CountDownLatch(1)
        val connection = DirectVtConnection({}, { failed.countDown() }, {}, { "" })
        try {
            connection.start(ByteArrayInputStream(byteArrayOf(0,0,0,0,0)), ByteArrayOutputStream())
            assertTrue(failed.await(5, TimeUnit.SECONDS))
        } finally { connection.close() }
    }
}
