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
                view.bind(null)
                assertNull(view.terminal.mTermSession)
            } finally {prefs.edit().putFloat("font",old).commit()}
        }
    }
}
