package io.vtm.tile

import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Standalone settings content, with no connection or terminal session. */
class FontSettingsUiTest {
    @get:Rule val compose=createComposeRule()
    @Test fun resetOnlyChangesTheDraftAndCanBeUndone() {
        val saved=WorkspaceSettingsValue(fontFile="missing.font",fontName="Sample.ttf")
        val history=SettingsDraftHistory(saved)
        compose.setContent{MaterialTheme{Column(Modifier.verticalScroll(rememberScrollState())){WorkspaceTerminalAppearanceSettings(history,{})}}}
        compose.onNodeWithText("Sample.ttf").assertExists()
        compose.onAllNodesWithTag("terminal-preview").assertCountEquals(1)
        compose.onNodeWithText("终端背景").assertExists()
        compose.onNodeWithText("工作域背景").assertDoesNotExist()
        compose.onNodeWithTag("font-preview").assertDoesNotExist()
        compose.onNodeWithTag("background-preview").assertDoesNotExist()
        compose.onNodeWithTag("font-reset").performClick()
        compose.onNodeWithText("默认等宽字体").assertExists()
        compose.runOnIdle {
            assertEquals("missing.font",saved.fontFile)
            assertNull(history.current.fontFile)
            history.undo()
        }
        compose.onNodeWithText("Sample.ttf").assertExists()
        compose.runOnIdle{assertEquals(saved,history.finish())}
    }
}
