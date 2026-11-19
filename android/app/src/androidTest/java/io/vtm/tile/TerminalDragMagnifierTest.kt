package io.vtm.tile

import android.os.SystemClock
import android.graphics.Color
import android.graphics.Point
import android.view.KeyEvent
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.Magnifier
import android.widget.PopupWindow
import androidx.activity.ComponentActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.termux.terminal.TerminalEmulator
import com.termux.terminal.TerminalOutput
import com.termux.view.TerminalView
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/** Attached, in-memory terminal only; no SSH, PTY or workspace process. */
class TerminalDragMagnifierTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var scenario: ActivityScenario<ComponentActivity>
    private lateinit var view: TerminalView
    private lateinit var emulator: TerminalEmulator
    private val events = mutableListOf<String>()

    @Before fun setup() {
        scenario = ActivityScenario.launch(ComponentActivity::class.java)
        scenario.onActivity { activity ->
            val output = object : TerminalOutput() {
                override fun write(data: ByteArray, offset: Int, count: Int) = fail("Unexpected ANSI output")
                override fun titleChanged(old: String?, new: String?) = Unit
                override fun onCopyTextToClipboard(text: String) = Unit
                override fun onPasteTextFromClipboard() = Unit
                override fun onBell() = Unit
                override fun onColorsChanged() = Unit
            }
            emulator = TerminalEmulator(output, 8, 4, 10, 20, 10, TermuxCallbacks())
            append("\u001b[?1002habcd")
            view = TerminalView(activity, null).apply {
                isFocusable = true
                isFocusableInTouchMode = true
                setTerminalViewClient(TermuxCallbacks())
                setTextSize(20)
                setTerminalFit(true)
                attachDirectScreen(emulator, object : TerminalView.DirectInput {
                    override fun mouse(button: Int, x: Int, y: Int, pressed: Boolean) {
                        events.add("$button:$x,$y:$pressed")
                    }
                    override fun cancelMouse() { events.add("cancel") }
                    override fun text(cp: Int, ctrl: Boolean, alt: Boolean, shift: Boolean) = Unit
                    override fun key(code: Int, mods: Int) = Unit
                    override fun resize(columns: Int, rows: Int) = Unit
                    override fun paste(text: String) = Unit
                })
                setTerminalGestureDrag(true)
            }
            activity.setContentView(view, ViewGroup.LayoutParams(-1, -1))
        }
        instrumentation.waitForIdleSync()
        scenario.onActivity {
            assertTrue(view.hasWindowFocus())
            assertTrue(view.width > 0 && view.height > 0)
        }
    }

    @After fun close() { if (::scenario.isInitialized) scenario.close() }

    private fun append(text: String) {
        val bytes = text.toByteArray()
        emulator.append(bytes, bytes.size)
    }

    private fun field(name: String): Any? = TerminalView::class.java.getDeclaredField(name)
        .apply { isAccessible = true }.get(view)

    private fun magnifier() = field("mDragMagnifier")

    private fun useLegacyLens(): Any {
        val old = magnifier()!!
        val base = requireNotNull(old.javaClass.superclass)
        base.getDeclaredMethod("dismiss").apply { isAccessible = true }.invoke(old)
        val type = Class.forName("com.termux.view.DragMagnifier\$Legacy")
        val lens = type.getDeclaredConstructor(View::class.java).apply { isAccessible = true }.newInstance(view)
        TerminalView::class.java.getDeclaredField("mDragMagnifier").apply { isAccessible = true }.set(view,lens)
        base.getDeclaredMethod("show",Float::class.javaPrimitiveType,Float::class.javaPrimitiveType)
            .apply { isAccessible = true }.invoke(lens,view.width*.4f,view.height*.4f)
        return lens
    }

    private fun touch(action: Int, down: Long, time: Long = down, x: Float = view.width * .4f,
                      y: Float = view.height * .4f, source: Int = InputDevice.SOURCE_TOUCHSCREEN) {
        val event = MotionEvent.obtain(down, time, action, x, y, 0).apply { this.source = source }
        try { view.onTouchEvent(event) } finally { event.recycle() }
    }

    private fun startLongPress(): Long {
        val down = SystemClock.uptimeMillis() - ViewConfiguration.getLongPressTimeout() - 10L
        touch(MotionEvent.ACTION_DOWN, down)
        assertNull(magnifier())
        // Exercise the actual timer callback deterministically, on the main thread.
        (field("mDragLongPress") as Runnable).run()
        assertNotNull(magnifier())
        return down
    }

    @Test fun longPressShowsBeforeMovementAndReleasePreservesMouseSequence() {
        scenario.onActivity {
            val down = startLongPress()
            val lens = magnifier()
            assertEquals(listOf("0:3,1:true"), events)
            touch(MotionEvent.ACTION_MOVE, down, SystemClock.uptimeMillis(), view.width * .7f)
            assertSame(lens, magnifier())
            touch(MotionEvent.ACTION_UP, down, SystemClock.uptimeMillis(), view.width * .7f)
            assertNull(magnifier())
            assertEquals(listOf("0:3,1:true", "32:5,1:true", "0:5,1:false"), events)
        }
    }

    @Test fun secondAndSubsequentPressesShowImmediatelyIncludingQuickClicks() {
        scenario.onActivity {
            val base = SystemClock.uptimeMillis()
            touch(MotionEvent.ACTION_DOWN, base)
            assertNull(magnifier())
            touch(MotionEvent.ACTION_UP, base, base + 10)
            assertNull(magnifier())
            for (offset in listOf(50L, 100L, 150L)) {
                touch(MotionEvent.ACTION_DOWN, base + offset)
                assertNotNull(magnifier())
                touch(MotionEvent.ACTION_UP, base + offset, base + offset + 10)
                assertNull(magnifier())
            }
            assertEquals(List(4) { listOf("0:3,1:true", "0:3,1:false") }.flatten(), events)
        }
    }

    @Test fun cellToleranceAlignsTheNewPressToTheFirstActualCell() {
        scenario.onActivity {
            fun press(action: Int, down: Long, col: Int, row: Int) = touch(action, down,
                x = view.width * (col + .5f) / 8, y = view.height * (row + .5f) / 4)
            val base = SystemClock.uptimeMillis()
            press(MotionEvent.ACTION_DOWN,base,3,1);press(MotionEvent.ACTION_UP,base+10,3,1)
            press(MotionEvent.ACTION_DOWN,base+50,4,1)
            assertNull(magnifier())
            press(MotionEvent.ACTION_UP,base+60,4,1)
            view.setTerminalMultiTapExpansionDp(3)
            press(MotionEvent.ACTION_DOWN,base+100,3,1);press(MotionEvent.ACTION_UP,base+110,3,1)
            touch(MotionEvent.ACTION_DOWN,base+150,x=view.getPointX(4)+1f,y=view.getPointY(2)+1f)
            assertNotNull(magnifier())
            assertEquals("0:3,1:true",events.last())
            view.setTerminalMultiTapExpansionDp(3)
            assertNotNull(magnifier())
            view.setTerminalMultiTapExpansionDp(0)
            assertNull(magnifier())
            assertEquals("cancel",events.last())
        }
    }

    @Test fun changingFontOrGridClearsTheCompletedClickChain() {
        scenario.onActivity {
            var time = SystemClock.uptimeMillis()
            for (change in listOf<() -> Unit>({ view.setTextSize(30) }, {
                emulator.resize(9,5,10,20);view.onScreenUpdated()
            })) {
                touch(MotionEvent.ACTION_DOWN,time);touch(MotionEvent.ACTION_UP,time,time+10)
                change()
                touch(MotionEvent.ACTION_DOWN,time+50)
                assertNull(magnifier())
                view.cancelGestureDrag()
                time+=1000
            }
        }
    }

    @Test fun toleranceUsesRenderedCellGeometryWithFitFontWidthAndLineHeightChanges() {
        scenario.onActivity {
            var time = SystemClock.uptimeMillis()
            for(fit in listOf(false,true)) for(size in listOf(20,28)) {
                view.cancelGestureDrag()
                view.setTerminalFit(fit);view.setTextSize(size)
                view.setCellWidthScale(if(size==20).8f else 1.3f)
                view.setLineHeight(if(size==20)1.2f else 1.8f)
                view.setTerminalMultiTapExpansionDp(3)
                fun press(action:Int,offset:Long,col:Int,row:Int) {
                    val x=(view.getPointX(col)+view.getPointX(col+1))/2f
                    val y=(view.getPointY(row)+view.getPointY(row+1))/2f
                    touch(action,time+offset,x=x,y=y)
                }
                press(MotionEvent.ACTION_DOWN,0,3,1);press(MotionEvent.ACTION_UP,10,3,1)
                touch(MotionEvent.ACTION_DOWN,time+50,x=view.getPointX(4)+1f,y=view.getPointY(2)+1f)
                assertNotNull(magnifier());assertEquals("0:3,1:true",events.last())
                touch(MotionEvent.ACTION_UP,time+50,time+60,x=view.getPointX(4)+1f,y=view.getPointY(2)+1f)
                time+=1000
            }
        }
    }

    @Test fun alignedDragMovesFromAnchorAndBothLensesSampleTheEffectivePoint() {
        scenario.onActivity {
            for(legacy in listOf(false,true)) {
                if(!legacy && android.os.Build.VERSION.SDK_INT<29)continue
                view.cancelGestureDrag();events.clear();view.setTerminalMultiTapExpansionDp(3)
                val base=SystemClock.uptimeMillis()
                val ax=(view.getPointX(2)+view.getPointX(3))/2f
                val ay=(view.getPointY(1)+view.getPointY(2))/2f
                val bx=view.getPointX(3)+1f
                val by=view.getPointY(2)+1f
                touch(MotionEvent.ACTION_DOWN,base,x=ax,y=ay)
                touch(MotionEvent.ACTION_UP,base,base+10,x=ax,y=ay)
                touch(MotionEvent.ACTION_DOWN,base+50,x=bx,y=by)
                if(legacy)useLegacyLens()
                touch(MotionEvent.ACTION_MOVE,base+50,base+60,x=bx,y=by)
                val lens=magnifier()!!
                fun coordinate(name:String)=lens.javaClass.getDeclaredField(name).apply{isAccessible=true}.getFloat(lens)
                assertEquals(ax,coordinate("x"),1f);assertEquals(ay,coordinate("y"),1f)
                assertEquals(listOf("0:2,1:true","0:2,1:false","0:2,1:true"),events)
                if(legacy) {
                    assertEquals(bx,coordinate("fingerX"),0f);assertEquals(by,coordinate("fingerY"),0f)
                } else if(android.os.Build.VERSION.SDK_INT>=29) {
                    val platform=lens.javaClass.getDeclaredField("magnifier").apply{isAccessible=true}.get(lens) as Magnifier
                    val location=IntArray(2);view.getLocationInWindow(location)
                    assertEquals(location[0]+bx+platform.defaultHorizontalSourceToMagnifierOffset,
                        platform.position!!.x+platform.width/2f,1.5f)
                }
                val dx=view.width*2f/8;val dy=view.height/4f
                touch(MotionEvent.ACTION_MOVE,base+50,base+70,x=bx+dx,y=by+dy)
                assertEquals("32:4,2:true",events.last())
                assertEquals(ax+dx,coordinate("x"),1f);assertEquals(ay+dy,coordinate("y"),1f)
                touch(MotionEvent.ACTION_UP,base+50,base+80,x=bx+dx,y=by+dy)
                assertEquals("0:4,2:false",events.last());assertNull(magnifier())
            }
        }
    }

    @Test fun firstReleaseAcrossCellOrViewportEdgeAnchorsTheCellActuallySent() {
        scenario.onActivity {
            view.setTerminalMultiTapExpansionDp(0)
            val base=SystemClock.uptimeMillis()
            val edge=view.getPointX(3).toFloat();val y=(view.getPointY(1)+view.getPointY(2))/2f
            touch(MotionEvent.ACTION_DOWN,base,x=edge-1,y=y)
            touch(MotionEvent.ACTION_UP,base,base+10,x=edge+1,y=y)
            touch(MotionEvent.ACTION_DOWN,base+50,x=edge+2,y=y)
            assertNotNull(magnifier());assertEquals("0:3,1:true",events.last())
            view.cancelGestureDrag();events.clear()
            view.setTerminalFit(false);view.setTextSize(20)
            val width=view.getPointX(4);view.layout(0,0,width,view.height)
            val rowY=(view.getPointY(1)+view.getPointY(2))/2f
            touch(MotionEvent.ACTION_DOWN,base+100,x=width-1f,y=rowY)
            touch(MotionEvent.ACTION_UP,base+100,base+110,x=width+1f,y=rowY)
            touch(MotionEvent.ACTION_DOWN,base+150,x=width-1f,y=rowY)
            assertNotNull(magnifier());assertEquals("0:3,1:true",events.last())
            view.cancelGestureDrag()
        }
    }

    @Test fun alignedDragClampsSourceAndRemoteCoordinatesAtBothViewportEdges() {
        scenario.onActivity {
            for(negative in listOf(false,true)) {
                view.cancelGestureDrag();events.clear();view.setTerminalMultiTapExpansionDp(3)
                val base=SystemClock.uptimeMillis()
                val ax=view.width*.5f/8;val ay=view.height*.5f/4
                val bx=view.getPointX(1)+1f;val by=view.getPointY(1)+1f
                touch(MotionEvent.ACTION_DOWN,base,x=ax,y=ay)
                touch(MotionEvent.ACTION_UP,base,base+10,x=ax,y=ay)
                touch(MotionEvent.ACTION_DOWN,base+50,x=bx,y=by)
                val x=if(negative)-1000f else view.width*3f
                val y=if(negative)-1000f else view.height*3f
                touch(MotionEvent.ACTION_MOVE,base+50,base+70,x=x,y=y)
                assertEquals(if(negative)"32:0,0:true" else "32:7,3:true",events.last())
                val lens=magnifier()!!
                for((name,expected) in listOf("x" to if(negative)0f else view.width-1f,"y" to if(negative)0f else view.height-1f))
                    assertEquals(expected,lens.javaClass.getDeclaredField(name).apply{isAccessible=true}.getFloat(lens),0f)
                touch(MotionEvent.ACTION_UP,base+50,base+80,x=x,y=y)
                assertEquals(if(negative)"0:0,0:false" else "0:7,3:false",events.last())
            }
        }
    }

    @Test fun interruptionsDismissAndQueuedRefreshCannotResurrectLens() {
        scenario.onActivity {
            val input = view.directInput
            val interruptions: List<() -> Unit> = listOf(
                { touch(MotionEvent.ACTION_CANCEL, SystemClock.uptimeMillis()) },
                { touch(MotionEvent.ACTION_POINTER_DOWN, SystemClock.uptimeMillis()) },
                { view.onWindowFocusChanged(false) },
                { view.clearFocus() },
                { view.setTerminalGestureDrag(false) },
                { view.layout(view.left, view.top, view.right - 1, view.bottom) },
                { view.visibility = View.INVISIBLE },
                { view.attachDirectScreen(null, null) },
                { append("\u001b[?1002l"); view.onScreenUpdated() },
                { touch(MotionEvent.ACTION_DOWN, SystemClock.uptimeMillis(), source = InputDevice.SOURCE_MOUSE) },
                {
                    val time = SystemClock.uptimeMillis()
                    val event = MotionEvent.obtain(time, time, MotionEvent.ACTION_HOVER_MOVE, 10f, 10f, 0)
                    event.source = InputDevice.SOURCE_MOUSE
                    try { view.onGenericMotionEvent(event) } finally { event.recycle() }
                }
            )
            for (interrupt in interruptions) {
                view.mEmulator = emulator
                view.directInput = input
                append("\u001b[?1002h")
                view.visibility = View.VISIBLE
                view.setTerminalGestureDrag(true)
                startLongPress()
                interrupt()
                assertNull(magnifier())
                (field("mRefreshDragMagnifier") as Runnable).run()
                assertNull(magnifier())
                view.cancelGestureDrag()
            }
        }
    }

    @Test fun outOfBoundsTouchKeepsLensUntilRelease() {
        scenario.onActivity {
            val down = startLongPress()
            val lens = magnifier()
            for ((x, y) in listOf(-20f to -20f, view.width + 20f to view.height + 20f)) {
                touch(MotionEvent.ACTION_MOVE, down, SystemClock.uptimeMillis(), x, y)
                assertSame(lens, magnifier())
            }
            view.cancelGestureDrag()
            (field("mRefreshDragMagnifier") as Runnable).run()
            assertNull(magnifier())
        }
    }

    @Test @SdkSuppress(minSdkVersion = 29)
    fun stationaryFingerShowsUpdatedTerminalPixelsInsideNativeLens() = stationaryPixels(false)

    @Test fun androidNineLensShowsUpdatedPixelsAndCancellationDropsPendingCopies() {
        stationaryPixels(true)
        lateinit var popup: PopupWindow
        scenario.onActivity {
            startLongPress()
            val lens = useLegacyLens()
            popup = lens.javaClass.getDeclaredField("popup").apply { isAccessible = true }.get(lens) as PopupWindow
            view.cancelGestureDrag()
        }
        instrumentation.waitForIdleSync()
        scenario.onActivity { assertNull(magnifier());assertFalse(popup.isShowing) }
    }

    private fun stationaryPixels(legacy: Boolean) {
        lateinit var lens: Any
        var platformLens: Magnifier? = null
        var legacyPopup: PopupWindow? = null
        scenario.onActivity {
            append("\u001b[48;2;220;30;50m\u001b[2J")
            view.onScreenUpdated()
        }
        instrumentation.waitForIdleSync()
        scenario.onActivity {
            startLongPress(); lens = if(legacy)useLegacyLens() else magnifier()!!
            if(legacy) legacyPopup = lens.javaClass.getDeclaredField("popup").apply { isAccessible = true }.get(lens) as PopupWindow
            else platformLens = lens.javaClass.getDeclaredField("magnifier").apply { isAccessible = true }.get(lens) as Magnifier
        }

        fun awaitLensColor(expected: Int) {
            val deadline = SystemClock.uptimeMillis() + 5000
            var actual: Int? = null
            while (SystemClock.uptimeMillis() < deadline) {
                var samplePoint: Point? = null
                scenario.onActivity {
                    // Sample beside the opaque hotspot dot to check the magnified terminal pixels.
                    val sampleOffset=(4f*view.resources.displayMetrics.density).toInt()
                    if(android.os.Build.VERSION.SDK_INT >= 29) platformLens?.position?.let { position ->
                        val screen = IntArray(2); val window = IntArray(2)
                        view.getLocationOnScreen(screen); view.getLocationInWindow(window)
                        samplePoint = Point(position.x + platformLens!!.width / 2 + screen[0] - window[0] + sampleOffset,
                            position.y + platformLens!!.height / 2 + screen[1] - window[1])
                    }
                    legacyPopup?.takeIf { it.isShowing }?.contentView?.let { content ->
                        val screen=IntArray(2);content.getLocationOnScreen(screen)
                        samplePoint=Point(screen[0]+content.width/2+sampleOffset,screen[1]+content.height/2)
                    }
                }
                val bitmap = instrumentation.uiAutomation.takeScreenshot()
                try {
                    samplePoint?.let { point ->
                        if (bitmap != null && point.x in 0 until bitmap.width && point.y in 0 until bitmap.height)
                            actual = bitmap.getPixel(point.x, point.y)
                    }
                } finally { bitmap?.recycle() }
                if (actual == expected) return
                SystemClock.sleep(30)
            }
            assertEquals("Magnifier did not refresh its sampled pixels", expected, actual)
        }

        awaitLensColor(Color.rgb(220, 30, 50))
        scenario.onActivity {
            append("\u001b[48;2;20;180;210m\u001b[2J")
            view.onScreenUpdated()
            assertSame(lens, magnifier())
        }
        awaitLensColor(Color.rgb(20, 180, 210))
        scenario.onActivity { view.cancelGestureDrag(); assertNull(magnifier()) }
    }

    @Test fun switchingToTrackpadCancelsLensAndTrackpadDragDoesNotShowIt() {
        scenario.onActivity {
            startLongPress()
            val controller = TrackpadController(view, {}, {})
            try {
                controller.configure(TerminalInputMode.TRACKPAD, true)
                assertNull(magnifier())
                val base = SystemClock.uptimeMillis()
                for ((action, offset) in listOf(MotionEvent.ACTION_DOWN to 0L,
                    MotionEvent.ACTION_UP to 10L, MotionEvent.ACTION_DOWN to 50L,
                    MotionEvent.ACTION_MOVE to 60L, MotionEvent.ACTION_UP to 70L)) {
                    val down = if (offset < 50L) base else base + 50L
                    val event = MotionEvent.obtain(down, base + offset, action, 20f, 20f, 0)
                        .apply { source = InputDevice.SOURCE_TOUCHSCREEN }
                    try { assertTrue(controller.touch(event)) } finally { event.recycle() }
                    assertNull(magnifier())
                }
            } finally { controller.cancel() }
        }
    }

    @Test fun backgroundAndDetachDismissLens() {
        scenario.onActivity {
            startLongPress()
            view.dispatchWindowVisibilityChanged(View.GONE)
            assertNull(magnifier())
            view.dispatchWindowVisibilityChanged(View.VISIBLE)
            startLongPress()
            (view.parent as ViewGroup).removeView(view)
            assertNull(magnifier())
        }
    }

    @Test fun disabledModeScrollAndUnsupportedReportingDoNotShowLens() {
        scenario.onActivity {
            for (mode in 0..2) {
                view.cancelGestureDrag()
                view.setTerminalGestureDrag(mode != 0)
                append(if (mode == 2) "\u001b[?1002l" else "\u001b[?1002h")
                val down = SystemClock.uptimeMillis() - ViewConfiguration.getLongPressTimeout() - 10L
                touch(MotionEvent.ACTION_DOWN, down)
                if (mode == 1) touch(MotionEvent.ACTION_MOVE, down, down + 20, view.width * .8f)
                (field("mDragLongPress") as Runnable).run()
                assertNull(magnifier())
                touch(MotionEvent.ACTION_UP, down, SystemClock.uptimeMillis(), view.width * .8f)
            }
        }
    }
}
