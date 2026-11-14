package io.vtm.tile

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Real Compose layout, fake input callbacks: no terminal or remote process. */
class WorkspaceInputDockTest {
    @get:Rule val compose=createAndroidComposeRule<ComponentActivity>()
    private val state=WorkspaceKeyboardState()
    private val modifiers=Modifiers()
    private val emitted=mutableListOf<String>()
    private val menu=WorkspaceMenuState()
    private fun mount(){
        compose.setContent{MaterialTheme{
            BoxWithConstraints(Modifier.requiredSize(320.dp,600.dp).testTag("workspace")){
                val available=maxHeight-81.dp
                fun key(key:Shortcut){if(key.id=="keyboard")state.toggle() else emitted.add(key.id)}
                Column(Modifier.fillMaxSize()){
                    Box(Modifier.weight(1f).fillMaxWidth().testTag("terminal")){
                        WorkspaceActionsMenu(onToggleKeyboard={state.toggle()},onPaste={},onSettings={},onDetails={},onDisconnect={},state=menu)
                    }
                    ShortcutBar(KeyLayout(),modifiers,::key,Modifier.testTag("custom-bar"),keyboardMode=state.mode)
                    WorkspaceInputDock(state,available,true,true,modifiers,10,::key,dismissMenu=if(menu.expanded)menu::dismiss else null)
                }
                WorkspaceMenuShield(menu,Modifier.matchParentSize())
            }
        }}
    }
    private fun open(){
        val button=compose.onNode(hasContentDescription("键盘") and hasAnyAncestor(hasTestTag("custom-bar")))
        button.performClick().performClick()
    }
    private fun key(label:String):SemanticsNodeInteraction{
        compose.onNodeWithTag("vtm-key-grid").performScrollToNode(hasContentDescription(label))
        return compose.onNode(hasContentDescription(label) and hasAnyAncestor(hasTestTag("vtm-key-panel")))
    }
    @Test fun clickingDocksBelowTheBarAndVerticalScrollNeverDismissesOrTypes(){
        mount();open()
        val terminal=compose.onNodeWithTag("terminal").getUnclippedBoundsInRoot()
        val bar=compose.onNodeWithTag("custom-bar").getUnclippedBoundsInRoot()
        val dock=compose.onNodeWithTag("workspace-input-dock").getUnclippedBoundsInRoot()
        assertEquals(terminal.bottom,bar.top);assertEquals(bar.bottom,dock.top)
        compose.onNodeWithTag("vtm-key-panel").assertHeightIsEqualTo(280.dp)
        key("Enter").assertWidthIsAtLeast(40.dp).assertHeightIsEqualTo(32.dp)
        compose.onNodeWithTag("vtm-key-grid").performTouchInput{swipeUp()}
        compose.onNodeWithTag("vtm-key-panel").assertIsDisplayed()
        key("断开").assertIsDisplayed()
        compose.onNodeWithTag("terminal").performTouchInput{click(center)}
        compose.onNodeWithTag("vtm-key-panel").assertIsDisplayed()
        compose.runOnIdle{assertEquals(WorkspaceInputMode.VTM,state.mode);assertTrue(emitted.isEmpty())}
    }
    @Test fun panelAndMenuKeyboardActionsBothSelectImeAndBackHidesPanel(){
        mount();open()
        key("键盘").performClick()
        compose.runOnIdle{assertEquals(WorkspaceInputMode.IME,state.mode);state.hide()}
        compose.onNodeWithTag("vtm-key-panel").assertDoesNotExist()
        open()
        compose.onNodeWithContentDescription("更多操作").performClick()
        compose.onNodeWithText("切换键盘").performClick()
        compose.runOnIdle{assertEquals(WorkspaceInputMode.IME,state.mode);state.hide()}
        open()
        compose.runOnIdle{compose.activity.onBackPressedDispatcher.onBackPressed()}
        compose.onNodeWithTag("vtm-key-panel").assertDoesNotExist()
        compose.runOnIdle{assertEquals(WorkspaceInputMode.HIDDEN,state.mode)}
    }
    @Test fun panelSharesModifierLocksWithTheCustomBar(){
        mount();open()
        key("Alt").performTouchInput{longClick()}
        compose.runOnIdle{assertEquals(2,modifiers.alt)}
        key("Esc").performClick()
        compose.runOnIdle{assertEquals(listOf("esc"),emitted);assertEquals(2,modifiers.alt)}
    }
    @Test fun outsideMenuTapDoesNotAlsoActivateTheKeyboardUnderneath(){
        mount();open()
        val keyboard=compose.onNode(hasContentDescription("键盘") and hasAnyAncestor(hasTestTag("custom-bar")))
        val button=keyboard.fetchSemanticsNode().boundsInRoot
        compose.onNodeWithContentDescription("更多操作").performClick()
        val shield=compose.onNodeWithTag("workspace-menu-shield")
        val position=button.center-shield.fetchSemanticsNode().boundsInRoot.topLeft
        shield.performTouchInput{click(position)}
        compose.onNodeWithText("切换键盘").assertDoesNotExist()
        compose.runOnIdle{assertEquals(WorkspaceInputMode.VTM,state.mode)}
        keyboard.performTouchInput{click()}
        compose.runOnIdle{assertEquals(WorkspaceInputMode.IME,state.mode)}
    }
    @Test fun allKeyboardIconsFollowPanelVisibilityAndResetWhenReturningToIme(){
        mount();open()
        val expanded=SemanticsMatcher.expectValue(SemanticsProperties.StateDescription,"VTM 面板已展开")
        val closed=SemanticsMatcher.expectValue(SemanticsProperties.StateDescription,"输入区已收起")
        compose.onNode(hasContentDescription("键盘") and hasAnyAncestor(hasTestTag("custom-bar"))).assert(expanded)
        key("键盘").assert(expanded).performClick()
        compose.onNode(hasContentDescription("键盘") and hasAnyAncestor(hasTestTag("custom-bar"))).assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription,"系统键盘已展开"))
        compose.runOnIdle{state.hide()}
        open()
        compose.runOnIdle{compose.activity.onBackPressedDispatcher.onBackPressed()}
        compose.onNode(hasContentDescription("键盘") and hasAnyAncestor(hasTestTag("custom-bar"))).assert(closed)
    }
}
