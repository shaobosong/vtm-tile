package io.vtm.tile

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
import java.util.concurrent.atomic.AtomicReference

/** A loopback SSH server executes an in-memory echo command. No VTM process or shell is launched. */
class SshTransportIntegrationTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun passwordExecPreservesBinaryStreamsAndReportsRemoteExit() =
        execRoundTrip("", "vtm-tile -p codex-test-memory-only")

    @Test fun customExecutablePathPreservesBinaryStreamsAndRemoteExitDiagnostics() =
        execRoundTrip("/opt/VTM tools/O'Reilly/vtm-tile", "'/opt/VTM tools/O'\\''Reilly/vtm-tile' -p codex-test-memory-only")

    @Test fun windowsExecutablePathPreservesBinaryStreamsAndRemoteExitDiagnostics() {
        val path="C:\\Program Files\\O'Reilly\\vtm-tile.exe"
        val expected=SshLaunch.remoteCommand(LocalProfile(host="fixture.test",user="fixture",remoteVtmPath=path,remotePin="codex-test-memory-only"))
        assertTrue(decodedWindowsCommand(expected).contains("'C:\\Program Files\\O''Reilly\\vtm-tile.exe')) -CommandType Application -ErrorAction Stop) '-p' 'codex-test-memory-only'"))
        execRoundTrip(path,expected)
    }

    private fun execRoundTrip(remoteVtmPath:String,expectedCommand:String) {
        val payload = ByteArray(256) { it.toByte() }
        val result = AtomicReference<String>()
        val failure = AtomicReference<Throwable>()
        val complete = CountDownLatch(1)
        val commandSeen = AtomicReference<String>()
        val server = SshServer.setUpDefaultServer()
        server.host = "127.0.0.1"
        server.port = 0
        server.keyPairProvider = SimpleGeneratorHostKeyProvider(temp.root.toPath().resolve("hostkey")).apply { algorithm = "RSA" }
        server.setPasswordAuthenticator { username, password, _ -> username == "fixture" && password == "fixture-password" }
        server.setCommandFactory { _, command ->
            commandSeen.set(command)
            object : Command {
                private lateinit var input: InputStream
                private lateinit var output: OutputStream
                private lateinit var errors: OutputStream
                private lateinit var callback: ExitCallback
                private var worker: Thread? = null
                override fun setInputStream(stream: InputStream) { input = stream }
                override fun setOutputStream(stream: OutputStream) { output = stream }
                override fun setErrorStream(stream: OutputStream) { errors = stream }
                override fun setExitCallback(exit: ExitCallback) { callback = exit }
                override fun start(channel: ChannelSession, environment: Environment) {
                    worker = Thread {
                        try {
                            val bytes = ByteArray(payload.size)
                            java.io.DataInputStream(input).readFully(bytes)
                            output.write(bytes)
                            output.flush()
                            errors.write("fixture diagnostic".toByteArray())
                            errors.flush()
                            callback.onExit(7)
                        } catch (error: Throwable) {
                            failure.set(error)
                            callback.onExit(1)
                        }
                    }.apply { isDaemon = true; start() }
                }
                override fun destroy(channel: ChannelSession) {
                    input.close()
                    worker?.interrupt()
                }
            }
        }
        server.start()
        val connection = SshConnection(
            LocalProfile(host = "127.0.0.1", port = server.port, user = "fixture", remotePin = "codex-test-memory-only", remoteVtmPath = remoteVtmPath),
            temp.newFolder("ssh"), null, {},
            authenticate = { listOf("fixture-password") },
            trust = { true },
            opened = { input, output ->
                try {
                    output.write(payload)
                    output.flush()
                    val bytes = ByteArray(payload.size)
                    java.io.DataInputStream(input).readFully(bytes)
                    assertArrayEquals(payload, bytes)
                } catch (error: Throwable) { failure.set(error) }
            },
            finished = { result.set(it.describe()); complete.countDown() }
        )
        try {
            connection.start()
            assertTrue("SSH fixture timed out", complete.await(25, TimeUnit.SECONDS))
            failure.get()?.let { throw AssertionError("SSH fixture failed", it) }
            assertEquals(expectedCommand, commandSeen.get())
            assertTrue(result.get(), result.get().contains("7"))
            assertTrue(result.get(), result.get().contains("fixture diagnostic"))
        } finally {
            connection.close()
            server.stop(true)
        }
    }
}
