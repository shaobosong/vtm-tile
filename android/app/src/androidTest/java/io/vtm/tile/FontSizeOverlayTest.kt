package io.vtm.tile

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.toArgb
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.termux.terminal.TerminalEmulator
import com.termux.terminal.TerminalOutput
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import kotlin.math.roundToInt

/** Attached native views and synthetic gestures only; no SSH, JNI or workspace process. */
class FontSizeOverlayTest {
    private val instrumentation=InstrumentationRegistry.getInstrumentation()
    private lateinit var scenario:ActivityScenario<ComponentActivity>
    private lateinit var view:TerminalView
    private lateinit var host:FrameLayout
    private lateinit var hud:FontSizeOverlay
    private var oldFont=12f
    private var ready=true
    private var downTime=0L
    private var eventTime=0L

    @Before fun setup() {
        val store=WorkspaceSettingsStore(instrumentation.targetContext)
        oldFont=store.load().font
        scenario=ActivityScenario.launch(ComponentActivity::class.java)
        scenario.onActivity { activity ->
            host=FrameLayout(activity)
            view=TerminalView(activity,WorkspaceKeyboardState()){ready}
            view.setFontSize(12f,false)
            val client=TermuxCallbacks()
            val output=object:TerminalOutput() {
                override fun write(data:ByteArray,offset:Int,count:Int)=fail("Unexpected ANSI output")
                override fun titleChanged(old:String?,new:String?)=Unit
                override fun onCopyTextToClipboard(text:String)=Unit
                override fun onPasteTextFromClipboard()=Unit
                override fun onBell()=Unit
                override fun onColorsChanged()=Unit
            }
            view.terminal.mEmulator=TerminalEmulator(output,40,20,8,16,100,client)
            host.addView(view,FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.MATCH_PARENT))
            activity.setContentView(host)
            hud=view.findViewWithTag("font-size-overlay")
        }
        instrumentation.waitForIdleSync()
    }

    @After fun cleanup() {
        if(::scenario.isInitialized)scenario.close()
        WorkspaceSettingsStore(instrumentation.targetContext).preferences.edit().putFloat("font",oldFont).commit()
    }

    private fun onMain(block:()->Unit)=instrumentation.runOnMainSync(block)
    private fun number()=hud.getChildAt(1) as TextView
    private fun waitUntil(check:()->Boolean) {
        val deadline=SystemClock.uptimeMillis()+3000
        while(true) {
            var done=false
            onMain { done=check() }
            if(done)return
            if(SystemClock.uptimeMillis()>=deadline)fail("Timed out waiting for HUD state")
            SystemClock.sleep(16)
        }
    }

    private fun touch(action:Int,span:Float) {
        val count=if(action==MotionEvent.ACTION_DOWN || action==MotionEvent.ACTION_UP)1 else 2
        val now=SystemClock.uptimeMillis()
        eventTime=maxOf(now,eventTime+20)
        if(action==MotionEvent.ACTION_DOWN)downTime=eventTime
        val properties=Array(count){index->MotionEvent.PointerProperties().apply{id=index;toolType=MotionEvent.TOOL_TYPE_FINGER}}
        val coordinates=Array(count){index->MotionEvent.PointerCoords().apply {
            x=view.width/2f+(if(index==0)-1 else 1)*span/2
            y=view.height/2f
            pressure=1f;size=1f
        }}
        val event=MotionEvent.obtain(downTime,eventTime,action,count,properties,coordinates,0,0,1f,1f,0,0,InputDevice.SOURCE_TOUCHSCREEN,0)
        try { view.dispatchTouchEvent(event) } finally { event.recycle() }
    }

    private fun pinch(mode:TerminalInputMode,zoomIn:Boolean=true) {
        view.setInputMode(mode,false)
        val span=view.width*.35f
        touch(MotionEvent.ACTION_DOWN,span)
        touch(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),span)
        val factors=if(zoomIn)listOf(1.3f,1.6f,1.9f)else listOf(.7f,.45f,.25f)
        for(factor in factors)touch(MotionEvent.ACTION_MOVE,span*factor)
    }

    @Test fun bothGestureRoutesShowAppliedSizeAndStationaryFingersDoNotKeepItVisible() {
        for(mode in TerminalInputMode.entries) {
            onMain {
                view.setFontSize(12f,false)
                pinch(mode)
                assertEquals(View.VISIBLE,hud.visibility)
                assertTrue(number().text.toString().toFloat()>12f)
                val applied=WorkspaceSettingsStore(view.context).load().font
                assertEquals(applied.toInt().toString(),number().text.toString())
                assertEquals(applied.toInt().toFloat(),applied,0f)
            }
            // Replay MOVE events while the same two fingers stay down at an unchanged span.
            repeat(8) {
                SystemClock.sleep(80)
                onMain { touch(MotionEvent.ACTION_MOVE,view.width*.35f*1.9f) }
            }
            waitUntil { hud.visibility==View.INVISIBLE }
            onMain { touch(MotionEvent.ACTION_CANCEL,view.width*.35f*1.9f) }
        }
    }

    @Test fun keepsFinalSizeReadableAndRenewsIdleTimeout() {
        onMain { hud.showSize(12f) }
        SystemClock.sleep(1000)
        onMain {
            assertEquals(View.VISIBLE,hud.visibility)
            assertTrue(hud.alpha>.99f)
            hud.showSize(14f)
        }
        // The first idle deadline has passed, but the latest update still has reading time.
        SystemClock.sleep(1000)
        onMain { assertEquals(View.VISIBLE,hud.visibility);assertTrue(hud.alpha>.99f) }
        waitUntil { hud.visibility==View.INVISIBLE }
    }

    @Test fun updatesDuringFadeOutResumeWithoutAnOldTimeoutHidingTheNewValue() {
        onMain { hud.showSize(12f) }
        waitUntil { hud.alpha>=.99f }
        waitUntil { hud.alpha<.99f }
        onMain {
            val alpha=hud.alpha
            hud.showSize(14f)
            assertEquals("14",number().text.toString())
            assertEquals(View.VISIBLE,hud.visibility)
            // Resuming starts from the current opacity, including with animations disabled.
            assertTrue(hud.alpha>=alpha)
        }
        SystemClock.sleep(220)
        onMain { assertEquals(View.VISIBLE,hud.visibility);assertTrue(hud.alpha>.95f) }
        waitUntil { hud.visibility==View.INVISIBLE }
    }

    @Test fun programmaticChangesStayQuietAndPinchAtTheLimitShowsTheClampedValue() {
        onMain {
            view.setFontSize(24f,false)
            assertEquals(View.INVISIBLE,hud.visibility)
            pinch(TerminalInputMode.TRACKPAD)
            assertEquals("24",number().text.toString())
            assertEquals(View.VISIBLE,hud.visibility)
            touch(MotionEvent.ACTION_CANCEL,100f)
            view.setFontSize(8f,false)
            pinch(TerminalInputMode.TRACKPAD,false)
            assertEquals("8",number().text.toString())
            assertEquals(View.VISIBLE,hud.visibility)
            hud.clear()
            ready=false
            touch(MotionEvent.ACTION_MOVE,view.width*.9f)
            assertEquals(View.INVISIBLE,hud.visibility)
        }
    }

    @Test fun substepMovementKeepsTheIntegerAndRendererWhileShowingTheHud() = onMain {
        pinch(TerminalInputMode.TRACKPAD)
        val size=number().text.toString()
        val renderer=view.terminal.mRenderer
        touch(MotionEvent.ACTION_MOVE,view.width*.35f*1.9f*1.001f)
        assertEquals(size,number().text.toString())
        assertSame(renderer,view.terminal.mRenderer)
        assertEquals(View.VISIBLE,hud.visibility)
        touch(MotionEvent.ACTION_CANCEL,100f)
        view.setFontSize(13.56f)
        assertEquals(14f,WorkspaceSettingsStore(view.context).load().font,0f)
        assertEquals(View.INVISIBLE,hud.visibility)
        hud.showSize(13.56f)
        assertEquals("14",number().text.toString())
    }

    @Test fun geometryIsStableCenteredPassiveAndAdaptsToTheViewport() {
        onMain { hud.showSize(8f) }
        instrumentation.waitForIdleSync()
        var width=0
        onMain {
            width=hud.width
            assertEquals(view.width/2f,(hud.left+hud.right)/2f,1f)
            assertEquals(view.height/2f,(hud.top+hud.bottom)/2f,1f)
            assertFalse(hud.isClickable);assertFalse(hud.isFocusable)
            assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS,hud.importantForAccessibility)
            assertTrue(hud.z>view.getChildAt(view.indexOfChild(hud)-1).z)
            hud.showSize(14f)
            view.layoutParams=FrameLayout.LayoutParams(host.width,host.height/2)
        }
        instrumentation.waitForIdleSync()
        onMain {
            assertEquals(width,hud.width)
            assertEquals(view.height/2f,(hud.top+hud.bottom)/2f,1f)
            var received=false
            view.terminal.setOnTouchListener { _,_->received=true;false }
            val now=SystemClock.uptimeMillis()
            val event=MotionEvent.obtain(now,now,MotionEvent.ACTION_DOWN,view.width/2f,view.height/2f,0)
            try { view.dispatchTouchEvent(event) } finally { event.recycle() }
            assertTrue("Touch through the center of the HUD must reach the terminal",received)
            view.terminal.setOnTouchListener(null)
            touch(MotionEvent.ACTION_CANCEL,100f)
        }
    }

    @Test fun themeColorsRemainLegibleAndSystemLargeFontsExpandTheCard() = onMain {
        for(dark in listOf(false,true)) {
            val colors=workspaceColors(dark)
            hud.setColors(colors)
            assertEquals(colors.onSurface.toArgb(),number().currentTextColor)
            val bitmap=Bitmap.createBitmap(hud.width,hud.height,Bitmap.Config.ARGB_8888)
            try {
                hud.background.setBounds(0,0,hud.width,hud.height)
                hud.background.draw(Canvas(bitmap))
                assertEquals((255*.92f).roundToInt(),Color.alpha(bitmap.getPixel(hud.width/2,hud.height/2)))
            } finally { bitmap.recycle() }
        }
        val config=Configuration(view.resources.configuration).apply { fontScale=2f }
        val large=FontSizeOverlay(view.context.createConfigurationContext(config))
        large.showSize(24f)
        val unspecified=View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED)
        large.measure(unspecified,unspecified)
        assertTrue(large.measuredWidth>=hud.width)
        assertTrue(large.measuredHeight>hud.height)
        large.clear()
    }

    @Test fun cancellationFocusLossBlockingAndDetachClearPendingWork() {
        onMain {
            hud.showSize(14f)
            touch(MotionEvent.ACTION_CANCEL,100f)
            assertEquals(View.INVISIBLE,hud.visibility)
            hud.showSize(14f)
            view.onWindowFocusChanged(false)
            assertEquals(View.INVISIBLE,hud.visibility)
            hud.showSize(14f)
            view.setInteractionAllowed(false)
            assertEquals(View.INVISIBLE,hud.visibility)
            view.setInteractionAllowed(true)
            hud.showSize(14f)
            host.removeView(view)
            assertEquals(View.INVISIBLE,hud.visibility)
            host.addView(view)
        }
        // Wait beyond the full 1.8s idle delay and 200ms fade to catch stale callbacks.
        SystemClock.sleep(2200)
        onMain { assertEquals(View.INVISIBLE,hud.visibility);assertEquals(0f,hud.alpha,0f) }
    }
}
