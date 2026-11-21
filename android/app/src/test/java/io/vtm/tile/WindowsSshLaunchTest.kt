package io.vtm.tile

import java.io.File
import java.util.Base64
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.nio.file.Files

internal fun decodedWindowsCommand(command:String):String {
    val prefix="powershell.exe -NoLogo -NoProfile -NonInteractive -EncodedCommand "
    assertTrue(command,command.startsWith(prefix))
    val encoded=command.removePrefix(prefix)
    assertTrue(encoded.matches(Regex("[A-Za-z0-9+/]+={0,2}")))
    val script=String(Base64.getDecoder().decode(encoded),Charsets.UTF_16LE)
    assertFalse(script.startsWith("\uFEFF"))
    return script
}

/** Shell fixtures use Python and copied system CMD only; never VTM or a remote session. */
class WindowsSshLaunchTest {
    @get:Rule val temp=TemporaryFolder()
    private fun profile(path:String,pin:String="codex-test-memory-only")=LocalProfile(host="example.test",user="alice",remoteVtmPath=path,remotePin=pin)
    @Test fun executableAndPinAreSeparatePowerShellLiteralsInsideUtf16Base64() {
        val path="C:\\VTM %PATH%! & O'Reilly\\中文\\vtm-tile.exe"
        val command=SshLaunch.remoteCommand(profile(path))
        assertEquals("\$ErrorActionPreference='Stop'; & (Get-Command -Name ([System.Management.Automation.WildcardPattern]::Escape('C:\\VTM %PATH%! & O''Reilly\\中文\\vtm-tile.exe')) -CommandType Application -ErrorAction Stop) '-p' 'codex-test-memory-only'; exit \$LASTEXITCODE",decodedWindowsCommand(command))
        assertFalse(command.contains(path))
        assertEquals("ssh -p 22 alice@example.test '$command'",SshLaunch.preview(profile(path)))
    }
    @Test fun forwardSlashesAndUncPathsKeepTheirOriginalTextWithoutAPin() {
        for(path in listOf("C:/Tools/vtm-tile.exe","\\\\server\\share name\\vtm-tile.exe")) {
            assertEquals("\$ErrorActionPreference='Stop'; & (Get-Command -Name ([System.Management.Automation.WildcardPattern]::Escape('$path')) -CommandType Application -ErrorAction Stop); exit \$LASTEXITCODE",decodedWindowsCommand(SshLaunch.remoteCommand(profile(path,""))))
        }
    }
    @Test fun shellSyntaxInsideThePathCannotAddArgumentsOrCommands() {
        val path="C:\\data; echo INJECTED & ${'$'}HOME`!%PATH%\\vtm-tile.exe --flag"
        val script=decodedWindowsCommand(SshLaunch.remoteCommand(profile(path,"session-1")))
        assertEquals("\$ErrorActionPreference='Stop'; & (Get-Command -Name ([System.Management.Automation.WildcardPattern]::Escape('$path')) -CommandType Application -ErrorAction Stop) '-p' 'session-1'; exit \$LASTEXITCODE",script)
        assertFalse("\\n" in SshLaunch.remoteCommand(profile(path)))
    }
    private fun python():String {
        assumeTrue(System.getProperty("os.name").orEmpty().startsWith("Windows"))
        val file=System.getenv("VTM_PYTHON")?.let(::File)
        assumeTrue("Set VTM_PYTHON to the Python fixture interpreter",file?.isFile==true && file.name.equals("python.exe",true))
        return file!!.canonicalPath
    }
    private fun outerShells(command:String):List<Pair<String,List<String>>> {
        val systemRoot=System.getenv("SystemRoot").orEmpty()
        assumeTrue("SystemRoot fixture is unavailable",systemRoot.isNotEmpty())
        val system=File(systemRoot)
        val ps=File(system,"System32/WindowsPowerShell/v1.0/powershell.exe")
        assumeTrue("Windows PowerShell fixture is unavailable",ps.isFile)
        val encoded=Base64.getEncoder().encodeToString(command.toByteArray(Charsets.UTF_16LE))
        val shells=mutableListOf(
            "CMD" to listOf(File(system,"System32/cmd.exe").path,"/d","/s","/c",command),
            "Windows PowerShell" to listOf(ps.path,"-NoLogo","-NoProfile","-NonInteractive","-EncodedCommand",encoded))
        val pwsh=System.getenv("PATH").orEmpty().split(File.pathSeparator).map{File(it,"pwsh.exe")}.firstOrNull{it.isFile}
        if(pwsh!=null)shells.add("PowerShell 7" to listOf(pwsh.path,"-NoLogo","-NoProfile","-NonInteractive","-EncodedCommand",encoded))
        println("Windows shell fixtures: "+shells.joinToString{it.first})
        return shells
    }
    private data class Result(val exit:Int,val output:ByteArray,val errors:String)
    private fun runFixture(arguments:List<String>,input:ByteArray):Result {
        val process=ProcessBuilder(arguments).start()
        val readers=Executors.newFixedThreadPool(2){task->Thread(task,"windows-path-fixture-reader").apply{isDaemon=true}}
        try {
            val output=readers.submit<ByteArray>{process.inputStream.readBytes()}
            val errors=readers.submit<ByteArray>{process.errorStream.readBytes()}
            process.outputStream.use{it.write(input)}
            assertTrue("Windows shell fixture timed out",process.waitFor(20,TimeUnit.SECONDS))
            return Result(process.exitValue(),output.get(5,TimeUnit.SECONDS),String(errors.get(5,TimeUnit.SECONDS),Charsets.UTF_8))
        } finally {
            process.outputStream.close()
            if(process.isAlive){process.destroyForcibly();process.waitFor(5,TimeUnit.SECONDS)}
            readers.shutdownNow()
            process.inputStream.close();process.errorStream.close()
        }
    }
    @Test fun supportedOuterShellsPreserveBinaryStreamsAndFailureStatus() {
        val executable=python()
        val payload=ByteArray(1037){(it%256).toByte()}
        for(code in listOf(0,7)) {
            val echo="import sys;sys.stdout.buffer.write(sys.stdin.buffer.read());sys.stdout.buffer.flush();sys.stderr.write('fixture diagnostic\\n');sys.exit($code)"
            val command=SshLaunch.windowsCommand(executable,listOf("-u","-c",echo))
            for((name,arguments)in outerShells(command)) {
                val result=runFixture(arguments,payload)
                assertArrayEquals(name,payload,result.output)
                assertTrue(name+": "+result.errors,result.errors.contains("fixture diagnostic"))
                if(code==0)assertEquals(name,0,result.exit)else assertNotEquals(name,0,result.exit)
            }
        }
    }
    @Test fun supportedOuterShellsPreserveUnicodeAndShellMetacharacterArguments() {
        val executable=python()
        val value="C:\\中文 & O'Reilly\\${'$'}HOME;%PATH%!`(x)\\vtm-tile.exe"
        val echo="import sys;sys.stdout.buffer.write(sys.argv[1].encode('utf-8'))"
        val command=SshLaunch.windowsCommand(executable,listOf("-u","-c",echo,value))
        for((name,arguments)in outerShells(command)) {
            val result=runFixture(arguments,byteArrayOf())
            assertEquals(name+": "+result.errors,0,result.exit)
            assertArrayEquals(name,value.toByteArray(Charsets.UTF_8),result.output)
        }
    }
    @Test fun bracketedExecutableNamesAreLiteralEvenWhenALookalikeExists() {
        python()
        val directory=temp.newFolder("literal %PATH%! & O'Reilly")
        val name="probe[1] ` & O'Reilly.exe"
        val target=File(directory,name)
        val lookalike=File(directory,"probe1 ` & O'Reilly.exe")
        val systemCmd=File(System.getenv("SystemRoot").orEmpty(),"System32/cmd.exe")
        Files.copy(systemCmd.toPath(),lookalike.toPath())
        val command=SshLaunch.windowsCommand(target.canonicalPath,listOf("/d","/s","/c","echo exact-literal"))
        for((name,arguments)in outerShells(command)) {
            val result=runFixture(arguments,byteArrayOf())
            assertNotEquals(name+": a missing literal must not run its lookalike",0,result.exit)
            assertTrue(name,result.output.isEmpty())
        }
        Files.copy(systemCmd.toPath(),target.toPath())
        for((name,arguments)in outerShells(command)) {
            val result=runFixture(arguments,byteArrayOf())
            assertEquals(name+": "+result.errors,0,result.exit)
            assertEquals(name,"exact-literal",String(result.output,Charsets.UTF_8).trim())
        }
    }
    @Test fun missingWindowsExecutableFailsWithDiagnosticsAndNoStdout() {
        python()
        val missing="C:\\codex-path-fixture-"+UUID.randomUUID()+"\\missing.exe"
        assertFalse(File(missing).exists())
        val command=SshLaunch.remoteCommand(profile(missing,""))
        for((name,arguments)in outerShells(command)) {
            val result=runFixture(arguments,byteArrayOf())
            assertNotEquals(name,0,result.exit)
            assertTrue(name,result.errors.isNotBlank())
            assertTrue(name,result.output.isEmpty())
        }
    }
}
