package io.vtm.tile

import org.junit.Test
import org.junit.Assert.*
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File

class LocalProfileTest {
    @get:Rule val temp=TemporaryFolder()
    private fun store()=LocalProfileStore(File(temp.root,"profiles"))
    @Test fun upgradeAndCorruptRecordsRecoverWithoutTouchingHome() {
        val home=File(temp.root,"home").also{it.mkdirs()}
        val existing=File(home,"settings.xml").also{it.writeText("keep")}
        val store=store();assertEquals("default",store.load().selectedId)
        store.select("default")
        File(temp.root,"profiles/profiles.json").writeText("corrupt")
        assertEquals(LocalProfile.default(),store.load().selected)
        assertEquals("keep",existing.readText())
        store.select("default")
        assertEquals("default",store.load().selectedId)
    }
    @Test fun legacyProfilesDefaultToTheOriginalExecutableWithoutLosingOtherFields() {
        val store=store()
        val p=LocalProfile(host="target.test",user="target",remotePin="codex-test-memory-only",
            jumpEnabled=true,jumpHost=SshJumpHost("jump.test","jump",2222),remoteVtmPath="/opt/vtm-tile")
        store.save(p)
        val file=File(temp.root,"profiles/profiles.json")
        val json=org.json.JSONObject(file.readText())
        val entries=json.getJSONArray("items")
        for(index in 0 until entries.length())entries.getJSONObject(index).remove("remoteVtmPath")
        file.writeText(json.toString())
        assertEquals(p.copy(remoteVtmPath=""),store.load().selected)
        assertEquals("vtm-tile -p codex-test-memory-only",SshLaunch.remoteCommand(store.load().selected))
    }
    @Test fun persistsAllFieldsAndLastSelectionAcrossReopen() {
        val p=LocalProfile(name="中文配置",directory="project folder",environment=listOf(LocalEnv("PATH","/a b:/system/bin")),script="vtm.desktop.Run()",config="<config/>",remoteVtmPath="/opt/中文 VTM/vtm-tile")
        store().save(p)
        assertEquals(p,store().load().selected)
        store().select("default")
        assertEquals("default",store().load().selectedId)
        assertEquals(p,store().load().items.last())
    }
    @Test fun copyAndCancelledDraftDoNotModifySavedOriginal() {
        val original=LocalProfile(name="工作",environment=listOf(LocalEnv("HELLO","world")),remoteVtmPath="/opt/VTM tools/vtm-tile")
        val store=store();store.save(original)
        val draft=original.copy(name="未保存",environment=listOf(LocalEnv("HELLO","changed")))
        assertNotEquals(original,draft)
        assertEquals(original,store.load().selected)
        val copy=original.duplicate();store.save(copy.copy(name="复制后改名"))
        assertNotEquals(original.id,copy.id);assertEquals(original.remoteVtmPath,copy.remoteVtmPath)
        assertEquals(original,store.load().items.first{it.id==original.id})
        assertEquals("复制后改名",store.load().selected.name)
    }
    @Test fun deletingSelectedProfileRemovesOnlyItsGeneratedConfig() {
        val store=store();val p=LocalProfile(name="custom",config="<config/>")
        store.save(p);val config=store.configFile(p)!!
        val unrelated=File(temp.root,"profiles/user-file").also{it.writeText("keep")}
        assertTrue(config.exists())
        assertEquals("default",store.delete(p.id).selectedId)
        assertFalse(config.exists());assertEquals("keep",unrelated.readText())
        try {store.delete("default");fail("deleted last profile")}catch(_:IllegalArgumentException){}
    }
    @Test fun badEntryAndMissingSelectionDoNotLoseValidProfiles() {
        val p=LocalProfile(name="valid");val store=store();store.save(p)
        val path=File(temp.root,"profiles/profiles.json")
        val json=org.json.JSONObject(path.readText()).put("selectedId","missing")
        json.getJSONArray("items").put(org.json.JSONObject().put("id","../../outside"))
        path.writeText(json.toString())
        assertEquals(2,store.load().items.size)
        assertEquals("default",store.load().selectedId)
    }
    @Test fun validatesNamesDuplicateVariablesAndManagedEnvironment() {
        assertTrue("name" in LocalProfile(name=" ").errors())
        for(key in listOf("HOME","PREFIX","TMPDIR","XDG_CONFIG_HOME","VTM_CONFIG","1BAD")) {
            assertTrue(key,"environment" in LocalProfile(environment=listOf(LocalEnv(key,"x"))).errors())
        }
        assertTrue("environment" in LocalProfile(environment=listOf(LocalEnv("X","1"),LocalEnv("X","2"))).errors())
        assertTrue(LocalProfile(environment=listOf(LocalEnv("PATH","/tools:/system/bin"),LocalEnv("SHELL","/system/bin/sh"))).errors().isEmpty())
    }
    @Test fun directoriesResolveFromHomeAndMissingPathsFail() {
        val home=temp.newFolder("home");val project=File(home,"中文 folder").also{it.mkdirs()}
        assertEquals(home.canonicalFile,LocalProfile().workingDirectory(home))
        assertEquals(project.canonicalFile,LocalProfile(directory="中文 folder").workingDirectory(home))
        assertEquals(project.canonicalFile,LocalProfile(directory=project.absolutePath).workingDirectory(home))
        try{LocalProfile(directory="missing").workingDirectory(home);fail("accepted missing directory")}catch(_:IllegalArgumentException){}
    }
    @Test fun configContentIsPreservedAndBlankUsesExistingSettings() {
        val store=store();assertNull(store.configFile(LocalProfile.default()))
        val p=LocalProfile(config="<config/terminal/scrollback size=1000000/>")
        assertEquals(p.config,store.configFile(p)!!.readText())
    }

