package io.vtm.tile

import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class WorkspaceScreenAwakeTest {
    @get:Rule val compose=createAndroidComposeRule<ComponentActivity>()

    @Test fun followsConnectionSettingLifecycleAndDisposal() {
        var enabled by mutableStateOf(false)
        var connected by mutableStateOf(false)
        var visible by mutableStateOf(true)
        val window=compose.activity.window
        fun awake()=window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0
        compose.setContent{if(visible)WorkspaceScreenAwake(window,enabled && connected)}
        compose.runOnIdle{assertFalse(awake());enabled=true}
        compose.runOnIdle{assertFalse(awake());connected=true}
        compose.runOnIdle{assertTrue(awake());connected=false}
        compose.runOnIdle{assertFalse(awake());connected=true}
        compose.runOnIdle{assertTrue(awake())}
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        compose.activityRule.scenario.onActivity{assertFalse(awake())}
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.runOnIdle{assertTrue(awake());enabled=false}
        compose.runOnIdle{assertFalse(awake());enabled=true}
        compose.runOnIdle{assertTrue(awake());visible=false}
        compose.runOnIdle{assertFalse(awake())}
    }
}
