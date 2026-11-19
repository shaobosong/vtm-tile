package io.vtm.tile

import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import androidx.test.platform.app.InstrumentationRegistry

/** Standalone settings content, with no connection or terminal session. */
class FontSettingsUiTest {
    @get:Rule val compose=createComposeRule()
    @Test fun resetOnlyChangesTheDraftAndCanBeUndone() {
        val saved=WorkspaceSettingsValue(fontFile="missing.font",fontName="Sample.ttf")
        val history=SettingsDraftHistory(saved)
        compose.setContent{MaterialTheme{Column(Modifier.verticalScroll(rememberScrollState())){WorkspaceTerminalAppearanceSettings(history,{})}}}
        compose.onNodeWithText("Sample.ttf").assertExists()
        compose.onAllNodesWithTag("terminal-preview").assertCountEquals(1)
        compose.onNodeWithText("背景").assertExists()
        compose.onNodeWithText("工作域背景").assertDoesNotExist()
        compose.onNodeWithTag("font-preview").assertDoesNotExist()
        compose.onNodeWithTag("background-preview").assertDoesNotExist()
        resetButton("font-title-row").assert(hasAnyAncestor(hasTestTag("font-title-row")))
        compose.onNodeWithTag("font-import").assert(hasAnyAncestor(hasTestTag("font-name-row")))
        assertRightAligned("font-reset","font-title-row")
        assertRightAligned("font-import","font-name-row")
        compose.onNodeWithTag("font-reset").performScrollTo().performClick()
        compose.onNodeWithText("默认等宽字体").assertExists()
        compose.runOnIdle {
            assertEquals("missing.font",saved.fontFile)
            assertNull(history.current.fontFile)
            history.undo()
        }
        compose.onNodeWithText("Sample.ttf").assertExists()
        compose.runOnIdle{assertEquals(saved,history.finish())}
    }

