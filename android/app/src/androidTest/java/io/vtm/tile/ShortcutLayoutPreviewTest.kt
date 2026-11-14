package io.vtm.tile

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Layout-only tests; these never create a workspace or terminal process. */
class ShortcutLayoutPreviewTest {
    @get:Rule val compose=createComposeRule()
    private fun bounds(tag:String)=compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
    private fun key(tag:String,label:String)=compose.onNode(hasContentDescription(label) and hasAnyAncestor(hasTestTag(tag)))
    private fun assertScaled(real:Rect,preview:Rect,scale:Float,realOrigin:Rect,previewOrigin:Rect) {
        assertEquals((real.left-realOrigin.left)*scale,preview.left-previewOrigin.left,2f)
        assertEquals((real.top-realOrigin.top)*scale,preview.top-previewOrigin.top,2f)
        assertEquals(real.width*scale,preview.width,2f)
        assertEquals(real.height*scale,preview.height,2f)
    }

    @Test fun compactRowsSharePreviewScalingAndKeepGripOnFirstLine() {
        var target by mutableStateOf<androidx.compose.ui.unit.Dp?>(280.dp)
        var scroll by mutableStateOf(false)
        var fontScale by mutableFloatStateOf(1f)
        val keys=KeyLayout().rows.first()
        val row=EditableRow(keys.map{EditableKey(it)})
        var previewWidth by mutableStateOf(100.dp)
        compose.setContent {
            val density=LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density,fontScale)) {
                MaterialTheme {Column {
                    Box(Modifier.width(200.dp).testTag("compact")) {
                        CompactSettingsRow(row,scroll,Modifier.testTag("grip"),target)
                    }
                    // Match the compact row's remaining width after padding and grip.
                    Box(Modifier.width(previewWidth).testTag("reference")) {
                        ShortcutLayoutPreview(KeyLayout(scroll,listOf(keys)),10,target)
                    }
                }}
            }
        }
        for(width in listOf(280.dp,100.dp,null))for(scrolling in listOf(false,true))for(font in listOf(1f,1.8f)) {
            compose.runOnIdle{target=width;scroll=scrolling;fontScale=font}
            val grip=bounds("grip")
            val compact=bounds("compact")
            val remaining=with(compose.density){(compact.right-grip.right).toDp()-12.dp}
            // Recompose the reference at the measured content width.
            compose.runOnIdle{previewWidth=remaining}
            val first=key("compact",ShortcutKeys.byId.getValue(keys.first()).accessibleLabel).fetchSemanticsNode().boundsInRoot
            assertEquals(first.center.y,grip.center.y,2f)
            val referenceFirst=key("reference",ShortcutKeys.byId.getValue(keys.first()).accessibleLabel).fetchSemanticsNode().boundsInRoot
            (if(scrolling)keys.take(2)else keys).forEach { id->
                val label=ShortcutKeys.byId.getValue(id).accessibleLabel
                val actual=key("compact",label).fetchSemanticsNode().boundsInRoot
                val expected=key("reference",label).fetchSemanticsNode().boundsInRoot
                assertScaled(expected,actual,1f,referenceFirst,first)
            }
        }
    }

    @Test fun emptyCompactRowRetainsGripAndDisabledPreviewIgnoresTouches() {
        var keys by mutableStateOf(emptyList<String>())
        compose.setContent {MaterialTheme {
            Box(Modifier.width(200.dp).testTag("compact")) {
                CompactSettingsRow(EditableRow(keys.map{EditableKey(it)}),false,Modifier.testTag("grip"),320.dp)
            }
        }}
        compose.onNodeWithTag("grip").assertIsDisplayed()
        assertTrue(bounds("compact").height>=with(compose.density){64.dp.toPx()})
        compose.runOnIdle{keys=listOf("ctrl","keyboard")}
        key("compact","Ctrl").performTouchInput{click()}
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription,"未选中"))
        key("compact","键盘").performTouchInput{longClick()}
        compose.onNodeWithTag("vtm-key-panel").assertDoesNotExist()
    }

    @Test fun compactHeightFitsScaledContentAndUnscaledGripWithoutExtraSpace() {
        var keys by mutableStateOf(listOf("esc"))
        var target by mutableStateOf<androidx.compose.ui.unit.Dp?>(320.dp)
        var fontScale by mutableFloatStateOf(1f)
        compose.setContent {
            val density=LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density,fontScale)) {
                MaterialTheme {
                    Box(Modifier.width(200.dp).testTag("compact")) {
                        CompactSettingsRow(EditableRow(keys.map{EditableKey(it)}),false,Modifier.testTag("grip"),target)
                    }
                }
            }
        }
        val padding=with(compose.density){12.dp.toPx()}
        for(width in listOf(320.dp,100.dp,null))for(font in listOf(1f,3f))for(rowKeys in listOf(listOf("esc"),KeyLayout().rows.first())) {
            compose.runOnIdle{target=width;fontScale=font;keys=rowKeys}
            val card=bounds("compact")
            val grip=bounds("grip")
            val first=key("compact","Esc").fetchSemanticsNode().boundsInRoot
            val last=key("compact",ShortcutKeys.byId.getValue(rowKeys.last()).accessibleLabel).fetchSemanticsNode().boundsInRoot
            assertEquals(first.center.y,grip.center.y,2f)
            assertEquals(padding,minOf(first.top,grip.top)-card.top,2f)
            assertEquals(padding,card.bottom-maxOf(last.bottom,grip.bottom),2f)
            if(width==320.dp && font==1f && rowKeys.size==1) {
                assertTrue("Scaled single row should shrink below the old 64dp minimum",card.height<with(compose.density){64.dp.toPx()})
            }
            if(width==100.dp && font==1f && rowKeys.size==1) {
                assertEquals(with(compose.density){64.dp.toPx()},card.height,2f)
            }
        }
    }

    @Test fun wrappingMatchesRealWidthAcrossWindowAndFontChanges() {
        var target by mutableStateOf(320.dp)
        var fontScale by mutableFloatStateOf(1f)
        val layout=KeyLayout()
        compose.setContent {
            val density=LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density,fontScale)) {
                MaterialTheme {Column {
                    Box(Modifier.width(target).testTag("real")){ShortcutBar(layout,Modifiers(),{})}
                    Box(Modifier.width(200.dp).testTag("preview")){ShortcutLayoutPreview(layout,10,target)}
                }}
            }
        }
        for(size in listOf(320,280,300))for(font in listOf(1f,1.8f)) {
            compose.runOnIdle{target=size.dp;fontScale=font}
            val real=bounds("real");val preview=bounds("preview");val scale=preview.width/real.width
            assertEquals(real.height*scale,preview.height,2f)
            layout.rows.flatten().forEach { id->
                val label=ShortcutKeys.byId.getValue(id).accessibleLabel
                assertScaled(key("real",label).fetchSemanticsNode().boundsInRoot,key("preview",label).fetchSemanticsNode().boundsInRoot,scale,real,preview)
            }
        }
    }

    @Test fun scaledPreviewChangesOnlyLocalModifiersAndNeverOpensAWorkspacePanel() {
        compose.setContent {MaterialTheme {
            Box(Modifier.width(200.dp)){ShortcutLayoutPreview(KeyLayout(),10,320.dp,Modifier.testTag("preview"))}
        }}
        key("preview","Ctrl").performTouchInput{click()}
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription,"单次"))
        key("preview","Alt").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription,"未选中"))
        key("preview","键盘").performTouchInput{longClick()}
        compose.onNodeWithTag("vtm-key-panel").assertDoesNotExist()
    }

    @Test fun horizontalScrollKeepsTheScaledViewportAndOtherRowFixed() {
        compose.setContent {MaterialTheme {
            Box(Modifier.width(200.dp).testTag("preview")){ShortcutLayoutPreview(KeyLayout(scroll=true),10,280.dp)}
        }}
        val before=bounds("preview")
        val ctrl=key("preview","Ctrl").fetchSemanticsNode().boundsInRoot
        val esc=key("preview","Esc").getUnclippedBoundsInRoot()
        compose.onNodeWithTag("shortcut-row-0").performTouchInput{swipeLeft()}
        assertEquals(before,bounds("preview"))
        assertEquals(ctrl,key("preview","Ctrl").fetchSemanticsNode().boundsInRoot)
        assertTrue(key("preview","Esc").getUnclippedBoundsInRoot().left<esc.left)
        key("preview","PgUp").assertIsDisplayed()
    }

    @Test fun smallerTargetIsNotEnlargedAndNullWidthKeepsExistingLayout() {
        var width by mutableStateOf<androidx.compose.ui.unit.Dp?>(160.dp)
        compose.setContent {MaterialTheme {
            Box(Modifier.width(200.dp).testTag("preview")){ShortcutLayoutPreview(KeyLayout(),10,width)}
        }}
        // At 160dp the first row wraps into two unscaled 40dp lines.
        val heightAt160=bounds("preview").height
        assertEquals(key("preview","Esc").fetchSemanticsNode().boundsInRoot.height*4+with(compose.density){1.dp.toPx()},heightAt160,2f)
        compose.runOnIdle{width=null}
        assertEquals(bounds("preview").width,key("preview","Esc").fetchSemanticsNode().boundsInRoot.width*5,2f)
    }
}
