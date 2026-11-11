package io.vtm.tile

import java.io.File
import java.nio.ByteBuffer
import org.junit.Assert.*
import org.junit.Test

class FontMetadataTest {
    private fun fixture(italic:Boolean=false,axes:Boolean=false):ByteArray {
        val name="Test Mono".toByteArray(Charsets.UTF_16BE)
        val names=ByteBuffer.allocate(18+name.size).apply {
            putShort(0);putShort(1);putShort(18)
            putShort(3);putShort(1);putShort(0x409);putShort(16)
            putShort(name.size.toShort());putShort(0);put(name)
        }.array()
        val os=ByteBuffer.allocate(64).apply{putShort(4,700);putShort(62,if(italic)1 else 0)}.array()
        val tables=linkedMapOf("name" to names,"OS/2" to os)
        if(axes)tables["fvar"]=ByteBuffer.allocate(36).apply {
            putShort(1);putShort(0);putShort(16);putShort(2)
            putShort(1);putShort(20);putShort(0);putShort(0)
            put("wght".toByteArray());putInt(100*65536);putInt(400*65536);putInt(900*65536)
            putShort(0);putShort(256)
        }.array()
        return ByteBuffer.allocate(12+16*tables.size+tables.values.sumOf{it.size}).apply {
            putInt(0x10000);putShort(tables.size.toShort());put(ByteArray(6))
            var offset=12+16*tables.size
            for((tag,data) in tables){put(tag.toByteArray());putInt(0);putInt(offset);putInt(data.size);offset+=data.size}
            tables.values.forEach{put(it)}
        }.array()
    }
    private fun read(bytes:ByteArray):FontMetadata {
        val file=File.createTempFile("font-metadata-",".ttf")
        return try{file.writeBytes(bytes);FontMetadata.read(file)}finally{file.delete()}
    }
    @Test fun readsFamilyStyleAndVariableAxis() {
        val font=read(fixture(true,true))
        assertEquals("Test Mono",font.family);assertEquals(700,font.weight);assertTrue(font.italic)
        assertEquals(FontAxis(100f,400f,900f),font.axes["wght"])
        assertFalse(read(fixture()).italic)
    }
    @Test fun rejectsTruncationAndOutOfBoundsTables() {
        val bytes=fixture()
        for(length in listOf(0,11,30,bytes.size-1)) {
            try{read(bytes.copyOf(length));fail("Truncated font accepted")}catch(expected:IllegalArgumentException){}
        }
        ByteBuffer.wrap(bytes).putInt(20,Int.MAX_VALUE)
        try{read(bytes);fail("Out of bounds table accepted")}catch(expected:IllegalArgumentException){}
    }
    @Test fun familyAndWidthShareUndoAndCanceledTransactions() {
        val original=WorkspaceSettingsValue(fontFile="legacy.font")
        assertEquals(listOf("legacy.font"),original.fontIds)
        val history=SettingsDraftHistory(original)
        history.edit{it.copy(fontFiles=listOf("regular.font","italic.font"),cellWidth=.9f)}
        history.undo();assertEquals(original,history.finish())
        history.redo();assertEquals(2,history.finish().fontIds.size)
        val token=history.begin();history.preview(token){it.copy(cellWidth=1.25f)};history.cancel(token)
        assertEquals(.9f,history.finish().cellWidth)
    }
}
