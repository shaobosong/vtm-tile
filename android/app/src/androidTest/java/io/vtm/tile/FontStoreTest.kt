package io.vtm.tile

import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.UUID

/** File and renderer tests only; never attaches a session or launches a native process. */
class FontStoreTest {
    @Test fun importsPersistsPrunesAndFallsBackWithoutASession() {
        val base=InstrumentationRegistry.getInstrumentation().targetContext
        val prefix="codex-font-${UUID.randomUUID()}"
        val directory=File(base.cacheDir,prefix).apply{mkdirs()}
        val context=object:ContextWrapper(base) {
            override fun getFilesDir()=directory
            override fun getSharedPreferences(name:String,mode:Int)=base.getSharedPreferences("$prefix-$name",mode)
        }
        try {
            val fonts=WorkspaceFonts(context)
            val store=WorkspaceSettingsStore(context)
            assertNull(store.load().fontFile)
            assertNull(fonts.file("../outside.font"))
            val source=File("/system/fonts").listFiles()!!.first{it.extension=="ttf"}
            val (id,name)=fonts.import(Uri.fromFile(source))
            assertNotNull(fonts.load(id))
            store.save(store.load().copy(fontFile=id,fontName=name))
            assertEquals(id,WorkspaceSettingsStore(context).load().fontFile)
            val (unused,_)=fonts.import(Uri.fromFile(source))
            fonts.prune(id)
            assertTrue(fonts.file(id)!!.isFile)
            assertFalse(fonts.file(unused)!!.exists())
            val invalid=File(directory,"invalid.ttf").apply{writeText("invalid font")}
            try {fonts.import(Uri.fromFile(invalid));fail("Invalid font accepted")}
            catch(expected:IllegalArgumentException){}
            assertEquals(id,store.load().fontFile)
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                val view=TerminalView(context)
                view.setFontFile(id)
                view.setFontSize(18f,false)
                view.terminal.setTerminalFit(true)
                view.setFontFile(null)
                val typefaceField=view.terminal.mRenderer.javaClass.getDeclaredField("mTypeface").apply{isAccessible=true}
                assertEquals(android.graphics.Typeface.MONOSPACE,typefaceField.get(view.terminal.mRenderer))
                view.setFontFile("missing.font")
                assertEquals(android.graphics.Typeface.MONOSPACE,typefaceField.get(view.terminal.mRenderer))
            }
            fonts.delete(id)
            assertNull(fonts.load(id))
        } finally {
            directory.deleteRecursively()
            base.deleteSharedPreferences("$prefix-appearance")
            base.deleteSharedPreferences("$prefix-shortcuts")
        }
    }
}
