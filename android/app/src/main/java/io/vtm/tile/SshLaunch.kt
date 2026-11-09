package io.vtm.tile

import java.io.File

internal object SshLaunch {
    fun arguments(p:LocalProfile,sshHome:File,key:File?):List<String> {
        require(p.connectionErrors().isEmpty()){p.connectionErrors().values.joinToString("；")}
        val args=mutableListOf("ssh","-T","-F","/dev/null","-o","StrictHostKeyChecking=ask","-o","FingerprintHash=sha256","-o","VerifyHostKeyDNS=no","-o","UserKnownHostsFile=${File(sshHome,"known_hosts").absolutePath}","-o","GlobalKnownHostsFile=/dev/null","-o","ConnectTimeout=20","-o","ServerAliveInterval=15","-o","ServerAliveCountMax=3","-p",p.port.toString(),"-l",p.user)
        if(p.keyAuth){require(key?.isFile==true){"请先导入私钥"};args+=listOf("-o","IdentitiesOnly=yes","-i",key!!.absolutePath)}
        else args+=listOf("-o","PubkeyAuthentication=no")
        args+=listOf("--",p.host,"vtm-tile"+(if(p.remotePin.isBlank())"" else " -p ${p.remotePin}"))
        return args
    }
    fun preview(p:LocalProfile):String = "vtm-tile ssh -p ${p.port} ${p.user.ifBlank{"user"}}@${p.host.ifBlank{"host"}} vtm-tile"+(if(p.remotePin.isBlank())"" else " -p ${p.remotePin}")
}
