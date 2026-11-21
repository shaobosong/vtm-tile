package io.vtm.tile

import com.jcraft.jsch.JSch
import com.jcraft.jsch.KeyPair
import org.apache.sshd.common.channel.RequestHandler
import org.apache.sshd.common.config.keys.PublicKeyEntry
import org.apache.sshd.common.session.ConnectionService
import org.apache.sshd.common.session.Session
import org.apache.sshd.common.util.net.SshdSocketAddress
import org.apache.sshd.server.Environment
import org.apache.sshd.server.ExitCallback
import org.apache.sshd.server.SshServer
import org.apache.sshd.server.channel.ChannelSession
import org.apache.sshd.server.command.Command
import org.apache.sshd.server.forward.AcceptAllForwardingFilter
import org.apache.sshd.server.forward.TcpForwardingFilter
import org.apache.sshd.server.keyprovider.SimpleGeneratorHostKeyProvider
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.Closeable
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.Base64
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/** Two loopback SSH servers; commands only echo bytes in memory. No process or shell is launched. */
class SshJumpIntegrationTest {
    @get:Rule val temp=TemporaryFolder()

    private inner class Fixture(val keyAuth:Boolean=false,val jumpKeyAuth:Boolean=keyAuth,val denyForward:Boolean=false,val silentRole:SshEndpointRole?=null,val aliveIntervalMs:Int=15000):Closeable {
        val root=temp.newFolder()
        val home=File(root,"ssh")
        val jump=SshServer.setUpDefaultServer()
        val target=SshServer.setUpDefaultServer()
        val commands=Collections.synchronizedList(mutableListOf<String>())
        val trusted=Collections.synchronizedList(mutableListOf<HostKeyInfo>())
        val prompts=Collections.synchronizedList(mutableListOf<AuthenticationRequest>())
        val forwarding=AtomicReference<SshdSocketAddress>()
        var opened=CountDownLatch(1)
        var done=CountDownLatch(1)
        val probes=mapOf(SshEndpointRole.JUMP to CountDownLatch(3),SshEndpointRole.TARGET to CountDownLatch(3))
        val completions=AtomicInteger()
        val result=AtomicReference<SshEnd>()
        val input=AtomicReference<InputStream>()
        val output=AtomicReference<OutputStream>()
        val keys=mutableMapOf<SshEndpointRole,File>()
        var connection:SshConnection?=null
        var rejectRole:SshEndpointRole?=null
        var cancelRole:SshEndpointRole?=null
        var waitRole:SshEndpointRole?=null
        var wrongPasswordRole:SshEndpointRole?=null
        val waiting=CountDownLatch(1)
        init {
            for((role,server) in listOf(SshEndpointRole.JUMP to jump,SshEndpointRole.TARGET to target)) {
                server.host="127.0.0.1";server.port=0
                server.keyPairProvider=SimpleGeneratorHostKeyProvider(File(root,"host-$role").toPath()).apply{algorithm="RSA"}
                val useKey=if(role==SshEndpointRole.JUMP)jumpKeyAuth else keyAuth
                server.setPasswordAuthenticator { user,password,_->!useKey && user==role.name && password=="secret-$role" }
                if(useKey) {
                    val pair=KeyPair.genKeyPair(SshCrypto.newClient(),KeyPair.RSA,2048)
                    try {
                        val expected=Base64.getEncoder().encodeToString(pair.publicKeyBlob)
                        keys[role]=File(root,"key-$role").also { file->file.outputStream().use{pair.writeOpenSSHv1PrivateKey(it,"phrase-$role".toByteArray())} }
                        server.setPublickeyAuthenticator { user,key,_->user==role.name && PublicKeyEntry.toString(key).split(" ")[1]==expected }
                    } finally {pair.dispose()}
                }
                server.globalRequestHandlers=listOf(RequestHandler<ConnectionService> { _,request,_,_->
                    if(request=="keepalive@jcraft.com") {
                        probes.getValue(role).countDown()
                        if(silentRole==role || silentRole==SshEndpointRole.JUMP)RequestHandler.Result.Replied else RequestHandler.Result.ReplySuccess
                    } else RequestHandler.Result.Unsupported
                })
                server.setCommandFactory { _,command->
                    commands.add("$role:$command")
                    object:Command {
                        private lateinit var source:InputStream
                        private lateinit var sink:OutputStream
                        override fun setInputStream(stream:InputStream){source=stream}
                        override fun setOutputStream(stream:OutputStream){sink=stream}
                        override fun setErrorStream(stream:OutputStream){}
                        override fun setExitCallback(callback:ExitCallback){}
                        override fun start(channel:ChannelSession,environment:Environment) {
                            Thread {
                                try {
                                    val bytes=ByteArray(1024)
                                    while(true){val n=source.read(bytes);if(n<0)break;sink.write(bytes,0,n);sink.flush()}
                                } catch(_:Exception) { /* Fixture shutdown. */ }
                            }.apply{isDaemon=true;start()}
                        }
                        override fun destroy(channel:ChannelSession){source.close()}
                    }
                }
            }
            jump.forwardingFilter=object:AcceptAllForwardingFilter() {
                override fun canConnect(type:TcpForwardingFilter.Type,address:SshdSocketAddress,session:Session):Boolean {
                    forwarding.set(address)
                    return !denyForward
                }
            }
            target.start();jump.start()
        }
        fun start(targetPort:Int=target.port,remoteVtmPath:String="") {
            opened=CountDownLatch(1);done=CountDownLatch(1);completions.set(0);result.set(null)
            val profile=LocalProfile(host="localhost",user="TARGET",port=targetPort,keyAuth=keyAuth,
                remotePin="codex-test-memory-only",jumpEnabled=true,jumpHost=SshJumpHost("127.0.0.1","JUMP",jump.port,jumpKeyAuth),remoteVtmPath=remoteVtmPath)
            connection=SshConnection(profile,home,keys[SshEndpointRole.TARGET],{},
                authenticate={request->
                    prompts.add(request)
                    if(request.role==waitRole){waiting.countDown();request.await()}
                    else if(request.role==cancelRole)null
                    else listOf(if(request.title=="私钥口令")"phrase-${request.role}" else if(request.role==wrongPasswordRole)"wrong-secret" else "secret-${request.role}")
                },
                trust={trusted.add(it);it.role!=rejectRole},
                opened={source,sink->input.set(source);output.set(sink);opened.countDown()},
                finished={result.set(it);completions.incrementAndGet();done.countDown()},
                aliveIntervalMs=aliveIntervalMs,jumpKey=keys[SshEndpointRole.JUMP])
            connection!!.start()
        }
        fun awaitOpen() {assertTrue("exec did not open: ${result.get()?.describe()}",opened.await(15,TimeUnit.SECONDS))}
        fun awaitDone() {
            assertTrue("connection stuck",done.await(12,TimeUnit.SECONDS))
            assertEquals(1,completions.get())
            assertFalse(result.get().describe().contains("secret-"))
            assertFalse(result.get().describe().contains("phrase-"))
            // All registered sessions (including the forwarding owner) must be disconnected.
            val field=SshConnection::class.java.getDeclaredField("sessions").apply{isAccessible=true}
            @Suppress("UNCHECKED_CAST") val sessions=field.get(connection) as List<com.jcraft.jsch.Session>
            assertTrue(sessions.all{!it.isConnected})
        }
        fun roundTrip() {
            val payload=ByteArray(256){it.toByte()}
            output.get().write(payload);output.get().flush()
            val reader=java.util.concurrent.Executors.newSingleThreadExecutor()
            try {
                val received=ByteArray(payload.size)
                reader.submit{java.io.DataInputStream(input.get()).readFully(received)}.get(5,TimeUnit.SECONDS)
                assertArrayEquals(payload,received)
            } finally {reader.shutdownNow()}
        }
        override fun close(){connection?.close();jump.stop(true);target.stop(true)}
    }

