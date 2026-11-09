package io.vtm.tile

import com.termux.terminal.TerminalEmulator
import com.termux.terminal.TerminalOutput
import org.junit.Assert.*
import org.junit.Test

/** Protocol replay; no TerminalSession, native PTY, VTM process, or network. */
class TerminalReplayTest {
    @Test fun utf8AlternateScreenAndBracketedPaste() {
        val writes=StringBuilder()
        val output=object:TerminalOutput() {
            override fun write(data:ByteArray,offset:Int,count:Int){writes.append(String(data,offset,count,Charsets.UTF_8))}
            override fun titleChanged(old:String?,new:String?) {}
            override fun onCopyTextToClipboard(text:String) {}
            override fun onPasteTextFromClipboard() {}
            override fun onBell() {}
            override fun onColorsChanged() {}
        }
        val emulator=TerminalEmulator(output,40,8,8,16,100,TermuxCallbacks())
        fun feed(s:String){val b=s.toByteArray();b.forEach {emulator.append(byteArrayOf(it),1)}}
        feed("中文 e\u0301 ─│\u001b[1;3;4;38;2;10;20;30mABC\u001b[0m")
        assertTrue(emulator.screen.transcriptText.contains("中文"))
        assertTrue(emulator.screen.transcriptText.contains("ABC"))
        feed("\u001b[?1049h\u001b[2J\u001b[HTEMP")
        assertTrue(emulator.screen.transcriptText.contains("TEMP"))
        feed("\u001b[?1049l")
        assertTrue(emulator.screen.transcriptText.contains("中文"))
        feed("\u001b[?2004h")
        emulator.paste("hello 中文")
        assertEquals("\u001b[200~hello 中文\u001b[201~",writes.toString())
    }
}