package io.vtm.tile

import android.app.NotificationManager
import android.content.Intent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.*

/** Simulated workspace and a service with no transport; no native terminal or SSH is started. */
class WorkspaceExitUiTest {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()
    private var prepared=false

    @Before fun prepare() {
        compose.runOnIdle {
            check(Workspace.owner==null && Workspace.pending==null && !Workspace.busy)
            prepared=true
            Workspace.clearSession()
        }
    }

    @After fun restore() {
        if(prepared)compose.runOnIdle {Workspace.disconnect(compose.activity)}
    }

    @Test fun completedWorkspaceSurvivesRecreationUntilANewTaskStarts() {
        compose.runOnIdle {
            val attempt=Workspace.attempt.start(LocalProfile(name="模拟连接"))
            Workspace.attempt=attempt.finish(attempt.generation,"模拟结束")
        }
        compose.onNodeWithText("连接已结束").assertIsDisplayed()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("连接已结束").assertIsDisplayed()
        compose.runOnIdle {Workspace.freshTask()}
        compose.onNodeWithText("连接已结束").assertDoesNotExist()
        compose.onNodeWithText("VTM Tile").assertIsDisplayed()
    }

    @Test fun cancellingPendingAuthenticationReopensHomeWithoutRestoringOldPrompts() {
        val request=AuthenticationRequest("测试认证","",listOf("密码"),listOf(false))
        compose.runOnIdle {
            Workspace.attempt=Workspace.attempt.start(LocalProfile(name="模拟认证"))
            Workspace.authentication=request
            Workspace.pending={fail("cancelled launch must not run")}
        }
        compose.onNodeWithText("测试认证").assertIsDisplayed()
        compose.onNodeWithText("取消连接").performClick()
        compose.onNodeWithText("VTM Tile").assertIsDisplayed()
        compose.runOnIdle {
            assertNull(request.await())
            assertNull(Workspace.authentication)
            assertNull(Workspace.pending)
            assertFalse(Workspace.busy)
        }
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("VTM Tile").assertIsDisplayed()
        compose.onNodeWithText("测试认证").assertDoesNotExist()
    }

    @Test fun rootBackMovesToBackgroundWithoutFinishingTheActivity() {
        compose.onNodeWithText("VTM Tile").assertIsDisplayed()
        compose.activityRule.scenario.onActivity {activity->
            val attempt=Workspace.attempt
            activity.onBackPressedDispatcher.onBackPressed()
            assertFalse(activity.isFinishing)
            assertSame(attempt,Workspace.attempt)
        }
    }

    @Test fun removingATaskDuringServiceStartupStopsTheServiceAndNotification() {
        val request=AuthenticationRequest("模拟认证","",listOf("密码"),listOf(false))
        compose.runOnIdle {
            Workspace.attempt=Workspace.attempt.start(LocalProfile(name="模拟连接"))
            Workspace.busy=true
            Workspace.authentication=request
            Workspace.pending={service->service.onTaskRemoved(Intent())}
            compose.activity.startForegroundService(Intent(compose.activity,ConnectionService::class.java))
        }
        compose.waitUntil(5000) {
            Workspace.owner==null && Workspace.pending==null && Workspace.attempt.phase==ConnectionPhase.IDLE
        }
        compose.onNodeWithText("VTM Tile").assertIsDisplayed()
        compose.runOnIdle {
            assertNull(request.await())
            assertNull(Workspace.authentication)
            assertFalse(Workspace.busy)
            val notifications=compose.activity.getSystemService(NotificationManager::class.java)
            assertTrue(notifications.activeNotifications.none {it.id==1})
        }
    }
}
