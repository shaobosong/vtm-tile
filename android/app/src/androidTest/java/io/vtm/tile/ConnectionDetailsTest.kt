package io.vtm.tile

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Captured connection metadata only; no SSH, service or VTM session. */
class ConnectionDetailsTest {
    @get:Rule val compose=createComposeRule()
    @Test fun showsCapturedPathAndPinWithoutCommandAndClosesExplicitly() {
        var dismissed=false
        val profile=Profile.from(LocalProfile(name="开发服务器",host="example.test",user="alice",port=2222,remotePin="dev-session",remoteVtmPath="/opt/中文 VTM/O'Reilly/vtm-tile"))
        compose.setContent {MaterialTheme{ConnectionDetailsDialog(profile){dismissed=true}}}
        compose.onNodeWithText("远端 VTM 路径：/opt/中文 VTM/O'Reilly/vtm-tile").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("远端会话 pin：dev-session").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("服务器：example.test",substring=true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("端口：2222",substring=true).assertIsDisplayed()
        compose.onNodeWithText("连接命令").assertDoesNotExist()
        compose.onNodeWithText(" -p dev-session",substring=true).assertDoesNotExist()
        compose.onNodeWithText("完成").performClick()
        compose.runOnIdle{assertTrue(dismissed)}
    }
    @Test fun unspecifiedPinIsShownAsDefaultSession() {
        val profile=Profile.from(LocalProfile(name="默认服务器",host="example.test",user="alice"))
        compose.setContent {MaterialTheme{ConnectionDetailsDialog(profile){}}}
        compose.onNodeWithText("远端 VTM 路径：默认（vtm-tile）").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("远端会话 pin：默认会话（未指定 pin）").performScrollTo().assertIsDisplayed()
    }
    @Test fun jumpPathUsesCapturedConnectionMetadata() {
        val executable="/opt/中文 VTM tools/"+"很长的目录/".repeat(10)+"O'Reilly/vtm-tile"
        var saved=LocalProfile(host="target.test",user="target",jumpEnabled=true,
            jumpHost=SshJumpHost("jump.test","jump",2222),remoteVtmPath=executable)
        val profile=Profile.from(saved)
        saved=saved.copy(remoteVtmPath="/opt/next/vtm-tile",jumpHost=SshJumpHost("next.test","next",2200))
        compose.setContent {MaterialTheme{ConnectionDetailsDialog(profile){}}}
        compose.onNodeWithText("跳板机：jump@jump.test:2222",substring=true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("连接路径：跳板机 → 目标服务器",substring=true).assertIsDisplayed()
        compose.onNodeWithText("远端 VTM 路径：$executable").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("远端 VTM 路径：${saved.remoteVtmPath}").assertDoesNotExist()
        compose.onNodeWithText("跳板机：next@next.test:2200",substring=true).assertDoesNotExist()
    }
}
