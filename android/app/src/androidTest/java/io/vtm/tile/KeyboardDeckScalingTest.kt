package io.vtm.tile

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Checks the layer transform, scroll viewport and pointer coordinates without a terminal. */
class KeyboardDeckScalingTest {
    @get:Rule val compose=createComposeRule()
    private fun key(host:String,label:String)=compose.onNode(hasContentDescription(label) and hasAnyAncestor(hasTestTag(host)))

    @Test fun scaledCanvasPreservesKeyAndTextGeometryAndItsBottomKeysRemainClickable(){
        var fontScale by mutableFloatStateOf(1f)
        var resolved:KeyboardDeckGeometry?=null
        val clicked=mutableListOf<String>()
        compose.setContent{
            val density=LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density,fontScale)){
                MaterialTheme{
                    val metrics=rememberKeyboardDeckMetrics()
                    val geometry=remember(metrics){keyboardDeckGeometry(360.dp,metrics)}
                    SideEffect{resolved=geometry}
                    BoxWithConstraints(Modifier.fillMaxSize()){
                        val viewport=(maxHeight/2).coerceAtMost(180.dp)
                        Column{
                            Box(Modifier.requiredWidth(360.dp).height(viewport).testTag("main-host")){
                                KeyboardDeck(metrics,contentTag="main-grid",geometry=geometry){key,cell->
                                    ShortcutButton(key,cell,click={},height=geometry.keyHeight)
                                }
                            }
                            Box(Modifier.width(240.dp).height(viewport).testTag("scaled-host")){
                                KeyboardDeck(metrics,contentTag="scaled-grid",geometry=geometry){key,cell->
                                    ShortcutButton(key,cell,click={clicked.add(key.id)},height=geometry.keyHeight)
                                }
                            }
                        }
                    }
                }
            }
        }
        for(scale in listOf(1f,2f)){
            compose.runOnIdle{fontScale=scale}
            compose.onNodeWithTag("main-grid").performScrollToIndex(0)
            compose.onNodeWithTag("scaled-grid").performScrollToIndex(0)
            val geometry=compose.runOnIdle{resolved!!}
            val ratio=with(compose.density){keyboardDeckScale(240.dp.roundToPx(),geometry.canvasWidth.roundToPx())}
            val mainOrigin=key("main-host","Esc").getUnclippedBoundsInRoot()
            val scaledOrigin=key("scaled-host","Esc").getUnclippedBoundsInRoot()
            for(label in listOf("Esc","Tab","Enter","Ctrl","Shift")){
                val main=key("main-host",label).getUnclippedBoundsInRoot()
                val scaled=key("scaled-host",label).getUnclippedBoundsInRoot()
                assertEquals((main.right-main.left).value*ratio,(scaled.right-scaled.left).value,1f)
                assertEquals((main.bottom-main.top).value*ratio,(scaled.bottom-scaled.top).value,1f)
                assertEquals((main.left-mainOrigin.left).value*ratio,(scaled.left-scaledOrigin.left).value,1f)
                assertEquals((main.top-mainOrigin.top).value*ratio,(scaled.top-scaledOrigin.top).value,1f)
                val sourceText=compose.onNode(hasText(label) and hasAnyAncestor(hasTestTag("main-host")),useUnmergedTree=true).getUnclippedBoundsInRoot()
                val scaledText=compose.onNode(hasText(label) and hasAnyAncestor(hasTestTag("scaled-host")),useUnmergedTree=true).getUnclippedBoundsInRoot()
                assertEquals((sourceText.right-sourceText.left).value*ratio,(scaledText.right-scaledText.left).value,1f)
                assertEquals((sourceText.bottom-sourceText.top).value*ratio,(scaledText.bottom-scaledText.top).value,1f)
            }
            compose.onNodeWithTag("scaled-grid").performScrollToNode(hasContentDescription("断开"))
            key("scaled-host","断开").assertIsDisplayed().performTouchInput{click(androidx.compose.ui.geometry.Offset(width-2f,height/2f))}
            compose.runOnIdle{assertEquals("disconnect",clicked.last())}
        }
        compose.runOnIdle{assertEquals(listOf("disconnect","disconnect"),clicked)}
    }
}
