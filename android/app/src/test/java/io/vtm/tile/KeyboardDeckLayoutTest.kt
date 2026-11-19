package io.vtm.tile

import org.junit.Assert.*
import org.junit.Test

class KeyboardDeckLayoutTest {
    @Test fun sixColumnsMatchTheApprovedElevenRows() {
        val rows=KeyboardDeckLayout.rows()
        assertEquals(11,rows.size)
        assertEquals(listOf("esc","tab","enter","ctrl","alt","shift"),rows[0].cells)
        assertEquals(listOf("space","insert","page_up","home","up","end"),rows[1].cells)
        assertEquals(listOf("backspace","delete","page_down","left","down","right"),rows[2].cells)
        assertEquals((1..6).map{"f"+it},rows[3].cells)
        assertEquals((7..12).map{"f"+it},rows[4].cells)
        assertEquals(listOf("slash","symbol-63","paste","trackpad","keyboard","disconnect"),rows.last().cells)
        assertEquals(listOf(1,3,5),rows.indices.filter{rows[it].sectionStart})
    }
    @Test fun everyCatalogueKeyAppearsOnceWhenFontsRequireFewerColumns() {
        for(columns in 1..6) {
            val rows=KeyboardDeckLayout.rows(columns)
            val ids=rows.flatMap{it.cells}.filterNotNull()
            assertTrue(rows.all{it.cells.size==columns})
            assertEquals(66,ids.size)
            assertEquals(ShortcutKeys.byId.keys,ids.toSet())
        }
    }
    @Test fun pairedBracketsStayTogetherWheneverTwoColumnsFit() {
        for(columns in 2..6)for(pair in listOf("()","[]","{}","<>")) {
            val ids=pair.map{c->ShortcutKeys.all.single{it.text==c.toString()}.id}
            assertTrue(KeyboardDeckLayout.rows(columns).any{row->row.cells.windowed(2).any{it==ids}})
        }
    }
    @Test fun textWidthDeterminesColumnsIndependentlyOfRowHeight() {
        for(width in listOf(320f,360f,400f))assertEquals(6,keyboardDeckColumns(width,40f))
        assertEquals(4,keyboardDeckColumns(320f,64f))
        assertEquals(2,keyboardDeckColumns(240f,80f))
    }
}
