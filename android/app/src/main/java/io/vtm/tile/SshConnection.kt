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
    private val finished: (String) -> Unit,
    private val stage: (ConnectionStage) -> Unit = {}
) : Closeable {
    @Volatile private var cancelled = false
    @Volatile private var session: Session? = null
    @Volatile private var channel: ChannelExec? = null
    @Volatile private var prompt: AuthenticationRequest? = null
    private var worker: Thread? = null
    @Volatile private var socket: Socket? = null

    private fun ask(title: String, message: String, fields: List<String>, echo: List<Boolean>): List<String>? {
        val request = AuthenticationRequest(title, message, fields, echo)
        prompt = request
        return try { if (cancelled) null else authenticate(request) } finally { prompt = null }
    }

    fun start() {
        check(worker == null)
        worker = Thread({
            var identities: JSch? = null
            var password: String? = null
            var passphrase: String? = null
            var reason = "SSH 连接已结束"
            val diagnostics = StringBuilder()
            var stderr: Thread? = null
            try {
                check(!cancelled)
                check(home.isDirectory || home.mkdirs())
                val client = SshCrypto.newClient()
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
                        stage(ConnectionStage.AUTHENTICATION)
                        if (cancelled) { created.close(); error("连接已取消") }
                        return created
                    }
                    override fun getInputStream(socket: Socket) = socket.getInputStream()
                    override fun getOutputStream(socket: Socket) = socket.getOutputStream()
                })
                connection.setConfig("StrictHostKeyChecking", "yes")
                connection.setConfig("PreferredAuthentications", if (profile.keyAuth) "publickey,keyboard-interactive,password" else "password,keyboard-interactive")
                connection.setServerAliveInterval(15000)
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
                connection.timeout = 0
                check(!cancelled)
                stage(ConnectionStage.OPENING)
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
                reason = "远端命令已退出（${command.exitStatus}）"
                stderr.join(1000)
                synchronized(diagnostics) { if (diagnostics.isNotBlank()) reason += "\n${diagnostics.toString().trim()}" }
            } catch (error: Exception) {
                reason = "SSH：${error.message ?: error.javaClass.simpleName}"
            } finally {
                password = null
                passphrase = null
                prompt?.answer(null)
                runCatching { channel?.disconnect() }
                runCatching { session?.disconnect() }
                runCatching { socket?.close() }
                runCatching { identities?.removeAllIdentity() }
                runCatching { stderr?.join(1000) }
                finished(reason)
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
