package io.vtm.tile

internal object SshLaunch {
    fun remoteCommand(p: LocalProfile): String {
        require(p.connectionErrors().isEmpty())
        return launchCommand(p)
    }
    private fun launchCommand(p: LocalProfile): String {
        val executable = if (p.remoteVtmPath.isBlank()) "vtm-tile" else shellLiteral(p.remoteVtmPath)
        return executable + if (p.remotePin.isBlank()) "" else " -p ${p.remotePin}"
    }
    // POSIX shells receive the complete path as one literal executable name.
    private fun shellLiteral(value: String) = "'" + value.replace("'", "'\\''") + "'"
    fun preview(p:LocalProfile):String {
        val command=launchCommand(p)
        // A copied SSH command also crosses the local shell before the remote shell.
        val argument=if(p.remoteVtmPath.isBlank())command else shellLiteral(command)
        return "ssh -p ${p.port} ${p.user.ifBlank{"user"}}@${p.host.ifBlank{"host"}} $argument"
    }
}
