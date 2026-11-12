package io.vtm.tile

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class DirectVtEofTest {
    @Test fun eofReportsFailureWithoutWaitingForAnotherFrame() {
        val failed = CountDownLatch(1)
        val reason = AtomicReference<String>()
        lateinit var connection: DirectVtConnection
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            connection = DirectVtConnection({}, { reason.set(it); failed.countDown() }, {}, { "" })
            connection.start(ByteArrayInputStream(byteArrayOf()), ByteArrayOutputStream())
        }
        try {
            assertTrue("EOF left the workspace stuck", failed.await(5, TimeUnit.SECONDS))
            assertTrue(reason.get().contains("EOF"))
        } finally { instrumentation.runOnMainSync { connection.close() } }
    }
}
