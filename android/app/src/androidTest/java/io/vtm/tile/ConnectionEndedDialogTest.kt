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
            if(visible)key(generation) {
                val name=callbackName
                ConnectionEndedDialog("测试服务器","连接中断",ready,{choices.add("exit")},{choices.add(name)})
            }
        }}
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
    }
    private fun advance(ms:Long) {
        compose.mainClock.advanceTimeBy(ms)
        compose.waitForIdle()
    }
    private fun countdown(seconds:Int)=compose.onNodeWithText("重新连接（${seconds}s）")

    @Test fun countsDownAndAutomaticallyReconnectsOnlyOnce() {
        mount()
        countdown(5).assertIsEnabled()
        for(seconds in 4 downTo 1){advance(1000);countdown(seconds).assertIsDisplayed()}
        compose.runOnIdle {assertTrue(choices.isEmpty())}
        advance(1000)
        compose.runOnIdle {assertEquals(listOf("reconnect"),choices)}
        advance(6000)
        compose.runOnIdle {assertEquals(listOf("reconnect"),choices)}
    }
    @Test fun cleanupMustFinishBeforeCountdownStartsAndReadinessLossResetsIt() {
        ready=false
        mount()
        compose.onNodeWithText("重新连接").assertIsNotEnabled()
        advance(6000)
        compose.runOnIdle {assertTrue(choices.isEmpty());ready=true}
        advance(16)
        countdown(5).assertIsEnabled()
        advance(2000)
        countdown(3).assertIsDisplayed()
        compose.runOnIdle {ready=false}
        advance(6000)
        compose.runOnIdle {assertTrue(choices.isEmpty());ready=true}
        advance(16)
        countdown(5).assertIsDisplayed()
    }
    @Test fun manualReconnectCancelsAutomaticSubmission() {
        mount()
        advance(2000)
        countdown(3).performClick()
        advance(6000)
        compose.runOnIdle {assertEquals(listOf("reconnect"),choices)}
    }
    @Test fun exitCancelsAutomaticSubmissionEvenBeforeDialogIsRemoved() {
        mount()
        advance(2000)
        compose.onNodeWithText("退出").performClick()
        advance(6000)
        compose.runOnIdle {assertEquals(listOf("exit"),choices)}
    }
    @Test fun removingDialogCancelsCountdownAndShowingAgainStartsAtFive() {
        mount()
        advance(2000)
        compose.runOnIdle {visible=false}
        advance(6000)
        compose.runOnIdle {assertTrue(choices.isEmpty());visible=true}
        advance(16)
        countdown(5).assertIsDisplayed()
    }
    @Test fun newAttemptCancelsOldCountdown() {
        mount()
        advance(4000)
        compose.runOnIdle {generation++}
        advance(16)
        countdown(5).assertIsDisplayed()
        advance(1000)
        countdown(4).assertIsDisplayed()
        compose.runOnIdle {assertTrue(choices.isEmpty())}
    }
    @Test fun automaticReconnectUsesLatestCallbackWithoutRestartingCountdown() {
        mount()
        advance(2000)
        compose.runOnIdle {callbackName="latest"}
        advance(3000)
        compose.runOnIdle {assertEquals(listOf("latest"),choices)}
    }
}
