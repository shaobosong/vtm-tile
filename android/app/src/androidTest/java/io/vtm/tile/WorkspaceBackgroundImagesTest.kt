package io.vtm.tile

import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test

class WorkspaceBackgroundImagesTest {
    @Test fun importIsPrivateBoundedAndCleanupKeepsOnlySavedImage() {
        val base=InstrumentationRegistry.getInstrumentation().targetContext
        val root=File(base.cacheDir,"background-test-${UUID.randomUUID()}").apply{mkdirs()}
        val context=object:ContextWrapper(base){override fun getFilesDir()=root}
        val images=WorkspaceBackgroundImages(context)
        try {
            val source=File(root,"source.png")
            Bitmap.createBitmap(5000,10,Bitmap.Config.ARGB_8888).let{bitmap->
                bitmap.eraseColor(Color.BLUE)
                source.outputStream().use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
                bitmap.recycle()
            }
            val first=images.import(Uri.fromFile(source))
            val second=images.import(Uri.fromFile(source))
            source.delete()
            val loaded=images.load(first)!!
            assertEquals(4096,loaded.width);assertEquals(Color.BLUE,loaded.getPixel(0,0))
            loaded.recycle()
            images.prune(first)
            assertTrue(images.file(first)!!.isFile);assertFalse(images.file(second)!!.exists())
            assertNull(images.file("../source.png"))
            images.file(first)!!.writeText("corrupt")
            assertNull(images.load(first))
            images.prune(null)
            assertFalse(images.file(first)!!.exists())
        } finally {root.deleteRecursively()}
    }
}
