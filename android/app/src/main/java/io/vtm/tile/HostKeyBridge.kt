package io.vtm.tile

import android.net.LocalServerSocket
import android.net.LocalSocket
import android.os.Handler
import android.os.Looper
import java.io.Closeable
import java.util.UUID
import java.util.concurrent.CountDownLatch

internal class HostKeyRequest(val info:HostKeyInfo) {
    private val ready=CountDownLatch(1)
    @Volatile private var accepted=false
    @Synchronized fun answer(allow:Boolean) {
        if(ready.count!=0L){accepted=allow;ready.countDown()}
    }
    fun await():Boolean {ready.await();return accepted}
}

internal class HostKeyBridge(private val publish:(HostKeyRequest?)->Unit,private val failure:(String)->Unit):Closeable {
    private val name="vtm-hostkey-${UUID.randomUUID()}"
    private val token=UUID.randomUUID().toString()
    private val server=LocalServerSocket(name)
    private val main=Handler(Looper.getMainLooper())
    private val lock=Any()
    @Volatile private var closed=false
    private var socket:LocalSocket?=null
    private var request:HostKeyRequest?=null
    val environment=arrayOf("VTM_HOSTKEY_SOCKET=$name","VTM_HOSTKEY_TOKEN=$token")

    fun start() {
        Thread({
            try {
                while(!closed) {
                    val peer=server.accept()
                    synchronized(lock){if(closed){peer.close();return@Thread};socket=peer}
                    try {
                        require(peer.peerCredentials.uid==android.os.Process.myUid())
                        peer.soTimeout=15000
                        val info=HostKeyProtocol.read(peer.inputStream,token)
                        val pending=HostKeyRequest(info)
                        synchronized(lock){if(closed)return@Thread;request=pending}
                        main.post{if(!closed)publish(pending)}
                        val allow=pending.await()
                        peer.outputStream.write(if(allow)1 else 0)
                        peer.outputStream.flush()
                        main.post{if(!closed)publish(null)}
                        return@Thread
                    } catch(_:IllegalArgumentException) {
                        // Ignore unauthenticated or malformed local callers.
                    } finally {
                        peer.close()
                        synchronized(lock){socket=null}
                    }
                }
            } catch(e:Exception) {
                if(!closed)main.post{if(!closed){publish(null);failure("主机身份确认通道失败：${e.message}")}}
            } finally {runCatching{server.close()}}
        },"ssh-host-key").apply{isDaemon=true;start()}
    }
    override fun close() {
        synchronized(lock){
            closed=true;request?.answer(false);request=null
            runCatching{socket?.shutdownInput()};runCatching{socket?.shutdownOutput()}
            runCatching{socket?.close()}
            // Closing an fd alone need not wake another thread blocked in accept.
            runCatching{android.system.Os.shutdown(server.fileDescriptor,android.system.OsConstants.SHUT_RDWR)}
            runCatching{server.close()}
        }
    }
}
