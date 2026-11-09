package io.vtm.tile

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream

class FontSettingsTest {
    @Test fun fontSelectionSharesDraftHistoryAndResetCanBeUndone() {
        val original=WorkspaceSettingsValue()
        val history=SettingsDraftHistory(original)
        history.edit{it.copy(fontFile="sample.font",fontName="Sample.ttf")}
        assertEquals("sample.font",history.current.value.fontFile)
        assertNull(original.fontFile)
        history.undo();assertEquals(original,history.current.value)
        history.redo();assertEquals("Sample.ttf",history.current.value.fontName)
        history.edit{it.copy(fontFile=null,fontName=null)}
        assertNull(history.current.value.fontFile)
        history.undo()
        assertEquals("sample.font",history.finish().fontFile)
    }
    @Test fun fontCopyPreservesBytes() {
        val data=byteArrayOf(0,1,0,0,42)
        val output=ByteArrayOutputStream()
        copyFontBytes(ByteArrayInputStream(data),output)
        assertArrayEquals(data,output.toByteArray())
    }
    // Generate bytes on demand and count writes, keeping memory use independent of file size.
    private class GeneratedInput(private var remaining:Long):InputStream() {
        override fun read():Int=if(remaining==0L)-1 else {remaining--;0}
        override fun read(b:ByteArray,off:Int,len:Int):Int {
            if(len==0)return 0
            if(remaining==0L)return -1
            val count=minOf(remaining,len.toLong()).toInt()
            java.util.Arrays.fill(b,off,off+count,0.toByte())
            remaining-=count
            return count
        }
    }
    private class CountingOutput:OutputStream() {
        var count=0L
        override fun write(b:Int){count++}
        override fun write(b:ByteArray,off:Int,len:Int){count+=len}
    }
    @Test fun acceptsFontsAboveOldLimitAndAt200MiBLimit() {
        for(size in listOf(20L*1024*1024+1,200L*1024*1024)) {
            val output=CountingOutput()
            copyFontBytes(GeneratedInput(size),output)
            assertEquals(size,output.count)
        }
    }
    @Test fun rejectsEmptyAndOver200MiBWithoutWritingPastLimit() {
        for(size in listOf(0L,200L*1024*1024+1)) {
            val output=CountingOutput()
            try {copyFontBytes(GeneratedInput(size),output);fail("Should reject invalid length")}
            catch(expected:IllegalArgumentException) {
                assertEquals(if(size==0L)"字体文件为空" else "字体文件不能超过 200 MiB",expected.message)
            }
            assertTrue(output.count<=200L*1024*1024)
        }
    }
}
