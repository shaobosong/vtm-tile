package io.vtm.tile

import java.util.Base64

internal object SshLaunch {
    fun remoteCommand(p: LocalProfile): String {
        require(p.connectionErrors().isEmpty())
        return launchCommand(p)
    }
    private fun launchCommand(p: LocalProfile): String {
        if(RemoteExecutablePath.kind(p.remoteVtmPath)==RemoteExecutablePath.Kind.WINDOWS) {
            return windowsCommand(p.remoteVtmPath,if(p.remotePin.isBlank())emptyList() else listOf("-p",p.remotePin))
        }
        val executable = if (p.remoteVtmPath.isBlank()) "vtm-tile" else shellLiteral(p.remoteVtmPath)
        return executable + if (p.remotePin.isBlank()) "" else " -p ${p.remotePin}"
    }
    internal const val WINDOWS_COMMAND_PREFIX="powershell.exe -NoLogo -NoProfile -NonInteractive -EncodedCommand "
    /** The outer shell sees only ASCII switches and Base64, never the executable path. */
    internal fun windowsCommand(executable:String,arguments:List<String>):String {
        require(RemoteExecutablePath.kind(executable)==RemoteExecutablePath.Kind.WINDOWS)
        require(arguments.none{'\u0000' in it})
        fun literal(value:String)="'"+value.replace("'","''")+"'"
        // Resolve an ApplicationInfo first: the call operator alone can expand [..] in paths.
        val target="(Get-Command -Name ([System.Management.Automation.WildcardPattern]::Escape(${literal(executable)})) -CommandType Application -ErrorAction Stop)"
        val invocation=(listOf(target)+arguments.map(::literal)).joinToString(" ")
        // Direct native invocation inherits the binary streams; do not add a pipeline.
        val script="\$ErrorActionPreference='Stop'; & $invocation; exit \$LASTEXITCODE"
        return WINDOWS_COMMAND_PREFIX+Base64.getEncoder().encodeToString(script.toByteArray(Charsets.UTF_16LE))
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
