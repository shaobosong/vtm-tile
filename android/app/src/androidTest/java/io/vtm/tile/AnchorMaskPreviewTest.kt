package io.vtm.tile

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Typeface
import android.view.View
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.termux.view.TerminalRenderer
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Local preview measurement and compositing only. No session or native process. */
class AnchorMaskPreviewTest {
    @get:Rule val compose=createComposeRule()

    @Test fun sharedPreviewKeepsNaturalCellSizesAndOnlyPaintsItsGlyphRegions() {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val context=instrumentation.targetContext
            val view=TerminalAppearancePreview(context)
            val normal=TerminalAppearancePreview(context)
            val density=context.resources.displayMetrics.density
            fun measure(target:TerminalAppearancePreview,width:Int) {
                target.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
                target.layout(0,0,width,target.measuredHeight)
            }
            var stableHeight=0
            for(font in listOf(8f,12f,24f))for(cellWidth in listOf(.75f,1f,1.5f)) {
                val settings=WorkspaceSettingsValue(font=font,cellWidth=cellWidth,terminalAnchorMaskTransparencyPercent=100)
                view.update(settings,TerminalPreviewMode.ANCHOR_MASK);normal.update(settings)
                val width=(900*density).toInt()
                measure(view,width);measure(normal,width)
                if(stableHeight==0)stableHeight=view.measuredHeight
                assertEquals(stableHeight,view.measuredHeight);assertEquals(normal.measuredHeight,view.measuredHeight)
                val metrics=TerminalRenderer((font*density).toInt(),Typeface.MONOSPACE,cellWidth,DEFAULT_LINE_HEIGHT)
                val regions=view.maskRegions()
                assertEquals(4,regions.size)
                assertEquals(metrics.fontWidth,regions[0].width(),.01f)
                assertEquals(metrics.fontWidth*2,regions[1].width(),.01f)
                assertEquals(metrics.fontWidth*2,regions[2].width(),.01f)
                assertEquals(metrics.fontLineSpacing.toFloat(),regions[0].height(),.01f)
                val clear=Bitmap.createBitmap(width,view.height,Bitmap.Config.ARGB_8888)
                val tinted=Bitmap.createBitmap(width,view.height,Bitmap.Config.ARGB_8888)
                try {
                    view.draw(Canvas(clear))
                    view.update(settings.copy(terminalAnchorMaskTransparencyPercent=75),TerminalPreviewMode.ANCHOR_MASK)
                    assertFalse(view.isLayoutRequested)
                    view.draw(Canvas(tinted))
                    var changed=false
                    for(y in 0 until view.height)for(x in 0 until width) {
                        if(clear.getPixel(x,y)!=tinted.getPixel(x,y)) {
                            changed=true
                            assertTrue(regions.any{x+.5f>=it.left && x+.5f<it.right && y+.5f>=it.top && y+.5f<it.bottom})
                        }
                    }
                    assertTrue(changed)
                } finally {clear.recycle();tinted.recycle()}
                measure(view,(90*density).toInt())
                assertEquals(stableHeight,view.measuredHeight)
                assertTrue(view.maskRegions().all{it.left>=0 && it.top>=0 && it.right<=view.width && it.bottom<=view.height})
            }
        }
    }

    @Test fun bothPreviewModesUseTheSameDraftBackgroundImageDimmingAndFrame() {
        val bitmap=Bitmap.createBitmap(32,32,Bitmap.Config.ARGB_8888).apply{eraseColor(android.graphics.Color.BLUE)}
        var settings by mutableStateOf(WorkspaceSettingsValue(background=WorkspaceBackground("image",image="sample",dim=0f)))
        var visible by mutableStateOf(true)
        try {
            compose.setContent {
                MaterialTheme {if(visible)Column(Modifier.width(240.dp).verticalScroll(rememberScrollState())) {
                    WorkspaceTerminalPreview(settings,bitmap)
                    WorkspaceTerminalPreview(settings,bitmap,TerminalPreviewMode.ANCHOR_MASK)
                }}
            }
            compose.onAllNodesWithTag("terminal-preview").assertCountEquals(1)
            compose.onAllNodesWithTag("anchor-mask-preview").assertCountEquals(1)
            compose.onNodeWithText("浅色背景").assertDoesNotExist();compose.onNodeWithText("深色背景").assertDoesNotExist()
            fun pixel(tag:String):Int {
                val image=compose.onNodeWithTag(tag).performScrollTo().captureToImage()
                val inset=with(compose.density){6.dp.roundToPx()}
                return image.toPixelMap()[image.width/2,image.height-inset].toArgb()
            }
            val initialHeight=compose.onNodeWithTag("anchor-mask-preview").fetchSemanticsNode().boundsInRoot.height
            for(dim in listOf(0f,.4f,1f)) {
                compose.runOnIdle{settings=settings.copy(background=settings.background.copy(dim=dim))}
                val normal=pixel("terminal-preview");val mask=pixel("anchor-mask-preview")
                assertEquals(normal,mask)
                if(dim==0f)assertEquals(android.graphics.Color.BLUE,mask)
                if(dim==1f)assertEquals(android.graphics.Color.BLACK,mask)
                if(dim==.4f)assertTrue((mask and 255) in 150..156)
            }
            compose.runOnIdle{settings=settings.copy(font=24f,cellWidth=1.5f,lineHeight=2f,
                background=WorkspaceBackground("color",color=android.graphics.Color.GREEN))}
            assertEquals(android.graphics.Color.GREEN,pixel("terminal-preview"))
            assertEquals(android.graphics.Color.GREEN,pixel("anchor-mask-preview"))
            assertEquals(initialHeight,compose.onNodeWithTag("anchor-mask-preview").fetchSemanticsNode().boundsInRoot.height,0f)
            compose.runOnIdle{settings=settings.copy(background=WorkspaceBackground())}
            assertEquals(android.graphics.Color.BLACK,pixel("anchor-mask-preview"))
        } finally {compose.runOnIdle{visible=false};compose.waitForIdle();bitmap.recycle()}
    }
}
