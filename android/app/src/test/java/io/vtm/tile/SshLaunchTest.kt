package io.vtm.tile

import org.junit.Test
import org.junit.Assert.*
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File

class SshLaunchTest {
    @get:Rule val temp=TemporaryFolder()
    private fun profile()=LocalProfile(name="SSH",host="example.test",user="alice",port=2222,remotePin="codex-test-client-123")
    @Test fun sshIsMandatoryAndPinBelongsToRemoteCommand() {
        val p=profile();val args=SshLaunch.arguments(p,temp.root,null)
        assertEquals("ssh",args.first());assertFalse(args.contains("-s"));assertFalse(args.contains("-r"))
        assertEquals("2222",args[args.indexOf("-p")+1]);assertEquals("vtm-tile -p codex-test-client-123",args.last())
        assertTrue(args.contains("StrictHostKeyChecking=ask"));assertTrue(args.contains("PubkeyAuthentication=no"))
        assertTrue(args.contains("FingerprintHash=sha256"))
    }
    @Test fun blankPinUsesRemoteDefaultAndIpv6StaysOneArgument() {
        val args=SshLaunch.arguments(profile().copy(host="2001:db8::1",remotePin=""),temp.root,null)
        assertEquals("vtm-tile",args.last());assertEquals("2001:db8::1",args[args.indexOf("--")+1])
    }
    @Test fun rejectsIncompleteTargetAndShellInjection() {
        for(p in listOf(LocalProfile.default(),profile().copy(host="-oProxyCommand=x"),profile().copy(port=0),profile().copy(remotePin="x;rm -rf"))) {
            assertTrue(p.connectionErrors().isNotEmpty())
            try{SshLaunch.arguments(p,temp.root,null);fail("accepted invalid target")}catch(_:IllegalArgumentException){}
        }
    }
    @Test fun explicitKeyIsRequiredAndItsPathRemainsOneArgument() {
        val p=profile().copy(keyAuth=true)
        try{SshLaunch.arguments(p,temp.root,null);fail("missing key accepted")}catch(_:IllegalArgumentException){}
        val key=File(temp.root,"my key").also{it.writeText("test")}
        val args=SshLaunch.arguments(p,temp.root,key)
        assertEquals(key.absolutePath,args[args.indexOf("-i")+1]);assertTrue(args.contains("IdentitiesOnly=yes"))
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
