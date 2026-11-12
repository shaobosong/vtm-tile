package io.vtm.tile

import org.apache.sshd.common.channel.RequestHandler
import org.apache.sshd.common.session.ConnectionService
import org.apache.sshd.server.SshServer
import org.apache.sshd.server.Environment
import org.apache.sshd.server.ExitCallback
import org.apache.sshd.server.channel.ChannelSession
import org.apache.sshd.server.command.Command
import org.apache.sshd.server.keyprovider.SimpleGeneratorHostKeyProvider
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/** In-memory commands only; never launches VTM or a shell. */
class SshLivenessTest {
    @get:Rule val temp = TemporaryFolder()

    private fun exercise(mode: String) {
        val probes = CountDownLatch(3)
        val opened = CountDownLatch(1)
        val done = CountDownLatch(1)
        val completions = AtomicInteger()
        val end = AtomicReference<SshEnd>()
        val source = AtomicReference<InputStream>()
        val sink = AtomicReference<OutputStream>()
        val server = SshServer.setUpDefaultServer()
        server.host = "127.0.0.1"
        server.port = 0
        server.keyPairProvider = SimpleGeneratorHostKeyProvider(temp.root.toPath().resolve("hostkey")).apply { algorithm = "RSA" }
        server.setPasswordAuthenticator { _, password, _ -> password == "secret-not-for-diagnostics" }
        server.globalRequestHandlers = listOf(RequestHandler<ConnectionService> { _, request, _, _ ->
            if (request == "keepalive@jcraft.com") {
                probes.countDown()
                // Replied suppresses the automatic response, simulating a peer that goes silent.
                if (mode == "silent") RequestHandler.Result.Replied else RequestHandler.Result.ReplySuccess
            } else RequestHandler.Result.Unsupported
        })
        server.setCommandFactory { _, _ -> object : Command {
            private lateinit var input: InputStream
            private lateinit var output: OutputStream
            override fun setInputStream(stream: InputStream) { input = stream }
            override fun setOutputStream(stream: OutputStream) { output = stream }
            override fun setErrorStream(stream: OutputStream) {}
            override fun setExitCallback(callback: ExitCallback) {}
            override fun start(channel: ChannelSession, environment: Environment) {
                Thread {
                    try {
                        val bytes = ByteArray(1024)
                        while (true) {
                            val n = input.read(bytes)
                            if (n < 0) break
                            output.write(bytes, 0, n); output.flush()
                        }
                    } catch (_: Exception) { /* Fixture shutdown. */ }
                }.apply { isDaemon = true; start() }
            }
            override fun destroy(channel: ChannelSession) { input.close() }
        } }
        server.start()
        val connection = SshConnection(
            LocalProfile(host = "127.0.0.1", port = server.port, user = "fixture"),
            temp.newFolder("ssh"), null, {}, { listOf("secret-not-for-diagnostics") }, { true },
            opened = { input, output -> source.set(input); sink.set(output); opened.countDown() },
            finished = { end.set(it); completions.incrementAndGet(); done.countDown() },
            aliveIntervalMs = 1000
        )
        try {
            connection.start()
            val ready = opened.await(25, TimeUnit.SECONDS)
            assertTrue("exec did not open: ${end.get()?.describe()}", ready)
            when (mode) {
                "idle" -> {
                    assertTrue("keepalives did not arrive", probes.await(8, TimeUnit.SECONDS))
                    assertEquals(1L, done.count)
                    val payload = ByteArray(256) { it.toByte() }
                    sink.get().write(payload); sink.get().flush()
                    val received = ByteArray(256)
                    val read = java.util.concurrent.Executors.newSingleThreadExecutor()
                    try {
                        read.submit { java.io.DataInputStream(source.get()).readFully(received) }.get(5, TimeUnit.SECONDS)
                        assertArrayEquals(payload, received)
                    } finally { read.shutdownNow() }
                    connection.close()
                }
                "silent" -> assertTrue("no probes", probes.await(8, TimeUnit.SECONDS))
                "transport" -> server.stop(true)
                "cancel" -> connection.close()
            }
            assertTrue("connection remained stuck", done.await(8, TimeUnit.SECONDS))
            assertEquals(if (mode == "idle" || mode == "cancel") SshEndKind.CANCELLED else SshEndKind.TRANSPORT, end.get().kind)
            assertFalse(end.get().describe().contains("secret-not-for-diagnostics"))
            assertTrue(end.get().diagnostics.contains("readTimeoutMs=1000"))
        } finally {
            connection.close()
            server.stop(true)
        }
        assertEquals(1, completions.get())
    }

    @Test fun idleConnectionSendsProbesAndStillCarriesBinaryData() = exercise("idle")
    @Test fun unresponsivePeerEndsInsteadOfFreezing() = exercise("silent")
    @Test fun transportLossHasNoInventedRemoteExit() = exercise("transport")
    @Test fun cancellationCompletesOnce() = exercise("cancel")
}
