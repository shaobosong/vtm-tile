package io.vtm.tile

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** UI state and long-press replay; no terminal or remote session. */
class TrackpadShortcutTest {
    @get:Rule val compose = createComposeRule()
    private fun state(value: String) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, value)

    @Test fun menuBarAndDockedPanelShareModeAndLongPressTogglesOnlyOnce() {
        var mode by mutableStateOf(TerminalInputMode.DIRECT)
        var toggles = 0
        val keyboard=WorkspaceKeyboardState()
        fun toggle() { toggles++; mode = mode.toggled() }
        compose.setContent { MaterialTheme { Column(Modifier.width(320.dp)) {
            WorkspaceActionsMenu(onToggleKeyboard={},onPaste={},onSettings={},onDetails={},onDisconnect={},
                trackpadEnabled=mode==TerminalInputMode.TRACKPAD,onToggleTrackpad={toggle()})
            ShortcutBar(KeyLayout(rows=listOf(listOf("trackpad","keyboard"))),remember{Modifiers()},
                onKey={if(it.id=="trackpad")toggle()else if(it.id=="keyboard")keyboard.toggle()},trackpadEnabled=mode==TerminalInputMode.TRACKPAD,keyboardMode=keyboard.mode)
            WorkspaceInputDock(keyboard,400.dp,true,true,remember{Modifiers()},10,{if(it.id=="trackpad")toggle()},trackpadEnabled=mode==TerminalInputMode.TRACKPAD)
        } } }
        compose.onNodeWithContentDescription("切换触摸板模式").assert(state("已关闭"))
        compose.onNodeWithContentDescription("更多操作").performClick()
        compose.onNodeWithText("切换为触摸板").performClick()
        compose.onNodeWithContentDescription("切换触摸板模式").assert(state("已开启"))
        compose.onNodeWithContentDescription("切换触摸板模式").performTouchInput { longClick(durationMillis=1500) }
        compose.runOnIdle { assertEquals(2,toggles);assertEquals(TerminalInputMode.DIRECT,mode) }
        compose.onNodeWithContentDescription("键盘").performClick().performTouchInput { longClick() }
        compose.onNodeWithTag("vtm-key-grid").performScrollToNode(hasContentDescription("切换触摸板模式"))
        val panelKey=compose.onNode(hasContentDescription("切换触摸板模式") and hasAnyAncestor(hasTestTag("vtm-key-panel")))
        panelKey.assert(state("已关闭")).performClick().assert(state("已开启"))
        compose.runOnIdle { assertEquals(3,toggles) }
        compose.onNode(hasContentDescription("切换触摸板模式") and !hasAnyAncestor(hasTestTag("vtm-key-panel"))).assert(state("已开启"))
    }

    @Test fun previewToggleStaysLocal() {
        val saved=WorkspaceSettingsValue(terminalInputMode=TerminalInputMode.TRACKPAD)
        compose.setContent { MaterialTheme {
            ShortcutLayoutPreview(KeyLayout(rows=listOf(listOf("trackpad"))),10,trackpadEnabled=saved.terminalInputMode==TerminalInputMode.TRACKPAD)
        } }
        compose.onNodeWithContentDescription("切换触摸板模式").assert(state("已开启")).performClick().assert(state("已关闭"))
        compose.runOnIdle { assertEquals(TerminalInputMode.TRACKPAD,saved.terminalInputMode) }
    }
}
