package io.vtm.tile

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

internal const val MAX_FONT_BYTES=200L*1024*1024

internal fun copyFontBytes(input:InputStream,output:OutputStream) {
    val buffer=ByteArray(8192)
    var total=0L
    while(true) {
        val count=input.read(buffer)
        if(count<0)break
        total+=count
        require(total<=MAX_FONT_BYTES){"字体文件不能超过 200 MiB"}
        output.write(buffer,0,count)
    }
    require(total>0){"字体文件为空"}
}

/** References can only address generated files in this dedicated directory. */
class WorkspaceFonts(context:Context) {
    private val resolver=context.contentResolver
    private val directory=File(context.filesDir,"terminal-fonts")
    private val cache=android.util.LruCache<String,Typeface>(4)
    fun file(id:String?):File?=id?.takeIf{Regex("[a-f0-9-]{36}\\.font").matches(it)}?.let{File(directory,it)}
    fun load(id:String?):Typeface? {
        val target=file(id)?.takeIf{it.isFile}?:return null
        cache.get(id!!)?.let{return it}
        return runCatching{Typeface.Builder(target).build()}.getOrNull()?.also{cache.put(id,it)}
    }
    fun import(uri:Uri):Pair<String,String> {
        val name=runCatching{resolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use {
            if(it.moveToFirst())it.getString(0) else null
        }}.getOrNull()?.take(160)?:"自定义字体"
        check(directory.isDirectory || directory.mkdirs()){"无法创建字体目录"}
        val id="${UUID.randomUUID()}.font"
        val target=file(id)!!
        try {
            (resolver.openInputStream(uri)?:error("无法读取字体")).use{input->target.outputStream().use{copyFontBytes(input,it)}}
            // Check the sfnt signature: Android can silently substitute a fallback for some files.
            val signature=target.inputStream().use{input->ByteArray(4).also{check(input.read(it)==4){"无效字体文件"}}}
            require(signature.contentEquals(byteArrayOf(0,1,0,0)) || signature.contentEquals("OTTO".toByteArray())){"请选择 TTF 或 OTF 字体"}
            check(load(id)!=null){"字体无法加载"}
            return id to name
        } catch(e:Exception){delete(id);throw e}
    }
    fun delete(id:String?){file(id)?.delete();id?.let{cache.remove(it)}}
    fun prune(keep:String?){directory.listFiles()?.filter{it.name!=keep && file(it.name)!=null}?.forEach{delete(it.name)}}
}
