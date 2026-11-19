package io.vtm.tile

import com.termux.terminal.*
import org.junit.Assert.*
import org.junit.Test

class GlyphFootprintTest {
    private class Screen:DirectScreen(8,4) {
        val texts=Array(32){""};val widths=IntArray(32){1};val heights=IntArray(32){1}
        val xs=IntArray(32);val ys=IntArray(32)
        override fun text(i:Int)=texts[i]
        override fun foreground(i:Int)=0
        override fun background(i:Int)=0
        override fun effects(i:Int)=0
        override fun width(i:Int)=widths[i]
        override fun height(i:Int)=heights[i]
        override fun offsetX(i:Int)=xs[i]
        override fun offsetY(i:Int)=ys[i]
        fun glyph(left:Int,top:Int,text:String,w:Int,h:Int) {
            for(y in 0..3)for(x in 0..7)if(x>=left && x<left+w && y>=top && y<top+h) {
                val i=y*8+x;texts[i]=text;widths[i]=w;heights[i]=h;xs[i]=x-left+1;ys[i]=y-top+1
            }
        }
    }
    private fun spans(buffer:TerminalBuffer,col:Int,row:Int=0,top:Int=0,cols:Int=8,rows:Int=4)=
        GlyphFootprint.at(buffer,col,row,top,cols,rows).map{"${it.row}:${it.left}-${it.right}"}

    @Test fun ansiWideGlyphHalvesSurrogatesCombiningMarksAndSingleCellUnicodeFollowTheStoredColumns() {
        val buffer=TerminalBuffer(12,12,4)
        buffer.setChar(0,0,'é'.code,0L)
        buffer.setChar(1,0,'中'.code,0L)
        buffer.setChar(4,0,0x1f600,0L)
        buffer.setChar(7,0,'e'.code,0L);buffer.setChar(7,0,0x301,0L)
        assertEquals(listOf("0:0-1"),spans(buffer,0,cols=12))
        for(col in listOf(1,2))assertEquals(listOf("0:1-3"),spans(buffer,col,cols=12))
        for(col in listOf(4,5))assertEquals(listOf("0:4-6"),spans(buffer,col,cols=12))
        assertEquals(listOf("0:7-8"),spans(buffer,7,cols=12))
        assertEquals(listOf("0:11-12"),spans(buffer,11,cols=12))
    }

    @Test fun ansiScrollbackUsesVisibleRowsWithoutMutatingTheBuffer() {
        val buffer=TerminalBuffer(8,12,4)
        buffer.setChar(2,0,'中'.code,0L)
        buffer.scrollDownOneLine(0,4,0L)
        val before=buffer.transcriptText
        assertEquals(listOf("0:2-4"),spans(buffer,3,0,-1))
        assertEquals(listOf("1:3-4"),spans(buffer,3,1,-1))
        assertEquals(before,buffer.transcriptText)
    }

    @Test fun directFragmentsIdentifyAWholeGlyphWithoutJoiningAdjacentIdenticalText() {
        val screen=Screen()
        screen.glyph(1,1,"中",2,1);screen.glyph(3,1,"中",2,1)
        for(col in listOf(1,2))assertEquals(listOf("1:1-3"),spans(screen,col,1))
        for(col in listOf(3,4))assertEquals(listOf("1:3-5"),spans(screen,col,1))
    }

    @Test fun directEmojiSequencesUseRemoteWidthInsteadOfStringOrByteLength() {
        val screen=Screen();screen.glyph(2,0,"👩‍💻",2,1);screen.glyph(5,0,"e\u0301",1,1)
        for(col in listOf(2,3))assertEquals(listOf("0:2-4"),spans(screen,col,top=-3))
        assertEquals(listOf("0:5-6"),spans(screen,5))
    }

    @Test fun multirowGlyphsHaveTheSameNonOverlappingCoverageFromEveryFragment() {
        val screen=Screen();screen.glyph(2,1,"大",3,2)
        for(row in 1..2)for(col in 2..4) {
            assertEquals(listOf("1:2-5","2:2-5"),spans(screen,col,row))
            val cells=GlyphFootprint.at(screen,col,row,0,8,4).flatMap{s->(s.left until s.right).map{s.row to it}}
            assertEquals(6,cells.size);assertEquals(cells.size,cells.toSet().size)
        }
    }

    @Test fun overwrittenAndMissingFragmentsAreHolesRatherThanAColoredBoundingBox() {
        val screen=Screen();screen.glyph(1,1,"字",4,2)
        screen.texts[10]="x" // (2,1), replaced text.
        screen.xs[12]=0 // (4,1), background-only strip.
        assertEquals(listOf("1:1-2","1:3-4","2:1-5"),spans(screen,1,1))
        assertEquals(listOf("1:4-5"),spans(screen,4,1))
    }

    @Test fun fragmentMetadataMustMatchEvenWhenTheTextMatches() {
        for(change in listOf<(Screen)->Unit>({it.xs[10]=1},{it.widths[10]=1},{it.heights[10]=2},{it.ys[10]=2})) {
            val screen=Screen();screen.glyph(1,1,"字",2,1);change(screen)
            assertEquals(listOf("1:1-2"),spans(screen,1,1))
        }
    }

    @Test fun offscreenOriginsClipToVisibleFragmentsWithoutChangingTheirIdentity() {
        val screen=Screen();screen.glyph(-1,-1,"大",4,3)
        for(row in 0..1)for(col in 0..2)assertEquals(listOf("0:0-3","1:0-3"),spans(screen,col,row))
        assertEquals(listOf("0:4-5"),spans(screen,4))
    }

    @Test fun blankAndInvalidFragmentsStaySingleAndLargeMetadataStaysViewportBounded() {
        val screen=Screen()
        assertEquals(listOf("1:3-4"),spans(screen,3,1))
        screen.texts[11]="中";screen.widths[11]=1;screen.heights[11]=1;screen.xs[11]=2;screen.ys[11]=1
        assertEquals(listOf("1:3-4"),spans(screen,3,1))
        screen.widths[11]=Int.MAX_VALUE;screen.heights[11]=Int.MAX_VALUE;screen.xs[11]=1
        assertEquals(listOf("1:3-4"),spans(screen,3,1))
    }

    @Test fun contentChangesRecomputeGlyphCoverageAtTheSameAnchorCell() {
        val screen=Screen();screen.glyph(1,1,"A",1,1)
        assertEquals(listOf("1:1-2"),spans(screen,1,1))
        screen.glyph(1,1,"中",2,1)
        assertEquals(listOf("1:1-3"),spans(screen,1,1))
    }
}
