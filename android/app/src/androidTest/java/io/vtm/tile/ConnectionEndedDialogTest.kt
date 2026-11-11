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
    private var ready by mutableStateOf(true)
    private var visible by mutableStateOf(true)
    private var generation by mutableIntStateOf(1)
    private var callbackName by mutableStateOf("reconnect")
    private val choices=mutableListOf<String>()

    private fun mount() {
        compose.mainClock.autoAdvance=false
        compose.setContent {MaterialTheme {
            if(visible)key(generation) { androidx.compose.foundation.layout.Column {
                val name=callbackName
                val attempt=ConnectionAttempt().start(LocalProfile(name="测试服务器"))
                ConnectionFlowScreen(attempt.finish(attempt.generation,"连接中断"),ConnectionStage.CONNECTING,ready,null,null,
                    {choices.add("exit")},{choices.add(name)},{_,_->},{_,_->})
                }
            }
        }}
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
    }
    private fun advance(ms:Long) {
        compose.mainClock.advanceTimeBy(ms)
        compose.waitForIdle()
    }
    @Test fun waitingDoesNotReconnect() {
        mount();advance(10000)
        compose.onNodeWithText("重新连接").assertIsEnabled()
        compose.runOnIdle{assertTrue(choices.isEmpty())}
    }
    @Test fun cleanupMustFinishBeforeRetry() {
        ready=false;mount()
        compose.onNodeWithText("重新连接").assertIsNotEnabled()
        advance(6000)
        compose.runOnIdle{assertTrue(choices.isEmpty());ready=true}
        advance(16)
        compose.onNodeWithText("重新连接").performClick()
        compose.runOnIdle{assertEquals(listOf("reconnect"),choices)}
    }
    @Test fun explicitExitDoesNotRetry() {
        mount();compose.onNodeWithText("返回首页").performClick();advance(6000)
        compose.runOnIdle{assertEquals(listOf("exit"),choices)}
    }
    @Test fun detailsAreExpandedWithoutInteraction() {
        mount()
        compose.onNodeWithText("技术详情").assertDoesNotExist()
        compose.onNodeWithText("连接中断").assertIsDisplayed()
        compose.runOnIdle{assertTrue(choices.isEmpty())}
    }
}
