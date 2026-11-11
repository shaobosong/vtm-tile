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
    @Test fun rejectsIncompleteTargetAndShellInjection() {
        for (p in listOf(LocalProfile.default(), profile().copy(host="-oProxyCommand=x"),
                         profile().copy(port=0), profile().copy(remotePin="x;rm -rf"))) {
            try { SshLaunch.remoteCommand(p); fail("Invalid target accepted") }
            catch (_: IllegalArgumentException) {}
        }
    }
    @Test fun sshFieldsAndKeyCopyPersistAndDeleteIndependently() {
        val store=LocalProfileStore(temp.root);val p=profile().copy(keyAuth=true)
        store.saveKey(p,"private fixture".toByteArray());store.save(p)
        assertEquals(p,store.load().selected)
        val copy=store.copyProfile(p).selected
        assertNotEquals(p.id,copy.id);assertEquals("private fixture",store.keyFile(copy).readText())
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
