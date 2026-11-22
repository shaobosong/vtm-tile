package com.termux.view

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test

/** Framework scale detection only; no terminal, connection or process. */
class ScaleLifecycleTest {
    @Test fun liftingOrCancellingEndsOnceAndTheNextPinchStartsFresh() {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            for(cancel in listOf(false,true)) {
                val context=instrumentation.targetContext
                val events=mutableListOf<String>()
                val recognizer=GestureAndScaleRecognizer(context,object:GestureAndScaleRecognizer.Listener {
                    override fun onScaleBegin():Boolean { events.add("begin");return true }
                    override fun onScale(x:Float,y:Float,scale:Float):Boolean { events.add("scale");return true }
                    override fun onScaleEnd() { events.add("end") }
                    override fun onSingleTapUp(e:MotionEvent)=true
                    override fun onDoubleTap(e:MotionEvent)=true
                    override fun onScroll(e:MotionEvent,dx:Float,dy:Float)=true
                    override fun onFling(e:MotionEvent,x:Float,y:Float)=true
                    override fun onDown(x:Float,y:Float)=true
                    override fun onUp(e:MotionEvent)=true
                    override fun onLongPress(e:MotionEvent) {}
                })
                var time=SystemClock.uptimeMillis()
                var downTime=time
                fun touch(action:Int,span:Float) {
                    time+=20
                    if(action==MotionEvent.ACTION_DOWN)downTime=time
                    val count=if(action==MotionEvent.ACTION_DOWN || action==MotionEvent.ACTION_UP)1 else 2
                    val properties=Array(count){i->MotionEvent.PointerProperties().apply { id=i;toolType=MotionEvent.TOOL_TYPE_FINGER }}
                    val coordinates=Array(count){i->MotionEvent.PointerCoords().apply {
                        x=span*(i+1);y=100f;pressure=1f;size=1f
                    }}
                    val event=MotionEvent.obtain(downTime,time,action,count,properties,coordinates,0,0,1f,1f,0,0,InputDevice.SOURCE_TOUCHSCREEN,0)
                    try { recognizer.onTouchEvent(event) } finally { event.recycle() }
                }
                val span=240*context.resources.displayMetrics.density
                repeat(2) { gesture ->
                    touch(MotionEvent.ACTION_DOWN,span)
                    touch(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),span)
                    touch(MotionEvent.ACTION_MOVE,span*1.2f)
                    touch(MotionEvent.ACTION_MOVE,span*1.4f)
                    assertEquals(gesture+1,events.count { it=="begin" })
                    assertTrue(events.contains("scale"))
                    if(cancel)touch(MotionEvent.ACTION_CANCEL,span*1.4f)
                    else {
                        touch(MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),span*1.4f)
                        touch(MotionEvent.ACTION_UP,span*1.4f)
                    }
                    touch(MotionEvent.ACTION_CANCEL,span*1.4f)
                    assertEquals(gesture+1,events.count { it=="end" })
                    assertEquals("end",events.last())
                }
            }
        }
    }
}
