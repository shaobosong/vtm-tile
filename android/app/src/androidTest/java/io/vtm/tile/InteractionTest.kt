package io.vtm.tile

import androidx.test.platform.app.InstrumentationRegistry
import android.graphics.Typeface
import org.junit.Test
import org.junit.Assert.*

/** View construction and preferences only; never starts a workspace or a PTY. */
class InteractionTest {
    @Test fun usesUpstreamViewAndPreservesFontPreference() {
        val i=InstrumentationRegistry.getInstrumentation()
        i.runOnMainSync {
            val prefs=i.targetContext.getSharedPreferences("appearance",0)
            val old=prefs.getFloat("font",12f)
            try {
                val view=TerminalView(i.targetContext)
                assertTrue(view.terminal is com.termux.view.TerminalView)
                val initialRenderer=view.terminal.mRenderer
                assertNotNull("Construction must initialize the renderer before any font changes",initialRenderer)
                val typefaceField=initialRenderer.javaClass.getDeclaredField("mTypeface").apply {isAccessible=true}
                assertEquals(Typeface.MONOSPACE,typefaceField.get(initialRenderer))
                view.setFontSize(18f)
                assertNotNull(view.terminal.mRenderer)
                assertNotSame(initialRenderer,view.terminal.mRenderer)
                assertEquals(Typeface.MONOSPACE,typefaceField.get(view.terminal.mRenderer))
                assertEquals(18f,prefs.getFloat("font",0f),0f)
                assertNull(view.terminal.mTermSession)
                view.bind()
                assertNull(view.terminal.mTermSession)
            } finally {prefs.edit().putFloat("font",old).commit()}
        }
    }
    @Test fun blockedViewKeepsItsScreenAndConsumesInput() {
        val i=InstrumentationRegistry.getInstrumentation()
        i.runOnMainSync {
            val view=TerminalView(i.targetContext)
            val emulator=com.termux.terminal.TerminalEmulator(object:com.termux.terminal.TerminalOutput(){
                override fun write(data:ByteArray,offset:Int,count:Int){}
                override fun titleChanged(old:String?,new:String?){}
                override fun onCopyTextToClipboard(text:String){}
                override fun onPasteTextFromClipboard(){}
                override fun onBell(){}
                override fun onColorsChanged(){}
            },8,4,8,16,4,TermuxCallbacks())
            val text="last frame".toByteArray();emulator.append(text,text.size)
            view.terminal.mEmulator=emulator
            view.setInteractionAllowed(false)
            view.bind()
            assertSame(emulator,view.terminal.mEmulator)
            val touch=android.view.MotionEvent.obtain(0,0,android.view.MotionEvent.ACTION_DOWN,10f,10f,0)
            try {assertTrue(view.dispatchTouchEvent(touch))} finally {touch.recycle()}
            assertTrue(view.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN,android.view.KeyEvent.KEYCODE_A)))
            view.setInteractionAllowed(true)
        }
    }

}
