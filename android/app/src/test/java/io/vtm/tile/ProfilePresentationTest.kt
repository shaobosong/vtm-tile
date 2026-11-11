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
    @Test fun activePinMetadataDoesNotChangeWhenSavedProfileIsEdited() {
        var saved=LocalProfile(name="服务器",host="example.test",user="alice",remotePin="original-session")
        val active=Profile.from(saved)
        saved=saved.copy(remotePin="next-session")
        assertEquals("original-session",active.pinLabel())
        assertEquals("next-session",Profile.from(saved).pinLabel())
    }
    @Test fun unspecifiedPinExplainsDefaultSessionWithoutInventingAnIdentifier() {
        assertEquals("默认会话（未指定 pin）",Profile.from(LocalProfile.default()).pinLabel())
    }

}
