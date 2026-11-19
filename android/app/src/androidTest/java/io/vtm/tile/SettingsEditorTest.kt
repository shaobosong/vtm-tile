package io.vtm.tile

import androidx.compose.runtime.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Draft editing and touch tests only. No terminal session or native process is created. */
class SettingsEditorTest {
    @get:Rule val compose=createComposeRule()
    @Test fun anchorMaskColorAndTransparencyAreIndependentUndoableSavedDrafts() {
        val background=WorkspaceBackground(mode="color",color=0xff123456.toInt())
        var saved=WorkspaceSettingsValue(terminalGestureDrag=true,background=background)
        var open by mutableStateOf(true)
        compose.setContent{MaterialTheme{if(open)WorkspaceSettings(saved,{saved=it},{open=false})}}
        compose.onNodeWithTag("anchor-mask-settings").assertDoesNotExist()
        compose.onNodeWithTag("long-press-anchored").performScrollTo().performClick()
        compose.onNodeWithTag("anchor-mask-color").performScrollTo().performTextReplacement("FF0000")
        compose.onNodeWithTag("anchor-mask-color").performImeAction()
        compose.onNodeWithTag("anchor-mask-transparency").performScrollTo()
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress){it(40f)}
        fun preview(color:String,percent:Int) {
            compose.onNodeWithTag("anchor-mask-preview").performScrollTo().assert(SemanticsMatcher.expectValue(
                androidx.compose.ui.semantics.SemanticsProperties.StateDescription,"#$color · 透明度 $percent%"))
        }
        preview("FF0000",40)
        compose.runOnIdle{assertEquals(background,saved.background);assertEquals(75,saved.terminalAnchorMaskTransparencyPercent)}
        compose.onNodeWithContentDescription("撤销").performClick();preview("FF0000",75)
        compose.onNodeWithContentDescription("撤销").performClick();preview("00BCD4",75)
        compose.onNodeWithContentDescription("重做").performClick()
        compose.onNodeWithContentDescription("重做").performClick();preview("FF0000",40)
        compose.onNodeWithTag("anchor-mask-reset").performScrollTo().performClick();preview("00BCD4",75)
        compose.onNodeWithContentDescription("撤销").performClick();preview("FF0000",40)
        compose.onNodeWithTag("long-press-direct").performScrollTo().performClick()
        compose.onNodeWithTag("anchor-mask-settings").assertDoesNotExist()
        compose.onNodeWithTag("long-press-anchored").performClick();preview("FF0000",40)
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle{
            assertEquals(background,saved.background);assertEquals(0xffff0000.toInt(),saved.terminalAnchorMaskColor)
            assertEquals(40,saved.terminalAnchorMaskTransparencyPercent);open=true
        }
        compose.onNodeWithTag("anchor-mask-color").performScrollTo().performTextReplacement("00FF00")
        compose.onNodeWithTag("anchor-mask-color").performImeAction()
        compose.onNodeWithText("取消").performClick()
        compose.runOnIdle{assertEquals(0xffff0000.toInt(),saved.terminalAnchorMaskColor);assertEquals(background,saved.background)}
    }

    @Test fun longPressModesAreConditionalUndoableResettableSavedDrafts() {
        var saved=WorkspaceSettingsValue()
        var open by mutableStateOf(true)
        compose.setContent{MaterialTheme{if(open)WorkspaceSettings(saved,{saved=it},{open=false})}}
        compose.onNodeWithTag("long-press-settings").assertDoesNotExist()
        compose.onNodeWithTag("terminal-gesture-drag-switch").performScrollTo().performClick()
        compose.onNodeWithTag("long-press-direct").performScrollTo().assertIsSelected()
        compose.onNodeWithTag("long-press-anchored").performClick().assertIsSelected()
        compose.runOnIdle{assertEquals(TerminalLongPressMode.DIRECT,saved.terminalLongPressMode)}
        compose.onNodeWithContentDescription("撤销").performClick()
        compose.onNodeWithTag("long-press-direct").assertIsSelected()
        compose.onNodeWithContentDescription("重做").performClick()
        compose.onNodeWithTag("long-press-anchored").assertIsSelected()
        compose.onNodeWithTag("long-press-reset").performClick()
        compose.onNodeWithTag("long-press-direct").assertIsSelected()
        compose.onNodeWithContentDescription("撤销").performClick()
        compose.onNodeWithTag("input-mode-trackpad").performScrollTo().performClick()
        compose.onNodeWithTag("long-press-settings").assertDoesNotExist()
        compose.onNodeWithTag("input-mode-direct").performClick()
        compose.onNodeWithTag("terminal-gesture-drag-switch").performScrollTo().performClick()
        compose.onNodeWithTag("long-press-settings").assertDoesNotExist()
        compose.onNodeWithTag("terminal-gesture-drag-switch").performClick()
        compose.onNodeWithTag("long-press-anchored").performScrollTo().assertIsSelected()
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle{assertEquals(TerminalLongPressMode.ANCHORED,saved.terminalLongPressMode);open=true}
        compose.onNodeWithTag("long-press-anchored").performScrollTo().assertIsSelected()
        compose.onNodeWithTag("long-press-direct").performClick()
        compose.onNodeWithText("取消").performClick()
        compose.runOnIdle{assertEquals(TerminalLongPressMode.ANCHORED,saved.terminalLongPressMode)}
    }

    @Test fun selectionBoundariesAreConditionalPersistentDraftsAndAlwaysKeepSpace() {
        var saved=WorkspaceSettingsValue()
        var open by mutableStateOf(true)
        compose.setContent{MaterialTheme{if(open)WorkspaceSettings(saved,{saved=it},{open=false})}}
        fun check(value:String) {
            compose.onNodeWithTag("selection-boundary-input").assert(SemanticsMatcher.expectValue(
                androidx.compose.ui.semantics.SemanticsProperties.EditableText,androidx.compose.ui.text.AnnotatedString(value)))
        }
        compose.onNodeWithTag("selection-boundary-input").performScrollTo().performTextReplacement("/:")
        compose.onNodeWithText("空格（始终启用）").assertExists()
        compose.runOnIdle{assertEquals("",saved.terminalSelectionExtraDelimiters)}
        compose.onNodeWithContentDescription("撤销").performClick();check("")
        compose.onNodeWithContentDescription("重做").performClick();check("/:")
        compose.onNodeWithTag("selection-boundary-reset").performScrollTo().performClick();check("")
        compose.onNodeWithContentDescription("撤销").performClick();check("/:")
        compose.onNodeWithTag("terminal-gesture-drag-switch").performScrollTo().performClick()
        compose.onNodeWithTag("selection-boundary-input").assertDoesNotExist()
        compose.onNodeWithTag("terminal-gesture-drag-switch").performClick()
        compose.onNodeWithTag("selection-boundary-input").performScrollTo();check("/:")
        compose.onNodeWithTag("input-mode-trackpad").performScrollTo().performClick()
        compose.onNodeWithTag("selection-boundary-input").assertDoesNotExist()
        compose.onNodeWithTag("input-mode-direct").performClick()
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle{assertEquals("/:",saved.terminalSelectionExtraDelimiters);open=true}
        compose.onNodeWithTag("selection-boundary-input").performScrollTo();check("/:")
        compose.onNodeWithTag("selection-boundary-input").performTextReplacement("#")
        compose.onNodeWithText("取消").performClick()
        compose.runOnIdle{assertEquals("/:",saved.terminalSelectionExtraDelimiters)}
    }
    @Test fun multiTapToleranceIsConditionalUndoableAndSavedWithTheDraft() {
        var saved=WorkspaceSettingsValue(terminalMultiTapExpansionDp=3)
        var open by mutableStateOf(true)
        compose.setContent{MaterialTheme{if(open)WorkspaceSettings(saved,{saved=it},{open=false})}}
        compose.onNodeWithTag("multi-tap-expansion-slider").assertDoesNotExist()
        compose.onNodeWithTag("terminal-gesture-drag-switch").performScrollTo().performClick()
        compose.onNodeWithTag("multi-tap-expansion-slider").performScrollTo()
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress){it(1f)}
        compose.runOnIdle{assertEquals(3,saved.terminalMultiTapExpansionDp)}
        compose.onNodeWithContentDescription("撤销").performClick()
        compose.onNodeWithTag("multi-tap-expansion-row").performScrollTo()
        compose.onNode(hasText("3 dp") and hasAnyAncestor(hasTestTag("multi-tap-expansion-row"))).assertExists()
        compose.onNodeWithContentDescription("重做").performClick()
        compose.onNode(hasText("恢复默认") and hasAnyAncestor(hasTestTag("multi-tap-expansion-row"))).performClick()
        compose.onNode(hasText("0 dp") and hasAnyAncestor(hasTestTag("multi-tap-expansion-row"))).assertExists()
        compose.onNodeWithContentDescription("撤销").performClick()
        compose.onNodeWithTag("input-mode-trackpad").performScrollTo().performClick()
        compose.onNodeWithTag("multi-tap-expansion-slider").assertDoesNotExist()
        compose.onNodeWithTag("input-mode-direct").performClick()
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle{assertEquals(1,saved.terminalMultiTapExpansionDp);assertTrue(saved.terminalGestureDrag);open=true}
        compose.onNodeWithTag("multi-tap-expansion-slider").performScrollTo()
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress){it(4f)}
        compose.onNodeWithText("取消").performClick()
        compose.runOnIdle{assertEquals(1,saved.terminalMultiTapExpansionDp)}
    }
    @Test fun trackpadModeIsAnUndoableDraftAndDisablesOnlyDirectTouchDrag() {
        var saved=WorkspaceSettingsValue(terminalGestureDrag=true)
        var open by mutableStateOf(true)
        compose.setContent{MaterialTheme{if(open)WorkspaceSettings(saved,{saved=it},{open=false})}}
        compose.onNodeWithTag("input-mode-trackpad").performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithTag("terminal-gesture-drag-switch").assertDoesNotExist()
        compose.runOnIdle{assertEquals(TerminalInputMode.DIRECT,saved.terminalInputMode)}
        compose.onNodeWithContentDescription("撤销").performClick()
        compose.onNodeWithTag("input-mode-direct").performScrollTo().assertIsSelected()
        compose.onNodeWithTag("terminal-gesture-drag-switch").assertIsEnabled().assertIsOn()
        compose.onNodeWithContentDescription("重做").performClick()
        compose.onNodeWithText("取消").performClick()
        compose.runOnIdle{assertEquals(TerminalInputMode.DIRECT,saved.terminalInputMode);open=true}
        compose.onNodeWithTag("input-mode-trackpad").performScrollTo().performClick()
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle{assertEquals(TerminalInputMode.TRACKPAD,saved.terminalInputMode);assertTrue(saved.terminalGestureDrag);open=true}
        compose.onNodeWithTag("input-mode-trackpad").performScrollTo().assertIsSelected()
    }
    @Test fun screenAwakeIsSavedOnlyWhenSettingsAreCommitted() {
        var saved=WorkspaceSettingsValue()
        var open by mutableStateOf(true)
        compose.setContent{MaterialTheme{if(open)WorkspaceSettings(saved,{saved=it},{open=false})}}
        compose.onNodeWithTag("keep-screen-on-switch").performScrollTo().assertIsOff().performClick()
        compose.runOnIdle{assertFalse(saved.keepScreenOn)}
        compose.onNodeWithContentDescription("撤销").performClick()
        compose.onNodeWithTag("keep-screen-on-switch").performScrollTo().assertIsOff()
        compose.onNodeWithContentDescription("重做").performClick()
        compose.onNodeWithTag("keep-screen-on-switch").assertIsOn()
        compose.onNodeWithText("取消").performClick()
        compose.runOnIdle{assertFalse(saved.keepScreenOn);open=true}
        compose.onNodeWithTag("keep-screen-on-switch").performScrollTo().assertIsOff().performClick()
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle{assertTrue(saved.keepScreenOn);open=true}
        compose.onNodeWithTag("keep-screen-on-switch").performScrollTo().assertIsOn()
    }

    @Test fun keepAliveIsSavedOnlyWhenSettingsAreCommitted() {
        var saved=WorkspaceSettingsValue()
        var open by mutableStateOf(true)
        compose.setContent{MaterialTheme{if(open)WorkspaceSettings(saved,{saved=it},{open=false})}}
        compose.onNodeWithTag("keep-alive-switch").performScrollTo().assertIsOff().performClick()
        compose.runOnIdle{assertFalse(saved.keepAlive)}
        compose.onNodeWithTag("battery-optimization-status").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("系统电池优化设置").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("撤销").performClick()
        compose.onNodeWithTag("keep-alive-switch").performScrollTo().assertIsOff()
        compose.onNodeWithContentDescription("重做").performClick()
        compose.onNodeWithTag("keep-alive-switch").assertIsOn()
        compose.onNodeWithText("取消").performClick()
        compose.runOnIdle{assertFalse(saved.keepAlive);open=true}
        compose.onNodeWithTag("keep-alive-switch").performScrollTo().assertIsOff().performClick()
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle{assertTrue(saved.keepAlive);open=true}
        compose.onNodeWithTag("keep-alive-switch").performScrollTo().assertIsOn()
    }
    @Test fun terminalGestureDragIsSavedOnlyWhenSettingsAreCommitted() {
        var saved=WorkspaceSettingsValue()
        var open by mutableStateOf(true)
        compose.setContent{MaterialTheme{if(open)WorkspaceSettings(saved,{saved=it},{open=false})}}
        compose.onNodeWithTag("terminal-gesture-drag-switch").performScrollTo().assertIsOff().performClick()
        compose.runOnIdle{assertFalse(saved.terminalGestureDrag)}
        compose.onNodeWithContentDescription("撤销").performClick()
        compose.onNodeWithTag("terminal-gesture-drag-switch").assertIsOff()
        compose.onNodeWithContentDescription("重做").performClick()
        compose.onNodeWithTag("terminal-gesture-drag-switch").assertIsOn()
        compose.onNodeWithText("取消").performClick()
        compose.runOnIdle{assertFalse(saved.terminalGestureDrag);open=true}
        compose.onNodeWithTag("terminal-gesture-drag-switch").performScrollTo().assertIsOff().performClick()
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle{assertTrue(saved.terminalGestureDrag);open=true}
        compose.onNodeWithTag("terminal-gesture-drag-switch").performScrollTo().assertIsOn()
    }
    @Test fun terminalFitIsSavedOnlyWhenSettingsAreCommitted() {
        var saved=WorkspaceSettingsValue()
        var open by mutableStateOf(true)
        compose.setContent{MaterialTheme{if(open)WorkspaceSettings(saved,{saved=it},{open=false})}}
        compose.onNodeWithTag("terminal-fit-switch").performScrollTo().assertIsOff().performClick()
        compose.runOnIdle{assertFalse(saved.terminalFit)}
        compose.onNodeWithContentDescription("撤销").performClick()
        compose.onNodeWithTag("terminal-fit-switch").assertIsOff()
        compose.onNodeWithContentDescription("重做").performClick()
        compose.onNodeWithTag("terminal-fit-switch").assertIsOn()
        compose.onNodeWithText("取消").performClick()
        compose.runOnIdle{assertFalse(saved.terminalFit);open=true}
        compose.onNodeWithTag("terminal-fit-switch").performScrollTo().assertIsOff().performClick()
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle{assertTrue(saved.terminalFit);open=true}
        compose.onNodeWithTag("terminal-fit-switch").performScrollTo().assertIsOn()
    }
    private fun previewSurvivesScrolling(scroll:Boolean) {
        val rows=listOf(listOf("ctrl","esc","tab","enter"))+List(2){List(8){"esc"}}
        compose.setContent{MaterialTheme{WorkspaceSettings(WorkspaceSettingsValue(layout=KeyLayout(scroll=scroll,rows=rows)),{},{})}}
        val preview=compose.onNodeWithTag("shortcut-preview")
        val ctrl=compose.onNode(hasContentDescription("Ctrl") and hasAnyAncestor(hasTestTag("shortcut-preview")))
        preview.performScrollTo().assertIsDisplayed()
        ctrl.performClick()
        val original=preview.fetchSemanticsNode()
        val height=original.layoutInfo.height
        repeat(3) {
            compose.onNodeWithText("＋ 添加一行").performScrollTo().assertIsDisplayed()
            preview.assertIsNotDisplayed()
            // Offscreen content must remain composed, including its interactive state.
            assertEquals(original.id,preview.fetchSemanticsNode().id)
            ctrl.assert(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription,"单次"))
            preview.performScrollTo().assertIsDisplayed()
            assertEquals(height,preview.fetchSemanticsNode().layoutInfo.height)
            ctrl.assertIsDisplayed()
        }
    }
    @Test fun fixedPreviewSurvivesScrollingToBottomAndBack()=previewSurvivesScrolling(false)
    @Test fun horizontalPreviewSurvivesScrollingToBottomAndBack()=previewSurvivesScrolling(true)
    @Test fun swatchesAreEqualAndWheelAndBrightnessEditOneDraft() {
        val history=SettingsDraftHistory(WorkspaceSettingsValue(background=WorkspaceBackground("color",0xFF101613.toInt())))
        compose.setContent{MaterialTheme{WorkspaceBackgroundSettings(history,null)}}
        compose.onNodeWithTag("background-swatch-0").assertWidthIsEqualTo(48.dp).assertHeightIsEqualTo(48.dp)
        compose.onNodeWithTag("background-swatch-6").assertWidthIsEqualTo(48.dp).assertHeightIsEqualTo(48.dp).assertIsSelected()
        compose.onNodeWithTag("background-brightness").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress){it(.8f)}
        compose.runOnIdle {
            assertTrue(BackgroundHsv().withColor(history.current.background.color).value>.79f)
            history.undo()
            assertEquals(0xFF101613.toInt(),history.current.background.color)
        }
        compose.onNodeWithTag("background-color-wheel").performTouchInput{swipe(center,centerRight,200)}
        compose.runOnIdle {
            assertNotEquals(0xFF101613.toInt(),history.current.background.color)
            history.undo()
            assertEquals(0xFF101613.toInt(),history.current.background.color)
        }
    }
    @Test fun backgroundDraftUsesDefaultLabelAndRetainsLastValidColor() {
        val history=SettingsDraftHistory(WorkspaceSettingsValue())
        compose.setContent{MaterialTheme{WorkspaceBackgroundSettings(history,null)}}
        compose.onNodeWithText("默认").assertIsSelected()
        compose.onNodeWithText("纯色").performClick()
        compose.onNodeWithTag("background-color").performTextReplacement("#123456")
        compose.runOnIdle{assertEquals(0xFF123456.toInt(),history.current.background.color)}
        compose.onNodeWithTag("background-color").performTextReplacement("#invalid")
        compose.runOnIdle{
            assertEquals(0xFF123456.toInt(),history.current.background.color)
            history.undo()
        }
        compose.onNodeWithText("默认").performClick()
        compose.runOnIdle{assertEquals("none",history.finish().background.mode)}
    }
    @Test fun repeatPreviewIsSingleLineAutomaticAndReflectsTheDraftRate() {
        var hz by mutableIntStateOf(10)
        compose.setContent{MaterialTheme{RepeatPreview(hz)}}
        compose.onNodeWithTag("repeat-preview").assertHeightIsEqualTo(24.dp)
        compose.onNodeWithContentDescription("自动重复预览，每秒 10 次").assertIsDisplayed()
        compose.onNodeWithText("按住预览").assertDoesNotExist()
        compose.runOnIdle{hz=20}
        compose.onNodeWithContentDescription("自动重复预览，每秒 20 次").assertIsDisplayed()
        compose.onNodeWithTag("repeat-preview").assertHeightIsEqualTo(24.dp)
    }
    @Test fun headerUndoRedoCoversTheWholeDraftAndNewEditClearsRedo() {
        val initial=WorkspaceSettingsValue()
        var saved=initial
        compose.setContent{MaterialTheme{WorkspaceSettings(initial,{saved=it},{})}}
        compose.onNodeWithContentDescription("撤销").assertIsNotEnabled()
        compose.onNodeWithContentDescription("重做").assertIsNotEnabled()
        compose.onNodeWithText("浅色").performClick()
        compose.onNodeWithContentDescription("撤销").performClick()
        compose.onNodeWithText("跟随系统").assertIsSelected()
        compose.onNodeWithContentDescription("重做").performClick()
        compose.onNodeWithText("浅色").assertIsSelected()
        compose.onNodeWithTag("font-slider").performScrollTo().performTouchInput{swipe(centerLeft,centerRight,200)}
        compose.onNodeWithContentDescription("撤销").performClick()
        compose.onNode(hasText("12") and hasAnyAncestor(hasTestTag("font-size-row"))).assertIsDisplayed()
        compose.onNodeWithContentDescription("撤销").performClick()
        compose.onNodeWithText("跟随系统").assertIsSelected()
        compose.onNodeWithText("深色").performScrollTo().performClick()
        compose.onNodeWithContentDescription("重做").assertIsNotEnabled()
        compose.runOnIdle{assertEquals(initial,saved)}
    }
    @Test fun holdingUndoAndRedoWalksHistoryAndStopsOnRelease() {
        val history=SettingsDraftHistory(WorkspaceSettingsValue())
        history.edit{it.copy(font=14f)}
        history.edit{it.copy(font=16f)}
        history.edit{it.copy(font=18f)}
        compose.setContent{MaterialTheme{SettingsHeader(history)}}
        compose.mainClock.autoAdvance=false
        try {
            compose.onNodeWithContentDescription("撤销").performTouchInput{down(center)}
            compose.mainClock.advanceTimeBy(850)
            compose.onNodeWithContentDescription("撤销").performTouchInput{up()}
            compose.mainClock.advanceTimeByFrame()
            compose.runOnIdle{assertEquals(12f,history.current.font);assertFalse(history.canUndo)}
            compose.onNodeWithContentDescription("重做").performTouchInput{down(center)}
            compose.mainClock.advanceTimeBy(550)
            compose.onNodeWithContentDescription("重做").performTouchInput{up()}
            compose.mainClock.advanceTimeByFrame()
            var stopped=0f
            compose.runOnIdle{stopped=history.current.font;assertTrue(stopped>12f)}
            compose.mainClock.advanceTimeBy(1000)
            compose.runOnIdle{assertEquals(stopped,history.current.font)}
        } finally {compose.mainClock.autoAdvance=true}
    }
    @Test fun undoRemainsAvailableDuringGestureAndRejectsLateFrames() {
        val history=SettingsDraftHistory(WorkspaceSettingsValue())
        history.edit{it.copy(theme="dark")}
        compose.setContent{MaterialTheme{SettingsHeader(history)}}
        var token=0L
        compose.runOnIdle{token=history.begin()}
        compose.onNodeWithContentDescription("撤销").assertIsEnabled()
        compose.runOnIdle{history.preview(token){it.copy(font=20f)}}
        compose.onNodeWithContentDescription("撤销").assertIsEnabled().performClick()
        compose.runOnIdle{history.preview(token){it.copy(font=24f)};assertEquals(12f,history.current.font)}
    }
    private fun rowDrag(rollback:Boolean) {
        val initial=WorkspaceSettingsValue(layout=KeyLayout(rows=listOf(listOf("esc"),listOf("tab"))))
        var saved=initial
        compose.setContent{MaterialTheme{WorkspaceSettings(initial,{saved=it},{})}}
        compose.onNode(hasTestTag("settings-row-0")).performScrollTo()
        compose.onNode(hasContentDescription("上移") and hasAnyAncestor(hasTestTag("settings-row-0"))).assertIsNotEnabled()
        compose.onNode(hasTestTag("settings-row-1")).performScrollTo()
        compose.onNode(hasContentDescription("下移") and hasAnyAncestor(hasTestTag("settings-row-1"))).assertIsNotEnabled()
        compose.onNode(hasTestTag("settings-row-0")).performScrollTo()
        val handleCenter=compose.onNodeWithContentDescription("拖动快捷行 1").fetchSemanticsNode().boundsInRoot.center
        val list=compose.onNodeWithTag("settings-list")
        val start=handleCenter-list.fetchSemanticsNode().boundsInRoot.topLeft
        list.performTouchInput{down(start)}
        compose.onNodeWithTag("dragged-row-preview").assertIsDisplayed()
        compose.onNodeWithTag("row-drop-target").assertIsDisplayed()
        compose.onAllNodes(hasContentDescription("Esc") and hasAnyAncestor(hasTestTag("settings-row-0"))).assertCountEquals(0)
        compose.onNode(hasContentDescription("Esc") and hasAnyAncestor(hasTestTag("dragged-row-preview"))).assertExists()
        compose.onNode(hasContentDescription("Tab") and hasAnyAncestor(hasTestTag("settings-row-1"))).assertExists()
        compose.onNodeWithContentDescription("拖动快捷行 1").assertDoesNotExist()
        compose.onNodeWithText("保存").assertIsEnabled()
        compose.onAllNodes(hasText("编辑") and hasAnyAncestor(hasTestTag("settings-row-0"))).assertCountEquals(0)
        compose.onAllNodes(hasText("编辑") and hasAnyAncestor(hasTestTag("settings-row-1"))).assertCountEquals(0)
        compose.onNodeWithContentDescription("撤销").assertIsNotEnabled()
        compose.onNodeWithContentDescription("重做").assertIsNotEnabled()
        val dy=compose.onNodeWithTag("settings-row-1").fetchSemanticsNode().boundsInRoot.center.y-
            compose.onNodeWithTag("dragged-row-preview").fetchSemanticsNode().boundsInRoot.center.y+10f
        list.performTouchInput{moveBy(Offset(0f,dy),16)}
        compose.onNode(hasTestTag("row-drop-target") and hasAnyAncestor(hasTestTag("settings-row-1"))).assertExists()
        list.performTouchInput{if(rollback)cancel()else up()}
        compose.onNodeWithTag("dragged-row-preview").assertDoesNotExist()
        compose.onNodeWithTag("row-drop-target").assertDoesNotExist()
        compose.onNodeWithContentDescription("拖动快捷行 1").assertExists()
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle{assertEquals(if(rollback)initial.layout.rows else initial.layout.rows.reversed(),saved.layout.rows)}
    }
    @Test fun rowHandleImmediatelyCollapsesReordersAndExpands()=rowDrag(false)
    @Test fun canceledRowDragRestoresTheDraftOrderAndExpansion()=rowDrag(true)
    @Test fun wrappedRowCollapseKeepsFloatingGripAtThePointerAndFirstLine() {
        val initial=WorkspaceSettingsValue(layout=KeyLayout(rows=listOf(KeyLayout().rows.first(),listOf("tab"))))
        compose.setContent{MaterialTheme{WorkspaceSettings(initial,{},{},previewWidth=280.dp)}}
        compose.onNodeWithContentDescription("拖动快捷行 1").performScrollTo()
        val pointer=compose.onNodeWithContentDescription("拖动快捷行 1").fetchSemanticsNode().boundsInRoot.center
        val list=compose.onNodeWithTag("settings-list")
        val start=pointer-list.fetchSemanticsNode().boundsInRoot.topLeft
        list.performTouchInput{down(start)}
        val ghost=hasAnyAncestor(hasTestTag("dragged-row-preview"))
        val grip=compose.onNode(hasText("⋮⋮") and ghost).fetchSemanticsNode().boundsInRoot
        val first=compose.onNode(hasContentDescription("Esc") and ghost).fetchSemanticsNode().boundsInRoot
        val last=compose.onNode(hasContentDescription("|") and ghost).fetchSemanticsNode().boundsInRoot
        assertEquals(pointer.y,grip.center.y,2f)
        assertEquals(first.center.y,grip.center.y,2f)
        assertTrue(last.center.y>first.center.y)
        list.performTouchInput{cancel()}
        compose.onNodeWithTag("dragged-row-preview").assertDoesNotExist()
    }
    @Test fun downActionUsesTheSameDraftOrderingAsUp() {
        val initial=WorkspaceSettingsValue(layout=KeyLayout(rows=listOf(listOf("esc"),listOf("tab"))))
        var saved=initial
        compose.setContent{MaterialTheme{WorkspaceSettings(initial,{saved=it},{})}}
        compose.onNode(hasTestTag("settings-row-0")).performScrollTo()
        compose.onNode(hasContentDescription("下移") and hasAnyAncestor(hasTestTag("settings-row-0"))).performClick()
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle{assertEquals(initial.layout.rows.reversed(),saved.layout.rows)}
    }
    @Test fun resetRepeatRateIsDraftOnlyUntilSaved() {
        val initial=WorkspaceSettingsValue(repeatHz=25,layout=KeyLayout(scroll=true,rows=listOf(listOf("tab","esc"))))
        var applied=initial
        var visible by mutableStateOf(true)
        compose.setContent{MaterialTheme{if(visible)WorkspaceSettings(applied,{applied=it;visible=false},{visible=false})}}
        fun reset(){
            compose.onNode(hasText("恢复默认") and hasAnyAncestor(hasTestTag("repeat-rate-row"))).performScrollTo()
            compose.onNodeWithText("快捷键长按").assertExists()
            val layoutTitle=compose.onNodeWithText("快捷键布局").fetchSemanticsNode().positionInRoot.y
            val repeatTitle=compose.onNodeWithText("快捷键长按").fetchSemanticsNode().positionInRoot.y
            val scrollTitle=compose.onNodeWithText("每行独立横向滚动").fetchSemanticsNode().positionInRoot.y
            val repeatPreview=compose.onNodeWithTag("repeat-preview").fetchSemanticsNode().positionInRoot.y
            val separator=compose.onNodeWithTag("repeat-layout-divider").fetchSemanticsNode().positionInRoot.y
            assertTrue(repeatTitle<repeatPreview && repeatPreview<separator && separator<layoutTitle && layoutTitle<scrollTitle)
            compose.onNode(hasText("恢复默认") and hasAnyAncestor(hasTestTag("repeat-rate-row"))).performClick()
        }
        reset()
        compose.runOnIdle{assertEquals(25,applied.repeatHz)}
        compose.onNodeWithText("取消").performClick()
        compose.runOnIdle{assertEquals(initial,applied);visible=true}
        reset()
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle{assertEquals(DEFAULT_REPEAT_HZ,applied.repeatHz);assertEquals(initial.layout,applied.layout)}
        // The neighboring layout reset must leave the long-press frequency intact.
        compose.runOnIdle{applied=initial;visible=true}
        compose.onNode(hasText("恢复默认") and hasAnyAncestor(hasTestTag("shortcut-layout-row")))
            .performScrollTo().performClick()
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle{assertEquals(KeyLayout(),applied.layout);assertEquals(25,applied.repeatHz)}
    }
    @Test fun fullRowCardRetainsUpActionAndPreviewRemainsInteractive() {
        val initial=WorkspaceSettingsValue(layout=KeyLayout(rows=listOf(listOf("esc"),listOf("ctrl","tab"))))
        var saved=initial
        compose.setContent{MaterialTheme{WorkspaceSettings(initial,{saved=it},{})}}
        compose.onNode(hasTestTag("shortcut-preview")).performScrollTo()
        compose.onNode(hasContentDescription("Ctrl") and hasAnyAncestor(hasTestTag("shortcut-preview"))).performClick()
            .assert(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription,"单次"))
        compose.runOnIdle{assertEquals(initial,saved)}
        compose.onNode(hasTestTag("settings-row-1")).performScrollTo()
        compose.onNode(hasContentDescription("上移") and hasAnyAncestor(hasTestTag("settings-row-1"))).performClick()
        compose.onNodeWithText("保存").assertHeightIsAtLeast(48.dp).performClick()
        compose.runOnIdle{assertEquals(listOf("ctrl","tab"),saved.layout.rows[0])}
    }
    @Test fun cancelDiscardsThemeFontAndRepeatEditsWhileSaveCommitsTogether() {
        val initial=WorkspaceSettingsValue()
        var applied=initial
        var visible by mutableStateOf(true)
        compose.setContent{MaterialTheme{if(visible)WorkspaceSettings(applied,{applied=it;visible=false},{visible=false})}}
        fun edit() {
            compose.onNodeWithText("浅色").performClick()
            compose.onNodeWithTag("font-slider").performScrollTo().performTouchInput{click(Offset(width*.9f,height/2f))}
            compose.onNode(hasTestTag("repeat-slider")).performScrollTo()
            compose.onNodeWithTag("repeat-slider").performTouchInput{click(Offset(width*.9f,height/2f))}
        }
        edit()
        compose.onNodeWithText("取消").performClick()
        compose.runOnIdle{assertEquals(initial,applied);visible=true}
        edit()
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle{assertEquals("light",applied.theme);assertTrue(applied.font>12f);assertTrue(applied.repeatHz>10)}
    }
    @Test fun replaceUsesGridAndKeepsTheEntryPosition() {
        val initial=WorkspaceSettingsValue(layout=KeyLayout(rows=listOf(listOf("esc","tab"))))
        var saved=initial
        compose.setContent{MaterialTheme{WorkspaceSettings(initial,{saved=it},{})}}
        compose.onNode(hasText("第 1 行")).performScrollTo()
        compose.onAllNodesWithText("编辑")[0].performClick()
        compose.onNodeWithText("更换按键").performClick()
        compose.onNodeWithTag("key-picker").performScrollToNode(hasContentDescription("F12"))
        compose.onNodeWithContentDescription("F12").performClick()
        compose.onNodeWithText("完成").performClick()
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle{assertEquals(listOf("f12","tab"),saved.layout.rows.single())}
    }
    @Test fun pickerCommitsOneBatchAndUndoRemovesTheWholeBatch() {
        val initial=WorkspaceSettingsValue(layout=KeyLayout(rows=listOf(listOf("esc"))))
        var saved=initial
        compose.setContent{MaterialTheme{WorkspaceSettings(initial,{saved=it},{})}}
        compose.onNodeWithText("＋ 添加按键").performScrollTo().performClick()
        val picker=hasAnyAncestor(hasTestTag("keyboard-picker-dialog"))
        compose.onNode(hasContentDescription("Ctrl") and picker).performClick()
        compose.onNode(hasContentDescription("Alt") and picker).performClick()
        compose.onNodeWithTag("key-picker").performScrollToNode(hasContentDescription("断开"))
        compose.onNode(hasContentDescription("断开") and picker).performClick()
        compose.onNodeWithText("已选择 3 个").assertIsDisplayed()
        compose.runOnIdle{assertEquals(initial,saved)}
        compose.onNodeWithText("完成").performClick()
        compose.onNodeWithTag("keyboard-picker-dialog").assertDoesNotExist()
        compose.onNodeWithContentDescription("撤销").performClick()
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle{assertEquals(listOf("esc"),saved.layout.rows.single())}
    }
    @Test fun cancelSettingsDiscardsConfirmedPickerBatch() {
        val initial=WorkspaceSettingsValue(layout=KeyLayout(rows=listOf(listOf("esc"))))
        var saved=initial
        var open by mutableStateOf(true)
        compose.setContent{MaterialTheme{if(open)WorkspaceSettings(saved,{saved=it},{open=false})}}
        compose.onNodeWithText("＋ 添加按键").performScrollTo().performClick()
        compose.onNode(hasContentDescription("Ctrl") and hasAnyAncestor(hasTestTag("keyboard-picker-dialog"))).performClick()
        compose.onNodeWithText("完成").performClick()
        compose.onNodeWithText("取消").performClick()
        compose.runOnIdle{assertEquals(initial,saved);open=true}
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle{assertEquals(initial,saved)}
    }
    @Test fun handleDragDoesNotRequireLongPress() {
        val initial=WorkspaceSettingsValue(layout=KeyLayout(rows=listOf(listOf("esc","tab","enter"))))
        var saved=initial
        compose.setContent{MaterialTheme{WorkspaceSettings(initial,{saved=it},{})}}
        compose.onNode(hasText("第 1 行")).performScrollTo()
        val first=compose.onNodeWithContentDescription("拖动按键 Esc")
        val second=compose.onNodeWithContentDescription("拖动按键 Tab")
        val dy=second.fetchSemanticsNode().boundsInRoot.center.y-first.fetchSemanticsNode().boundsInRoot.center.y
        first.performTouchInput{down(center);moveBy(Offset(0f,dy+5f),16);up()}
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle{assertEquals(listOf("tab","esc","enter"),saved.layout.rows.single())}
    }
}
