package io.vtm.tile

import java.io.File
import java.io.RandomAccessFile

internal data class FontAxis(val min:Float,val default:Float,val max:Float)
internal data class FontMetadata(val family:String,val weight:Int,val italic:Boolean,val axes:Map<String,FontAxis>) {
    companion object {
        fun read(file:File):FontMetadata=RandomAccessFile(file,"r").use { input ->
            fun bounds(offset:Long,length:Long,end:Long=input.length()) {
                require(offset>=0 && length>=0 && offset<=end && length<=end-offset){"字体表越界"}
            }
            bounds(0,12)
            val signature=input.readInt()
            require(signature==0x00010000 || signature==0x4f54544f){"请选择 TTF 或 OTF 字体"}
            val count=input.readUnsignedShort();require(count in 1..256)
            bounds(12,count*16L)
            val tables=mutableMapOf<String,Pair<Long,Long>>()
            repeat(count) { i ->
                input.seek(12+i*16L)
                val tag=ByteArray(4).also{input.readFully(it)}.toString(Charsets.US_ASCII)
                input.readInt()
                val offset=input.readInt().toLong() and 0xffffffffL
                val length=input.readInt().toLong() and 0xffffffffL
                bounds(offset,length);require(tables.put(tag,offset to length)==null)
            }
            fun table(tag:String,min:Long):Pair<Long,Long>?=tables[tag]?.also{require(it.second>=min);input.seek(it.first)}
            val name=table("name",6)?:error("字体缺少名称表")
            val format=input.readUnsignedShort();require(format in 0..1)
            val names=input.readUnsignedShort();require(names<=4096)
            val strings=input.readUnsignedShort()
            bounds(6,names*12L,name.second)
            require(strings>=6+names*12)
            var family:String?=null;var best=-1
            repeat(names) { i ->
                input.seek(name.first+6+i*12L)
                val platform=input.readUnsignedShort();input.readUnsignedShort()
                val language=input.readUnsignedShort();val id=input.readUnsignedShort()
                val length=input.readUnsignedShort();val offset=input.readUnsignedShort()
                bounds(strings.toLong()+offset,length.toLong(),name.second)
                if(id in listOf(1,16) && platform in listOf(0,3) && length>0 && length%2==0) {
                    val score=(if(id==16)10 else 0)+(if(language==0x409)2 else 0)
                    if(score>best) {
                        input.seek(name.first+strings+offset)
                        family=ByteArray(length).also{input.readFully(it)}.toString(Charsets.UTF_16BE).trim()
                        best=score
                    }
                }
            }
            var weight=400;var italic=false
            table("head",46)?.let{input.seek(it.first+44);italic=input.readUnsignedShort() and 2!=0}
            table("OS/2",64)?.let{
                input.seek(it.first+4);weight=input.readUnsignedShort().coerceIn(1,1000)
                input.seek(it.first+62);italic=italic || input.readUnsignedShort() and 1!=0
            }
            val axes=mutableMapOf<String,FontAxis>()
            table("fvar",16)?.let { t ->
                require(input.readUnsignedShort()==1);input.readUnsignedShort()
                val offset=input.readUnsignedShort();input.readUnsignedShort()
                val n=input.readUnsignedShort();val size=input.readUnsignedShort()
                require(n<=64 && size>=20 && offset>=16);bounds(offset.toLong(),n*size.toLong(),t.second)
                repeat(n) { i ->
                    input.seek(t.first+offset+i*size.toLong())
                    val tag=ByteArray(4).also{input.readFully(it)}.toString(Charsets.US_ASCII)
                    val axis=FontAxis(input.readInt()/65536f,input.readInt()/65536f,input.readInt()/65536f)
                    require(axis.min<=axis.default && axis.default<=axis.max)
                    require(axes.put(tag,axis)==null)
                }
            }
            FontMetadata(family?.takeIf{it.isNotBlank()}?:error("字体缺少家族名称"),weight,italic,axes)
        }
    }
}
