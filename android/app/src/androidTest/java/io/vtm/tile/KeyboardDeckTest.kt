package io.vtm.tile

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class KeyboardDeckTest {
    @get:Rule val compose=createComposeRule()

    @Test fun navigationRowsKeepSixKeysInRequestedOrder() {
        compose.setContent{MaterialTheme {
            Box(Modifier.requiredSize(360.dp,280.dp)) {
                val metrics=rememberKeyboardDeckMetrics()
                KeyboardDeck(metrics){key,modifier->ShortcutButton(key,modifier,click={},height=metrics.height)}
            }
        }}
        val labels=listOf(listOf("空格","Insert","PgUp","Home","↑","End"),
            listOf("回退","Delete","PgDn","←","↓","→"))
        val rows=labels.map{row->row.map{compose.onNodeWithContentDescription(it).getUnclippedBoundsInRoot()}}
        for(row in rows) {
            assertEquals(1,row.map{it.top}.distinct().size)
            assertTrue(row.zipWithNext().all{(left,right)->left.right<right.left})
            assertEquals(1,row.map{it.right-it.left}.distinct().size)
            assertEquals(1,row.map{it.bottom-it.top}.distinct().size)
        }
        assertEquals(2f,(rows[1][0].top-rows[0][0].bottom).value,.5f)
        compose.onNodeWithTag("shortcut-content-space",useUnmergedTree=true).assertTextEquals("␣")
        compose.onNodeWithTag("shortcut-content-backspace",useUnmergedTree=true).assertTextEquals("⌫")
    }

    @Test fun verticalCatalogueFitsWidthsAndLargeFontsWithoutClippingLongLabels(){
        var width by mutableStateOf(320.dp)
        var height by mutableStateOf(280.dp)
        var scale by mutableFloatStateOf(1f)
        var dark by mutableStateOf(false)
        compose.setContent{
            val density=LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density,scale)){
                MaterialTheme(colorScheme=workspaceColors(dark)){
                    Surface(Modifier.requiredSize(width,height).testTag("deck-host"),color=MaterialTheme.colorScheme.surfaceContainerLow){
                        val metrics=rememberKeyboardDeckMetrics()
                        KeyboardDeck(metrics){key,modifier->ShortcutButton(key,modifier,click={},height=metrics.height)}
                    }
                }
            }
        }
        for(isDark in listOf(false,true))for(w in listOf(320,360,400))for(fontScale in listOf(1f,2f))for(h in listOf(104,280)){
            compose.runOnIdle{dark=isDark;width=w.dp;scale=fontScale;height=h.dp}
            val host=compose.onNodeWithTag("deck-host").getUnclippedBoundsInRoot()
            for(label in listOf("Enter","PgDn","F12","断开")){
                compose.onNodeWithTag("vtm-key-grid").performScrollToNode(hasContentDescription(label))
                val key=compose.onNodeWithContentDescription(label).getUnclippedBoundsInRoot()
                assertTrue(key.left>=host.left-.5.dp && key.right<=host.right+.5.dp)
                assertTrue(key.right-key.left>=40.dp && key.bottom-key.top>=32.dp)
                if(label=="Enter" || label=="PgDn"){
                    val text=compose.onNodeWithText(label).getUnclippedBoundsInRoot()
                    assertTrue(text.left>=key.left && text.right<=key.right)
                }
            }
        }
    }
    @Test fun normalKeysKeepTheirTransparentBackground(){
        compose.setContent{MaterialTheme(colorScheme=workspaceColors(true)){
            Surface(Modifier.requiredSize(320.dp,280.dp).testTag("deck-host"),color=MaterialTheme.colorScheme.surfaceContainerLow){
                val metrics=rememberKeyboardDeckMetrics()
                KeyboardDeck(metrics){key,modifier->ShortcutButton(key,modifier,click={},height=metrics.height)}
            }
        }}
        val background=compose.onNodeWithTag("deck-host").captureToImage().toPixelMap()[1,1]
        assertEquals(background,compose.onNodeWithContentDescription("Esc").captureToImage().toPixelMap()[1,1])
    }
}
