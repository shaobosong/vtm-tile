package io.vtm.tile

import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class TrackpadSettingsUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun trackpadControlsFollowRequestedOrderWithMatchingStyleHeadings() {
        compose.setContent{MaterialTheme{WorkspaceSettings(WorkspaceSettingsValue(terminalInputMode=TerminalInputMode.TRACKPAD),{},{})}}
        compose.onNodeWithText("触摸板设置").assertDoesNotExist()
        compose.onNodeWithText("标记位于光标后面，以真实热点为中心，仅在拖拽时显示").assertDoesNotExist()
        compose.onNodeWithTag("terminal-gesture-drag-switch").assertDoesNotExist()
        compose.onNodeWithTag("trackpad-style-WHITE_ARROW").assertIsSelected()
        compose.onNodeWithTag("trackpad-style-BLACK_ARROW").assertExists()
        compose.onNodeWithTag("trackpad-style-OUTLINE_ARROW").assertExists()
        compose.onNodeWithTag("trackpad-style-CROSSHAIR").assertExists()
        compose.onNodeWithTag("trackpad-style-CUSTOM").assertDoesNotExist()
        compose.onNodeWithTag("trackpad-marker-style-RING").assertIsSelected()
        compose.onNodeWithTag("trackpad-marker-style-CROSSHAIR").assertExists()
        compose.onNodeWithTag("trackpad-marker-style-CUSTOM").assertDoesNotExist()
        compose.onNodeWithText("圆环＋中心点").assertDoesNotExist()
        compose.onNodeWithText("实心圆点").assertDoesNotExist()
        val controls=listOf(
            compose.onNodeWithText("双指滚动方向"),
            compose.onNodeWithTag("trackpad-cursor-style-title"),
            compose.onNodeWithTag("trackpad-cursor-import"),
            compose.onNodeWithTag("trackpad-marker-style-title"),
            compose.onNodeWithTag("trackpad-marker-import"),
            compose.onNodeWithTag("trackpad-cursor-preview"),
            compose.onNodeWithTag("trackpad-drag-preview"),
            compose.onNodeWithTag("trackpad-size-row"),
            compose.onNodeWithTag("trackpad-marker-size-row"))
        val positions=controls.map { node ->
            node.performScrollTo()
            node.getUnclippedBoundsInRoot().top.value-compose.onNodeWithTag("trackpad-settings").getUnclippedBoundsInRoot().top.value
        }
        assertTrue(positions.zipWithNext().all{(before,after)->before<after})
        compose.onNodeWithTag("trackpad-cursor-import").assertTextEquals("导入光标图标")
        compose.onNodeWithTag("trackpad-marker-import").assertTextEquals("导入标记图片")
        fun layout(tag:String):androidx.compose.ui.text.TextLayoutResult {
            val results=mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            compose.onNodeWithTag(tag).performScrollTo().performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(results)}
            return results.single()
        }
        val cursor=layout("trackpad-cursor-style-title").layoutInput.style
        val marker=layout("trackpad-marker-style-title").layoutInput.style
        assertEquals(cursor.fontSize,marker.fontSize);assertEquals(cursor.color,marker.color);assertEquals(cursor.fontWeight,marker.fontWeight)
        val cursorLeft=compose.onNodeWithTag("trackpad-cursor-style-title").getUnclippedBoundsInRoot().left
        val markerLeft=compose.onNodeWithTag("trackpad-marker-style-title").getUnclippedBoundsInRoot().left
        assertEquals(cursorLeft,markerLeft)
    }

    @Test fun importedHotspotSupportsPresetsDragAndUndo() = imageAlignmentSupportsPresetsDragAndUndo(false)

    @Test fun markerImageAlignmentDoesNotChangeCursorHotspot() = imageAlignmentSupportsPresetsDragAndUndo(true)

    @Test fun cancellingCursorImageRemovalRestoresCustomOptionAndSavingKeepsItHidden() {
        val id="12345678-1234-1234-1234-123456789abc.png"
        var saved=WorkspaceSettingsValue(terminalInputMode=TerminalInputMode.TRACKPAD,
            trackpad=TrackpadSettings(cursorStyle=TrackpadCursorStyle.CUSTOM,image=id))
        var open by mutableStateOf(true)
        compose.setContent{MaterialTheme{if(open)WorkspaceSettings(saved,{saved=it},{open=false})}}
        compose.onNodeWithTag("trackpad-style-CUSTOM").assertIsSelected()
        compose.onNodeWithTag("trackpad-cursor-remove").performScrollTo().performClick()
        compose.onNodeWithTag("trackpad-style-CUSTOM").assertDoesNotExist()
        compose.onNodeWithText("取消").performClick()
        compose.runOnIdle{assertEquals(id,saved.trackpad.image);open=true}
        compose.onNodeWithTag("trackpad-style-CUSTOM").assertIsSelected()
        compose.onNodeWithTag("trackpad-cursor-remove").performScrollTo().performClick()
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle{assertNull(saved.trackpad.image);assertEquals(TrackpadCursorStyle.WHITE_ARROW,saved.trackpad.cursorStyle);open=true}
        compose.onNodeWithTag("trackpad-style-CUSTOM").assertDoesNotExist()
        compose.onNodeWithTag("trackpad-style-WHITE_ARROW").assertIsSelected()
    }

    private fun imageAlignmentSupportsPresetsDragAndUndo(marker: Boolean) {
        val context=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val source=java.io.File(context.cacheDir,"cursor-hotspot-${java.util.UUID.randomUUID()}.png")
        val images=TrackpadCursorImages(context)
        val bitmap=android.graphics.Bitmap.createBitmap(200,100,android.graphics.Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.MAGENTA)
        source.outputStream().use{bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)};bitmap.recycle()
        val id=images.import(android.net.Uri.fromFile(source))
        val settings=if(marker) TrackpadSettings(hotspotX=.25f,hotspotY=.75f,dragMarker=DragMarkerSettings(style=DragMarkerStyle.CUSTOM,image=id))
            else TrackpadSettings(cursorStyle=TrackpadCursorStyle.CUSTOM,image=id)
        val history=SettingsDraftHistory(WorkspaceSettingsValue(terminalInputMode=TerminalInputMode.TRACKPAD,trackpad=settings))
        val prefix=if(marker)"trackpad-marker-anchor" else "trackpad-hotspot"
        fun anchorX()=if(marker)history.current.trackpad.dragMarker.anchorX else history.current.trackpad.hotspotX
        fun anchorY()=if(marker)history.current.trackpad.dragMarker.anchorY else history.current.trackpad.hotspotY
        try {
            compose.setContent{MaterialTheme{androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.verticalScroll(rememberScrollState())){WorkspaceTrackpadSettings(history,{})}}}
            compose.waitUntil(5000){!compose.onNodeWithTag("$prefix-edit").fetchSemanticsNode().config.contains(SemanticsProperties.Disabled)}
            compose.onNodeWithTag("$prefix-edit").performScrollTo().performClick()
            compose.onNodeWithTag("$prefix-center").performScrollTo().performClick()
            compose.runOnIdle{assertEquals(.5f,anchorX());assertEquals(.5f,anchorY())}
            compose.onNodeWithTag("$prefix-canvas").performScrollTo().performTouchInput {
                down(center);moveTo(androidx.compose.ui.geometry.Offset(width*.75f,height/2f));up()
            }
            compose.runOnIdle{assertEquals(.75f,anchorX(),.01f);history.undo();assertEquals(.5f,anchorX())}
            compose.onNodeWithTag("$prefix-top-left").performScrollTo().performClick()
            compose.runOnIdle{assertEquals(0f,anchorX());assertEquals(0f,anchorY())}
            compose.onNodeWithText("完成").performClick()
            if(marker)compose.runOnIdle{assertEquals(.25f,history.current.trackpad.hotspotX);assertEquals(.75f,history.current.trackpad.hotspotY)}
            val stylePrefix=if(marker)"trackpad-marker-style" else "trackpad-style"
            val builtin=if(marker)"RING" else "WHITE_ARROW"
            val remove=if(marker)"trackpad-marker-remove" else "trackpad-cursor-remove"
            compose.onNodeWithTag("$stylePrefix-CUSTOM").assertIsSelected()
            compose.onNodeWithTag("$stylePrefix-$builtin").performScrollTo().performClick()
            compose.onNodeWithTag("$stylePrefix-CUSTOM").assertExists()
            compose.runOnIdle{assertEquals(id,if(marker)history.current.trackpad.dragMarker.image else history.current.trackpad.image)}
            compose.onNodeWithTag("$stylePrefix-CUSTOM").performScrollTo().performClick().assertIsSelected()
            compose.onNodeWithTag(remove).performScrollTo().performClick()
            compose.onNodeWithTag("$stylePrefix-CUSTOM").assertDoesNotExist()
            compose.onNodeWithTag("$stylePrefix-$builtin").assertIsSelected()
            compose.runOnIdle{history.undo()}
            compose.onNodeWithTag("$stylePrefix-CUSTOM").assertIsSelected()
            compose.runOnIdle{history.redo()}
            compose.onNodeWithTag("$stylePrefix-CUSTOM").assertDoesNotExist()
            compose.runOnIdle{history.undo()}
            compose.onNodeWithTag("$stylePrefix-CUSTOM").assertIsSelected()
        } finally { images.delete(id);source.delete() }
    }

    @Test fun markerStyleSizeAndResetAreIndependentDraftsThatSaveAndCancel() {
        var saved=WorkspaceSettingsValue(terminalInputMode=TerminalInputMode.TRACKPAD,trackpad=TrackpadSettings(cursorStyle=TrackpadCursorStyle.BLACK_ARROW,sizePercent=150))
        var open by mutableStateOf(true)
        compose.setContent{MaterialTheme{if(open)WorkspaceSettings(saved,{saved=it},{open=false})}}
        compose.onNodeWithTag("trackpad-marker-style-CROSSHAIR").performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithTag("trackpad-marker-size-slider").performScrollTo().performSemanticsAction(SemanticsActions.SetProgress){it(10f)}
        compose.runOnIdle{assertEquals(DragMarkerSettings(),saved.trackpad.dragMarker)}
        compose.onNodeWithContentDescription("撤销").performClick()
        compose.onNodeWithTag("trackpad-marker-size-slider").performScrollTo().assert(SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo,androidx.compose.ui.semantics.ProgressBarRangeInfo(100f,10f..200f,37)))
        compose.onNodeWithContentDescription("重做").performClick()
        compose.onNodeWithTag("trackpad-marker-size-row").performScrollTo().onChildren().filter(hasText("恢复默认")).onFirst().performClick()
        compose.onNodeWithTag("trackpad-marker-style-CROSSHAIR").assertIsSelected()
        compose.onNodeWithTag("trackpad-marker-size-slider").assert(SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo,androidx.compose.ui.semantics.ProgressBarRangeInfo(100f,10f..200f,37)))
        compose.onNodeWithText("取消").performClick()
        compose.runOnIdle{assertEquals(DragMarkerSettings(),saved.trackpad.dragMarker);open=true}
        compose.onNodeWithTag("trackpad-marker-style-RING").performScrollTo().performClick()
        compose.onNodeWithTag("trackpad-marker-size-slider").performScrollTo().performSemanticsAction(SemanticsActions.SetProgress){it(10f)}
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle{
            assertEquals(DragMarkerSettings(DragMarkerStyle.RING,10),saved.trackpad.dragMarker)
            assertEquals(150,saved.trackpad.sizePercent);assertEquals(TrackpadCursorStyle.BLACK_ARROW,saved.trackpad.cursorStyle);open=true
        }
        compose.onNodeWithTag("trackpad-marker-size-slider").performScrollTo().assert(SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo,androidx.compose.ui.semantics.ProgressBarRangeInfo(10f,10f..200f,37)))
        compose.onNodeWithTag("trackpad-marker-size-slider").performSemanticsAction(SemanticsActions.SetProgress){it(45f)}
        compose.onNodeWithText("取消").performClick()
        compose.runOnIdle{assertEquals(10,saved.trackpad.dragMarker.sizePercent);assertEquals(150,saved.trackpad.sizePercent)}
    }

    @Test fun directionStyleAndSizeAreDraftsWithUndoResetCancelAndSave() {
        var saved = WorkspaceSettingsValue(terminalInputMode = TerminalInputMode.TRACKPAD)
        var open by mutableStateOf(true)
        compose.setContent { MaterialTheme { if (open) WorkspaceSettings(saved, { saved = it }, { open = false }) } }
        compose.onNodeWithTag("trackpad-direction-TRADITIONAL").performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithTag("trackpad-style-CROSSHAIR").performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithTag("trackpad-size-slider").performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(10f) }
        compose.runOnIdle { assertEquals(TrackpadSettings(), saved.trackpad) }
        compose.onNodeWithContentDescription("撤销").performClick()
        compose.onNodeWithTag("trackpad-size-slider").performScrollTo().assert(SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, androidx.compose.ui.semantics.ProgressBarRangeInfo(100f,10f..200f,37)))
        compose.onNodeWithContentDescription("重做").performClick()
        compose.onNodeWithTag("trackpad-size-row").performScrollTo().onChildren().filter(hasText("恢复默认")).onFirst().performClick()
        compose.onNodeWithTag("trackpad-size-slider").assert(SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, androidx.compose.ui.semantics.ProgressBarRangeInfo(100f,10f..200f,37)))
        compose.onNodeWithTag("trackpad-drag-preview").performScrollTo().performClick().assertIsOn()
        compose.onNodeWithText("取消").performClick()
        compose.runOnIdle { assertEquals(TrackpadSettings(), saved.trackpad); open = true }
        compose.onNodeWithTag("trackpad-direction-TRADITIONAL").performScrollTo().performClick()
        compose.onNodeWithTag("trackpad-style-BLACK_ARROW").performScrollTo().performClick()
        compose.onNodeWithTag("trackpad-size-slider").performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(10f) }
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle {
            assertEquals(TrackpadScrollDirection.TRADITIONAL, saved.trackpad.scrollDirection)
            assertEquals(TrackpadCursorStyle.BLACK_ARROW, saved.trackpad.cursorStyle)
            assertEquals(10, saved.trackpad.sizePercent); open = true
        }
        compose.onNodeWithTag("trackpad-size-slider").performScrollTo().assert(SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, androidx.compose.ui.semantics.ProgressBarRangeInfo(10f,10f..200f,37)))
        compose.onNodeWithTag("trackpad-size-slider").performSemanticsAction(SemanticsActions.SetProgress) { it(45f) }
        compose.onNodeWithText("取消").performClick()
        compose.runOnIdle { assertEquals(10, saved.trackpad.sizePercent); open = true }
        compose.onNodeWithTag("trackpad-drag-preview").performScrollTo().assertIsOff()
        compose.onNodeWithTag("input-mode-direct").performScrollTo().performClick()
        compose.onNodeWithTag("trackpad-settings").assertDoesNotExist()
        compose.onNodeWithTag("input-mode-trackpad").performScrollTo().performClick()
        compose.onNodeWithTag("trackpad-style-BLACK_ARROW").performScrollTo().assertIsSelected()
    }
}
