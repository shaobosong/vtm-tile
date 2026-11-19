package io.vtm.tile

import com.termux.terminal.WcWidth
import org.junit.Assert.*
import org.junit.Test

class TerminalPreviewLayoutTest {
    @Test fun narrowRowsPreserveContentAndStylesWithinTerminalColumns() {
        for(columns in listOf(2,3,8,17,32,80)) {
            val rows=terminalPreviewRows(columns)
            for(row in rows) {
                assertTrue(row.text.codePoints().map{WcWidth.width(it).coerceAtLeast(0)}.sum()<=columns)
                assertFalse(row.text.isEmpty())
            }
            for(line in terminalPreviewLines) {
                assertEquals(line.text,rows.filter{it.sgr==line.sgr}.joinToString(""){it.text})
            }
        }
    }
    @Test fun maskTargetsFollowWrappedUnicodeGlyphsAtEveryPreviewWidth() {
        for(columns in listOf(2,3,4,8,17,32,80)) {
            val rows=terminalPreviewRows(columns,TerminalPreviewMode.ANCHOR_MASK)
            assertEquals("A 中 😀 e\u0301",rows.filter{it.masked}.joinToString(""){it.text})
            val targets=terminalPreviewMaskCells(rows)
            assertEquals(4,targets.size)
            val buffer=com.termux.terminal.TerminalBuffer(columns,rows.size,rows.size)
            rows.forEachIndexed { row,line ->
                var column=0
                line.text.codePoints().forEach { point ->
                    val width=WcWidth.width(point).coerceAtLeast(0)
                    buffer.setChar(if(width==0)(column-1).coerceAtLeast(0)else column,row,point,0L)
                    column+=width
                }
                assertTrue(column<=columns)
            }
            val spans=targets.map { cell ->
                assertTrue(cell.column in 0 until columns);assertTrue(rows[cell.row].masked)
                com.termux.terminal.GlyphFootprint.at(buffer,cell.column,cell.row,0,columns,rows.size).single()
            }
            assertEquals(listOf(1,2,2,1),spans.map{it.right-it.left})
            assertEquals(listOf("A","中","😀","e\u0301"),spans.map{buffer.getSelectedText(it.left,it.row,it.right-1,it.row)})
        }
    }
    @Test fun ordinaryTerminalPreviewHasNoMaskAndTheRemainingExampleLinesStayUnchanged() {
        val ordinary=terminalPreviewRows(80)
        assertTrue(terminalPreviewMaskCells(ordinary).isEmpty())
        val masked=terminalPreviewRows(80,TerminalPreviewMode.ANCHOR_MASK)
        assertEquals(ordinary.drop(1),masked.drop(1))
        assertEquals(ordinary.first().sgr,masked.first().sgr)
        assertEquals(5,masked.size)
    }
    @Test fun widePreviewKeepsFiveLinesAndNarrowPreviewGrows() {
        assertEquals(terminalPreviewLines,terminalPreviewRows(80))
        assertTrue(terminalPreviewRows(8).size>terminalPreviewRows(32).size)
    }
}
