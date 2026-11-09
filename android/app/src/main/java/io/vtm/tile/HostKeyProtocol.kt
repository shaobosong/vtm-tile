package io.vtm.tile

import java.io.DataInputStream
import java.io.InputStream

internal data class HostKeyInfo(val host:String,val port:Int,val keyType:String,val fingerprint:String)

internal object HostKeyProtocol {
    fun read(input:InputStream,token:String):HostKeyInfo {
        val data=DataInputStream(input)
        fun field():String {
            val size=data.readInt()
            require(size in 1..4096){"Invalid host-key message length"}
            return ByteArray(size).also{data.readFully(it)}.toString(Charsets.UTF_8)
        }
        require(field()==token){"Invalid host-key token"}
        val host=field();val port=field().toInt();val type=field();val fingerprint=field()
        require(port in 1..65535 && host.none{it.isISOControl()} && type.matches(Regex("[A-Za-z0-9@._+-]+")))
        require(fingerprint.matches(Regex("SHA256:[A-Za-z0-9+/]+={0,2}")))
        return HostKeyInfo(host,port,type,fingerprint)
    }
}
