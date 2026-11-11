package io.vtm.tile

import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import androidx.test.platform.app.InstrumentationRegistry
import com.termux.terminal.TerminalEmulator
import com.termux.terminal.TerminalOutput
import com.termux.terminal.TerminalSession
import com.termux.view.TerminalView
import org.junit.Test
import org.junit.Assert.*

/** InputConnection replay only; no session attach, layout, PTY or executable. */
class DirectVtInputTest {
    @Test fun imeEnterIsAKeyAndLettersRetainModifiersAndUnicode() {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            var ctrl=false
            val client=object:TermuxCallbacks(){override fun readControlKey()=ctrl}
            val view=TerminalView(instrumentation.targetContext,null)
            view.setTerminalViewClient(client)

            val output=object:TerminalOutput(){
                override fun write(data:ByteArray,offset:Int,count:Int){fail("ANSI output in DirectVT input")}
                override fun titleChanged(old:String?,new:String?){}
                override fun onCopyTextToClipboard(text:String){}
                override fun onPasteTextFromClipboard(){}
                override fun onBell(){}
                override fun onColorsChanged(){}
            }
            view.mEmulator=TerminalEmulator(output,40,8,8,16,100,client)
            val keys=mutableListOf<Int>();val points=mutableListOf<Pair<Int,Boolean>>();val pasted=mutableListOf<String>()
            view.directInput=object:TerminalView.DirectInput {
                override fun text(codePoint:Int,control:Boolean,alt:Boolean,shift:Boolean){points.add(codePoint to control)}
                override fun key(code:Int,mods:Int){keys.add(code)}
                override fun mouse(button:Int,x:Int,y:Int,pressed:Boolean){}
                override fun cancelMouse(){}
                override fun resize(columns:Int,rows:Int){}
                override fun paste(text:String){pasted.add(text)}
            }
            val input=view.onCreateInputConnection(EditorInfo())
            input.commitText("\n",1)
            assertEquals(listOf(KeyEvent.KEYCODE_ENTER),keys)
            assertTrue(points.isEmpty())
            ctrl=true;input.commitText("j",1)
            assertEquals(106 to true,points.last())
            ctrl=false;points.clear();input.commitText("jkq?",1)
            assertEquals(listOf(106 to false,107 to false,113 to false,63 to false),points)
            assertTrue(pasted.isEmpty())
            points.clear();input.commitText("中文",1)
            assertEquals(listOf('中'.code to false,'文'.code to false),points)
            points.clear();input.setComposingText("预",1);assertTrue(points.isEmpty())
            input.finishComposingText();assertEquals(listOf('预'.code to false),points)
            view.autofill(android.view.autofill.AutofillValue.forText("粘贴\n第二行"))
            assertEquals(listOf("粘贴\n第二行"),pasted)
            assertNull(view.mTermSession)
        }
    }
}
