package io.vtm.tile

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RemoteExecutablePathTest {
    @get:Rule val temp=TemporaryFolder()
    @Test fun defaultsAndPosixPathsKeepTheirMeaning() {
        for(path in listOf(""," ","\t"))assertEquals(RemoteExecutablePath.Kind.DEFAULT,RemoteExecutablePath.kind(path))
        for(path in listOf("/usr/local/bin/vtm-tile","//usr/local/bin/vtm-tile","/opt/工具/${'$'}HOME;`id` & (x)\\vtm-tile --flag")) {
            assertEquals(RemoteExecutablePath.Kind.POSIX,RemoteExecutablePath.kind(path))
        }
    }
    @Test fun acceptsDrivePathsAndNormalUncShares() {
        for(path in listOf("C:\\Tools\\vtm-tile.exe","c:/Program Files/中文/vtm-tile.exe",
            "C:\\VTM %PATH%! & O'Reilly\\${'$'}HOME`(x)\\vtm-tile.exe","\\\\server\\share name\\中文\\vtm-tile.exe")) {
            assertEquals(path,RemoteExecutablePath.Kind.WINDOWS,RemoteExecutablePath.kind(path))
            assertTrue(LocalProfile(host="example.test",user="alice",remoteVtmPath=path).connectionErrors().isEmpty())
        }
    }
    @Test fun rejectsRelativeIncompleteDeviceAndInvalidWindowsPaths() {
        for(path in listOf("vtm-tile","C:vtm-tile.exe","\\Tools\\vtm-tile.exe","C:\\","C:/",
            "\\\\server","\\\\server\\share","\\\\\\share\\vtm-tile.exe","\\\\server\\\\vtm-tile.exe",
            "\\\\.\\C:\\vtm-tile.exe","\\\\?\\C:\\vtm-tile.exe","\\\\?\\UNC\\server\\share\\vtm-tile.exe",
            "C:\\a|b\\vtm-tile.exe","C:\\a\"b\\vtm-tile.exe","C:\\a?b\\vtm-tile.exe","C:\\a*b\\vtm-tile.exe",
            "C:\\a<b\\vtm-tile.exe","C:\\a>b\\vtm-tile.exe","C:\\a:b\\vtm-tile.exe","C:\\a\tb\\vtm-tile.exe",
            "\\\\server\\share\\a\u0001b.exe","/opt/vtm-tile\u0000","\n","\r\n")) {
            assertNull(path,RemoteExecutablePath.kind(path))
            assertTrue(path,"remoteVtmPath" in LocalProfile(host="example.test",user="alice",remoteVtmPath=path).connectionErrors())
        }
    }
    @Test fun windowsPathSurvivesPersistenceCopyAndConnectionSnapshot() {
        val store=LocalProfileStore(temp.root)
        val path="\\\\server\\share %PATH%! & O'Reilly\\中文\\vtm-tile.exe"
        val original=LocalProfile(host="example.test",user="alice",remoteVtmPath=path,remotePin="workspace")
        store.save(original)
        assertEquals(original,LocalProfileStore(temp.root).load().selected)
        val copy=store.copyProfile(original).selected
        assertEquals(path,copy.remoteVtmPath)
        assertEquals("workspace",copy.remotePin)
        val snapshot=Profile.from(original)
        store.save(original.copy(remoteVtmPath="C:/Tools/vtm-tile.exe"))
        assertEquals(path,snapshot.remoteVtmPath)
    }
    @Test fun olderProfilesNeedNoMigrationOrNewFields() {
        val store=LocalProfileStore(temp.root)
        store.save(LocalProfile(host="example.test",user="alice"))
        val file=java.io.File(temp.root,"profiles.json")
        val json=org.json.JSONObject(file.readText())
        val entries=json.getJSONArray("items")
        for(index in 0 until entries.length())entries.getJSONObject(index).remove("remoteVtmPath")
        file.writeText(json.toString())
        assertEquals("",LocalProfileStore(temp.root).load().selected.remoteVtmPath)
    }
}
