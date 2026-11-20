package io.vtm.tile

import org.junit.Test
import org.junit.Assert.*
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File

class SshLaunchTest {
    @get:Rule val temp=TemporaryFolder()
    private fun profile()=LocalProfile(name="SSH",host="example.test",user="alice",port=2222,remotePin="codex-test-client-123")
    @Test fun commandPreservesRemotePin() {
        assertEquals("vtm-tile -p codex-test-client-123", SshLaunch.remoteCommand(profile()))
        assertEquals("vtm-tile", SshLaunch.remoteCommand(profile().copy(remotePin="")))
        assertEquals("vtm-tile", SshLaunch.remoteCommand(profile().copy(host="2001:db8::1", remotePin="")))
    }
    @Test fun blankExecutablePathKeepsTheOriginalCommandAndPreview() {
        for (path in listOf("", " ", "\t")) {
            val p=profile().copy(remoteVtmPath=path)
            assertEquals("vtm-tile -p codex-test-client-123",SshLaunch.remoteCommand(p))
            assertEquals("vtm-tile",SshLaunch.remoteCommand(p.copy(remotePin="")))
            assertEquals("ssh -p 2222 alice@example.test vtm-tile -p codex-test-client-123",SshLaunch.preview(p))
        }
    }
    @Test fun absoluteExecutablePathAndPreviewKeepThePinSeparate() {
        for(path in listOf("/usr/local/bin/vtm-tile","/opt/中文 VTM/vtm-tile","/data/data/com.termux/files/usr/bin/vtm-tile")) {
            val p=profile().copy(remoteVtmPath=path)
            assertEquals("'$path' -p codex-test-client-123",SshLaunch.remoteCommand(p))
            assertEquals("'$path'",SshLaunch.remoteCommand(p.copy(remotePin="")))
            assertEquals("ssh -p 2222 alice@example.test ''\\''$path'\\'' -p codex-test-client-123'",SshLaunch.preview(p))
        }
    }
    @Test fun quotesAndShellMetacharactersStayInsideOneLiteralExecutableName() {
        val quoted=profile().copy(remoteVtmPath="/opt/O'Reilly/vtm-tile",remotePin="")
        assertEquals("'/opt/O'\\''Reilly/vtm-tile'",SshLaunch.remoteCommand(quoted))
        assertEquals("ssh -p 2222 alice@example.test ''\\''/opt/O'\\''\\'\\'''\\''Reilly/vtm-tile'\\'''",SshLaunch.preview(quoted))
        val literal="""/opt/工具/${'$'}HOME;`id` & (vtm)\tile --flag"""
        assertEquals("'$literal'",SshLaunch.remoteCommand(quoted.copy(remoteVtmPath=literal)))
        val spaced="/opt/ vtm-tile "
        assertEquals("'$spaced'",SshLaunch.remoteCommand(quoted.copy(remoteVtmPath=spaced)))
    }
    @Test fun relativePathsWindowsPathsAndControlCharactersCannotBeLaunched() {
        for(path in listOf("vtm-tile","bin/vtm-tile","./bin/vtm-tile","~/bin/vtm-tile",
            "${'$'}HOME/bin/vtm-tile","C:\\bin\\vtm-tile.exe","/opt/vtm\u0000tile","/opt/vtm\ntile","/opt/vtm\rtile","\n","\r\n")) {
            val p=profile().copy(remoteVtmPath=path)
            assertTrue(path,"remoteVtmPath" in p.connectionErrors())
            try { SshLaunch.remoteCommand(p);fail("Invalid executable path accepted") }
            catch(_:IllegalArgumentException) {}
        }
    }
    @Test fun rejectsIncompleteTargetAndShellInjection() {
        for (p in listOf(LocalProfile.default(), profile().copy(host="-oProxyCommand=x"),
                         profile().copy(port=0), profile().copy(remotePin="x;rm -rf"))) {
            try { SshLaunch.remoteCommand(p); fail("Invalid target accepted") }
            catch (_: IllegalArgumentException) {}
        }
    }
    @Test fun sshFieldsAndKeyCopyPersistAndDeleteIndependently() {
        val store=LocalProfileStore(temp.root);val p=profile().copy(keyAuth=true,remoteVtmPath="/opt/VTM tools/vtm-tile")
        store.saveKey(p,"private fixture".toByteArray());store.save(p)
        assertEquals(p,store.load().selected)
        val copy=store.copyProfile(p).selected
        assertNotEquals(p.id,copy.id);assertEquals(p.remoteVtmPath,copy.remoteVtmPath)
        assertEquals("private fixture",store.keyFile(copy).readText())
        store.delete(copy.id);assertFalse(store.keyFile(copy).exists());assertTrue(store.keyFile(p).exists())
        store.removeKey(p);assertFalse(store.keyFile(p).exists())
    }
    @Test fun oldLocalConfigurationRemainsAnUnlaunchableDraft() {
        val store=LocalProfileStore(temp.root)
        val legacy=LocalProfile(name="old",config="<config/>",script="old-script")
        store.save(legacy)
        val draft=store.load().selected
        assertEquals("<config/>",draft.config);assertTrue(draft.connectionErrors().containsKey("host"))
    }
}
