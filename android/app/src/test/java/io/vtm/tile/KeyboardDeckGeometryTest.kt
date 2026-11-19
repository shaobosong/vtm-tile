package io.vtm.tile

import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Test

class KeyboardDeckGeometryTest {
    private val normal=KeyboardDeckMetrics(40.dp,32.dp)

    @Test fun ordinaryRowsHaveTwoDpAndSectionBoundariesHaveEightDpTotal() {
        val geometry=keyboardDeckGeometry(360.dp,normal)
        assertEquals(6,geometry.columns)
        assertEquals(54.dp,geometry.keyWidth)
        assertEquals(360.dp,geometry.canvasWidth)
        for(index in 1 until geometry.rows.size){
            val gap=geometry.rowTop(index)-geometry.rowTop(index-1)-geometry.keyHeight
            assertEquals(if(geometry.rows[index].sectionStart)8.dp else 2.dp,gap)
        }
        assertEquals(406.dp,geometry.contentHeight)
    }
    @Test fun selectorScalesTheWorkspaceCanvasInsteadOfReflowingItsColumns() {
        val source=keyboardDeckGeometry(360.dp,normal)
        assertEquals(5,keyboardDeckGeometry(250.dp,normal).columns)
        val scale=keyboardDeckScale(250,source.canvasWidth.value.toInt())
        assertEquals(250f/360f,scale,.0001f)
        assertEquals(6,source.columns)
        assertEquals(listOf("f1","f2","f3","f4","f5","f6"),source.rows[3].cells)
        assertEquals(66,source.rows.flatMap{it.cells}.filterNotNull().size)
    }
    @Test fun largeFontSourceKeepsItsOwnColumnCountWhenTheSelectorIsSmaller() {
        val large=KeyboardDeckMetrics(64.dp,40.dp)
        val source=keyboardDeckGeometry(360.dp,large)
        assertEquals(5,source.columns)
        assertEquals(3,keyboardDeckGeometry(240.dp,large).columns)
        assertEquals(352.dp,source.canvasWidth)
        assertEquals(240f/352f,keyboardDeckScale(240,352),.0001f)
    }
    @Test fun extraWorkspaceWhitespaceDoesNotForceTinySelectorKeysOrUpscaling() {
        val source=keyboardDeckGeometry(800.dp,normal)
        assertEquals(56.dp,source.keyWidth)
        assertEquals(372.dp,source.canvasWidth)
        assertEquals(1f,keyboardDeckScale(480,372),0f)
        assertEquals(0f,keyboardDeckScale(0,372),0f)
    }
}
