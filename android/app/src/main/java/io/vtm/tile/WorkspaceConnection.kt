package io.vtm.tile

import android.content.Context
import android.os.Build
import java.io.File
import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient

object LocalConnection {
    fun unavailable(context:Context):String? = when {
        Build.VERSION.SDK_INT<28 -> "需要 Android 9 或更高版本"
        listOf("libvtm_tile_exec.so","libssh_exec.so","libvtm_launcher.so","libtermux.so").any { !File(context.applicationInfo.nativeLibraryDir,it).isFile } -> "当前 APK 未包含完整的 arm64 VTM / SSH / PTY 程序"
        else -> null
    }
    fun create(context:Context,profile:LocalProfile,client:TerminalSessionClient,hostKeyEnvironment:Array<String> = emptyArray()):TerminalSession {
        unavailable(context)?.let {error(it)}
        require(profile.connectionErrors().isEmpty()){profile.connectionErrors().values.joinToString("；")}
        val home=File(context.filesDir,"local/home");val tmp=File(context.cacheDir,"local-tmp")
        val prefix=File(context.filesDir,"local/usr");val sshHome=File(context.filesDir,"ssh")
        listOf(home,tmp,prefix,sshHome,File(home,".config/vtm")).forEach {check(it.isDirectory || it.mkdirs())}
        android.system.Os.chmod(sshHome.path,448)
        val key=LocalProfileStore(File(context.filesDir,"local-profiles")).keyFile(profile)
        if(key.isFile)android.system.Os.chmod(key.path,384)
        val lib=context.applicationInfo.nativeLibraryDir
        val env=arrayOf("HOME=$home","PREFIX=$prefix","TMPDIR=$tmp","XDG_CONFIG_HOME=$home/.config","SHELL=/system/bin/sh","PATH=/system/bin:/system/xbin","TERM=xterm-256color","COLORTERM=truecolor","LANG=C.UTF-8","VTM_SSH_EXECUTABLE=$lib/libssh_exec.so")+hostKeyEnvironment
        val args=listOf("vtm-launcher","$lib/libvtm_tile_exec.so")+SshLaunch.arguments(profile,sshHome,key)
        return TerminalSession("$lib/libvtm_launcher.so",home.path,args.toTypedArray(),env+"VTM_ANDROID_CONNECTION_MANAGED=1",2000,client).also {it.setExitMessageEnabled(false)}
    }
}
