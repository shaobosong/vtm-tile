package io.vtm.tile

import android.view.View
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test

/** Measures a detached View only; never creates a terminal session. */
class TerminalPreviewMeasurementTest {
    @Test fun heightStaysAtTwelvePointFiveLinesAndOverflowIsClipped() {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val view=TerminalAppearancePreview(instrumentation.targetContext)
            fun measure(width:Int):Pair<Int,Int> {
                view.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
                return view.measuredHeight to view.contentRows
            }
            val density=view.resources.displayMetrics.density
            val wideWidth=(900*density).toInt()
            val narrowWidth=(90*density).toInt()
            view.update(WorkspaceSettingsValue(font=12f))
            val wide=measure(wideWidth);val narrow=measure(narrowWidth)
            assertTrue(wide.first>0)
            assertEquals(5,wide.second)
            assertEquals(wide.first,narrow.first)
            assertTrue(narrow.second>wide.second)
            // At the reference size the last prompt is visible, without extra blank rows.
            measure(wideWidth)
            view.layout(0,0,wideWidth,wide.first)
            val reference=android.graphics.Bitmap.createBitmap(wideWidth,wide.first,android.graphics.Bitmap.Config.ARGB_8888)
            try {
                view.draw(android.graphics.Canvas(reference))
                assertTrue((wide.first*85/100 until wide.first).any{y->
                    (0 until wideWidth).any{x->android.graphics.Color.alpha(reference.getPixel(x,y))>0}})
            }finally{reference.recycle()}
            for(size in listOf(8f,12f,24f))for(scale in listOf(.75f,1f,1.5f))for(lineHeight in listOf(.1f,DEFAULT_LINE_HEIGHT,2f,10f))for(width in listOf(narrowWidth,wideWidth)) {
                view.update(WorkspaceSettingsValue(font=size,cellWidth=scale,lineHeight=lineHeight))
                val (height,rows)=measure(width)
                assertEquals(wide.first,height);assertTrue(rows>=5)
                view.layout(0,0,width,height)
                // A larger target exposes any drawing outside the fixed View bounds.
                val bitmap=android.graphics.Bitmap.createBitmap(width,height*3,android.graphics.Bitmap.Config.ARGB_8888)
                try {
                    view.draw(android.graphics.Canvas(bitmap))
                    if(lineHeight in 1f..2f)assertTrue("Preview text remains visible at its selected size",
                        (0 until height).any{y->(0 until width).any{x->android.graphics.Color.alpha(bitmap.getPixel(x,y))>0}})
                    assertFalse("Overflow must be clipped below the frame",
                        (height until bitmap.height).any{y->(0 until width).any{x->android.graphics.Color.alpha(bitmap.getPixel(x,y))>0}})
                }finally{bitmap.recycle()}
            }
        }
    }
}
