package io.vtm.tile

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.InputStream
import org.junit.Assert.*
import org.junit.Test

class HostKeyProtocolTest {
    private fun message(token:String="secret",port:String="2222",fp:String="SHA256:abc123+/",size:Int?=null):ByteArray {
        val bytes=ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            if(size!=null)out.writeInt(size)
            else for(field in listOf(token,"2001:db8::1",port,"ED25519",fp)) {
                val value=field.toByteArray();out.writeInt(value.size);out.write(value)
            }
        }
        return bytes.toByteArray()
    }
    @Test fun readsFragmentedHandshakeWithoutTerminalText() {
        val source=ByteArrayInputStream(message())
        val fragments=object:InputStream(){
            override fun read()=source.read()
            override fun read(b:ByteArray,off:Int,len:Int)=source.read(b,off,minOf(1,len))
        }
        assertEquals(HostKeyInfo("2001:db8::1",2222,"ED25519","SHA256:abc123+/"),HostKeyProtocol.read(fragments,"secret"))
    }
    @Test fun rejectsWrongTokenInvalidLengthsPortAndFingerprint() {
        for(bytes in listOf(message(token="wrong"),message(size=-1),message(size=4097),message(port="0"),message(fp="MD5:old"),message().dropLast(1).toByteArray())) {
            try {HostKeyProtocol.read(ByteArrayInputStream(bytes),"secret");fail("Malformed request accepted")}
            catch(_:java.io.IOException){}catch(_:IllegalArgumentException){}
        }
    }
    @Test fun requestAnswersOnlyOnceAndRejectsCancellation() {
        val info=HostKeyInfo("example.test",22,"ED25519","SHA256:abc")
        val allow=HostKeyRequest(info);allow.answer(true);allow.answer(false);assertTrue(allow.await())
        val cancel=HostKeyRequest(info);cancel.answer(false);cancel.answer(true);assertFalse(cancel.await())
    }
}
