package io.vtm.tile

import android.view.ViewConfiguration
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.termux.view.TapRegion
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Preview and page-scroll arbitration only; never connects to a workspace. */
class MultiTapPreviewInteractionTest {
    @get:Rule val compose=createComposeRule()
    private val scroll=ScrollState(0)
    private var expansion by mutableStateOf(0)
    private var density=1f

    private fun setup() {
        compose.setContent {
            density=LocalDensity.current.density
            MaterialTheme {
                Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                    Spacer(Modifier.height(80.dp))
                    MultiTapRangePreview(TapRegion(-6*density,-12*density,6*density,12*density),expansion)
                    Spacer(Modifier.height(1200.dp))
                }
            }
        }
        compose.onNodeWithTag("multi-tap-preview").performScrollTo()
    }

    private fun assertRange(text:String) = compose.onNodeWithTag("multi-tap-preview")
        .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription,text))

    @Test fun tappingAndSliderChangesUpdateTheRangeWithoutChangingFrameHeight() {
        setup();assertRange("范围外")
        val preview=compose.onNodeWithTag("multi-tap-preview")
        val height=preview.fetchSemanticsNode().boundsInRoot.height
        preview.performTouchInput{click(center)};assertRange("范围内")
        preview.performTouchInput{click(center+Offset(16*density,0f))};assertRange("范围外")
        compose.runOnIdle{expansion=12}
        assertRange("范围内")
        assertEquals(height,preview.fetchSemanticsNode().boundsInRoot.height,0f)
    }

    @Test fun ordinaryVerticalSwipesFromBlankSpaceAndFromThePointScrollThePage() {
        setup()
        val preview=compose.onNodeWithTag("multi-tap-preview")
        var before=0
        compose.runOnIdle{before=scroll.value}
        preview.performTouchInput{swipe(Offset(width*.1f,height*.8f),Offset(width*.1f,height*.2f),250)}
        compose.runOnIdle{assertTrue(scroll.value>before)}
        preview.performScrollTo()
        compose.runOnIdle{before=scroll.value}
        compose.onNodeWithTag("multi-tap-test-point").performTouchInput {
            swipe(center,center-Offset(0f,50*density),250)
        }
        compose.runOnIdle{assertTrue(scroll.value>before)}
    }

    @Test fun draggingAfterLongPressMovesThePointAndLeavesPageScrollUntouched() {
        setup()
        compose.onNodeWithTag("multi-tap-preview").performTouchInput{click(center)}
        assertRange("范围内")
        var before=0
        compose.runOnIdle{before=scroll.value}
        compose.onNodeWithTag("multi-tap-test-point").performTouchInput {
            down(center)
            advanceEventTime(ViewConfiguration.getLongPressTimeout()+150L)
            moveBy(Offset(0f,-40*density))
            up()
        }
        assertRange("范围外")
        compose.runOnIdle{assertEquals(before,scroll.value)}
    }
}