    @Test fun passwordJumpPreservesIdentityBinaryDataAndBothKeepalives() {
        Fixture(aliveIntervalMs=1000).use { f->
            f.start();f.awaitOpen();f.roundTrip()
            assertEquals(listOf(SshEndpointRole.JUMP,SshEndpointRole.TARGET),f.trusted.map{it.role})
            assertEquals(listOf(SshEndpointRole.JUMP,SshEndpointRole.TARGET),f.prompts.map{it.role})
            assertEquals("localhost",f.forwarding.get().hostName)
            assertEquals(f.target.port,f.forwarding.get().port)
            assertEquals(listOf("TARGET:vtm-tile -p codex-test-memory-only"),f.commands)
            val known=File(f.home,"known_hosts").readText()
            assertTrue(known.contains("[127.0.0.1]:${f.jump.port}"))
            assertTrue(known.contains("[localhost]:${f.target.port}"))
            assertTrue("missing target keepalives",f.probes.getValue(SshEndpointRole.TARGET).await(8,TimeUnit.SECONDS))
            val field=SshConnection::class.java.getDeclaredField("jumpSession").apply{isAccessible=true}
            val jump=field.get(f.connection) as com.jcraft.jsch.Session
            val listener=jump.portForwardingL.single().substringBefore(':').toInt()
            f.connection!!.close();f.awaitDone()
            assertEquals(SshEndKind.CANCELLED,f.result.get().kind)
            assertTrue(jump.portForwardingL.isEmpty())
            Socket().use { socket->
                try {socket.connect(InetSocketAddress("127.0.0.1",listener),500);fail("forward listener leaked")}
                catch(_:java.io.IOException){}
            }
        }
    }

