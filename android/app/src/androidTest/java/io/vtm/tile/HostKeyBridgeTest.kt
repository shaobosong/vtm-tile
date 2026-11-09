package io.vtm.tile

import android.net.LocalSocket
import android.net.LocalSocketAddress
import java.io.DataOutputStream
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.*
import org.junit.Test

/** Exercises only local IPC; never launches SSH or VTM. */
class HostKeyBridgeTest {
    private fun connect(bridge:HostKeyBridge,token:String?=null):LocalSocket {
        val env=bridge.environment.map{it.substringAfter('=')}
        return LocalSocket().also { peer ->
            peer.connect(LocalSocketAddress(env[0],LocalSocketAddress.Namespace.ABSTRACT))
            peer.soTimeout=3000
            val bytesOut=ByteArrayOutputStream()
            val out=DataOutputStream(bytesOut)
            for(field in listOf(token?:env[1],"example.test","2222","ED25519","SHA256:abc123")) {
                val bytes=field.toByteArray();out.writeInt(bytes.size);out.write(bytes)
            }
            out.flush()
            peer.outputStream.write(bytesOut.toByteArray())
        }
    }
    @Test fun explicitAnswersAndDuplicateAnswers() {
        for(allow in listOf(true,false)) {
            val bridge=HostKeyBridge({request->request?.answer(allow);request?.answer(!allow)},{fail(it)})
            try {bridge.start();connect(bridge).use{assertEquals(if(allow)1 else 0,it.inputStream.read())}}
            finally {bridge.close()}
        }
    }
    @Test fun closedRequestCannotApproveAnotherConnection() {
        val published=CountDownLatch(1)
        val old=AtomicReference<HostKeyRequest>()
        val bridge=HostKeyBridge({if(it!=null){old.set(it);published.countDown()}},{fail(it)})
        try {
            bridge.start()
            connect(bridge).use { peer ->
                assertTrue(published.await(3,TimeUnit.SECONDS))
                bridge.close();old.get().answer(true)
                assertFalse(old.get().await())
                assertTrue(runCatching{peer.inputStream.read()}.getOrDefault(-1)!=1)
            }
            val next=HostKeyBridge({it?.answer(false)},{fail(it)})
            try {next.start();connect(next).use{assertEquals(0,it.inputStream.read())}}
            finally {next.close()}
        } finally {bridge.close()}
    }
    @Test fun wrongTokenDoesNotPublishAndNextValidRequestStillWorks() {
        val calls=java.util.concurrent.atomic.AtomicInteger()
        val bridge=HostKeyBridge({if(it!=null){calls.incrementAndGet();it.answer(false)}},{fail(it)})
        try {
            bridge.start()
            connect(bridge,"wrong-token").use{assertTrue(runCatching{it.inputStream.read()}.getOrDefault(-1)!=1)}
            assertEquals(0,calls.get())
            connect(bridge).use{assertEquals(0,it.inputStream.read())}
            assertEquals(1,calls.get())
        } finally {bridge.close()}
    }
}
