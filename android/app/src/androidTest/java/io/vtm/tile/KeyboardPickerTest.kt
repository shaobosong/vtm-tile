package io.vtm.tile

import android.view.KeyEvent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.test.platform.app.InstrumentationRegistry
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** No terminal, clipboard, connection, or native session. */
class KeyboardPickerTest {
    @get:Rule val compose=createComposeRule()
    @Test fun spaceAndBackspaceCanBeAddedAndBackspaceCanReplaceSpace() {
        val batches=mutableListOf<List<String>>()
        var open by mutableStateOf(true)
        var replacing by mutableStateOf(false)
        compose.setContent{MaterialTheme{if(open)KeyboardPicker(1,replacing,if(replacing)"space" else null,
            onConfirm={batches.add(it.map{key->key.id})},onDismiss={open=false},referenceWidth=360.dp)}}
        key("空格").performClick().assertIsSelected()
        key("回退").performClick().assertIsSelected()
        compose.runOnIdle{assertTrue(batches.isEmpty())}
        compose.onNodeWithText("完成").performClick()
        compose.runOnIdle {
            assertEquals(listOf(listOf("space","backspace")),batches)
            replacing=true;open=true
        }
        key("空格").assertIsSelected()
        key("回退").performClick().assertIsSelected()
        key("空格").assertIsNotSelected()
        compose.onNodeWithText("完成").performClick()
        compose.runOnIdle{assertEquals(listOf(listOf("space","backspace"),listOf("backspace")),batches)}
    }

    private fun key(label:String):SemanticsNodeInteraction {
        compose.onNodeWithTag("key-picker").performScrollToNode(hasContentDescription(label))
        return compose.onNode(hasContentDescription(label) and hasAnyAncestor(hasTestTag("keyboard-picker-dialog")))
    }

    @Test fun toggleAndReselectPreserveClickOrderUntilOneBatchConfirmation() {
        val batches=mutableListOf<List<String>>()
        var open by mutableStateOf(true)
        compose.setContent{MaterialTheme{if(open)KeyboardPicker(2,false,onConfirm={batches.add(it.map{key->key.id})},onDismiss={open=false})}}
        compose.onNodeWithText("完成").assertIsNotEnabled()
        key("Ctrl").performClick().assertIsSelected()
        key("Alt").performClick()
        key("Ctrl").performClick().assertIsNotSelected().performClick().assertIsSelected()
        key("粘贴").performClick()
        key("断开").performClick()
        key("键盘").performClick()
        key("切换触摸板模式").performClick()
        compose.onNodeWithText("已选择 6 个").assertIsDisplayed()
        compose.runOnIdle{assertTrue(batches.isEmpty())}
        compose.onNodeWithText("完成").performClick()
        compose.onNodeWithTag("keyboard-picker-dialog").assertDoesNotExist()
        compose.runOnIdle{assertEquals(listOf(listOf("alt","ctrl","paste","disconnect","keyboard","trackpad")),batches)}
    }
    @Test fun cancelAndBackDiscardAllChoicesAndReopenStartsEmpty() {
        val batches=mutableListOf<List<Shortcut>>()
        var open by mutableStateOf(true)
        compose.setContent{MaterialTheme{if(open)KeyboardPicker(1,false,onConfirm={batches.add(it)},onDismiss={open=false})}}
        key("Ctrl").performClick()
        compose.onNodeWithText("取消").performClick()
        compose.runOnIdle{assertTrue(batches.isEmpty());open=true}
        compose.onNodeWithText("已选择 0 个").assertIsDisplayed()
        compose.onNodeWithText("完成").assertIsNotEnabled()
        key("Alt").performClick()
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.waitForIdle()
        compose.onNodeWithTag("keyboard-picker-dialog").assertDoesNotExist()
        compose.runOnIdle{assertTrue(batches.isEmpty());open=true}
        compose.onNodeWithText("已选择 0 个").assertIsDisplayed()
    }
    @Test fun replacePreselectsCurrentKeyAndWaitsForConfirmation() {
        val batches=mutableListOf<List<String>>()
        var open by mutableStateOf(true)
        compose.setContent{MaterialTheme{if(open)KeyboardPicker(1,true,"esc",onConfirm={batches.add(it.map{key->key.id})},onDismiss={open=false})}}
        key("Esc").assertIsSelected()
        key("F12").performClick().assertIsSelected()
        key("Esc").assertIsNotSelected()
        compose.onNodeWithText("已选择 1 个").assertIsDisplayed()
        compose.runOnIdle{assertTrue(batches.isEmpty())}
        compose.onNodeWithText("完成").performClick()
        compose.onNodeWithTag("keyboard-picker-dialog").assertDoesNotExist()
        compose.runOnIdle{assertEquals(listOf(listOf("f12")),batches)}
    }
    @Test fun rapidToggleUsesCurrentSelectionAndRapidConfirmCommitsOnlyOnce() {
        val batches=mutableListOf<List<String>>()
        var open by mutableStateOf(true)
        compose.setContent{MaterialTheme{if(open)KeyboardPicker(1,false,onConfirm={batches.add(it.map{key->key.id})},onDismiss={open=false})}}
        // Invoke the same captured action twice before Compose can publish a new frame.
        val toggle=key("Ctrl").fetchSemanticsNode().config[SemanticsActions.OnClick].action!!
        compose.runOnIdle{toggle();toggle()}
        compose.onNodeWithText("已选择 0 个").assertIsDisplayed()
        compose.onNodeWithText("完成").assertIsNotEnabled()
        key("Ctrl").performClick()
        val confirm=compose.onNodeWithText("完成").fetchSemanticsNode().config[SemanticsActions.OnClick].action!!
        compose.runOnIdle{confirm();confirm()}
        compose.runOnIdle{assertEquals(listOf(listOf("ctrl")),batches)}
    }
    @Test fun referenceWidthControlsRowsAndResizingKeepsPendingChoices() {
        var width by mutableStateOf(200.dp)
        var open by mutableStateOf(true)
        val batches=mutableListOf<List<String>>()
        compose.setContent{MaterialTheme{if(open)KeyboardPicker(1,false,
            onConfirm={batches.add(it.map{key->key.id})},onDismiss={open=false},referenceWidth=width)}}
        val esc=key("Esc").getUnclippedBoundsInRoot()
        assertTrue(key("Shift").getUnclippedBoundsInRoot().top>esc.top)
        key("Ctrl").performClick()
        compose.runOnIdle{width=360.dp}
        key("Ctrl").assertIsSelected()
        assertEquals(key("Esc").getUnclippedBoundsInRoot().top,key("Shift").getUnclippedBoundsInRoot().top)
        compose.onNodeWithText("已选择 1 个").assertIsDisplayed()
        compose.onNodeWithText("完成").performClick()
        compose.runOnIdle{assertEquals(listOf(listOf("ctrl")),batches)}
    }
}