    @Test fun customExecutablePathRunsOnlyOnTheTargetThroughTheJumpHost() {
        Fixture().use { f->
            f.start(remoteVtmPath="/opt/VTM tools/O'Reilly/vtm-tile");f.awaitOpen();f.roundTrip()
            assertEquals(listOf("TARGET:'/opt/VTM tools/O'\\''Reilly/vtm-tile' -p codex-test-memory-only"),f.commands)
            f.connection!!.close();f.awaitDone()
            assertEquals(SshEndKind.CANCELLED,f.result.get().kind)
        }
    }

    @Test fun windowsExecutableRunsOnlyOnTargetThroughJumpHost() {
        Fixture().use { f->
            val path="\\\\server\\share name\\O'Reilly\\vtm-tile.exe"
            f.start(remoteVtmPath=path);f.awaitOpen();f.roundTrip()
            assertEquals(1,f.commands.size)
            assertTrue(f.commands.single().startsWith("TARGET:"))
            val script=decodedWindowsCommand(f.commands.single().removePrefix("TARGET:"))
            assertTrue(script.contains("'\\\\server\\share name\\O''Reilly\\vtm-tile.exe')) -CommandType Application -ErrorAction Stop) '-p' 'codex-test-memory-only'"))
            f.connection!!.close();f.awaitDone()
            assertEquals(SshEndKind.CANCELLED,f.result.get().kind)
        }
    }

    @Test fun encryptedKeysAreIndependentForEachEndpoint() {
        Fixture(keyAuth=true).use { f->
            f.start();f.awaitOpen();f.roundTrip();f.connection!!.close();f.awaitDone()
            assertEquals(listOf(SshEndpointRole.JUMP,SshEndpointRole.TARGET),f.prompts.map{it.role})
            assertTrue(f.prompts.all{it.title=="私钥口令"})
        }
    }

    @Test fun jumpSendsKeepalivesWhileTargetAwaitsAuthentication() {
        Fixture(aliveIntervalMs=1000).use { f->
            f.waitRole=SshEndpointRole.TARGET;f.start()
            assertTrue(f.waiting.await(12,TimeUnit.SECONDS))
            assertTrue("missing jump keepalives",f.probes.getValue(SshEndpointRole.JUMP).await(8,TimeUnit.SECONDS))
            f.connection!!.close();f.awaitDone()
        }
    }

    @Test fun passwordAndPrivateKeyCanBeMixedInEitherDirection() {
        for(targetKey in listOf(false,true))Fixture(keyAuth=targetKey,jumpKeyAuth=!targetKey).use { f->
            f.start();f.awaitOpen();f.roundTrip();f.connection!!.close();f.awaitDone()
            assertEquals("私钥口令",f.prompts.single{it.role==if(targetKey)SshEndpointRole.TARGET else SshEndpointRole.JUMP}.title)
            assertEquals("SSH 密码",f.prompts.single{it.role==if(targetKey)SshEndpointRole.JUMP else SshEndpointRole.TARGET}.title)
        }
    }

