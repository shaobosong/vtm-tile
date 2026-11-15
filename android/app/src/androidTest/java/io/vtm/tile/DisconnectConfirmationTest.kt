package io.vtm.tile

import android.view.KeyEvent
import android.view.InputDevice
import android.view.MotionEvent
import android.os.SystemClock
import android.content.res.Configuration
import android.view.inputmethod.InputMethodManager
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** In-memory screen only: no SSH, service, streams or VTM process is started. */
class DisconnectConfirmationTest {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()
    private lateinit var originalSettings:WorkspaceSettingsValue
    private lateinit var connection:DirectVtConnection

    @Before fun prepare() {
        compose.runOnIdle {
            check(Workspace.owner==null && Workspace.pending==null && !Workspace.busy)
            val store=WorkspaceSettingsStore(compose.activity)
            originalSettings=store.load()
            store.save(originalSettings.copy(layout=KeyLayout(rows=listOf(listOf("disconnect","keyboard")))))
            Workspace.clearSession()
            // Install a blank screen without opening transport or reading a native stream.
            connection=DirectVtConnection({}, {fail(it)}, {}, {""})
            val count=80*24
            val screen=DirectVtScreen(80,24,Array(count){" "},IntArray(count){-1},IntArray(count){0xff000000.toInt()},
                IntArray(count),IntArray(count){1},IntArray(count){1},IntArray(count),IntArray(count))
            DirectVtConnection::class.java.getDeclaredField("screen").apply{isAccessible=true}.set(connection,screen)
            startAttempt()
        }
        compose.onNodeWithContentDescription("更多操作").assertIsEnabled()
    }

    @After fun restore() {
        compose.runOnIdle {
            if(::connection.isInitialized) {
                Workspace.disconnect(compose.activity)
                connection.close()
            }
            if(::originalSettings.isInitialized)WorkspaceSettingsStore(compose.activity).save(originalSettings)
        }
    }

    private fun startAttempt() {
        val profile=LocalProfile(name="模拟工作区",host="example.test",user="test")
        Workspace.attempt=Workspace.attempt.start(profile)
        Workspace.profile=Profile.from(profile)
        Workspace.direct=connection
        Workspace.connected=true
    }

