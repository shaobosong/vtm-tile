package io.vtm.tile

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import java.io.File
import java.util.UUID

data class WorkspaceBackground(val mode:String="none",val color:Int=0xFF000000.toInt(),val image:String?=null,val dim:Float=.4f) {
    fun normalized()=copy(mode=mode.takeIf{it in setOf("none","color","image")}?:"none",color=color or 0xFF000000.toInt(),dim=if(dim.isFinite())dim.coerceIn(0f,1f) else .4f)
}

fun parseBackgroundColor(text:String):Int? =
    if(Regex("#[0-9a-fA-F]{6}").matches(text)) (text.drop(1).toLong(16) or 0xFF000000L).toInt() else null

/** Only generated filenames are accepted; preference data cannot address other app files. */
class WorkspaceBackgroundImages(context:Context) {
    private val resolver=context.contentResolver
    private val directory=File(context.filesDir,"workspace-backgrounds")
    fun file(id:String?):File?=id?.takeIf{Regex("[a-f0-9-]{36}\\.png").matches(it)}?.let{File(directory,it)}
    fun load(id:String?):Bitmap?=file(id)?.takeIf{it.isFile}?.let {
        runCatching {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(it)){decoder,info,_->
                decoder.allocator=ImageDecoder.ALLOCATOR_SOFTWARE
                val scale=minOf(1f,4096f/maxOf(info.size.width,info.size.height))
                decoder.setTargetSize((info.size.width*scale).toInt().coerceAtLeast(1),(info.size.height*scale).toInt().coerceAtLeast(1))
            }
        }.getOrNull()
    }
    fun import(uri:Uri):String {
        val bitmap=ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver,uri)){decoder,info,_->
            decoder.allocator=ImageDecoder.ALLOCATOR_SOFTWARE
            val scale=minOf(1f,4096f/maxOf(info.size.width,info.size.height))
            decoder.setTargetSize((info.size.width*scale).toInt().coerceAtLeast(1),(info.size.height*scale).toInt().coerceAtLeast(1))
        }
        directory.mkdirs()
        val id="${UUID.randomUUID()}.png"
        val target=file(id)!!
        try {
            target.outputStream().use{check(bitmap.compress(Bitmap.CompressFormat.PNG,100,it))}
            return id
        } catch(e:Exception){target.delete();throw e}
        finally {bitmap.recycle()}
    }
    fun delete(id:String?){file(id)?.delete()}
    fun prune(keep:String?) {
        directory.listFiles()?.filter{it.name!=keep && file(it.name)!=null}?.forEach{it.delete()}
    }
}
