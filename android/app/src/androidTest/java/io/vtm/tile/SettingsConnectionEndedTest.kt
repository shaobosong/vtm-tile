package io.vtm.tile

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Simulated attempt state only; never starts a terminal, service, or SSH process. */
class SettingsConnectionEndedTest {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()
    private lateinit var store:WorkspaceSettingsStore
    private lateinit var originalSettings:WorkspaceSettingsValue
    private lateinit var originalAttempt:ConnectionAttempt

    @Before fun prepare() {
        compose.runOnIdle {
            check(Workspace.owner==null && Workspace.pending==null && !Workspace.busy)
            store=WorkspaceSettingsStore(compose.activity)
            originalSettings=store.load()
            originalAttempt=Workspace.attempt
            Workspace.attempt=ConnectionAttempt()
        }
    }

    @After fun restore() {
        compose.runOnIdle {
            if(::originalAttempt.isInitialized)Workspace.attempt=originalAttempt
            if(::originalSettings.isInitialized)store.save(originalSettings)
        }
    }

    private fun finishAttempt() {
        // Keep simulated time frozen so this Activity test cannot start a real reconnect.
        compose.mainClock.autoAdvance=false
        compose.runOnIdle {
            if(Workspace.attempt.phase==ConnectionPhase.IDLE)Workspace.attempt=Workspace.attempt.start(LocalProfile(name="测试连接"))
            Workspace.attempt=Workspace.attempt.finish(Workspace.attempt.generation,"测试连接中断")
        }
        compose.mainClock.advanceTimeByFrame()
    }

    private fun editThenFinish() {
        compose.onNodeWithText("设置").performClick()
        val fit=compose.onNodeWithTag("terminal-fit-switch")
        fit.performScrollTo().performClick()
        val id=fit.fetchSemanticsNode().id
        finishAttempt()
        compose.onNodeWithText("工作区设置").assertIsDisplayed()
        compose.onNodeWithText("连接已结束").assertDoesNotExist()
        assertEquals(id,fit.fetchSemanticsNode().id)
        fit.assertIsDisplayed().assertIsToggleable()
        if(originalSettings.terminalFit)fit.assertIsOff() else fit.assertIsOn()
        // Draft undo/redo history also survives the connection ending.
        compose.onNodeWithContentDescription("撤销").performClick()
        compose.mainClock.advanceTimeByFrame()
        if(originalSettings.terminalFit)fit.assertIsOn() else fit.assertIsOff()
        compose.onNodeWithContentDescription("重做").performClick()
        compose.mainClock.advanceTimeByFrame()
        if(originalSettings.terminalFit)fit.assertIsOff() else fit.assertIsOn()
        compose.mainClock.advanceTimeBy(6000)
        compose.onNodeWithText("工作区设置").assertIsDisplayed()
        compose.onNodeWithText("连接已结束").assertDoesNotExist()
    }

    @Test fun cancelPreservesStoredSettingsAndRevealsReconnect() {
        editThenFinish()
        compose.onNodeWithText("取消").performClick()
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithText("工作区设置").assertDoesNotExist()
        compose.onNodeWithText("连接已结束").assertIsDisplayed()
        compose.onNodeWithText("重新连接").assertIsEnabled()
        compose.runOnIdle {assertEquals(originalSettings.terminalFit,store.load().terminalFit)}
    }

    @Test fun saveCommitsDraftAndRevealsReconnect() {
        editThenFinish()
        compose.onNodeWithText("保存").performClick()
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithText("工作区设置").assertDoesNotExist()
        compose.onNodeWithText("连接已结束").assertIsDisplayed()
        compose.onNodeWithText("重新连接").assertIsEnabled()
        compose.runOnIdle {assertEquals(!originalSettings.terminalFit,store.load().terminalFit)}
    }

    @Test fun finishedAttemptWithoutSettingsShowsReconnectImmediately() {
        finishAttempt()
        compose.onNodeWithText("连接已结束").assertIsDisplayed()
        compose.onNodeWithText("重新连接").assertIsEnabled()
    }

    @Test fun clearedAttemptDoesNotShowStaleReconnectAfterSettingsClose() {
        editThenFinish()
        compose.runOnIdle {Workspace.attempt=Workspace.attempt.cancel()}
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithText("工作区设置").assertIsDisplayed()
        compose.onNodeWithText("取消").performClick()
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithText("连接已结束").assertDoesNotExist()
    }
}
