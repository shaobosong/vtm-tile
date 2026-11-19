package io.vtm.tile

import com.termux.view.SelectionWordBoundary
import org.junit.Assert.*
import org.junit.Test

class SelectionWordBoundaryTest {
    private fun range(text:String,column:Int,extra:String=""):IntArray {
        val cells=text.codePoints().toArray().map{String(Character.toChars(it))}
        return SelectionWordBoundary(extra).findRange(column,cells.size){cells[it]}
    }

    @Test fun defaultKeepsPunctuationTogetherButSpaceAlwaysSeparates() {
        assertArrayEquals(intArrayOf(0,10),range("foo/bar:baz qux",5))
        assertArrayEquals(intArrayOf(12,14),range("foo/bar:baz qux",13,"/:"))
        assertArrayEquals(intArrayOf(11,11),range("foo/bar:baz qux",11,"/:"))
        val blanks=arrayOf("a","","b"," ","c")
        val rule=SelectionWordBoundary("")
        assertArrayEquals(intArrayOf(1,1),rule.findRange(1,blanks.size){blanks[it]})
        assertArrayEquals(intArrayOf(2,2),rule.findRange(2,blanks.size){blanks[it]})
    }

    @Test fun addedCharactersSeparateWordsAndTouchedDelimitersStaySingle() {
        assertArrayEquals(intArrayOf(4,6),range("foo/bar:baz qux",5,"/:"))
        assertArrayEquals(intArrayOf(3,3),range("foo/bar:baz qux",3,"/:"))
        assertArrayEquals(intArrayOf(7,7),range("foo/bar:baz qux",7,"/:"))
        assertArrayEquals(intArrayOf(0,1),range("ab.cd",0,"."))
        assertArrayEquals(intArrayOf(0,1),range("ab.cd",0,"..  ."))
    }

    @Test fun configuredCharactersAreLiteralAndUnicodeCodePoints() {
        assertArrayEquals(intArrayOf(2,2),range("anb\\cd",2,"\\n"))
        assertArrayEquals(intArrayOf(4,5),range("anb\\cd",4,"\\n"))
        assertArrayEquals(intArrayOf(0,1),range("ab😀cd",1,"😀"))
        assertArrayEquals(intArrayOf(3,4),range("ab😀cd",3,"😀"))
        assertArrayEquals(intArrayOf(2,2),range("ab中cd",2,"中"))
        assertArrayEquals(intArrayOf(0,7),range("ab\u00a0cd\u3000ef",3))
        assertArrayEquals(intArrayOf(3,4),range("ab\u00a0cd\u3000ef",3,"\u00a0\u3000"))
    }

    @Test fun glyphEndpointsKeepWideAndCombiningCharactersWhole() {
        val line="a中e\u0301😀b"
        for(column in listOf(1,2))assertArrayEquals(intArrayOf(1,2),SelectionWordBoundary.glyphRange(line,column))
        assertArrayEquals(intArrayOf(3,3),SelectionWordBoundary.glyphRange(line,3))
        for(column in listOf(4,5))assertArrayEquals(intArrayOf(4,5),SelectionWordBoundary.glyphRange(line,column))
        val cells=arrayOf("a","中","中","e\u0301","😀","😀","b")
        assertArrayEquals(intArrayOf(3,3),SelectionWordBoundary("\u0301").findRange(3,cells.size){cells[it]})
        assertArrayEquals(intArrayOf(0,6),SelectionWordBoundary("").findRange(4,cells.size){cells[it]})
    }
}