    @Test fun reconnectBuildsANewChainAndReusesBothTrustRecords() {
        Fixture().use { f->
            f.start();f.awaitOpen();f.connection!!.close();f.awaitDone()
            val first=f.connection
            f.trusted.clear();f.prompts.clear()
            f.start();f.awaitOpen();f.roundTrip();f.connection!!.close();f.awaitDone()
            assertNotSame(first,f.connection)
            assertTrue(f.trusted.isEmpty())
            assertEquals(listOf(SshEndpointRole.JUMP,SshEndpointRole.TARGET),f.prompts.map{it.role})
        }
    }

    @Test fun rejectedFingerprintOnEitherEndpointClosesTheWholeChain() {
        for(role in SshEndpointRole.entries)Fixture().use { f->
            f.rejectRole=role;f.start();f.awaitDone()
            assertEquals(SshEndKind.FAILURE,f.result.get().kind)
            assertTrue("expected $role: ${f.result.get().describe()}",f.result.get().summary.contains(role.label))
            assertEquals(1L,f.opened.count)
        }
    }

    @Test fun changedFingerprintOnEitherEndpointIsNotOverwritten() {
        for(role in SshEndpointRole.entries)Fixture().use { f->
            f.home.mkdirs()
            val pair=KeyPair.genKeyPair(JSch(),KeyPair.RSA,2048)
            val host=if(role==SshEndpointRole.JUMP)"127.0.0.1" else "localhost"
            val port=if(role==SshEndpointRole.JUMP)f.jump.port else f.target.port
            val record=try {"[$host]:$port ssh-rsa ${Base64.getEncoder().encodeToString(pair.publicKeyBlob)}"}finally{pair.dispose()}
            File(f.home,"known_hosts").writeText("$record\n")
            f.start();f.awaitDone()
            assertFalse(f.trusted.any{it.role==role})
            assertTrue(File(f.home,"known_hosts").readLines().contains(record))
            assertTrue(f.result.get().summary.contains("主机密钥已变化"))
        }
    }

    @Test fun authenticationCancellationAndFailureOnEitherEndpointCloseBothSessions() {
        for(role in SshEndpointRole.entries)for(cancel in listOf(false,true))Fixture().use { f->
            if(cancel)f.cancelRole=role else f.wrongPasswordRole=role
            f.start();f.awaitDone()
            assertTrue("expected $role cancel=$cancel: ${f.result.get().describe()}",f.result.get().summary.contains(role.label))
            assertEquals(1L,f.opened.count)
        }
    }

    @Test fun closingDuringEitherAuthenticationUnblocksTheRequest() {
        for(role in SshEndpointRole.entries)Fixture().use { f->
            f.waitRole=role;f.start()
            assertTrue(f.waiting.await(12,TimeUnit.SECONDS))
            f.connection!!.close();f.awaitDone()
            assertEquals(SshEndKind.CANCELLED,f.result.get().kind)
        }
    }

    @Test fun deniedForwardAndUnreachableTargetFailWithoutOpeningExec() {
        Fixture(denyForward=true).use { f->
            f.start();f.awaitDone();assertEquals(1L,f.opened.count)
        }
        Fixture().use { f->
            val unusedPort=java.net.ServerSocket(0).use{it.localPort}
            f.start(unusedPort);f.awaitDone();assertEquals(1L,f.opened.count)
        }
    }

    @Test fun lossOfEitherEndpointEndsTheChain() {
        for(role in SshEndpointRole.entries)Fixture().use { f->
            f.start();f.awaitOpen()
            (if(role==SshEndpointRole.JUMP)f.jump else f.target).stop(true)
            f.awaitDone();assertEquals(SshEndKind.TRANSPORT,f.result.get().kind)
        }
    }

    @Test fun silentEndpointTriggersKeepaliveFailureAndCleansUpBothSessions() {
        for(role in SshEndpointRole.entries)Fixture(silentRole=role,aliveIntervalMs=1000).use { f->
            f.start();f.awaitOpen();f.awaitDone()
            assertEquals(SshEndKind.TRANSPORT,f.result.get().kind)
        }
    }
}
