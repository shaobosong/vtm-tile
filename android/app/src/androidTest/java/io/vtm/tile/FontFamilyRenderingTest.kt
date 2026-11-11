package io.vtm.tile

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import com.termux.terminal.TerminalEmulator
import com.termux.terminal.TerminalOutput
import com.termux.terminal.TextStyle
import com.termux.view.TerminalRenderer
import java.io.File
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test

/** Synthetic file and bitmap tests: no session, SSH connection, or native process. */
class FontFamilyRenderingTest {
    @Test fun importResolvePersistAndRenderRealStyles() {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val base=instrumentation.targetContext
        val prefix="font-family-${UUID.randomUUID()}"
        val directory=File(base.cacheDir,prefix).apply{mkdirs()}
        val context=object:ContextWrapper(base) {
            override fun getFilesDir()=directory
            override fun getSharedPreferences(name:String,mode:Int)=base.getSharedPreferences("$prefix-$name",mode)
        }
        try {
            fun fixture(name:String):Uri {
                val file=File(directory,"$name.ttf")
                instrumentation.context.assets.open("$name.ttf").use{input->file.outputStream().use{input.copyTo(it)}}
                return Uri.fromFile(file)
            }
            val store=WorkspaceSettingsStore(context)
            val fonts=WorkspaceFonts(context)
            val regular=fixture("style-regular")
            val first=fonts.importFamily(listOf(regular),emptyList())
            assertTrue(fonts.styles(first.first).italic[2])
            val family=fonts.importFamily(listOf(fixture("style-italic"),fixture("style-bold"),fixture("style-bolditalic")),first.first)
            assertEquals(4,family.first.size)
            val before=File(directory,"terminal-fonts").list()!!.toSet()
            try {
                fonts.importFamily(listOf(regular,fixture("braille-fit")),family.first)
                fail("Mixed families accepted")
            }catch(expected:IllegalArgumentException){}
            assertEquals("Failed imports must remove only their new files",before,File(directory,"terminal-fonts").list()!!.toSet())
            val styles=fonts.styles(family.first)
            assertTrue(styles.bold.none{it});assertTrue(styles.italic.none{it})
            assertTrue(styles.faces[2].isItalic)
            assertTrue(styles.faces[1].isBold)
            store.save(store.load().copy(fontFile=family.first.first(),fontFiles=family.first,fontName=family.second,cellWidth=.9f))
            assertEquals(family.first,WorkspaceSettingsStore(context).load().fontIds)
            assertEquals(.9f,store.load().cellWidth)
            val duplicate=fonts.importFamily(listOf(regular),family.first)
            assertEquals(4,duplicate.first.size)
            fonts.prune(family.first)
            assertTrue(family.first.all{fonts.file(it)!!.exists()})
            assertTrue((duplicate.first-family.first.toSet()).all{fonts.file(it)?.exists()==false})

            val output=object:TerminalOutput(){
                override fun write(data:ByteArray,offset:Int,count:Int){}
                override fun titleChanged(old:String?,new:String?){}
                override fun onCopyTextToClipboard(text:String){}
                override fun onPasteTextFromClipboard(){}
                override fun onBell(){}
                override fun onColorsChanged(){}
            }
            val emulator=TerminalEmulator(output,4,3,8,16,3,TermuxCallbacks())
            fun draw(italic:Boolean,scale:Float,fit:Boolean):Bitmap {
                val grid=DirectVtScreen(4,3,Array(12){if(it==0)"A" else " "},IntArray(12){Color.WHITE},
                    IntArray(12){Color.BLACK},IntArray(12){if(italic)TextStyle.CHARACTER_ATTRIBUTE_ITALIC else 0},
                    IntArray(12){1},IntArray(12){1},IntArray(12){1},IntArray(12){1})
                emulator.setDirectScreen(grid)
                val renderer=TerminalRenderer(40,styles.faces[0],scale).apply{setFontStyles(styles.faces,styles.bold,styles.italic)}
                val width=if(fit)103 else 120
                return Bitmap.createBitmap(width,160,Bitmap.Config.ARGB_8888).also{renderer.render(emulator,Canvas(it),0,-1,-1,-1,-1,width,160,fit)}
            }
            fun inkHeight(bitmap:Bitmap):Int {
                val rows=(0 until bitmap.height).filter{y->(0 until bitmap.width).any{x->Color.red(bitmap.getPixel(x,y))>128}}
                return rows.last()-rows.first()+1
            }
            val normal=draw(false,1f,false);val italic=draw(true,1f,false);val compact=draw(true,.75f,false)
            try {
                assertEquals("Overhang must not shrink the italic",inkHeight(normal),inkHeight(italic))
                assertEquals("Grid compression must preserve font size",inkHeight(italic),inkHeight(compact))
                assertTrue("Italic ink should survive over the next cell background",(0 until italic.height).any{y->Color.red(italic.getPixel(26,y))>128})
                assertFalse("True italic has its own outline",normal.sameAs(italic))
            }finally{normal.recycle();italic.recycle();compact.recycle()}
            for(fit in listOf(false,true))draw(true,1f,fit).recycle()
        }finally{
            directory.deleteRecursively()
            base.deleteSharedPreferences("$prefix-appearance")
            base.deleteSharedPreferences("$prefix-shortcuts")
        }
    }
}
