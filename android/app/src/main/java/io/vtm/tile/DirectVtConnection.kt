package io.vtm.tile

import java.io.InputStream
import java.io.OutputStream
import android.os.Handler
import android.os.Looper
import java.io.Closeable
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors

internal object DirectVtNative {
    init { System.loadLibrary("vtm_directvt") }
    external fun create(columns:Int,rows:Int):Long
    external fun close(id:Long)
    external fun feed(id:Long,data:ByteArray):Boolean
    external fun drain(id:Long):ByteArray
    external fun clipboard(id:Long):ByteArray
    external fun clipboardReply(id:Long,text:ByteArray)
    external fun snapshot(id:Long):ByteArray
    external fun key(id:Long,vk:Int,text:ByteArray,mods:Int,state:Int,payload:Int)
    external fun resize(id:Long,columns:Int,rows:Int)
    external fun focus(id:Long,active:Boolean)
    external fun mouse(id:Long,button:Int,x:Int,y:Int,pressed:Boolean,mods:Int)
    external fun cancelMouse(id:Long,mods:Int)
}

/** Owns the binary streams of one authenticated SSH exec channel. */
internal class DirectVtConnection(private val changed:()->Unit,private val failed:(String)->Unit,private val copy:(String)->Unit,private val readClipboard:()->String):Closeable {
    private val main=Handler(Looper.getMainLooper())
    private val writer=Executors.newSingleThreadExecutor()
    private var id=DirectVtNative.create(80,24)
    @Volatile private var closed=false
    private var input: InputStream? = null
    private var output: OutputStream? = null
    @Volatile var screen:DirectVtScreen?=null;private set
    @Synchronized fun start(source: InputStream, sink: OutputStream) {
        if (closed) { source.close(); sink.close(); return }
        check(input == null)
        input = source
        output = sink
        Thread({
        try {
            flush()
            val buffer=ByteArray(65536)
            while(!closed){val n=source.read(buffer);if(n<0)break
                val frame=synchronized(this){if(closed)return@Thread;if(DirectVtNative.feed(id,buffer.copyOf(n)))DirectVtNative.snapshot(id) else null}
                if(frame!=null)publish(DirectVtScreen.decode(frame))
                while(true){
                    val clipboard=synchronized(this){if(closed)return@Thread;DirectVtNative.clipboard(id)}
                    if(clipboard.isEmpty())break
                    main.post{if(!closed){if(clipboard[0].toInt()==1)copy(String(clipboard,1,clipboard.size-1,Charsets.UTF_8)) else clipboardReply(readClipboard())}}
                }
                flush()
            }
        } catch(e:Exception){if(!closed)main.post{if(!closed)failed("DirectVT：${e.message}")}}
    },"vtm-directvt-reader").apply{isDaemon=true;start()} }
    private val pendingFrame=java.util.concurrent.atomic.AtomicReference<DirectVtScreen?>()
    private val framePosted=java.util.concurrent.atomic.AtomicBoolean()
    private fun publish(snapshot:DirectVtScreen){pendingFrame.set(snapshot);scheduleFrame()}
    private fun scheduleFrame(){if(!framePosted.compareAndSet(false,true))return;main.post{
        val snapshot=pendingFrame.getAndSet(null)
        if(!closed && snapshot!=null){val current=screen
            if(current!=null && current.columns==snapshot.columns && current.rows==snapshot.rows)current.update(snapshot) else screen=snapshot
            changed()
        }
        framePosted.set(false);if(pendingFrame.get()!=null && !closed)scheduleFrame()
    }}
    @Synchronized private fun flush(){if(closed)return;writer.execute{try{
        val sink=output?:return@execute
        val bytes=synchronized(this){if(closed)return@execute;DirectVtNative.drain(id)}
        if(bytes.isNotEmpty()) { sink.write(bytes); sink.flush() }
    }catch(e:Exception){if(!closed)main.post{if(!closed)failed("DirectVT 发送失败：${e.message}")}}}}
    @Synchronized fun key(vk:Int,text:String,mods:Int,state:Int=1,payload:Int=0){if(closed)return;DirectVtNative.key(id,vk,text.toByteArray(),mods,state,payload);flush()}
    fun text(text:String,mods:Int){
        if(mods==0){key(0,text,0,1,2);return}
        text.codePoints().forEach{cp->
        val vk=DirectKeys.virtual(cp)
        val value=DirectKeys.control(cp,mods)
        key(vk,value,mods);key(vk,value,mods,0);key(0,"",0,0)
    }}
    @Synchronized private fun clipboardReply(text:String){if(closed)return;DirectVtNative.clipboardReply(id,text.toByteArray());flush()}
    fun paste(text:String){key(0,text,0,1,1)}
    @Synchronized fun resize(columns:Int,rows:Int){if(closed)return;DirectVtNative.resize(id,columns,rows);flush()}
    @Synchronized fun focus(active:Boolean){if(closed)return;DirectVtNative.focus(id,active);flush()}
    @Synchronized fun mouse(button:Int,x:Int,y:Int,pressed:Boolean,mods:Int){if(closed)return;DirectVtNative.mouse(id,button,x,y,pressed,mods);flush()}
    @Synchronized fun cancelMouse(mods: Int) {
        if (closed) return
        DirectVtNative.cancelMouse(id, mods)
        flush()
    }
    @Synchronized override fun close(){if(closed)return;closed=true;pendingFrame.set(null);runCatching{input?.close()};runCatching{output?.close()};writer.shutdownNow();DirectVtNative.close(id);id=0}
}

internal class DirectVtScreen(columns:Int,rows:Int,var text:Array<String>,var fg:IntArray,var bg:IntArray,var effects:IntArray,var w:IntArray,var h:IntArray,var x:IntArray,var y:IntArray):com.termux.terminal.DirectScreen(columns,rows) {
    override fun text(i:Int)=text[i]
    override fun foreground(i:Int)=fg[i]
    override fun background(i:Int)=bg[i]
    override fun effects(i:Int)=effects[i]
    override fun width(i:Int)=w[i]
    override fun height(i:Int)=h[i]
    override fun offsetX(i:Int)=x[i]
    override fun offsetY(i:Int)=y[i]
    fun update(s:DirectVtScreen){text=s.text;fg=s.fg;bg=s.bg;effects=s.effects;w=s.w;h=s.h;x=s.x;y=s.y}
    companion object {
        fun decode(bytes:ByteArray):DirectVtScreen {
            val b=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val cols=b.int;val rows=b.int;require(cols in 1..4096 && rows in 1..4096 && cols.toLong()*rows<=1048576)
            val count=cols*rows;val text=Array(count){""};val values=Array(7){IntArray(count)}
            repeat(count){i->repeat(7){values[it][i]=b.int};val n=b.int;require(n in 0..65536 && n<=b.remaining());val data=ByteArray(n);b.get(data);text[i]=String(data,Charsets.UTF_8)}
            require(!b.hasRemaining());return DirectVtScreen(cols,rows,text,values[0],values[1],values[2],values[3],values[4],values[5],values[6])
        }
    }
}
