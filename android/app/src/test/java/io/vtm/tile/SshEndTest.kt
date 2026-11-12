package io.vtm.tile

import org.junit.Assert.*
import org.junit.Test

class SshEndTest {
    @Test fun firstFailureRemainsAboveCleanupDetails() {
        val end = SshEnd(SshEndKind.CANCELLED, "SSH 连接已关闭", "cleanup=socket: IOException")
        assertEquals("DirectVT 发送失败\nSSH 连接已关闭\ncleanup=socket: IOException", end.describe("DirectVT 发送失败"))
    }

    @Test fun metadataHasABoundedTail() {
        val events = SshEvents()
        repeat(100) { events.add("event=$it") }
        assertEquals(32, events.toString().lines().size)
        assertEquals("event=68", events.toString().lines().first())
        assertEquals("event=99", events.toString().lines().last())
    }
}
