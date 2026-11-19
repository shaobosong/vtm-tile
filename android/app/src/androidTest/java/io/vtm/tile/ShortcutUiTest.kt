package io.vtm.tile

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.stopScroll
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.LinearEasing
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Device tests: real Compose measurement, touch dispatch and pixels, independent of SSH. */
class ShortcutUiTest {
    @get:Rule val compose=createComposeRule()
    @Test fun keyboardKeepsItsOrdinaryBackgroundInEveryModeAndTheme() {
        var inputMode by mutableStateOf(WorkspaceInputMode.HIDDEN)
        var dark by mutableStateOf(false)
        compose.setContent{MaterialTheme(colorScheme=workspaceColors(dark)){Surface(color=MaterialTheme.colorScheme.surfaceContainerLow){
            Row{
                ShortcutButton(ShortcutKeys.byId.getValue("ctrl"),Modifier.width(40.dp),state=2,click={})
                ShortcutKey(ShortcutKeys.byId.getValue("keyboard"),remember{Modifiers()},{},Modifier.width(40.dp),keyboardMode=inputMode)
            }
        }}}
        for(mode in listOf(false,true)){
            compose.runOnIdle{dark=mode;inputMode=WorkspaceInputMode.HIDDEN}
            val keyboard=compose.onNodeWithContentDescription("键盘")
            fun pixel(node:SemanticsNodeInteraction)=node.captureToImage().toPixelMap()[1,1]
            val normal=pixel(keyboard)
            for(value in WorkspaceInputMode.entries){
                compose.runOnIdle{inputMode=value}
                assertEquals(normal,pixel(keyboard))
                assertNotEquals(pixel(compose.onNodeWithContentDescription("Ctrl")),pixel(keyboard))
            }
        }
    }
    @Test fun actionGlyphsHaveConsistentGeometryAndInkAcrossPresentations() {
        compose.setContent {MaterialTheme(colorScheme=workspaceColors(false)) {Surface {
            Column {
                for(id in listOf("keyboard","paste","disconnect","trackpad")) {
                    val key=ShortcutKeys.byId.getValue(id)
                    Row {
                        ShortcutButton(key,Modifier.width(40.dp),click={})
                        TextButton(onClick={},colors=ButtonDefaults.textButtonColors(contentColor=MaterialTheme.colorScheme.onSurface)){ShortcutContent(key)}
                        ShortcutContent(key,color=MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }}}
        for(id in listOf("keyboard","paste","disconnect","trackpad")) {
            val nodes=compose.onAllNodesWithTag("shortcut-content-$id",useUnmergedTree=true)
            nodes.assertCountEquals(3)
            val base=nodes[0].captureToImage().toPixelMap()
            val ink=workspaceColors(false).onSurface
            fun count(map:androidx.compose.ui.graphics.PixelMap):Int=(0 until map.width).sumOf{x->(0 until map.height).count{y->
                val pixel=map[x,y]
                kotlin.math.abs(pixel.red-ink.red)+kotlin.math.abs(pixel.green-ink.green)+kotlin.math.abs(pixel.blue-ink.blue)<.2f
            }}
            val expected=count(base)
            assertTrue(expected>0)
            for(index in 0..2) {
                nodes[index].assertWidthIsEqualTo(22.dp).assertHeightIsEqualTo(18.dp)
                val pixels=nodes[index].captureToImage().toPixelMap()
                // Allow fractional-density rasterization differences between host positions.
                assertTrue(kotlin.math.abs(count(pixels)-expected)<=maxOf(4,expected/5))
            }
        }
    }
    @Test fun spaceBackspaceAndDeleteUseTheSameTextStyleAndNaturalGlyphPosition() {
        var scale by mutableFloatStateOf(1f)
        compose.setContent {
            val density=LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density,scale)) {
                MaterialTheme {Surface {Column {
                    for(id in listOf("space","backspace","delete"))Row {
                        val key=ShortcutKeys.byId.getValue(id)
                        ShortcutContent(key)
                        Text(key.label,Modifier.testTag("reference-$id"),style=MaterialTheme.typography.labelMedium.copy(fontSize=12.sp))
                    }
                }}}
            }
        }
        for(fontScale in listOf(1f,2f)) {
            compose.runOnIdle{scale=fontScale}
            for((id,glyph) in listOf("space" to "␣","backspace" to "⌫","delete" to "⌦")) {
                val actual=compose.onNodeWithTag("shortcut-content-$id")
                val reference=compose.onNodeWithTag("reference-$id")
                actual.assertTextEquals(glyph)
                val layouts=mutableListOf<TextLayoutResult>()
                actual.performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(layouts)}
                reference.performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(layouts)}
                assertEquals(2,layouts.size)
                assertEquals(layouts[1].size,layouts[0].size)
                assertEquals(layouts[1].firstBaseline,layouts[0].firstBaseline,0f)
                assertEquals(layouts[1].layoutInput.style,layouts[0].layoutInput.style)
            }
        }
    }

