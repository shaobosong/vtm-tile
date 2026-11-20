package io.vtm.tile

import org.junit.Assert.*
import org.junit.Test

/** State simulation only: no VTM, SSH, PTY or process cleanup. */
class ConnectionAttemptTest {
    private val profile=LocalProfile(name="SSH",host="example.test",user="alice",remotePin="codex-test-simulated",remoteVtmPath="/opt/VTM tools/vtm-tile")
    @Test fun everyNonIntentionalEndOffersTheSameProfile() {
        for(reason in listOf("正常退出","断网","认证失败","启动失败")) {
            val running=ConnectionAttempt().start(profile)
            val finished=running.finish(running.generation,reason)
            assertEquals(ConnectionPhase.FINISHED,finished.phase)
            assertEquals(reason,finished.reason)
            assertEquals(profile,finished.profile)
        }
    }
    @Test fun reconnectHasNewIdentityAndIgnoresOldCompletion() {
        val first=ConnectionAttempt().start(profile)
        val next=first.finish(first.generation,"断网").start(first.profile!!)
        assertNotEquals(first.generation,next.generation)
        assertEquals(profile,next.profile)
        assertEquals(ConnectionPhase.RUNNING,next.phase)
        assertNull(next.reason)
        assertSame(next,next.finish(first.generation,"迟到的退出"))
        assertEquals(ConnectionPhase.FINISHED,next.finish(next.generation,"再次失败").phase)
    }
    @Test fun intentionalCancelDoesNotBecomeAFailure() {
        val running=ConnectionAttempt().start(profile)
        val cancelled=running.cancel()
        assertEquals(ConnectionPhase.IDLE,cancelled.phase)
        assertNull(cancelled.profile)
        assertSame(cancelled,cancelled.finish(running.generation,"退出"))
    }
    @Test fun firstFailureIsPreservedAndProfileIsASnapshot() {
        val environment=mutableListOf(LocalEnv("EXAMPLE","before"))
        val running=ConnectionAttempt().start(profile.copy(environment=environment))
        environment.clear()
        assertEquals(1,running.profile!!.environment.size)
        val finished=running.finish(running.generation,"原始错误")
        assertSame(finished,finished.finish(running.generation,"后续退出"))
    }
}
