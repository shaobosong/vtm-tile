package io.vtm.tile

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Dialog only; never launches a terminal or SSH process. */
class ConnectionEndedDialogTest {
    @get:Rule val compose=createComposeRule()
    @Test fun reconnectWaitsForCleanupAndEachChoiceIsExplicit() {
        var ready by mutableStateOf(false)
        val choices=mutableListOf<String>()
        compose.setContent {MaterialTheme {
            ConnectionEndedDialog("测试服务器","连接中断",ready,{choices.add("exit")},{choices.add("reconnect")})
        }}
        compose.onNodeWithText("连接已结束").assertIsDisplayed()
        compose.onNodeWithText("测试服务器",substring=true).assertIsDisplayed()
        compose.onNodeWithText("重新连接").assertIsNotEnabled()
        compose.runOnIdle {ready=true}
        compose.onNodeWithText("重新连接").assertIsEnabled().performClick()
        compose.onNodeWithText("退出").performClick()
        compose.runOnIdle {assertEquals(listOf("reconnect","exit"),choices)}
    }
}
