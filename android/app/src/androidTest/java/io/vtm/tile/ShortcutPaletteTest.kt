package io.vtm.tile

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Popup touch and measurement coverage, without a terminal or native session. */
class ShortcutPaletteTest {
    @get:Rule val compose=createComposeRule()
    private fun openPalette():MutableList<String> {
        val emitted=mutableListOf<String>()
        compose.setContent{MaterialTheme{Box(Modifier.width(320.dp)){ShortcutBar(KeyLayout(),Modifiers(),{emitted.add(it.id)})}}}
        compose.onNodeWithContentDescription("键盘").performTouchInput{longClick()}
        return emitted
    }

    @Test fun horizontalSwipesAnimateOutInBothDirectionsAndReopenCleanly() {
        val emitted=openPalette()
        val original=compose.onNodeWithTag("shortcut-palette").getUnclippedBoundsInRoot()
        for(left in listOf(true,false)) {
            compose.mainClock.autoAdvance=false
            compose.onNodeWithTag("shortcut-palette").performTouchInput {
                if(left)swipeLeft(durationMillis=400)else swipeRight(durationMillis=400)
            }
            compose.mainClock.advanceTimeByFrame()
            compose.onNodeWithTag("shortcut-palette").assertExists()
            compose.mainClock.advanceTimeBy(80)
            compose.onNodeWithTag("shortcut-palette").assertExists()
            val moving=compose.onNodeWithTag("shortcut-palette").getUnclippedBoundsInRoot()
            assertTrue(if(left)moving.left<original.left else moving.left>original.left)
            compose.mainClock.advanceTimeBy(300)
            compose.onNodeWithTag("shortcut-palette").assertDoesNotExist()
            compose.mainClock.autoAdvance=true
            compose.onNodeWithContentDescription("键盘").performTouchInput{longClick()}
            assertEquals(original,compose.onNodeWithTag("shortcut-palette").getUnclippedBoundsInRoot())
        }
        compose.runOnIdle{assertTrue(emitted.isEmpty())}
    }

    @Test fun shortDragAndCancellationReturnToOriginWithoutEmittingKeys() {
        val emitted=openPalette()
        val original=compose.onNodeWithTag("shortcut-palette").getUnclippedBoundsInRoot()
        compose.onNodeWithTag("shortcut-palette").performTouchInput {
            swipe(center,center+Offset(width*.2f,0f),durationMillis=600)
        }
        assertEquals(original,compose.onNodeWithTag("shortcut-palette").getUnclippedBoundsInRoot())
        compose.onNodeWithTag("shortcut-palette").performTouchInput {
            down(center);moveBy(Offset(-width*.4f,0f),200);cancel()
        }
        assertEquals(original,compose.onNodeWithTag("shortcut-palette").getUnclippedBoundsInRoot())
        compose.runOnIdle{assertTrue(emitted.isEmpty())}
        key("Esc").performClick()
        compose.runOnIdle{assertEquals(listOf("esc"),emitted)}
    }

    @Test fun quickShortFlingDismissesAndVerticalScrollKeepsPaletteOpen() {
        val emitted=openPalette()
        compose.onNodeWithTag("palette-grid").performTouchInput{swipeUp()}
        compose.onNodeWithTag("shortcut-palette").assertIsDisplayed()
        val velocity=with(compose.density){1500.dp.toPx()}
        compose.onNodeWithTag("shortcut-palette").performTouchInput {
            swipeWithVelocity(center,center+Offset(width*.25f,0f),endVelocity=velocity,durationMillis=80)
        }
        compose.onNodeWithTag("shortcut-palette").assertDoesNotExist()
        compose.runOnIdle{assertTrue(emitted.isEmpty())}
    }
    private fun key(label:String):SemanticsNodeInteraction {
        compose.onNodeWithTag("palette-grid").performScrollToNode(hasContentDescription(label))
        return compose.onNode(hasContentDescription(label) and hasAnyAncestor(hasTestTag("shortcut-palette")))
    }

    @Test fun shortClickTogglesWhileLongClickOpensFourCompactScrollableRows() {
        val emitted=mutableListOf<String>()
        val modifiers=Modifiers()
        compose.setContent{MaterialTheme{Box(Modifier.width(320.dp)){ShortcutBar(KeyLayout(),modifiers,{emitted.add(it.id)})}}}
        compose.onNodeWithContentDescription("键盘").performClick()
        compose.runOnIdle{assertEquals(listOf("keyboard"),emitted);emitted.clear()}
        compose.onNodeWithContentDescription("键盘").performTouchInput{longClick()}
        compose.runOnIdle{assertTrue(emitted.isEmpty())}
        val bounds=compose.onNodeWithTag("shortcut-palette").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(bounds.bottom-bounds.top<=136.dp);assertTrue(bounds.right-bounds.left<=360.dp)
        key("Ctrl").performClick().assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription,"单次"))
        compose.runOnIdle{assertEquals(1,modifiers.ctrl)}
        key("Esc").performClick()
        compose.onNodeWithTag("shortcut-palette").assertIsDisplayed()
        compose.onNodeWithTag("palette-grid").performScrollToNode(hasContentDescription("空格"))
        key("空格").performClick()
        compose.runOnIdle{assertEquals(listOf("esc","space"),emitted)}
    }

    @Test fun popupSharesModifierLockAndKeyboardActionDismissesWithoutNesting() {
        val emitted=mutableListOf<String>()
        val modifiers=Modifiers()
        compose.setContent{MaterialTheme{Box(Modifier.width(320.dp)){ShortcutBar(KeyLayout(),modifiers,{emitted.add(it.id)})}}}
        compose.onNodeWithContentDescription("键盘").performTouchInput{longClick()}
        key("Alt").performTouchInput{longClick()}
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription,"锁定"))
        key("键盘").performTouchInput{longClick()}
        compose.onAllNodesWithTag("shortcut-palette").assertCountEquals(1)
        compose.runOnIdle{assertEquals(2,modifiers.alt);assertTrue(emitted.isEmpty())}
        key("键盘").performClick()
        compose.onNodeWithTag("shortcut-palette").assertDoesNotExist()
        compose.runOnIdle{assertEquals(listOf("keyboard"),emitted);assertEquals(2,modifiers.alt)}
        compose.onNodeWithContentDescription("Alt").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription,"锁定"))
    }
}
