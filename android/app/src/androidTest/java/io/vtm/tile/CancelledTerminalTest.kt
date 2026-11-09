package io.vtm.tile

import android.os.Handler
import android.os.Looper
import com.termux.terminal.TerminalSession
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Cancels before layout; the deliberately nonexistent executable must never launch. */
class CancelledTerminalTest {
    @Test fun cancelledSessionCannotSpawnWhenLayoutArrivesLate() {
        val done=CountDownLatch(1)
        var failure:Throwable?=null
        Handler(Looper.getMainLooper()).post {
            try {
                val session=TerminalSession("/nonexistent/cancelled-fixture","/",arrayOf("cancelled-fixture"),emptyArray(),100,TermuxCallbacks())
                session.requestStop()
                session.updateSize(80,24,8,16)
                assertFalse(session.isRunning)
                assertEquals(-1,session.pid)
                assertNull(session.emulator)
            } catch(e:Throwable){failure=e} finally {done.countDown()}
        }
        assertTrue(done.await(5,TimeUnit.SECONDS))
        failure?.let{throw it}
    }
}
