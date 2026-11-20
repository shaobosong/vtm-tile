package io.vtm.tile

import org.junit.Assert.assertEquals
import org.junit.Test

class ProfilePresentationTest {
    @Test fun defaultPortIsOmittedAndCustomPortRemainsVisible() {
        assertEquals("alice@example.test",LocalProfile(user="alice",host="example.test").targetLabel())
        assertEquals("alice@example.test:2222",LocalProfile(user="alice",host="example.test",port=2222).targetLabel())
    }
    @Test fun incompleteProfileExplainsItsNextStep() {
        assertEquals("待填写 SSH 目标",LocalProfile.default().targetLabel())
    }
    @Test fun activeConnectionMetadataDoesNotChangeWhenSavedProfileIsEdited() {
        var saved=LocalProfile(name="服务器",host="example.test",user="alice",remotePin="original-session",remoteVtmPath="/opt/original/vtm-tile")
        val active=Profile.from(saved)
        saved=saved.copy(remotePin="next-session",remoteVtmPath="/opt/next/vtm-tile")
        assertEquals("original-session",active.pinLabel())
        assertEquals("next-session",Profile.from(saved).pinLabel())
        assertEquals("/opt/original/vtm-tile",active.remoteVtmPath)
        assertEquals("/opt/original/vtm-tile",active.vtmPathLabel())
        assertEquals("/opt/next/vtm-tile",Profile.from(saved).vtmPathLabel())
        saved=saved.copy(remoteVtmPath="")
        assertEquals("/opt/original/vtm-tile",active.vtmPathLabel())
        assertEquals("默认（vtm-tile）",Profile.from(saved).vtmPathLabel())
    }
    @Test fun unspecifiedVtmPathShowsTheDefaultProgramWithoutInventingAnAbsolutePath() {
        for(path in listOf(""," ","\t")) {
            val saved=LocalProfile(remoteVtmPath=path)
            val active=Profile.from(saved)
            val next=Profile.from(saved.copy(remoteVtmPath="/opt/custom/vtm-tile"))
            assertEquals("默认（vtm-tile）",active.vtmPathLabel())
            assertEquals(path,active.remoteVtmPath)
            assertEquals("/opt/custom/vtm-tile",next.vtmPathLabel())
        }
        assertEquals("默认（vtm-tile）",Profile("name","host",22,"user").vtmPathLabel())
    }
    @Test fun customVtmPathIsShownVerbatimWithoutShellQuoting() {
        for(path in listOf("/usr/local/bin/vtm-tile","/opt/中文 VTM/O'Reilly/vtm-tile","/opt/ vtm-tile ")) {
            assertEquals(path,Profile.from(LocalProfile(remoteVtmPath=path)).vtmPathLabel())
        }
    }
    @Test fun unspecifiedPinExplainsDefaultSessionWithoutInventingAnIdentifier() {
        assertEquals("默认会话（未指定 pin）",Profile.from(LocalProfile.default()).pinLabel())
    }

}
