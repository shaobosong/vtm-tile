package io.vtm.tile


internal object SshLaunch {
    fun remoteCommand(p: LocalProfile): String {
        require(p.connectionErrors().isEmpty())
        return "vtm-tile" + if (p.remotePin.isBlank()) "" else " -p ${p.remotePin}"
    }
    fun preview(p:LocalProfile):String = "ssh -p ${p.port} ${p.user.ifBlank{"user"}}@${p.host.ifBlank{"host"}} vtm-tile"+(if(p.remotePin.isBlank())"" else " -p ${p.remotePin}")
}
