package io.vtm.tile

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Pixel checks use a fixed ink so only bottom-row geometry can change. */
class KeyboardIconAnimationTest {
    @get:Rule val compose=createComposeRule()
    private fun snapshot()=compose.onNodeWithTag("shortcut-content-keyboard").captureToImage().toPixelMap()
    private fun same(a:PixelMap,b:PixelMap)=a.width==b.width && a.height==b.height &&
        (0 until a.height).all{y->(0 until a.width).all{x->a[x,y]==b[x,y]}}
    private fun assertFrameUnchanged(a:PixelMap,b:PixelMap){
        assertEquals(a.width,b.width);assertEquals(a.height,b.height)
        for(y in 0 until a.height)if(y<a.height*11/18 || y>=a.height*15/18)
            for(x in 0 until a.width)assertEquals("Frame changed at $x,$y",a[x,y],b[x,y])
    }
    @Test fun onlyBottomRowMorphsAndAnInterruptedAnimationReversesFromItsCurrentShape(){
        var mode by mutableStateOf(WorkspaceInputMode.HIDDEN)
        compose.mainClock.autoAdvance=false
        compose.setContent{MaterialTheme{Surface(color=Color.White){
            Box{ShortcutContent(ShortcutKeys.byId.getValue("keyboard"),color=Color.Black,keyboardMode=mode)}
        }}}
        val original=snapshot()
        compose.runOnIdle{mode=WorkspaceInputMode.IME}
        compose.mainClock.advanceTimeBy(80)
        val middle=snapshot()
        assertFalse(same(original,middle));assertFrameUnchanged(original,middle)
        compose.runOnIdle{mode=WorkspaceInputMode.VTM}
        compose.mainClock.advanceTimeByFrame()
        assertFalse("Reversal jumped to the start",same(original,snapshot()))
        compose.mainClock.advanceTimeBy(1000)
        assertTrue(same(original,snapshot()))
        compose.runOnIdle{mode=WorkspaceInputMode.IME}
        compose.mainClock.advanceTimeBy(1000)
        val squares=snapshot()
        assertFalse(same(original,squares));assertFalse(same(middle,squares));assertFrameUnchanged(original,squares)
        val y=squares.height*13/18
        assertEquals(Color.Black,squares[squares.width*5/22,y])
        assertEquals(Color.White,squares[squares.width*7/22,y])
    }
    @Test fun initialImeAlreadyHasFourSquaresWithoutAnEntryAnimation(){
        compose.mainClock.autoAdvance=false
        compose.setContent{MaterialTheme{Surface(color=Color.White){
            ShortcutContent(ShortcutKeys.byId.getValue("keyboard"),color=Color.Black,keyboardMode=WorkspaceInputMode.IME)
        }}}
        val first=snapshot()
        compose.mainClock.advanceTimeBy(1000)
        assertTrue(same(first,snapshot()))
        assertEquals(Color.Black,first[first.width*5/22,first.height*13/18])
        assertEquals(Color.White,first[first.width*7/22,first.height*13/18])
    }
}
