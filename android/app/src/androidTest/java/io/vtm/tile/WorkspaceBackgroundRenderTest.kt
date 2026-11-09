package io.vtm.tile

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import com.termux.terminal.TerminalEmulator
import com.termux.terminal.TerminalOutput
import com.termux.view.TerminalRenderer
import org.junit.Assert.*
import org.junit.Test

/** In-memory ANSI rendering only: creates no session or process. */
class WorkspaceBackgroundRenderTest {
    private val output=object:TerminalOutput() {
        override fun write(data:ByteArray,offset:Int,count:Int) {}
        override fun titleChanged(oldTitle:String?,newTitle:String?) {}
        override fun onCopyTextToClipboard(text:String?) {}
        override fun onPasteTextFromClipboard() {}
        override fun onBell() {}
        override fun onColorsChanged() {}
    }
    private fun render(ansi:String,custom:Boolean,select:Boolean=false):Bitmap {
        val emulator=TerminalEmulator(output,8,2,12,24,10,null)
        val bytes=ansi.toByteArray()
        emulator.append(bytes,bytes.size)
        val renderer=TerminalRenderer(24,Typeface.MONOSPACE)
        renderer.customBackground=custom
        val bitmap=Bitmap.createBitmap(256,100,Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.MAGENTA)
        renderer.render(emulator,Canvas(bitmap),0,if(select)0 else -1,if(select)0 else -1,0,3)
        return bitmap
    }
    @Test fun defaultBackgroundRevealsBackdropButExplicitBlackRemainsOpaque() {
        val plain=render("\u001b[?25l",true)
        val black=render("\u001b[?25l\u001b[40m        ",true)
        assertEquals(Color.MAGENTA,plain.getPixel(3,15))
        assertEquals(Color.BLACK,black.getPixel(3,15))
        plain.recycle();black.recycle()
    }
    @Test fun selectionAndInverseStillPaintBackgrounds() {
        val selection=render("\u001b[?25l",true,true)
        val inverse=render("\u001b[?25l\u001b[7m        ",true)
        val reverse=render("\u001b[?25l\u001b[?5h",true)
        assertNotEquals(Color.MAGENTA,selection.getPixel(3,15))
        assertNotEquals(Color.MAGENTA,inverse.getPixel(3,15))
        assertNotEquals(Color.MAGENTA,reverse.getPixel(3,15))
        selection.recycle();inverse.recycle();reverse.recycle()
    }
}
