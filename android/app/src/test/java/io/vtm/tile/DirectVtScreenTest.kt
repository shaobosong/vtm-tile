package io.vtm.tile

import org.junit.Test
import org.junit.Assert.*
import java.nio.ByteBuffer
import java.nio.ByteOrder

class DirectVtScreenTest {
    @Test fun explicitWideCellsAndSelection() {
        val bytes=ByteBuffer.allocate(256).order(ByteOrder.LITTLE_ENDIAN)
        bytes.putInt(2).putInt(1)
        repeat(2){column->
            val glyph="中".toByteArray()
            bytes.putInt(0xffabcdef.toInt()).putInt(0xff123456.toInt()).putInt(1)
                .putInt(2).putInt(1).putInt(column+1).putInt(1).putInt(glyph.size).put(glyph)
        }
        val screen=DirectVtScreen.decode(bytes.array().copyOf(bytes.position()))
        assertEquals(2,screen.width(0));assertEquals(2,screen.offsetX(1))
        assertEquals("中",screen.getSelectedText(0,0,1,0))
        assertEquals("中",screen.getSelectedText(1,0,1,0))
        assertEquals(0,screen.selectionColumn(1,0,false))
        assertEquals(1,screen.selectionColumn(0,0,true))
        assertEquals(0xffabcdef.toInt(),screen.foreground(0))
    }
    @Test fun selectionUsesRemoteWidthForNarrowAsciiGlyph() {
        val screen=DirectVtScreen(3,1,Array(3){"a"},IntArray(3),IntArray(3),IntArray(3),IntArray(3){3},IntArray(3){1},IntArray(3){it+1},IntArray(3){1})
        assertEquals(0,screen.selectionColumn(2,0,false))
        assertEquals(2,screen.selectionColumn(0,0,true))
        assertEquals("a",screen.getSelectedText(0,0,2,0))
    }
    @Test fun stripsAreBlankAndClippedGlyphsStayWithinTheirRow() {
        val screen = DirectVtScreen(
            3, 2, arrayOf("中", "中", "中", "中", "中", "中"),
            IntArray(6), IntArray(6), IntArray(6), IntArray(6) { 2 }, IntArray(6) { 1 },
            intArrayOf(1, 2, 0, 2, 3, 1), intArrayOf(1, 1, 1, 1, 1, 0)
        )
        assertFalse(screen.hasGlyph(2))
        assertFalse(screen.hasGlyph(4))
        assertFalse(screen.hasGlyph(5))
        assertEquals(2, screen.selectionColumn(2, 0, false))
        assertEquals(0, screen.selectionColumn(0, 1, false))
        assertEquals(0, screen.selectionColumn(0, 1, true))
        assertEquals("中\n中", screen.getSelectedText(0, 0, 2, 1))
        assertEquals("", screen.getSelectedText(1, 1, 2, 1))
    }
    @Test(expected=IllegalArgumentException::class) fun rejectsUnboundedGrid() {
        DirectVtScreen.decode(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putInt(Int.MAX_VALUE).putInt(1).array())
    }
    @Test fun distinguishesKeysWithIdenticalControlCharacters() {
        assertEquals(74,DirectKeys.virtual('j'.code))
        assertEquals("\n",DirectKeys.control('j'.code,1))
        assertEquals(73,DirectKeys.virtual('i'.code))
        assertEquals("\t",DirectKeys.control('i'.code,1))
        assertEquals("\u0000",DirectKeys.control(' '.code,1))
        assertEquals("中",DirectKeys.control('中'.code,0))
        assertEquals(49,DirectKeys.virtual('!'.code))
        assertEquals(50,DirectKeys.virtual('@'.code))
        assertEquals(219,DirectKeys.virtual('{'.code))
        assertEquals("\r",DirectKeys.namedText(13,0))
        assertEquals("\n",DirectKeys.namedText(13,1))
        assertEquals("\r",DirectKeys.control('m'.code,1))
    }
}
