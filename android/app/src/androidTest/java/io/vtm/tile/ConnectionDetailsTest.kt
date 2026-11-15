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
    @Test fun showsCapturedPinWithoutCommandAndClosesExplicitly() {
        var dismissed=false
        val profile=Profile.from(LocalProfile(name="开发服务器",host="example.test",user="alice",port=2222,remotePin="dev-session"))
        compose.setContent {MaterialTheme{ConnectionDetailsDialog(profile){dismissed=true}}}
        compose.onNodeWithText("远端会话 pin：dev-session").assertIsDisplayed()
        compose.onNodeWithText("服务器：example.test",substring=true).assertIsDisplayed()
        compose.onNodeWithText("端口：2222",substring=true).assertIsDisplayed()
        compose.onNodeWithText("连接命令").assertDoesNotExist()
        compose.onNodeWithText("vtm-tile",substring=true).assertDoesNotExist()
        compose.onNodeWithText("完成").performClick()
        compose.runOnIdle{assertTrue(dismissed)}
    }
    @Test fun unspecifiedPinIsShownAsDefaultSession() {
        val profile=Profile.from(LocalProfile(name="默认服务器",host="example.test",user="alice"))
        compose.setContent {MaterialTheme{ConnectionDetailsDialog(profile){}}}
        compose.onNodeWithText("远端会话 pin：默认会话（未指定 pin）").assertIsDisplayed()
    }
    @Test fun jumpPathUsesCapturedConnectionMetadata() {
        val profile=Profile.from(LocalProfile(host="target.test",user="target",jumpEnabled=true,jumpHost=SshJumpHost("jump.test","jump",2222)))
        compose.setContent {MaterialTheme{ConnectionDetailsDialog(profile){}}}
        compose.onNodeWithText("跳板机：jump@jump.test:2222",substring=true).assertIsDisplayed()
        compose.onNodeWithText("连接路径：跳板机 → 目标服务器",substring=true).assertIsDisplayed()
    }
}
