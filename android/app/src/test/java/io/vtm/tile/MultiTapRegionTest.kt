package io.vtm.tile

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import com.termux.view.TapRegion
import com.termux.view.TerminalGridGeometry
import org.junit.Assert.*
import org.junit.Test

class MultiTapRegionTest {
    @Test fun allDirectionsHaveTheSamePhysicalMarginAtEveryDensity() {
        for(density in listOf(1f,1.5f,2f,3f,4f)) {
            val region=TapRegion(0f,0f,8*density,24*density)
            assertTrue(region.contains(13*density,12*density,5*density))
            assertTrue(region.contains(4*density,29*density,5*density))
            assertTrue(region.contains(11*density,28*density,5*density)) // 3-4-5 corner.
            assertFalse(region.contains(12*density,28*density,5*density))
            assertFalse(region.contains(13.1f*density,12*density,5*density))
            assertFalse(region.contains(4*density,29.1f*density,5*density))
        }
    }

    @Test fun zeroMarginUsesTheOriginalHalfOpenCellAndExtremeAspectRatiosStayCorrect() {
        for((width,height) in listOf(2f to 200f,200f to 2f)) {
            val region=TapRegion(0f,0f,width,height)
            assertTrue(region.contains(0f,0f,0f))
            assertTrue(region.contains(width-.01f,height-.01f,0f))
            assertFalse(region.contains(width,0f,0f));assertFalse(region.contains(0f,height,0f))
            assertTrue(region.contains(width+5,height/2,5f));assertTrue(region.contains(width/2,height+5,5f))
            assertFalse(region.contains(width+4,height+4,5f))
        }
    }

    @Test fun previewUsesTheSameNaturalAndIntegerFittedCellsAsTerminalSizing() {
        val natural=multiTapPreviewCell(13.5f,23,4,false,IntSize(563,227))
        assertEquals(13.5f,natural.width(),0f);assertEquals(23f,natural.height(),0f)
        val columns=TerminalGridGeometry.columns(563,13.5f)
        val rows=TerminalGridGeometry.rows(227,true,4,23)
        val actual=TerminalGridGeometry.cell(columns/2,rows/2,columns,rows,563,227,true,13.5f,23,4)
        val preview=multiTapPreviewCell(13.5f,23,4,true,IntSize(563,227))
        assertEquals(actual.width(),preview.width(),0f);assertEquals(actual.height(),preview.height(),0f)
        val fallback=multiTapPreviewCell(13.5f,23,4,true,null)
        assertEquals(natural.width(),fallback.width(),0f);assertEquals(natural.height(),fallback.height(),0f)
    }

    @Test fun scaledPreviewClicksUseTheOriginalGeometryAndClampOnlyTheirUiPosition() {
        val cell=TapRegion(-5f,-15f,5f,15f)
        for(scale in listOf(1f,.5f)) {
            val layout=MultiTapPreviewLayout(300f,200f,3f,scale)
            val point=Offset(3f,0f)
            val restored=layout.point(layout.screen(point))
            assertEquals(point.x,restored.x,.0001f);assertEquals(point.y,restored.y,.0001f)
            assertTrue(cell.contains(restored.x*3,restored.y*3,6f))
            assertFalse(cell.contains(restored.x*3,restored.y*3,3f))
            assertEquals(0f,layout.screen(layout.point(Offset(-100f,100f))).x,.0001f)
        }
    }
}
