package io.vtm.tile

import androidx.compose.material3.MaterialTheme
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
        compose.setContent{MaterialTheme{WorkspaceFontSettings(history,{})}}
        compose.onNodeWithText("Sample.ttf").assertExists()
        compose.onNodeWithTag("font-preview").assertExists()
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
