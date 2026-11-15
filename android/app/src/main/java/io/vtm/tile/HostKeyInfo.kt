package io.vtm.tile

internal enum class SshEndpointRole(val label:String) { TARGET("目标服务器"), JUMP("跳板机") }
internal data class HostKeyInfo(val host:String,val port:Int,val keyType:String,val fingerprint:String,val role:SshEndpointRole=SshEndpointRole.TARGET)
