package io.vtm.tile

import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.Assert.*

/** State and simulated prompts only: no service, native terminal or network is created. */
class WorkspaceExitTest {
    private val profile=LocalProfile(name="模拟连接",remotePin="codex-test-state-only")

    @Before fun prepare() {
        check(Workspace.owner==null)
        Workspace.clearSession()
    }

    @After fun restore() {Workspace.clearSession()}

    @Test fun clearingEveryConnectionPhaseReturnsToAnIdleReusableHome() {
        for(phase in ConnectionPhase.entries) {
            val running=Workspace.attempt.start(profile)
            Workspace.attempt=when(phase) {
                ConnectionPhase.IDLE->Workspace.attempt
                ConnectionPhase.RUNNING->running
                ConnectionPhase.FINISHED->running.finish(running.generation,"old error")
            }
            Workspace.local=true
            Workspace.connected=true
            Workspace.profile=Profile.from(profile)
            Workspace.status="old status"
            Workspace.stage=ConnectionStage.ACTIVE
            Workspace.busy=true
            Workspace.keyboardState.toggle()
            Workspace.pending={fail("cancelled connection must not start")}
            Workspace.clearSession()
            assertEquals(ConnectionPhase.IDLE,Workspace.attempt.phase)
            assertNull(Workspace.attempt.profile)
            assertNull(Workspace.attempt.reason)
            assertNull(Workspace.profile)
            assertNull(Workspace.direct)
            assertNull(Workspace.pending)
            assertFalse(Workspace.connected)
            assertFalse(Workspace.local)
            assertFalse(Workspace.busy)
            assertFalse(Workspace.keyboardState.shown)
            assertEquals("尚未连接",Workspace.status)
            assertEquals(ConnectionStage.CONNECTING,Workspace.stage)
        }
    }

    @Test(timeout=2000) fun closingDuringAuthenticationUnblocksTheWaitAndDropsThePrompt() {
        val request=AuthenticationRequest("SSH","",listOf("密码"),listOf(false))
        val trust=HostKeyRequest(HostKeyInfo("example.test",22,"ssh-ed25519","test fingerprint"))
        Workspace.authentication=request
        Workspace.hostKeyRequest=trust
        Workspace.clearSession()
        assertNull(request.await())
        assertFalse(trust.await())
        assertNull(Workspace.authentication)
        assertNull(Workspace.hostKeyRequest)
    }

    @Test fun lateCompletionAfterTaskRemovalCannotRestoreTheOldWorkspace() {
        val old=Workspace.attempt.start(profile)
        Workspace.attempt=old
        Workspace.clearSession()
        val home=Workspace.attempt
        assertSame(home,home.finish(old.generation,"late cancellation"))
        Workspace.attempt=home.start(profile)
        val next=Workspace.attempt
        assertSame(next,next.finish(old.generation,"late failure"))
        assertEquals(ConnectionPhase.RUNNING,next.phase)
    }

    @Test fun freshTaskClearsCachedEndStateButPreservesAnInFlightLaunch() {
        val old=Workspace.attempt.start(profile)
        Workspace.attempt=old.finish(old.generation,"old failure")
        Workspace.freshTask()
        assertEquals(ConnectionPhase.IDLE,Workspace.attempt.phase)
        Workspace.attempt=Workspace.attempt.start(profile)
        val pending: (ConnectionService)->Unit={}
        Workspace.pending=pending
        val running=Workspace.attempt
        Workspace.freshTask()
        assertSame(running,Workspace.attempt)
        assertSame(pending,Workspace.pending)
    }

    @Test fun newTaskCancelsOldPendingLaunchAndIgnoresOldTaskDestruction() {
        Workspace.enterTask(101,false)
        Workspace.attempt=Workspace.attempt.start(profile)
        Workspace.pending={fail("old launch must not run")}
        Workspace.enterTask(102,false)
        assertNull(Workspace.pending)
        assertEquals(ConnectionPhase.IDLE,Workspace.attempt.phase)
        Workspace.attempt=Workspace.attempt.start(profile)
        val next=Workspace.attempt
        Workspace.removeTask(101)
        assertSame(next,Workspace.attempt)
        Workspace.enterTask(102,true)
        assertSame(next,Workspace.attempt)
        Workspace.removeTask(102)
        assertEquals(ConnectionPhase.IDLE,Workspace.attempt.phase)
        assertNull(Workspace.taskId)
    }
}
