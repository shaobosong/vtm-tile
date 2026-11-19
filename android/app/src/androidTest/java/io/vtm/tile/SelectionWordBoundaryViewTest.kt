package io.vtm.tile

import android.graphics.Color
import android.os.SystemClock
import android.view.MotionEvent
import androidx.test.platform.app.InstrumentationRegistry
import com.termux.terminal.TerminalEmulator
import com.termux.terminal.TerminalOutput
import com.termux.view.TerminalView
import com.termux.view.textselection.TextSelectionCursorController
import org.junit.Assert.*
import org.junit.Test

/** In-memory screen and selection coordinates only: no connection, PTY or native process. */
class SelectionWordBoundaryViewTest {
    private class Replay(direct:Boolean) {
        private val columns=24
        private val rows=4
        val view=TerminalView(InstrumentationRegistry.getInstrumentation().targetContext,null)
        val controller:TextSelectionCursorController
        init {
            val client=TermuxCallbacks()
            val output=object:TerminalOutput() {
                override fun write(data:ByteArray,offset:Int,count:Int)=fail("Unexpected terminal output")
                override fun titleChanged(old:String?,new:String?)=Unit
                override fun onCopyTextToClipboard(text:String)=Unit
                override fun onPasteTextFromClipboard()=Unit
                override fun onBell()=Unit
                override fun onColorsChanged()=Unit
            }
            val emulator=TerminalEmulator(output,columns,rows,10,20,8,client)
            if(direct) {
                val text=Array(columns*rows){""}
                "foo/bar:baz qux".forEachIndexed{i,ch->text[i]=ch.toString()}
                val second=arrayOf("a","中","中","e\u0301","😀","😀","b"," ","x")
                second.forEachIndexed{i,value->text[columns+i]=value}
                val widths=IntArray(text.size){if(it-columns in listOf(1,2,4,5))2 else 1}
                val offsets=IntArray(text.size){if(it-columns in listOf(2,5))2 else 1}
                emulator.setDirectScreen(DirectVtScreen(columns,rows,text,IntArray(text.size){Color.WHITE},
                    IntArray(text.size){Color.BLACK},IntArray(text.size),widths,IntArray(text.size){1},offsets,IntArray(text.size){1}))
            } else {
                val bytes="foo/bar:baz qux\r\na中e\u0301😀b x".toByteArray()
                emulator.append(bytes,bytes.size)
            }
            view.setTerminalViewClient(client);view.setTextSize(20)
            view.mEmulator=emulator
            view.layout(0,0,563,227)
            controller=TextSelectionCursorController(view)
        }
        fun select(column:Int,row:Int=0):IntArray {
            val now=SystemClock.uptimeMillis()
            val x=(view.getPointX(column)+view.getPointX(column+1))/2f
            val y=(view.getPointY(row)+view.getPointY(row+1))/2f
            val event=MotionEvent.obtain(now,now,MotionEvent.ACTION_DOWN,x,y,0)
            try{controller.setInitialTextSelectionPosition(event)}finally{event.recycle()}
            return IntArray(4).also{controller.getSelectors(it)}
        }
    }

    @Test fun defaultCustomAndDelimiterHitsUseCorrectEndpointsInBothScreenAdapters() = onMain {
        for(direct in listOf(false,true)) {
            val replay=Replay(direct)
            for(fit in listOf(false,true)) for(size in listOf(16,28)) {
                replay.view.setTerminalFit(fit);replay.view.setTextSize(size)
                replay.view.setCellWidthScale(if(size==16).8f else 1.3f)
                replay.view.setLineHeight(if(size==16)1.2f else 1.8f)
                replay.view.setSelectionExtraDelimiters("")
                assertArrayEquals(intArrayOf(0,0,0,10),replay.select(5))
                replay.view.setSelectionExtraDelimiters("/:")
                assertArrayEquals(intArrayOf(0,0,4,6),replay.select(5))
                assertEquals("bar",replay.controller.selectedText)
                assertArrayEquals(intArrayOf(0,0,3,3),replay.select(3))
                assertEquals("/",replay.controller.selectedText)
                assertArrayEquals(intArrayOf(0,0,11,11),replay.select(11))
                assertArrayEquals(intArrayOf(0,0,12,14),replay.select(13))
                replay.view.setTerminalGestureDrag(true)
                assertArrayEquals(intArrayOf(0,0,0,10),replay.select(5))
                replay.view.setTerminalGestureDrag(false)
                assertArrayEquals(intArrayOf(0,0,4,6),replay.select(5))
            }
        }
    }

    @Test fun delimiterHitsKeepChineseEmojiAndCombiningClustersWhole() = onMain {
        for(direct in listOf(false,true)) {
            val replay=Replay(direct)
            replay.view.setTerminalFit(true)
            replay.view.setSelectionExtraDelimiters("中😀\u0301")
            for(column in listOf(1,2)) {
                assertArrayEquals(intArrayOf(1,1,1,2),replay.select(column,1))
                assertEquals("中",replay.controller.selectedText)
            }
            assertArrayEquals(intArrayOf(1,1,3,3),replay.select(3,1))
            assertEquals("e\u0301",replay.controller.selectedText)
            for(column in listOf(4,5)) {
                assertArrayEquals(intArrayOf(1,1,4,5),replay.select(column,1))
                assertEquals("😀",replay.controller.selectedText)
            }
            replay.view.setSelectionExtraDelimiters("")
            assertArrayEquals(intArrayOf(1,1,0,6),replay.select(5,1))
        }
    }

    private fun onMain(block:()->Unit)=InstrumentationRegistry.getInstrumentation().runOnMainSync(block)
}
