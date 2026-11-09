package io.vtm.tile

import org.junit.Assert.*
import org.junit.Test

class KeyLayoutTest {
    @Test fun upgradesWithoutSavedLayoutGetTwoTerminalRows() {
        val layout=KeyLayout.decode(null)
        assertFalse(layout.scroll)
        assertEquals(2,layout.rows.size)
        assertEquals(listOf("esc","alt","delete","home","up","end","page_up","pipe"),layout.rows[0])
        assertEquals(listOf("tab","ctrl","shift","left","down","right","page_down","keyboard"),layout.rows[1])
    }
    @Test fun onlyUnchangedLegacyDefaultMigrates() {
        assertEquals(KeyLayout(),KeyLayout.decode(KeyLayout(false,KeyLayout.legacyRows).encode()))
        assertEquals(KeyLayout(),KeyLayout.decode(KeyLayout(true,KeyLayout.previousRows).encode()))
        val previousFixed=KeyLayout(false,KeyLayout.previousRows)
        assertEquals(previousFixed,KeyLayout.decode(previousFixed.encode()))
        val customized=KeyLayout(true,KeyLayout.legacyRows)
        assertEquals(customized,KeyLayout.decode(customized.encode()))
        val reordered=KeyLayout(false,KeyLayout.legacyRows.reversed())
        assertEquals(reordered,KeyLayout.decode(reordered.encode()))
    }
    @Test fun customRowsSurviveSaveAndReopenInBothModes() {
        for(scroll in listOf(false,true)) {
            val layout=KeyLayout(scroll,listOf(listOf("shift","f12","ctrl"),listOf("enter"),listOf("left","right","paste")))
            assertEquals(layout,KeyLayout.decode(layout.encode()))
        }
    }
    @Test fun savedFormerDefaultSurvivesInBothModes() {
        val rows=listOf(listOf("esc","slash","tab","pipe","home","up","end","page_up"),listOf("keyboard","ctrl","alt","shift","left","down","right","page_down"))
        for(scroll in listOf(false,true)) {
            val layout=KeyLayout(scroll,rows)
            assertEquals(layout,KeyLayout.decode(layout.encode()))
        }
    }
    @Test fun invalidOrFutureDataFallsBackWhileUnknownKeysAreRemoved() {
        for(raw in listOf("broken","{}","{\"version\":2,\"rows\":[[\"ctrl\"]]}","{\"version\":1,\"rows\":[]}"))assertEquals(KeyLayout(),KeyLayout.decode(raw))
        val raw="{\"version\":1,\"scroll\":true,\"rows\":[[],[\"obsolete\",\"ctrl\",\"shift\"],[\"unknown\"]]}"
        assertEquals(KeyLayout(true,listOf(listOf("ctrl","shift"))),KeyLayout.decode(raw))
    }
    @Test fun removingAllKeysRestoresUsableDefaults() {
        assertEquals(KeyLayout(),KeyLayout(scroll=true,rows=listOf(emptyList(),listOf("obsolete"))).normalized())
    }
    @Test fun shiftPreservesCommittedUnicodeAndAlreadyShiftedSymbols() {
        assertEquals("A",shiftedAscii("a"));assertEquals("!",shiftedAscii("1"))
        assertEquals(":",shiftedAscii(";"));assertEquals("?",shiftedAscii("/"))
        for(text in listOf("中文","é","🙂","hello","!","A"))assertEquals(text,shiftedAscii(text))
    }
    @Test fun mixedOneShotAndLockedModifiersOnlyConsumeOneShot() {
        val mods=Modifiers();mods.set("ctrl",1);mods.set("alt",2);mods.set("shift",1)
        assertEquals(21,mods.mask)
        mods.consume();assertEquals(4,mods.mask);assertEquals(2,mods.state("alt"))
        mods.set("shift",2);mods.consume();assertEquals(20,mods.mask)
        mods.clear();assertEquals(0,mods.mask)
    }
}
