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
    @Test fun widePreviewKeepsFiveLinesAndNarrowPreviewGrows() {
        assertEquals(terminalPreviewLines,terminalPreviewRows(80))
        assertTrue(terminalPreviewRows(8).size>terminalPreviewRows(32).size)
    }
}