    @Test fun animatedScrollTapStopsAndExecutesWhileDraggingDoesNotType() {
        lateinit var scroll:ScrollState
        lateinit var scope:CoroutineScope
        var emitted=0
        compose.setContent{MaterialTheme {
            scroll=rememberScrollState();scope=rememberCoroutineScope()
            ClickableScrollRow(scroll,Modifier.width(200.dp).testTag("clickable-scroll")) {
                repeat(20){i->ShortcutButton(Shortcut("test-$i",i.toString(),text=i.toString()),Modifier.width(40.dp),click={emitted++})}
            }
        }}
        compose.mainClock.autoAdvance=false
        try {
            compose.runOnIdle{scope.launch{scroll.animateScrollTo(200,tween(5000,easing=LinearEasing))}}
            compose.mainClock.advanceTimeBy(48)
            compose.runOnIdle{assertTrue(scroll.isScrollInProgress)}
            compose.onNodeWithContentDescription("0").performTouchInput{click()}
            compose.mainClock.advanceTimeByFrame()
            compose.runOnIdle{assertEquals(1,emitted);assertFalse(scroll.isScrollInProgress)}
            compose.onNodeWithTag("clickable-scroll").performTouchInput{swipeLeft()}
            compose.mainClock.advanceTimeByFrame()
            compose.runOnIdle{assertEquals(1,emitted);scope.launch{scroll.stopScroll()}}
        } finally {compose.mainClock.autoAdvance=true}
    }
    @Test fun ordinaryKeyHasStandardFocusAndVisiblePressedFeedback() {
        var emitted=0
        compose.setContent{MaterialTheme{Box(Modifier.width(320.dp)){ShortcutBar(KeyLayout(),Modifiers(),{emitted++})}}}
        val esc=compose.onNodeWithContentDescription("Esc")
        esc.assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Focused)).assertHasClickAction()
        val before=esc.captureToImage().toPixelMap()
        compose.mainClock.autoAdvance=false
        try {
            esc.performTouchInput{down(center)}
            compose.mainClock.advanceTimeBy(200)
            val pressed=esc.captureToImage().toPixelMap()
            esc.performTouchInput{up()}
            assertTrue((0 until before.width).any{x->(0 until before.height).any{y->before[x,y]!=pressed[x,y]}})
        } finally {compose.mainClock.autoAdvance=true}
        compose.runOnIdle{assertEquals(1,emitted)}
    }
    @Test fun adjacentCompactKeysKeepIndependentTouchTargets() {
        val mods=Modifiers()
        val layout=KeyLayout(rows=listOf(listOf("keyboard","ctrl","alt","shift","left","down","right","page_down")))
        compose.setContent{MaterialTheme{Box(Modifier.width(320.dp)){ShortcutBar(layout,mods,{})}}}
        compose.onNodeWithContentDescription("Ctrl").performTouchInput{click(androidx.compose.ui.geometry.Offset(width-1f,height/2f))}
        compose.runOnIdle{assertEquals(1,mods.ctrl);assertEquals(0,mods.alt)}
        compose.onNodeWithContentDescription("Alt").performTouchInput{longClick(androidx.compose.ui.geometry.Offset(1f,height/2f))}
        compose.runOnIdle{assertEquals(1,mods.ctrl);assertEquals(2,mods.alt)}
    }
    @Test fun defaultBarRemainsTwoCompactRowsOnNarrowScreen() {
        var width by mutableStateOf(320.dp)
        compose.setContent{MaterialTheme{Box(Modifier.requiredWidth(width)){ShortcutBar(KeyLayout(),Modifiers(),{},Modifier.testTag("bar"))}}}
        for(w in listOf(320,360,600)){
            compose.runOnIdle{width=w.dp}
            compose.onNodeWithTag("bar").assertHeightIsEqualTo(81.dp)
            compose.onNodeWithContentDescription("Ctrl").assertWidthIsEqualTo((w/8f).dp).assertHeightIsEqualTo(40.dp)
            val bounds=KeyLayout.defaultRows.flatten().map{compose.onNodeWithContentDescription(ShortcutKeys.byId.getValue(it).accessibleLabel).getUnclippedBoundsInRoot()}
            assertEquals(2,bounds.map{it.top}.distinct().size)
            assertEquals(bounds[0].top,bounds[7].top);assertEquals(bounds[8].top,bounds[15].top)
        }
    }

    @Test fun oneShotHasOnlyDotWhileLockedAddsBackgroundInBothThemes() {
        val mods=Modifiers();var dark by mutableStateOf(false)
        compose.setContent {MaterialTheme(colorScheme=if(dark)darkColorScheme()else lightColorScheme()){
            Box(Modifier.width(300.dp)){ShortcutBar(KeyLayout(),mods,{})}
        }}
        for(isDark in listOf(false,true)) {
            compose.runOnIdle{dark=isDark;mods.clear()}
            val ctrl=compose.onNodeWithContentDescription("Ctrl")
            fun background()=ctrl.captureToImage().toPixelMap().let{it[1,1]}
            val base=background()
            ctrl.performClick().assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription,"单次"))
            assertEquals(base,background())
            ctrl.performTouchInput{longClick()}.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription,"锁定"))
            assertNotEquals(base,background())
            val pixels=ctrl.captureToImage().toPixelMap()
            assertEquals(pixels[1,1],pixels[pixels.width-2,pixels.height-2])
            ctrl.performClick().assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription,"未选中"))
        }
    }
    @Test fun narrowFixedRowsWrapWithoutReducingTouchTargets() {
        compose.setContent {MaterialTheme {Box(Modifier.width(300.dp)){ShortcutBar(KeyLayout(scroll=false),Modifiers(),{})}}}
        val bounds=KeyLayout.defaultRows.flatten().map {id->
            compose.onNodeWithContentDescription(ShortcutKeys.byId.getValue(id).accessibleLabel)
                .assertIsDisplayed().getUnclippedBoundsInRoot()
        }
        bounds.forEach{assertTrue(it.right-it.left>=40.dp);assertEquals(40.dp,it.bottom-it.top)}
        assertTrue(bounds[7].top>bounds[0].top) // Seven 40dp keys fit; the eighth wraps.
    }
    @Test fun scrollingOneRowDoesNotMoveTheOtherRow() {
        compose.setContent {MaterialTheme {Box(Modifier.width(300.dp)){ShortcutBar(KeyLayout(scroll=true),Modifiers(),{})}}}
        val second=compose.onNodeWithContentDescription("键盘").getUnclippedBoundsInRoot()
        val first=compose.onNodeWithContentDescription("Esc").getUnclippedBoundsInRoot()
        compose.onNodeWithTag("shortcut-row-0").performTouchInput{swipeLeft()}
        assertEquals(second,compose.onNodeWithContentDescription("键盘").getUnclippedBoundsInRoot())
        assertTrue(compose.onNodeWithContentDescription("Esc").getUnclippedBoundsInRoot().left<first.left)
        compose.onNodeWithContentDescription("PgUp").assertIsDisplayed()
    }
}
