package io.vtm.tile

import com.jcraft.jsch.*
import java.io.Closeable
import java.io.File
import java.net.Socket
import java.util.concurrent.CountDownLatch

internal class AuthenticationRequest(
    val title: String,
    val message: String,
    val prompts: List<String>,
    val echo: List<Boolean>
) {
    private val ready = CountDownLatch(1)
    private var result: List<String>? = null
    @Synchronized fun answer(values: List<String>?) {
        if (ready.count == 0L) return
        result = values
        ready.countDown()
    }
    fun await(): List<String>? { ready.await(); return result }
}

/** Owns one SSH session. All callbacks run on its worker thread. */
internal class SshConnection(
    private val profile: LocalProfile,
    private val home: File,
    private val key: File?,
    private val status: (String) -> Unit,
    private val authenticate: (AuthenticationRequest) -> List<String>?,
    private val trust: (HostKeyInfo) -> Boolean,
    private val opened: (java.io.InputStream, java.io.OutputStream) -> Unit,
    private val finished: (SshEnd) -> Unit,
    private val stage: (ConnectionStage) -> Unit = {},
    private val aliveIntervalMs: Int = 15000
) : Closeable {
    @Volatile private var cancelled = false
    @Volatile private var session: Session? = null
    @Volatile private var channel: ChannelExec? = null
    @Volatile private var prompt: AuthenticationRequest? = null
    private var worker: Thread? = null
    @Volatile private var socket: Socket? = null
    private val events = SshEvents()
    @Volatile private var currentStage = ConnectionStage.CONNECTING
    private fun advance(value: ConnectionStage) { currentStage = value; events.add("stage=$value"); stage(value) }
    fun markActive() { if (currentStage != ConnectionStage.ACTIVE) advance(ConnectionStage.ACTIVE) }

    private fun ask(title: String, message: String, fields: List<String>, echo: List<Boolean>): List<String>? {
        val request = AuthenticationRequest(title, message, fields, echo)
        prompt = request
        return try { if (cancelled) null else authenticate(request) } finally { prompt = null }
    }

    fun start() {
        check(worker == null)
        worker = Thread({
            val started = System.nanoTime()
            var identities: JSch? = null
            var password: String? = null
            var passphrase: String? = null
            var reason = "SSH 连接已结束"
            var kind = SshEndKind.FAILURE
            val diagnostics = StringBuilder()
            var stderr: Thread? = null
            try {
                check(!cancelled)
                check(home.isDirectory || home.mkdirs())
                val client = SshCrypto.newClient()
                // Only retain fixed event labels. Library messages can contain server-controlled text.
                client.setInstanceLogger(object : Logger {
                    override fun isEnabled(level: Int) = true
                    override fun log(level: Int, message: String) {
                        val event = when {
                            message.startsWith("Caught an exception, leaving main loop") -> "SSH reader exception"
                            message.startsWith("Disconnecting from ") -> "SSH disconnect"
                            message.startsWith("SSH_MSG_NEWKEYS received") -> "SSH new keys received"
                            else -> null
                        }
                        if (event != null) events.add(event)
                    }
                })
                identities = client
                client.setHostKeyRepository(SshKnownHosts(
                    File(home, "known_hosts"), profile.host, profile.port
                ) { info -> !cancelled && trust(info) && !cancelled })
                if (profile.keyAuth) client.addIdentity(checkNotNull(key).path)
                val connection = client.getSession(profile.user, profile.host, profile.port)
                session = connection
                connection.setSocketFactory(object : SocketFactory {
                    override fun createSocket(host: String, port: Int): Socket {
                        val created = Socket()
                        socket = created
                        if (cancelled) { created.close(); error("连接已取消") }
                        created.connect(java.net.InetSocketAddress(host, port), 20000)
                        advance(ConnectionStage.AUTHENTICATION)
                        if (cancelled) { created.close(); error("连接已取消") }
                        return created
                    }
                    override fun getInputStream(socket: Socket) = socket.getInputStream()
                    override fun getOutputStream(socket: Socket) = socket.getOutputStream()
                })
                connection.setConfig("StrictHostKeyChecking", "yes")
                connection.setConfig("PreferredAuthentications", if (profile.keyAuth) "publickey,keyboard-interactive,password" else "password,keyboard-interactive")
                connection.setServerAliveInterval(aliveIntervalMs)
                connection.setServerAliveCountMax(3)
                connection.userInfo = object : UserInfo, UIKeyboardInteractive {
                    override fun getPassword() = password
                    override fun getPassphrase() = passphrase
                    override fun promptPassword(message: String): Boolean {
                        password = ask("SSH 密码", message, listOf("密码"), listOf(false))?.singleOrNull()
                        return password != null
                    }
                    override fun promptPassphrase(message: String): Boolean {
                        passphrase = ask("私钥口令", message, listOf("口令"), listOf(false))?.singleOrNull()
                        return passphrase != null
                    }
                    override fun promptYesNo(message: String) = false
                    override fun showMessage(message: String) { status(message) }
                    override fun promptKeyboardInteractive(destination: String, name: String, instruction: String, fields: Array<String>, echo: BooleanArray): Array<String>? =
                        ask(name.ifBlank { "服务器认证" }, instruction, fields.toList(), echo.toList())?.toTypedArray()
                }
                status("正在连接并认证")
                check(!cancelled)
                connection.connect(20000)
                password = null
                passphrase = null
                // JSch sends keepalives on socket read timeout; zero disables that mechanism.
                connection.setServerAliveInterval(aliveIntervalMs)
                events.add("readTimeoutMs=${connection.timeout}, aliveIntervalMs=${connection.serverAliveInterval}, aliveCountMax=${connection.serverAliveCountMax}")
                check(!cancelled)
                advance(ConnectionStage.OPENING)
                val command = connection.openChannel("exec") as ChannelExec
                channel = command
                command.setPty(false)
                command.setCommand(SshLaunch.remoteCommand(profile))
                val input = command.inputStream
                val output = command.outputStream
                val errors = command.errStream
                command.connect(20000)
                stderr = Thread({
                    try {
                        errors.bufferedReader().use { reader ->
                            val buffer = CharArray(1024)
                            while (!cancelled) {
                                val count = reader.read(buffer)
                                if (count < 0) break
                                synchronized(diagnostics) {
                                    diagnostics.append(buffer, 0, count)
                                    if (diagnostics.length > 8192) diagnostics.delete(0, diagnostics.length - 8192)
                                }
                            }
                        }
                    } catch (_: Exception) { /* Closing the channel ends stderr reads. */ }
                }, "ssh-stderr").apply { isDaemon = true; start() }
                status("等待 DirectVT 工作区")
                opened(input, output)
                while (!cancelled && connection.isConnected && !command.isClosed) Thread.sleep(50)
                kind = if (command.exitStatus >= 0) SshEndKind.REMOTE_EXIT else SshEndKind.TRANSPORT
                reason = if (kind == SshEndKind.REMOTE_EXIT) "远端命令已退出（${command.exitStatus}）" else "SSH 传输或通道已结束（未收到远端退出状态）"
                stderr.join(1000)
            } catch (error: Exception) {
                reason = "SSH：${error.message ?: error.javaClass.simpleName}"
                events.add("exception=${error.javaClass.simpleName}")
            } finally {
                if (cancelled) { kind = SshEndKind.CANCELLED; reason = "SSH 连接已关闭" }
                val state = "end=$kind, stage=$currentStage, durationMs=${(System.nanoTime()-started)/1_000_000}, sessionConnected=${session?.isConnected}, channelClosed=${channel?.isClosed}, exitStatus=${channel?.exitStatus}"
                password = null
                passphrase = null
                prompt?.answer(null)
                fun cleanup(label: String, action: () -> Unit) {
                    runCatching(action).onFailure { events.add("cleanup=$label: ${it.javaClass.simpleName}") }
                }
                cleanup("channel") { channel?.disconnect() }
                cleanup("session") { session?.disconnect() }
                cleanup("socket") { socket?.close() }
                cleanup("identity") { identities?.removeAllIdentity() }
                runCatching { stderr?.join(1000) }
                val remote = synchronized(diagnostics) { diagnostics.toString().trim() }
                finished(SshEnd(kind, reason, listOf(state, events.toString(), remote.takeIf { it.isNotBlank() }?.let { "stderr:\n$it" }).filterNotNull().joinToString("\n")))
            }
        }, "ssh-connection").apply { isDaemon = true; start() }
    }

    override fun close() {
        cancelled = true
        prompt?.answer(null)
        runCatching { socket?.close() }
        runCatching { channel?.disconnect() }
        runCatching { session?.disconnect() }
        worker?.interrupt()
    }
}
