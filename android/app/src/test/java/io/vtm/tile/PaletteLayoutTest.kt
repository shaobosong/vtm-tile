package io.vtm.tile

import androidx.compose.ui.unit.IntRect
import org.junit.Assert.*
import org.junit.Test

class PaletteLayoutTest {
    private fun layout(visible:IntRect,anchor:IntRect,cell:Int=32)=paletteLayout(visible,anchor,cell,8,4,4,360)
    @Test fun fullWidthFitsElevenColumnsAndFourRowsAboveAnchor() {
        val p=layout(IntRect(0,0,400,800),IntRect(20,740,60,780))
        assertEquals(11,p.columns);assertEquals(4,p.rows);assertEquals(136,p.height)
        assertEquals(360,p.width);assertEquals(8,p.position.x);assertEquals(600,p.position.y)
    }
    @Test fun fallsBelowAnchorWhenTopHasInsufficientSpace() {
        val p=layout(IntRect(0,24,320,700),IntRect(20,40,60,72))
        assertEquals(9,p.columns);assertEquals(4,p.rows);assertEquals(76,p.position.y)
    }
    @Test fun reducedImeViewportShowsOnlyCompleteRows() {
        val p=layout(IntRect(0,24,320,180),IntRect(20,130,60,162))
        assertEquals(2,p.rows);assertEquals(72,p.height);assertEquals(54,p.position.y)
        assertTrue(p.position.y>=32);assertTrue(p.position.y+p.height<=172)
    }
    @Test fun enlargedTextReducesColumnsWithoutLeavingScreen() {
        val p=layout(IntRect(0,0,320,800),IntRect(260,740,300,780),56)
        assertEquals(5,p.columns);assertEquals(4,p.rows)
        assertTrue(p.position.x+p.width<=312);assertTrue(p.position.y+p.height<740)
    }
}