    @Test fun jumpConfigurationAndBothKeysSurviveCopyAndDeleteIndependently() {
        val store=store()
        val p=LocalProfile(host="target.test",user="target",jumpEnabled=true,jumpHost=SshJumpHost("jump.test","jump",2200,true))
        store.saveKey(p,"target key".toByteArray())
        store.saveKey(p,"jump key".toByteArray(),true)
        store.save(p)
        assertEquals(p,store.load().selected)
        val copied=store.copyProfile(p).selected
        assertEquals(p.jumpHost,copied.jumpHost)
        assertEquals("target key",store.keyFile(copied).readText())
        assertEquals("jump key",store.keyFile(copied,true).readText())
        store.removeKey(copied,true)
        assertTrue(store.keyFile(copied).isFile)
        assertTrue(store.keyFile(p,true).isFile)
        store.saveKey(copied,"replacement".toByteArray(),true)
        store.delete(copied.id)
        assertFalse(store.keyFile(copied).exists())
        assertFalse(store.keyFile(copied,true).exists())
        assertEquals("jump key",store.keyFile(p,true).readText())
        store.save(p.copy(jumpEnabled=false))
        assertEquals(p.jumpHost,store.load().selected.jumpHost)
        store.delete(p.id)
        assertFalse(store.keyFile(p,true).exists())
    }

    @Test fun legacyRecordsDefaultToDirectAndJumpValidationOnlyAppliesWhenEnabled() {
        val store=store();val p=LocalProfile(host="target.test",user="target")
        store.save(p)
        val path=File(temp.root,"profiles/profiles.json")
        val json=org.json.JSONObject(path.readText())
        val entry=json.getJSONArray("items").getJSONObject(1)
        entry.remove("jumpEnabled");entry.remove("jumpHost")
        path.writeText(json.toString())
        assertEquals(p,store.load().selected)
        assertTrue(p.copy(jumpHost=SshJumpHost(port=0)).connectionErrors().isEmpty())
        val errors=p.copy(jumpEnabled=true,jumpHost=SshJumpHost(port=0)).connectionErrors()
        assertTrue(errors.keys.containsAll(listOf("jumpHost","jumpUser","jumpPort")))
        assertTrue(p.copy(jumpEnabled=true,jumpHost=SshJumpHost("2001:db8::1","jump",65535)).connectionErrors().isEmpty())
        assertTrue("jumpHost" in p.copy(jumpEnabled=true,jumpHost=SshJumpHost("-bad","jump")).connectionErrors())
    }

}
