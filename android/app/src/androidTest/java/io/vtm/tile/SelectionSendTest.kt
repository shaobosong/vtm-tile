package io.vtm.tile

import android.os.SystemClock
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.viewinterop.AndroidView
import com.termux.terminal.TerminalEmulator
import com.termux.terminal.TerminalOutput
import com.termux.view.TerminalView
import com.termux.view.textselection.TextSelectionCursorController
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Attached View and in-memory terminal only. Never starts a connection, session or PTY. */
class SelectionSendTest {
    @get:Rule val compose=createAndroidComposeRule<ComponentActivity>()
    private val writes=mutableListOf<String>()
    private lateinit var view:TerminalView
    private lateinit var emulator:TerminalEmulator
    private fun setup() {
        val output=object:TerminalOutput() {
            override fun write(data:ByteArray,offset:Int,count:Int){writes.add(String(data,offset,count))}
            override fun titleChanged(oldTitle:String?,newTitle:String?){}
            override fun onCopyTextToClipboard(text:String?){}
            override fun onPasteTextFromClipboard(){}
            override fun onBell(){}
            override fun onColorsChanged(){}
        }
        emulator=TerminalEmulator(output,8,4,10,20,10,null)
        append("\u001b[?1002h\u001b[?1006habcd")
        compose.setContent { AndroidView(factory={context->
            TerminalView(context,null).also {
                view=it;it.setTerminalViewClient(TermuxCallbacks());it.setTextSize(20)
                it.mEmulator=emulator;it.setTerminalFit(true)
                it.isFocusable=true;it.isFocusableInTouchMode=true
            }
        },modifier=Modifier.fillMaxSize()) }
        compose.waitForIdle()
    }
    private fun append(text:String){val bytes=text.toByteArray();emulator.append(bytes,bytes.size)}
    private fun select():TextSelectionCursorController {
        val now=SystemClock.uptimeMillis()
        val e=MotionEvent.obtain(now,now,MotionEvent.ACTION_DOWN,view.width*1.5f/8,view.height*.5f/4,0)
        try {view.startTextSelectionMode(e)} finally {e.recycle()}
        val field=TerminalView::class.java.getDeclaredField("mTextSelectionCursorController").apply{isAccessible=true}
        return field.get(view) as TextSelectionCursorController
    }
    @Test fun longPressMenuSendsExactEndpointsAndImmediatelyClosesSelection() {
        setup()
        compose.runOnIdle {
            val controller=select();val mode=controller.actionMode
            assertNotNull(mode)
            assertNotNull(mode.menu.findItem(controller.ACTION_COPY))
            assertNotNull(mode.menu.findItem(controller.ACTION_PASTE))
            assertNull(mode.menu.findItem(controller.ACTION_MORE))
            assertEquals("Apply",mode.menu.findItem(controller.ACTION_SEND).title.toString())
            assertTrue(mode.menu.findItem(controller.ACTION_SEND).isEnabled)
            assertTrue(mode.menu.performIdentifierAction(controller.ACTION_SEND,0))
            assertEquals(listOf("\u001b[<0;1;1M","\u001b[<32;4;1M","\u001b[<0;4;1m"),writes)
            assertFalse(view.isSelectingText)
        }
    }
    @Test fun staleOrInvalidSelectionCannotSendPartialEvents() {
        setup()
        compose.runOnIdle {
            val controller=select()
            fun set(name:String,value:Int){controller.javaClass.getDeclaredField(name).apply{isAccessible=true}.setInt(controller,value)}
            set("mSelY1",-1)
            assertFalse(view.sendSelectionAsDrag());assertTrue(view.isSelectingText)
            set("mSelY1",0);set("mSelX2",0)
            assertFalse(view.sendSelectionAsDrag())
            set("mSelX2",3);append("\u001b[?1002l\u001b[?1000h")
            assertFalse(view.sendSelectionAsDrag())
            append("\u001b[?1002h");emulator.resize(10,4,10,20)
            assertFalse(view.sendSelectionAsDrag());assertTrue(writes.isEmpty())
            view.stopTextSelectionMode(true)
        }
    }
    @Test fun menuRefreshesWhenDragReportingChanges() {
        setup()
        lateinit var controller:TextSelectionCursorController
        compose.runOnIdle {
            controller=select();append("\u001b[?1002l\u001b[?1000h")
            controller.actionMode.invalidate()
        }
        compose.waitForIdle()
        compose.runOnIdle {
            assertFalse(controller.actionMode.menu.findItem(controller.ACTION_SEND).isEnabled)
            assertFalse(view.sendSelectionAsDrag());assertTrue(writes.isEmpty())
            append("\u001b[?1002h");controller.actionMode.invalidate()
        }
        compose.waitForIdle()
        compose.runOnIdle {
            assertTrue(controller.actionMode.menu.findItem(controller.ACTION_SEND).isEnabled)
            view.stopTextSelectionMode(true)
        }
    }
    @Test fun wideCharactersAndCrossLineEndpointsAreIndependentOfFontGeometry() {
        setup()
        compose.runOnIdle {
            append("\u001b[2J\u001b[H中文ab")
            for(fit in listOf(false,true)) for(size in listOf(16,28)) {
                view.setTextSize(size);view.setTerminalFit(fit)
                // Select by a cell's current geometry; the word occupies six cells.
                val now=SystemClock.uptimeMillis()
                val e=MotionEvent.obtain(now,now,MotionEvent.ACTION_DOWN,view.getPointX(0)+1f,view.getPointY(0)+1f,0)
                try{view.startTextSelectionMode(e)}finally{e.recycle()}
                writes.clear();assertTrue(view.sendSelectionAsDrag())
                assertEquals(listOf("\u001b[<0;1;1M","\u001b[<32;6;1M","\u001b[<0;6;1m"),writes)
                val controller=select()
                for((name,value) in listOf("mSelX1" to 7,"mSelY1" to 0,"mSelX2" to 0,"mSelY2" to 3))
                    controller.javaClass.getDeclaredField(name).apply{isAccessible=true}.setInt(controller,value)
                writes.clear();assertTrue(view.sendSelectionAsDrag())
                assertEquals(listOf("\u001b[<0;8;1M","\u001b[<32;1;4M","\u001b[<0;1;4m"),writes)
            }
        }
    }
    @Test fun rightHandleIncludesWholeWideCharacterAfterDragging() {
        setup()
        compose.runOnIdle {
            for (fit in listOf(false,true)) for (size in listOf(16,28)) {
                view.setTextSize(size);view.setTerminalFit(fit)
                append("\u001b[2J\u001b[Ha中e\u0301文😀")
                val now=SystemClock.uptimeMillis()
                val event=MotionEvent.obtain(now,now,MotionEvent.ACTION_DOWN,view.getPointX(0)+1f,view.getPointY(0)+1f,0)
                try {view.startTextSelectionMode(event)} finally {event.recycle()}
                val controllerField=TerminalView::class.java.getDeclaredField("mTextSelectionCursorController").apply{isAccessible=true}
                val controller=controllerField.get(view) as TextSelectionCursorController
                val handleField=controller.javaClass.getDeclaredField("mEndHandle").apply{isAccessible=true}
                val handle=handleField.get(controller) as com.termux.view.textselection.TextSelectionHandleView
                fun check(column:Int,end:Int,text:String,row:Int=0) {
                    val x=(view.getPointX(column)+view.getPointX(column+1))/2
                    val y=(view.getPointY(row)+view.getPointY(row+1))/2 + if(fit) 0 else 40
                    controller.updatePosition(handle,x,y)
                    controller.render()
                    val selectors=IntArray(4);controller.getSelectors(selectors)
                    assertEquals(end,selectors[3]);assertEquals(row,selectors[1])
                    assertEquals(text,controller.selectedText)
                    val point=handle.javaClass.getDeclaredField("mPointX").apply{isAccessible=true}.getInt(handle)
                    val hotspot=handle.javaClass.getDeclaredField("mHotspotX").apply{isAccessible=true}.getFloat(handle)
                    assertEquals(view.getPointX(end+1).toFloat(),point+hotspot,1f)
                }
                check(1,2,"a中");check(2,2,"a中")
                check(4,5,"a中e\u0301文");check(5,5,"a中e\u0301文")
                check(6,7,"a中e\u0301文😀");check(7,7,"a中e\u0301文😀")
                check(3,3,"a中e\u0301");check(0,0,"a")
                append("\r\n中文")
                check(0,1,"a中e\u0301文😀\n中",1)
                check(2,3,"a中e\u0301文😀\n中文",1)
                view.stopTextSelectionMode(true)
            }
        }
    }
    @Test fun enhancedDoublePressDragsAndModeChangeReleasesWithoutDuplicateClick() {
        setup()
        compose.runOnIdle {
            view.setTerminalGestureDrag(true)
            val base=SystemClock.uptimeMillis()
            fun event(action:Int,down:Long,t:Long,col:Float=1.5f){
                val e=MotionEvent.obtain(base+down,base+t,action,view.width*col/8,view.height*.5f/4,0)
                try{view.onTouchEvent(e)}finally{e.recycle()}
            }
            event(MotionEvent.ACTION_DOWN,0,0);event(MotionEvent.ACTION_UP,0,20)
            assertEquals(2,writes.size)
            event(MotionEvent.ACTION_DOWN,100,100);assertEquals(3,writes.size)
            event(MotionEvent.ACTION_MOVE,100,120,5.5f)
            assertEquals("\u001b[<32;6;1M",writes.last())
            view.setTerminalGestureDrag(false)
            assertEquals("\u001b[<0;6;1m",writes.last())
            val count=writes.size
            event(MotionEvent.ACTION_UP,100,140,5.5f);assertEquals(count,writes.size)
            view.onWindowFocusChanged(false)
        }
    }
}
