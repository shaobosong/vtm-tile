package io.vtm.tile

import android.view.View
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test

/** Measures a detached View only; never creates a terminal session. */
class TerminalPreviewMeasurementTest {
    @Test fun heightFollowsWrappedRowsAndTypography() {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val view=TerminalAppearancePreview(instrumentation.targetContext)
            fun measure(width:Int):Pair<Int,Int> {
                view.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
                return view.measuredHeight to view.contentRows
            }
            view.update(WorkspaceSettingsValue(font=12f))
            val wide=measure(900);val narrow=measure(180)
            assertTrue(narrow.first>wide.first);assertTrue(narrow.second>wide.second)
            for(size in listOf(8f,24f))for(scale in listOf(.75f,1.5f)) {
                view.update(WorkspaceSettingsValue(font=size,cellWidth=scale))
                val (height,rows)=measure(240)
                assertTrue(height>0);assertTrue(rows>=5)
                view.layout(0,0,240,height)
                val bitmap=android.graphics.Bitmap.createBitmap(240,height,android.graphics.Bitmap.Config.ARGB_8888)
                try {
                    view.draw(android.graphics.Canvas(bitmap))
                    assertTrue("The final prompt must remain visible after wrapping",
                        (height*85/100 until height).any{y->(0 until 240).any{x->android.graphics.Color.alpha(bitmap.getPixel(x,y))>0}})
                }finally{bitmap.recycle()}
            }
            view.update(WorkspaceSettingsValue(font=24f))
            val large=measure(240)
            view.update(WorkspaceSettingsValue(font=8f))
            assertTrue(large.first>measure(240).first)
        }
    }
}