    private fun shortcut()=compose.onNode(hasContentDescription("断开") and !hasAnyAncestor(hasTestTag("vtm-key-panel")))
    private fun dialog()=compose.onNodeWithText("断开连接？")
    private fun back() {
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.waitForIdle()
    }
    private fun tapOutsideDialog() {
        val metrics=compose.activity.resources.displayMetrics
        val down=SystemClock.uptimeMillis()
        for(action in listOf(MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP)) {
            val event=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,8f,metrics.heightPixels/2f,0)
            event.source=InputDevice.SOURCE_TOUCHSCREEN
            try {assertTrue(InstrumentationRegistry.getInstrumentation().uiAutomation.injectInputEvent(event,true))}
            finally {event.recycle()}
        }
        compose.waitForIdle()
    }
    private fun requestFromMenu() {
        compose.onNodeWithContentDescription("更多操作").performClick()
        compose.onNodeWithText("断开连接").performClick()
        dialog().assertIsDisplayed()
    }
    private fun assertConnected() {
        compose.runOnIdle {
            assertTrue(Workspace.connected)
            assertEquals(ConnectionPhase.RUNNING,Workspace.attempt.phase)
            assertFalse(compose.activity.isFinishing)
        }
    }

    @Test fun menuRequiresConfirmationAndCancelKeepsTheSameConnection() {
        val attempt=compose.runOnIdle{Workspace.attempt}
        requestFromMenu()
        compose.onNodeWithText("确定要断开当前工作区连接吗？").assertIsDisplayed()
        compose.onNodeWithContentDescription("更多操作").assertIsNotEnabled()
        shortcut().assertIsNotEnabled()
        assertConnected()
        compose.onNodeWithText("取消").performClick()
        dialog().assertDoesNotExist()
        compose.onNodeWithContentDescription("更多操作").assertIsEnabled()
        compose.runOnIdle{assertSame(attempt,Workspace.attempt)}
    }

    @Test fun customShortcutAndOutsideDismissKeepConnectionAlive() {
        shortcut().performClick()
        dialog().assertIsDisplayed()
        assertConnected()
        tapOutsideDialog()
        dialog().assertDoesNotExist()
        assertConnected()
        shortcut().performClick()
        dialog().assertIsDisplayed()
        back()
        dialog().assertDoesNotExist()
        assertConnected()
    }

    @Test fun workspaceBackRequestsConfirmationAndConfirmRunsOnlyOnce() {
        val generation=compose.runOnIdle{Workspace.attempt.generation}
        back()
        dialog().assertIsDisplayed()
        assertConnected()
        val confirm=compose.onNodeWithText("断开连接").fetchSemanticsNode().config[SemanticsActions.OnClick].action!!
        compose.runOnIdle{confirm();confirm()}
        dialog().assertDoesNotExist()
        compose.onNodeWithText("VTM Tile").assertIsDisplayed()
        compose.runOnIdle {
            assertFalse(Workspace.connected)
            assertNull(Workspace.direct)
            assertEquals(ConnectionPhase.IDLE,Workspace.attempt.phase)
            assertEquals(generation+1,Workspace.attempt.generation)
        }
    }

    @Test fun panelDisconnectPreservesPanelIntentOnCancel() {
        compose.runOnIdle{Workspace.keyboardState.showVtm()}
        compose.onNodeWithTag("vtm-key-grid").performScrollToNode(hasContentDescription("断开"))
        compose.onNode(hasContentDescription("断开") and hasAnyAncestor(hasTestTag("vtm-key-panel"))).performClick()
        dialog().assertIsDisplayed()
        compose.onNodeWithText("取消").performClick()
        compose.onNodeWithTag("vtm-key-panel").assertIsDisplayed()
        compose.runOnIdle{assertEquals(WorkspaceInputMode.VTM,Workspace.keyboardState.mode)}
        assertConnected()
    }

    @Test fun menuThenPanelConsumeBackBeforeDisconnect() {
        compose.runOnIdle{Workspace.keyboardState.showVtm()}
        compose.onNodeWithContentDescription("更多操作").performClick()
        back()
        compose.onNodeWithText("切换键盘").assertDoesNotExist()
        compose.onNodeWithTag("vtm-key-panel").assertIsDisplayed()
        dialog().assertDoesNotExist()
        back()
        compose.onNodeWithTag("vtm-key-panel").assertDoesNotExist()
        dialog().assertDoesNotExist()
        back()
        dialog().assertIsDisplayed()
        assertConnected()
    }

    @Test fun settingsAndDetailsConsumeBackBeforeDisconnect() {
        for(action in listOf("设置","连接详情")) {
            compose.onNodeWithContentDescription("更多操作").performClick()
            compose.onNodeWithText(action).performClick()
            compose.onNodeWithText(if(action=="设置")"工作区设置" else action).assertIsDisplayed()
            back()
            dialog().assertDoesNotExist()
            assertConnected()
        }
        back()
        dialog().assertIsDisplayed()
    }

    @Test fun systemKeyboardConsumesBackBeforeDisconnect() {
        compose.runOnIdle {
            val imm=compose.activity.getSystemService(InputMethodManager::class.java)
            assumeTrue("Requires a software IME",imm.enabledInputMethodList.isNotEmpty())
            assumeTrue("Hardware keyboards can suppress the IME",
                compose.activity.resources.configuration.keyboard==Configuration.KEYBOARD_NOKEYS)
        }
        fun imeVisible()=compose.runOnIdle {
            ViewCompat.getRootWindowInsets(compose.activity.window.decorView)?.isVisible(WindowInsetsCompat.Type.ime())==true
        }
        compose.onNodeWithContentDescription("键盘").performClick()
        compose.waitUntil(5000){imeVisible()}
        back()
        compose.waitUntil(5000){!imeVisible()}
        dialog().assertDoesNotExist()
        compose.runOnIdle{assertEquals(WorkspaceInputMode.HIDDEN,Workspace.keyboardState.mode)}
        back()
        dialog().assertIsDisplayed()
        assertConnected()
    }

    @Test fun recreationRetainsConfirmationForTheSameConnection() {
        requestFromMenu()
        compose.activityRule.scenario.recreate()
        dialog().assertIsDisplayed()
        assertConnected()
        compose.onNodeWithText("取消").performClick()
        dialog().assertDoesNotExist()
        back()
        dialog().assertIsDisplayed()
    }

    @Test fun endedConnectionDismissesConfirmationAndStaleClickDoesNothing() {
        requestFromMenu()
        val confirm=compose.onNodeWithText("断开连接").fetchSemanticsNode().config[SemanticsActions.OnClick].action!!
        compose.runOnIdle {
            Workspace.connected=false
            Workspace.attempt=Workspace.attempt.finish(Workspace.attempt.generation,"模拟结束")
            confirm()
        }
        dialog().assertDoesNotExist()
        compose.onNodeWithText("连接已结束").assertIsDisplayed()
        compose.runOnIdle{assertEquals(ConnectionPhase.FINISHED,Workspace.attempt.phase)}
    }

    @Test fun newAttemptInvalidatesOldConfirmationBeforeRecomposition() {
        requestFromMenu()
        val confirm=compose.onNodeWithText("断开连接").fetchSemanticsNode().config[SemanticsActions.OnClick].action!!
        compose.runOnIdle {
            startAttempt()
            val next=Workspace.attempt
            confirm()
            assertSame(next,Workspace.attempt)
        }
        dialog().assertDoesNotExist()
        assertConnected()
        back()
        dialog().assertIsDisplayed()
        // An old queued click must also leave the new connection's own confirmation intact.
        compose.runOnIdle{confirm()}
        dialog().assertIsDisplayed()
        assertConnected()
        compose.onNodeWithText("断开连接").performClick()
        compose.onNodeWithText("VTM Tile").assertIsDisplayed()
    }

    @Test fun repeatedShortcutRequestShowsOneConfirmation() {
        val request=shortcut().fetchSemanticsNode().config[SemanticsActions.OnClick].action!!
        compose.runOnIdle{request();request()}
        compose.onAllNodesWithText("断开连接？").assertCountEquals(1)
        assertConnected()
        compose.onNodeWithText("取消").performClick()
        dialog().assertDoesNotExist()
    }
}
