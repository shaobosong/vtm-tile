package io.vtm.tile

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** UI and local IPC only. No SSH, VTM session or process cleanup. */
class HostKeyConfirmationTest {
    @get:Rule val compose=createComposeRule()
    @Test fun displaysActualFingerprintAndReturnsExplicitChoice() {
        val answers=mutableListOf<Boolean>()
        compose.setContent {MaterialTheme {
            HostKeyConfirmationForm(HostKeyInfo("example.test",2222,"ED25519","SHA256:abc123")){answers.add(it)}
        }}
        compose.onNodeWithText("首次连接此目标服务器").assertIsDisplayed()
        compose.onNodeWithText("指纹：SHA256:abc123",substring=true).assertIsDisplayed()
        compose.onNodeWithText("信任并继续").performClick()
        compose.runOnIdle{assertEquals(listOf(true),answers)}
        compose.onNodeWithText("取消连接").performClick()
        compose.runOnIdle{assertEquals(listOf(true,false),answers)}
    }
}
