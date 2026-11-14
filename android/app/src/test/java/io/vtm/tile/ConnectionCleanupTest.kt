package io.vtm.tile

import java.io.Closeable
import org.junit.Assert.*
import org.junit.Test

class ConnectionCleanupTest {
    @Test fun taskRemovalAndDestructionQueueOneCleanupWithoutWaitingForResources() {
        val queued=mutableListOf<()->Unit>()
        val closed=mutableListOf<String>()
        val ssh=Closeable {closed+="ssh"}
        val direct=Closeable {closed+="direct"}
        val cleanup=ConnectionCleanup {queued+=it}
        cleanup.close(ssh,direct)
        cleanup.close(ssh,direct)
        assertTrue(closed.isEmpty())
        assertEquals(1,queued.size)
        queued.single().invoke()
        assertEquals(listOf("ssh","direct"),closed)
        cleanup.close(ssh,direct)
        assertEquals(1,queued.size)
    }

    @Test fun sshCloseFailureDoesNotPreventDirectCleanup() {
        var closed=false
        val cleanup=ConnectionCleanup {it()}
        cleanup.close(Closeable {throw java.io.IOException("closed socket")},Closeable {closed=true})
        assertTrue(closed)
    }

    @Test fun delayedCleanupCannotCloseANewConnectionsResources() {
        val queued=mutableListOf<()->Unit>()
        var oldClosed=0
        var newClosed=0
        val oldCleanup=ConnectionCleanup {queued+=it}
        val newCleanup=ConnectionCleanup {queued+=it}
        oldCleanup.close(Closeable {oldClosed++})
        val newConnection=Closeable {newClosed++}
        queued.removeAt(0).invoke()
        assertEquals(1,oldClosed)
        assertEquals(0,newClosed)
        newCleanup.close(newConnection)
        queued.removeAt(0).invoke()
        assertEquals(1,newClosed)
    }

    @Test fun removingATaskBeforeTransportCreationNeedsNoWorker() {
        val cleanup=ConnectionCleanup {fail("no resources to clean")}
        cleanup.close(null,null)
        cleanup.close(null,null)
    }
}
