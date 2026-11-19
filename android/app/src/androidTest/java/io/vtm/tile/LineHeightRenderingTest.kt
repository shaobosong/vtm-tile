package io.vtm.tile

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.view.MotionEvent
import androidx.test.platform.app.InstrumentationRegistry
import com.termux.terminal.TerminalEmulator
import com.termux.terminal.TerminalOutput
import com.termux.view.TerminalRenderer
import com.termux.view.TerminalView
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.ceil
import kotlin.math.roundToInt

/** In-memory grids and detached Views only: no SSH, PTY or native process. */
class LineHeightRenderingTest {
    @Test fun appDefaultUsesTheSameTextSizeMultiplierAcrossFontsAndSizes() {
        val settings=WorkspaceSettingsValue()
        assertEquals(1.2f,settings.lineHeight)
        for(size in listOf(8,12,24,37))for(face in listOf(Typeface.MONOSPACE,Typeface.SERIF,Typeface.SANS_SERIF)) {
            val renderer=TerminalRenderer(size,face,1f,settings.lineHeight)
            assertEquals((size*1.2f).roundToInt().coerceAtLeast(1),renderer.fontLineSpacing)
        }
    }

    private fun emulator(glyph:String):TerminalEmulator {
        val output=object:TerminalOutput() {
            override fun write(data:ByteArray,offset:Int,count:Int) = Unit
            override fun titleChanged(old:String?,new:String?) = Unit
            override fun onCopyTextToClipboard(text:String) = Unit
            override fun onPasteTextFromClipboard() = Unit
            override fun onBell() = Unit
            override fun onColorsChanged() = Unit
        }
        val grid=DirectVtScreen(8,4,Array(32){glyph},IntArray(32){Color.CYAN},
            IntArray(32){Color.BLACK},IntArray(32),IntArray(32){1},IntArray(32){1},
            IntArray(32){1},IntArray(32){1})
        return TerminalEmulator(output,8,4,12,24,4,TermuxCallbacks()).apply{setDirectScreen(grid)}
    }

    @Test fun automaticHeightPreservesLegacyRendering() {
        val legacy=TerminalRenderer(24,Typeface.MONOSPACE)
        val paint=Paint().apply{typeface=Typeface.MONOSPACE;textSize=24f}
        assertEquals(ceil(paint.fontSpacing).toInt(),legacy.fontLineSpacing)
        val before=Bitmap.createBitmap(257,139,Bitmap.Config.ARGB_8888)
        val after=Bitmap.createBitmap(257,139,Bitmap.Config.ARGB_8888)
        try {
            val emulator=emulator("Ag")
            legacy.render(emulator,Canvas(before),0,-1,-1,-1,-1)
            for(height in listOf(0f,Float.NaN,Float.POSITIVE_INFINITY)) {
                val renderer=TerminalRenderer(24,Typeface.MONOSPACE,1f,height)
                renderer.render(emulator,Canvas(after),0,-1,-1,-1,-1)
                assertEquals(legacy.fontLineSpacing,renderer.fontLineSpacing)
                assertTrue(before.sameAs(after))
            }
        } finally { before.recycle();after.recycle() }
    }

    @Test fun builtinBlocksCoverAdjustedCellsWithAndWithoutFit() {
        val emulator=emulator("█")
        for(height in listOf(.1f,.8f,1.2f,2f,10f))for(fit in listOf(false,true)) {
            val renderer=TerminalRenderer(24,Typeface.MONOSPACE,1f,height)
            val rowHeight=(24*height).roundToInt().coerceAtLeast(1)
            assertEquals(rowHeight,renderer.fontLineSpacing)
            val viewHeight=if(fit)139 else renderer.topPadding+4*rowHeight
            val bitmap=Bitmap.createBitmap(257,viewHeight,Bitmap.Config.ARGB_8888)
            try {
                renderer.render(emulator,Canvas(bitmap),0,-1,-1,-1,-1,257,viewHeight,fit)
                val firstY=if(fit)0 else renderer.topPadding
                val x=if(fit)16 else (renderer.fontWidth/2).toInt()
                for(y in firstY until viewHeight)
                    assertEquals("height=$height fit=$fit y=$y",Color.CYAN,bitmap.getPixel(x,y))
            } finally { bitmap.recycle() }
        }
    }

    @Test fun increasingHeightCentersOrdinaryInkWithoutResizingIt() {
        fun inkRows(height:Float):List<Int> {
            val renderer=TerminalRenderer(24,Typeface.MONOSPACE,1f,height)
            val bitmap=Bitmap.createBitmap(257,renderer.topPadding+renderer.fontLineSpacing*4,Bitmap.Config.ARGB_8888)
            return try {
                renderer.render(emulator("A"),Canvas(bitmap),0,-1,-1,-1,-1)
                (0 until renderer.fontLineSpacing).filter{y->
                    (0 until renderer.fontWidth.toInt()).any{x->
                        bitmap.getPixel(x,renderer.topPadding+y) and 0x00ffffff != 0
                    }
                }
            } finally { bitmap.recycle() }
        }
        val compact=inkRows(1.2f)
        val loose=inkRows(2f)
        assertTrue(compact.isNotEmpty())
        assertEquals(compact.size,loose.size)
        assertEquals(compact.last()-compact.first(),loose.last()-loose.first())
        assertTrue(loose.first()>compact.first())
    }

    @Test fun resizingSelectionAndMouseShareAdjustedGeometryAndFontChangesPreserveIt() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val view=TerminalView(InstrumentationRegistry.getInstrumentation().targetContext,null)
            view.setTerminalViewClient(TermuxCallbacks())
            view.setTextSize(24)
            var requestedRows=0
            val input=object:TerminalView.DirectInput {
                override fun text(cp:Int,ctrl:Boolean,alt:Boolean,shift:Boolean) = Unit
                override fun key(code:Int,modifiers:Int) = Unit
                override fun mouse(button:Int,x:Int,y:Int,pressed:Boolean) = Unit
                override fun cancelMouse() = Unit
                override fun resize(columns:Int,rows:Int) { requestedRows=rows }
                override fun paste(text:String) = Unit
            }
            view.attachDirectScreen(emulator("A"),input)
            view.layout(0,0,257,139)
            for(height in listOf(0f,.1f,.8f,1.2f,2f,10f))for(fit in listOf(false,true)) {
                view.setTerminalFit(fit)
                view.setLineHeight(height)
                val renderer=view.mRenderer
                val rowHeight=renderer.fontLineSpacing
                val offset=if(fit)0 else renderer.topPadding
                assertEquals(maxOf(4,(139-offset)/rowHeight),requestedRows)
                for(row in 0..3) {
                    val y=if(fit)(row+.5f)*139/4 else offset+(row+.5f)*rowHeight
                    val event=MotionEvent.obtain(0,0,MotionEvent.ACTION_MOVE,1f,y,0)
                    try { assertEquals(row,view.getColumnAndRow(event,false)[1]) }
                    finally { event.recycle() }
                    assertEquals(row,view.getCursorY(y))
                    val edge=if(fit)com.termux.view.GridGeometry.edge(row,139,4) else offset+row*rowHeight
                    assertEquals(edge,view.getPointY(row))
                }
            }
            view.setLineHeight(1.8f)
            view.setTextSize(30)
            view.setTypeface(Typeface.MONOSPACE)
            view.setCellWidthScale(1.25f)
            assertEquals(54,view.mRenderer.fontLineSpacing)
            view.setLineHeight(Float.NaN)
            assertEquals(TerminalRenderer(30,Typeface.MONOSPACE).fontLineSpacing,view.mRenderer.fontLineSpacing)
        }
    }
}
