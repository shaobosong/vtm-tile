package io.vtm.tile

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.view.MotionEvent
import androidx.test.platform.app.InstrumentationRegistry
import com.termux.terminal.TerminalEmulator
import com.termux.terminal.TerminalOutput
import com.termux.view.TerminalRenderer
import com.termux.view.TerminalView
import org.junit.Assert.*
import org.junit.Test

/** In-memory emulator and View only; no TerminalSession, PTY or process. */
class TerminalFitTest {
    private fun emulator(ansi:String):TerminalEmulator {
        val output=object:TerminalOutput() {
            override fun write(data:ByteArray,offset:Int,count:Int) {}
            override fun titleChanged(oldTitle:String?,newTitle:String?) {}
            override fun onCopyTextToClipboard(text:String?) {}
            override fun onPasteTextFromClipboard() {}
            override fun onBell() {}
            override fun onColorsChanged() {}
        }
        return TerminalEmulator(output,8,4,12,24,10,null).also {
            val bytes=("\u001b[?25l"+ansi).toByteArray();it.append(bytes,bytes.size)
        }
    }

    @Test fun fitCoversEveryPixelAndPreservesBackgroundSemantics() {
        for(size in listOf(16,24,37)) for(custom in listOf(false,true)) {
            val renderer=TerminalRenderer(size,Typeface.MONOSPACE).apply{customBackground=custom}
            val bitmap=Bitmap.createBitmap(257,139,Bitmap.Config.ARGB_8888)
            fun paint(ansi:String) {
                bitmap.eraseColor(Color.MAGENTA)
                renderer.render(emulator(ansi),Canvas(bitmap),0,-1,-1,-1,-1,257,139,true)
            }
            paint("\u001b[48;2;20;60;100m\u001b[2J")
            for(y in 0 until 139) for(x in 0 until 257)
                assertEquals("size=$size custom=$custom x=$x y=$y",Color.rgb(20,60,100),bitmap.getPixel(x,y))
            paint("")
            assertEquals(if(custom)Color.MAGENTA else Color.BLACK,bitmap.getPixel(256,138))
            paint("\u001b[40m\u001b[2J")
            assertEquals(Color.BLACK,bitmap.getPixel(0,0))
            paint("\u001b[?5h")
            assertNotEquals(Color.MAGENTA,bitmap.getPixel(256,138))
            paint("\u001b[7m\u001b[2J")
            assertNotEquals(Color.MAGENTA,bitmap.getPixel(0,0))
            bitmap.eraseColor(Color.MAGENTA)
            renderer.render(emulator(""),Canvas(bitmap),0,0,0,0,7,257,139,true)
            assertNotEquals(Color.MAGENTA,bitmap.getPixel(256,0))
            // Disabling fit restores the original grid, including its outer margins.
            bitmap.eraseColor(Color.MAGENTA)
            renderer.render(emulator("\u001b[40m\u001b[2J"),Canvas(bitmap),0,-1,-1,-1,-1,257,139,false)
            assertEquals(Color.MAGENTA,bitmap.getPixel(256,138))
            bitmap.recycle()
        }
    }

    @Test fun inputAndSelectionUseViewportGeometryAfterResizeAndToggle() {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val view=TerminalView(instrumentation.targetContext,null)
            view.setTextSize(24)
            view.mEmulator=emulator("")
            view.setTerminalFit(true)
            for(width in listOf(257,259)) {
                view.layout(0,0,width,139)
                for(row in 0..3) for(col in 0..7) {
                    val x=(col+.5f)*width/8;val y=(row+.5f)*139/4
                    val event=MotionEvent.obtain(0,0,MotionEvent.ACTION_DOWN,x,y,0)
                    try { assertArrayEquals(intArrayOf(col,row),view.getColumnAndRow(event,false)) }
                    finally { event.recycle() }
                    assertEquals(col,view.getCursorX(x));assertEquals(row,view.getCursorY(y))
                }
                assertEquals(width,view.getPointX(8));assertEquals(139,view.getPointY(4))
            }
            view.setTerminalFit(false)
            assertEquals(Math.round(8*view.mRenderer.fontWidth),view.getPointX(8))
            view.setTerminalFit(true)
            view.setTopRow(-3)
            assertEquals(-3,view.getCursorY(1f))
            assertEquals(0,view.getPointY(-3))
        }
    }

    @Test fun cellWidthChangesPreserveSizingAndCoordinateAgreement() {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val view=TerminalView(instrumentation.targetContext,null)
            view.setTextSize(24)
            view.mEmulator=emulator("")
            view.layout(0,0,257,139)
            val natural=view.mRenderer.fontWidth
            for(scale in listOf(.75f,1f,1.5f)) {
                view.setCellWidthScale(scale)
                assertEquals(natural*scale,view.mRenderer.fontWidth,.001f)
                for(fit in listOf(false,true)) {
                    view.setTerminalFit(fit)
                    val width=if(fit)257f/8 else natural*scale
                    for(col in 0..7) {
                        assertEquals(col,view.getCursorX((col+.5f)*width))
                        assertEquals(Math.round(col*width),view.getPointX(col))
                    }
                }
            }
        }
    }
}