    @Test fun previewLeadsFontControlsAndSizeResetSharesDraftHistory() {
        val saved=WorkspaceSettingsValue()
        val history=SettingsDraftHistory(saved)
        compose.setContent{MaterialTheme{Column(Modifier.width(240.dp).verticalScroll(rememberScrollState())){WorkspaceTerminalAppearanceSettings(history,{})}}}
        val preview=compose.onNodeWithTag("terminal-preview")
        val slider=compose.onNodeWithTag("font-slider")
        compose.onAllNodesWithTag("terminal-preview").assertCountEquals(1)
        compose.onAllNodesWithTag("font-slider").assertCountEquals(1)
        slider.assert(hasAnyAncestor(hasTestTag("font-settings")))
        val nodes=listOf(preview,compose.onNodeWithText("字体"),slider,
            compose.onNodeWithText("单元格宽度"),compose.onNodeWithText("行高"),compose.onNodeWithText("背景"))
        val positions=nodes.map{it.fetchSemanticsNode().positionInRoot.y}
        assertTrue("Preview, family, size, width and background must stay in order",positions.zipWithNext().all{(a,b)->a<b})
        resetButton("font-size-row").assert(hasAnyAncestor(hasTestTag("font-size-row")))
        resetButton("cell-width-row").assert(hasAnyAncestor(hasTestTag("cell-width-row")))
        assertTrailingReset("font-size-row")
        assertTrailingReset("cell-width-row")
        val originalHeight=preview.fetchSemanticsNode().layoutInfo.height
        slider.performScrollTo().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress){it(24f)}
        compose.onNode(hasText("24") and hasAnyAncestor(hasTestTag("font-size-row"))).assertExists()
        assertEquals(originalHeight,preview.fetchSemanticsNode().layoutInfo.height)
        resetButton("font-size-row").performScrollTo().performClick()
        compose.onNode(hasText("12") and hasAnyAncestor(hasTestTag("font-size-row"))).assertExists()
        assertEquals(originalHeight,preview.fetchSemanticsNode().layoutInfo.height)
        compose.runOnIdle {
            assertEquals(12f,saved.font)
            history.undo();assertEquals(24f,history.current.font)
        }
        compose.onNode(hasText("24") and hasAnyAncestor(hasTestTag("font-size-row"))).assertExists()
        compose.runOnIdle{history.redo();assertEquals(12f,history.current.font)}
        compose.onNode(hasText("12") and hasAnyAncestor(hasTestTag("font-size-row"))).assertExists()
        compose.onNodeWithTag("cell-width-slider").performScrollTo()
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress){it(1.25f)}
        compose.onNode(hasText("1.25") and hasAnyAncestor(hasTestTag("cell-width-row"))).assertExists()
        resetButton("cell-width-row").performScrollTo().performClick()
        compose.onNode(hasText("1.00") and hasAnyAncestor(hasTestTag("cell-width-row"))).assertExists()
        compose.runOnIdle{history.undo();assertEquals(1.25f,history.current.cellWidth)}
    }
    @Test fun lineHeightSliderPreviewsWithoutSavingAndResetCanBeUndone() {
        val saved=WorkspaceSettingsValue()
        val history=SettingsDraftHistory(saved)
        compose.setContent{MaterialTheme{Column(Modifier.verticalScroll(rememberScrollState())){WorkspaceTerminalAppearanceSettings(history,{})}}}
        val preview=compose.onNodeWithTag("terminal-preview")
        val height=preview.fetchSemanticsNode().layoutInfo.height
        assertLineHeight("%.2f".format(DEFAULT_LINE_HEIGHT))
        assertTrailingReset("line-height-row")
        compose.onNodeWithTag("line-height-slider").performScrollTo()
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress){it(1.8f)}
        compose.runOnIdle {
            assertEquals(1.8f,history.current.lineHeight)
            assertEquals(DEFAULT_LINE_HEIGHT,saved.lineHeight)
        }
        assertLineHeight("%.2f".format(1.8f))
        assertEquals(height,preview.fetchSemanticsNode().layoutInfo.height)
        resetButton("line-height-row").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(DEFAULT_LINE_HEIGHT,history.finish().lineHeight)
        }
        assertLineHeight("%.2f".format(DEFAULT_LINE_HEIGHT))
        compose.runOnIdle{history.undo();assertEquals(1.8f,history.current.lineHeight)}
        assertLineHeight("%.2f".format(1.8f))
        compose.runOnIdle{history.redo();assertEquals(DEFAULT_LINE_HEIGHT,history.current.lineHeight)}
        assertLineHeight("%.2f".format(DEFAULT_LINE_HEIGHT))
    }

    @Test fun defaultLineHeightStaysFixedAcrossFontAndSizeChanges() {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val context=instrumentation.targetContext
        val id="${java.util.UUID.randomUUID()}.font"
        val file=WorkspaceFonts(context).file(id)!!
        file.parentFile!!.mkdirs()
        instrumentation.context.assets.open("style-regular.ttf").use{input->file.outputStream().use{input.copyTo(it)}}
        try {
            val history=SettingsDraftHistory(WorkspaceSettingsValue())
            compose.setContent{MaterialTheme{Column(Modifier.verticalScroll(rememberScrollState())){WorkspaceFontSettings(history,{})}}}
            for(size in listOf(8f,24f)) {
                compose.runOnIdle{history.edit{it.copy(font=size)}}
                assertLineHeight("%.2f".format(DEFAULT_LINE_HEIGHT))
                compose.runOnIdle{assertEquals(DEFAULT_LINE_HEIGHT,history.finish().lineHeight)}
            }
            compose.runOnIdle{history.edit{it.copy(fontFile=id,fontFiles=listOf(id),fontName="Fixture")}}
            assertLineHeight("%.2f".format(DEFAULT_LINE_HEIGHT))
            compose.runOnIdle{assertEquals(DEFAULT_LINE_HEIGHT,history.finish().lineHeight)}
            compose.onNodeWithTag("font-reset").performScrollTo().performClick()
            assertLineHeight("%.2f".format(DEFAULT_LINE_HEIGHT))
            compose.runOnIdle{assertEquals(DEFAULT_LINE_HEIGHT,history.finish().lineHeight)}
        } finally { file.delete() }
    }

    private fun assertLineHeight(value:String) {
        compose.onNode(hasText(value) and hasAnyAncestor(hasTestTag("line-height-row"))).assertExists()
        compose.onNode(hasText("默认") and hasAnyAncestor(hasTestTag("line-height-row"))).assertDoesNotExist()
    }

    private fun resetButton(rowTag:String)=compose.onNode(hasText("恢复默认") and hasAnyAncestor(hasTestTag(rowTag)))
    private fun assertTrailingReset(rowTag:String) {
        assertRightEdge(resetButton(rowTag),compose.onNodeWithTag(rowTag))
    }
    private fun assertRightAligned(tag:String,rowTag:String) {
        assertRightEdge(compose.onNodeWithTag(tag),compose.onNodeWithTag(rowTag))
    }
    private fun assertRightEdge(action:SemanticsNodeInteraction,row:SemanticsNodeInteraction) {
        val a=action.fetchSemanticsNode();val r=row.fetchSemanticsNode()
        assertEquals(r.positionInRoot.x+r.layoutInfo.width,a.positionInRoot.x+a.layoutInfo.width,1f)
        assertEquals(r.positionInRoot.y+r.layoutInfo.height/2f,a.positionInRoot.y+a.layoutInfo.height/2f,1f)
    }

}
