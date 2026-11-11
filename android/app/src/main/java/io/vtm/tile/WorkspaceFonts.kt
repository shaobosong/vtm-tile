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
            FontMetadata.read(target)
            check(load(id)!=null){"字体无法加载"}
            return id to name
        } catch(e:Exception){delete(id);throw e}
    }
    internal fun importFamily(uris:List<Uri>,previous:List<String>):Pair<List<String>,String> {
        require(uris.size in 1..32){"一次最多导入 32 个字体文件"}
        val added=mutableListOf<String>()
        try {
            uris.forEach{added+=import(it).first}
            val incoming=added.map{it to FontMetadata.read(file(it)!!)}
            val family=incoming.first().second.family
            require(incoming.all{it.second.family.equals(family,true)}){"请选择同一家族的字体"}
            val old=previous.mapNotNull{id->runCatching{id to FontMetadata.read(file(id)!!)}.getOrNull()}
                .filter{it.second.family.equals(family,true)}
            val merged=linkedMapOf<Pair<Int,Boolean>,String>()
            (old+incoming).forEach{(id,m)->merged[m.weight to m.italic]=id}
            require(merged.size<=32){"一个字体家族最多保留 32 个文件"}
            return merged.values.toList() to family
        } catch(e:Exception){added.forEach{delete(it)};throw e}
    }
    internal data class Styles(val faces:Array<Typeface>,val bold:BooleanArray,val italic:BooleanArray)
    private val styleCache=android.util.LruCache<String,Styles>(4)
    internal fun styles(ids:List<String>):Styles {
        val key=ids.joinToString(",")
        styleCache.get(key)?.let{return it}
        val entries=ids.mapNotNull{id->runCatching{Triple(id,FontMetadata.read(file(id)!!),load(id)?:error("字体不可用"))}.getOrNull()}
        val fakeBold=BooleanArray(4);val fakeItalic=BooleanArray(4)
        val faces=Array(4){style->
            val weight=if(style and 1!=0)700 else 400
            val italic=style and 2!=0
            fun supports(m:FontMetadata)=m.italic || m.axes["ital"]?.max?.let{it>=1f}==true || m.axes["slnt"]?.let{it.min<0f || it.max>0f}==true
            val selected=entries.minByOrNull{(_,m,_)->
                val mismatch=if(italic) !supports(m) else m.italic && m.axes["ital"]?.min!=0f
                (if(mismatch)10000 else 0)+kotlin.math.abs((m.axes["wght"]?.let{weight.toFloat().coerceIn(it.min,it.max)}?:m.weight.toFloat())-weight).toInt()
            }
            if(selected==null) {
                fakeBold[style]=style and 1!=0;fakeItalic[style]=italic
                Typeface.MONOSPACE
            } else {
                val (id,m,base)=selected
                val variations=m.axes.mapNotNull{(tag,a)->
                    val v=when(tag){"wght"->weight.toFloat();"ital"->if(italic)1f else 0f;"slnt"->if(italic && "ital" !in m.axes)if(a.min<0)-12f else 12f else 0f;else->return@mapNotNull null}
                    "'$tag' ${v.coerceIn(a.min,a.max)}"
                }.joinToString(", ")
                val face=if(variations.isEmpty())base else runCatching{Typeface.Builder(file(id)!!).setFontVariationSettings(variations).build()}.getOrDefault(base)
                fakeItalic[style]=italic && !supports(m)
                fakeBold[style]=weight==700 && (m.axes["wght"]?.max?:m.weight.toFloat())<600
                face
            }
        }
        return Styles(faces,fakeBold,fakeItalic).also{styleCache.put(key,it)}
    }
    fun delete(id:String?){styleCache.evictAll();file(id)?.delete();id?.let{cache.remove(it)}}
    fun prune(keep:List<String>){directory.listFiles()?.filter{it.name !in keep && file(it.name)!=null}?.forEach{delete(it.name)}}
    fun prune(keep:String?){directory.listFiles()?.filter{it.name!=keep && file(it.name)!=null}?.forEach{delete(it.name)}}
}
