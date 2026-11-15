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
    val echo: List<Boolean>,
    val role: SshEndpointRole = SshEndpointRole.TARGET,
    val endpoint: String? = null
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

/** Owns the target session and optional jump session. Callbacks run on its worker thread. */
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
    private val aliveIntervalMs: Int = 15000,
    private val jumpKey: File? = null
) : Closeable {
    @Volatile private var cancelled = false
    @Volatile private var session: Session? = null
    @Volatile private var channel: ChannelExec? = null
    @Volatile private var prompt: AuthenticationRequest? = null
    private var worker: Thread? = null
    @Volatile private var jumpSession: Session? = null
    private val resources = Any()
    private val sessions = mutableListOf<Session>()
    private val sockets = mutableListOf<Socket>()
    private val identities = mutableListOf<JSch>()
    @Volatile private var endpointRole = SshEndpointRole.TARGET
    private val events = SshEvents()
    @Volatile private var currentStage = ConnectionStage.CONNECTING
    private fun advance(value: ConnectionStage) { currentStage = value; events.add("stage=$value"); stage(value) }
    fun markActive() { if (currentStage != ConnectionStage.ACTIVE) advance(ConnectionStage.ACTIVE) }

    private fun ask(title: String, message: String, fields: List<String>, echo: List<Boolean>, role: SshEndpointRole, endpoint: String): List<String>? {
        val request = AuthenticationRequest(title, message, fields, echo, role, endpoint)
        prompt = request
        return try { if (cancelled) null else authenticate(request) } finally { prompt = null }
    }

    private fun connectEndpoint(host:String,user:String,port:Int,keyAuth:Boolean,keyFile:File?,role:SshEndpointRole,forwardPort:Int?=null):Session {
        endpointRole=role
        advance(ConnectionStage.CONNECTING)
        status("正在连接${role.label}：$host:$port")
        val client=SshCrypto.newClient()
        identities.add(client)
        client.setInstanceLogger(object : Logger {
            override fun isEnabled(level:Int)=true
            override fun log(level:Int,message:String) {
                val event=when {
                    message.startsWith("Caught an exception, leaving main loop")->"SSH reader exception"
                    message.startsWith("Disconnecting from ")->"SSH disconnect"
                    message.startsWith("SSH_MSG_NEWKEYS received")->"SSH new keys received"
                    else->null
                }
                if(event!=null)events.add("endpoint=$role, $event")
            }
        })
        // Load after the preceding endpoint has saved its trust decision.
        client.setHostKeyRepository(SshKnownHosts(File(home,"known_hosts"),host,port) { info ->
            advance(ConnectionStage.HOST_KEY)
            (!cancelled && trust(info.copy(role=role)) && !cancelled).also { if(it)advance(ConnectionStage.AUTHENTICATION) }
        })
        if(keyAuth)client.addIdentity(checkNotNull(keyFile){"缺少${role.label}私钥"}.path)
        val connection=client.getSession(user,host,port)
        synchronized(resources) {
            check(!cancelled)
            sessions.add(connection)
            if(role==SshEndpointRole.JUMP)jumpSession=connection else session=connection
        }
        connection.setSocketFactory(object : SocketFactory {
            override fun createSocket(host:String,port:Int):Socket {
                val created=Socket()
                synchronized(resources) {
                    if(cancelled){created.close();error("连接已取消")}
                    sockets.add(created)
                }
                created.connect(java.net.InetSocketAddress(if(forwardPort==null)host else "127.0.0.1",forwardPort ?: port),20000)
                advance(ConnectionStage.AUTHENTICATION)
                if(cancelled){created.close();error("连接已取消")}
                return created
            }
            override fun getInputStream(socket:Socket)=socket.getInputStream()
            override fun getOutputStream(socket:Socket)=socket.getOutputStream()
        })
        connection.setConfig("StrictHostKeyChecking","yes")
        connection.setConfig("PreferredAuthentications",if(keyAuth)"publickey,keyboard-interactive,password" else "password,keyboard-interactive")
        connection.setServerAliveInterval(aliveIntervalMs)
        connection.setServerAliveCountMax(3)
        var password:String?=null
        var passphrase:String?=null
        connection.userInfo=object : UserInfo,UIKeyboardInteractive {
            override fun getPassword()=password
            override fun getPassphrase()=passphrase
            override fun promptPassword(message:String):Boolean {
                password=ask("SSH 密码",message,listOf("密码"),listOf(false),role,"$user@$host:$port")?.singleOrNull()
                return password!=null
            }
            override fun promptPassphrase(message:String):Boolean {
                passphrase=ask("私钥口令",message,listOf("口令"),listOf(false),role,"$user@$host:$port")?.singleOrNull()
                return passphrase!=null
            }
            override fun promptYesNo(message:String)=false
            override fun showMessage(message:String){status("${role.label}：$message")}
            override fun promptKeyboardInteractive(destination:String,name:String,instruction:String,fields:Array<String>,echo:BooleanArray):Array<String>? =
                ask(name.ifBlank{"服务器认证"},instruction,fields.toList(),echo.toList(),role,"$user@$host:$port")?.toTypedArray()
        }
        try {
            check(!cancelled)
            connection.connect(20000)
            check(!cancelled)
            connection.setServerAliveInterval(aliveIntervalMs)
            events.add("endpoint=$role, readTimeoutMs=${connection.timeout}, aliveIntervalMs=${connection.serverAliveInterval}, aliveCountMax=${connection.serverAliveCountMax}")
            return connection
        } finally {password=null;passphrase=null}
    }

    fun start() {
        check(worker == null)
        worker = Thread({
            val started = System.nanoTime()
            var reason = "SSH 连接已结束"
            var kind = SshEndKind.FAILURE
            val diagnostics = StringBuilder()
            var stderr: Thread? = null
            try {
                check(!cancelled)
                require(profile.connectionErrors().isEmpty()){profile.connectionErrors().values.joinToString("；")}
                check(home.isDirectory || home.mkdirs())
                val forwardPort=if(profile.jumpEnabled) {
                    val j=profile.jumpHost
                    val jump=connectEndpoint(j.host,j.user,j.port,j.keyAuth,jumpKey,SshEndpointRole.JUMP)
                    status("正在通过跳板机连接目标服务器")
                    synchronized(resources) {
                        check(!cancelled)
                        jump.setPortForwardingL("127.0.0.1",0,profile.host,profile.port,null,20000).also {
                            events.add("jump forwarding ready")
                        }
                    }
                } else null
                val connection=connectEndpoint(profile.host,profile.user,profile.port,profile.keyAuth,key,SshEndpointRole.TARGET,forwardPort)
                check(!cancelled)
                advance(ConnectionStage.OPENING)
                val command = connection.openChannel("exec") as ChannelExec
                synchronized(resources){check(!cancelled);channel=command}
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
                while (!cancelled && connection.isConnected && !command.isClosed && (!profile.jumpEnabled || jumpSession?.isConnected==true)) Thread.sleep(50)
                kind = if (command.exitStatus >= 0) SshEndKind.REMOTE_EXIT else SshEndKind.TRANSPORT
                reason = if (kind == SshEndKind.REMOTE_EXIT) "远端命令已退出（${command.exitStatus}）" else if(profile.jumpEnabled && jumpSession?.isConnected!=true) "跳板机 SSH 传输已结束" else "目标服务器 SSH 传输或通道已结束（未收到远端退出状态）"
                stderr.join(1000)
            } catch (error: Exception) {
                reason = "${endpointRole.label} SSH（$currentStage）：${error.message ?: error.javaClass.simpleName}"
                events.add("exception=${error.javaClass.simpleName}")
            } finally {
                if (cancelled) { kind = SshEndKind.CANCELLED; reason = "SSH 连接已关闭" }
                val state = "end=$kind, endpoint=$endpointRole, stage=$currentStage, durationMs=${(System.nanoTime()-started)/1_000_000}, sessionConnected=${session?.isConnected}, jumpConnected=${jumpSession?.isConnected}, channelClosed=${channel?.isClosed}, exitStatus=${channel?.exitStatus}"
                prompt?.answer(null)
                fun cleanup(label: String, action: () -> Unit) {
                    runCatching(action).onFailure { events.add("cleanup=$label: ${it.javaClass.simpleName}") }
                }
                releaseTransport()
                identities.forEach { client->cleanup("identity") { client.removeAllIdentity() } }
                runCatching { stderr?.join(1000) }
                val remote = synchronized(diagnostics) { diagnostics.toString().trim() }
                finished(SshEnd(kind, reason, listOf(state, events.toString(), remote.takeIf { it.isNotBlank() }?.let { "stderr:\n$it" }).filterNotNull().joinToString("\n")))
            }
        }, "ssh-connection").apply { isDaemon = true; start() }
    }

    override fun close() {
        synchronized(resources){cancelled = true}
        prompt?.answer(null)
        releaseTransport()
        worker?.interrupt()
    }

    private fun releaseTransport() {
        val owned=synchronized(resources){Pair(sockets.toList().asReversed(),sessions.toList().asReversed())}
        owned.first.forEach { runCatching { it.close() } }
        runCatching { channel?.disconnect() }
        // Disconnect also removes every local forwarding listener owned by the session.
        owned.second.forEach { runCatching { it.disconnect() } }
    }
}
