package io.vtm.tile

import android.os.SystemClock
import android.graphics.Color
import android.graphics.Point
import android.view.KeyEvent
import android.view.ActionMode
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
import com.termux.view.TapRegion
import com.termux.view.GestureDragState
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

    private fun dragState()=field("mDragState") as GestureDragState
    private fun menuCallback()=field("mLongPressActionMenu") as ActionMode.Callback2?
    private fun menuMode():ActionMode {
        val callback=menuCallback()!!
        return callback.javaClass.getDeclaredField("actionMode").apply{isAccessible=true}.get(callback) as ActionMode
    }
    private fun menuItems()=menuMode().menu.let { menu -> List(menu.size()){menu.getItem(it)} }
    private fun chooseMenu(label:String) {
        val callback=menuCallback()!!;val mode=menuMode()
        val item=menuItems().single{(it.contentDescription?:it.title).toString()==label}
        assertTrue(callback.onActionItemClicked(mode,item));assertNull(menuCallback())
    }
    @Suppress("UNCHECKED_CAST")
    private fun markerRegions()=TerminalView::class.java.getDeclaredMethod("getAnchorMarkerRegions")
        .apply{isAccessible=true}.invoke(view) as List<TapRegion>
    private fun markerRegion()=markerRegions().firstOrNull()
    private fun assertMarkerCell(column:Int,row:Int) {
        val region=markerRegion()!!
        assertEquals(view.getPointX(column).toFloat().coerceAtLeast(0f),region.left,1f)
        assertEquals(view.getPointY(row).toFloat().coerceAtLeast(0f),region.top,1f)
        assertEquals(view.getPointX(column+1).toFloat().coerceAtMost(view.width.toFloat()),region.right,1f)
        assertEquals(view.getPointY(row+1).toFloat().coerceAtMost(view.height.toFloat()),region.bottom,1f)
    }

    private fun anchorPoint():Long {
        view.setTerminalLongPressAnchored(true)
        val down=startLongPress()
        assertTrue(dragState().isAdjustingAnchor());assertTrue(events.isEmpty())
        touch(MotionEvent.ACTION_UP,down,SystemClock.uptimeMillis())
        assertTrue(dragState().hasMenuRequest());assertNull(markerRegion())
        chooseMenu("设为拖动起点")
        assertTrue(dragState().isAnchorWaiting());assertNull(magnifier())
        return down
    }

    @Test fun nativeMenuClickActionsSendOnlyTheirRequestedSequence() {
        scenario.onActivity {
            for((label,button,clicks) in listOf(Triple("左击",0,1),Triple("右击",2,1),
                Triple("左键双击",0,2),Triple("左键三击",0,3))) {
                events.clear()
                val down=startLongPress();assertTrue(events.isEmpty());assertNull(menuCallback())
                touch(MotionEvent.ACTION_UP,down,SystemClock.uptimeMillis())
                assertTrue(events.isEmpty());assertEquals(ActionMode.TYPE_FLOATING,menuMode().type)
                assertEquals(listOf("左击","右击","左键双击","左键三击"),
                    menuItems().map{(it.contentDescription?:it.title).toString()})
                chooseMenu(label)
                assertEquals(List(clicks){listOf("$button:3,1:true","$button:3,1:false")}.flatten(),events)
                assertFalse(dragState().hasAnchoredDrag());assertNull(markerRegion())
            }
        }
    }

    @Test fun nativeAnchoredMenuOffersAllActionsAndDefersClicksUntilTheNextLongPress() {
        scenario.onActivity {
            view.setTerminalLongPressAnchored(true)
            for((index,label) in listOf("设为拖动起点","设为双击拖动起点","设为三击拖动起点").withIndex()) {
                events.clear();val down=startLongPress()
                touch(MotionEvent.ACTION_MOVE,down,SystemClock.uptimeMillis(),view.width*.55f,view.height*.4f)
                touch(MotionEvent.ACTION_UP,down,SystemClock.uptimeMillis(),view.width*.55f,view.height*.4f)
                assertEquals(7,menuItems().size);assertNull(markerRegion());assertTrue(events.isEmpty())
                chooseMenu(label);assertTrue(events.isEmpty());assertMarkerCell(4,1)
                val next=SystemClock.uptimeMillis()-ViewConfiguration.getLongPressTimeout()-10L
                touch(MotionEvent.ACTION_DOWN,next,x=view.width*.8f,y=view.height*.8f)
                assertNull(markerRegion());assertTrue(events.isEmpty())
                (field("mDragLongPress") as Runnable).run()
                val leading=List(index){listOf("0:4,1:true","0:4,1:false")}.flatten()
                assertEquals(leading+listOf("0:4,1:true","32:6,3:true"),events)
                touch(MotionEvent.ACTION_UP,next,SystemClock.uptimeMillis(),view.width*.8f,view.height*.8f)
                assertEquals(leading+listOf("0:4,1:true","32:6,3:true","0:6,3:false"),events)
                assertNull(menuCallback());assertNull(markerRegion())
            }
        }
    }

    @Test fun nativeMenuDismissalAndStaleCallbacksCannotClickOrCreateAnAnchor() {
        scenario.onActivity {
            for(anchored in listOf(false,true)) {
                view.setTerminalLongPressAnchored(anchored)
                val down=startLongPress();touch(MotionEvent.ACTION_UP,down,SystemClock.uptimeMillis())
                val callback=menuCallback()!!;val mode=menuMode();val item=menuItems().first()
                mode.finish()
                assertNull(menuCallback());assertFalse(dragState().hasMenuRequest());assertNull(markerRegion())
                callback.onActionItemClicked(mode,item);assertTrue(events.isEmpty())
                val next=startLongPress();touch(MotionEvent.ACTION_UP,next,SystemClock.uptimeMillis())
                val current=menuCallback()
                callback.onDestroyActionMode(mode);callback.onActionItemClicked(mode,item)
                assertSame(current,menuCallback());assertTrue(events.isEmpty())
                val tap=SystemClock.uptimeMillis();touch(MotionEvent.ACTION_DOWN,tap)
                assertNull(menuCallback());assertTrue(events.isEmpty())
                touch(MotionEvent.ACTION_UP,tap,tap+10)
                assertEquals(listOf("0:3,1:true","0:3,1:false"),events)
                view.cancelGestureDrag();events.clear()
            }
        }
    }

    @Test fun nativeMenuBoundsAndInterruptionsNeverSendMouseInput() {
        scenario.onActivity {
            val interruptions=listOf<()->Unit>({view.cancelGestureDrag()},
                {view.onWindowFocusChanged(false)}, {view.setTerminalGestureDrag(false)},
                {view.dispatchWindowVisibilityChanged(View.GONE)},
                {touch(MotionEvent.ACTION_POINTER_DOWN,SystemClock.uptimeMillis())},
                {touch(MotionEvent.ACTION_CANCEL,SystemClock.uptimeMillis())},
                {append("\u001b[?1002l");view.onScreenUpdated()},
                {view.setTextSize(28)},
                {touch(MotionEvent.ACTION_HOVER_MOVE,SystemClock.uptimeMillis(),source=InputDevice.SOURCE_MOUSE)})
            for(interrupt in interruptions) {
                view.onWindowFocusChanged(true);view.dispatchWindowVisibilityChanged(View.VISIBLE)
                view.requestFocus();view.setTerminalGestureDrag(true);view.setTerminalLongPressAnchored(true)
                view.setTextSize(20);append("\u001b[?1002h")
                val down=startLongPress()
                touch(MotionEvent.ACTION_UP,down,SystemClock.uptimeMillis(),view.width+50f,view.height+50f)
                val rect=android.graphics.Rect()
                menuCallback()!!.onGetContentRect(menuMode(),view,rect)
                assertTrue(rect.left>=0 && rect.top>=0 && rect.right<=view.width && rect.bottom<=view.height)
                assertTrue(rect.contains(view.width-1,view.height-1))
                interrupt()
                assertNull(menuCallback());assertFalse(dragState().hasMenuRequest())
                assertNull(markerRegion());assertTrue(events.isEmpty())
            }
        }
    }

    @Test fun maskCoversWholeWideGlyphsAndAppearanceChangesNeverCancelAnAnchorOrDrag() {
        scenario.onActivity {
            append("\u001b[H中😀e\u0301")
            view.setTerminalLongPressAnchored(true)
            val x=(view.getPointX(1)+view.getPointX(2))/2f
            val y=(view.getPointY(0)+view.getPointY(1))/2f
            val down=SystemClock.uptimeMillis()-ViewConfiguration.getLongPressTimeout()-10L
            touch(MotionEvent.ACTION_DOWN,down,x=x,y=y);(field("mDragLongPress") as Runnable).run()
            assertNull(markerRegion())
            touch(MotionEvent.ACTION_UP,down,SystemClock.uptimeMillis(),x,y)
            assertNull(markerRegion());chooseMenu("设为拖动起点")
            val region=markerRegion()!!
            assertEquals(view.getPointX(0).toFloat(),region.left,1f)
            assertEquals(view.getPointX(2).toFloat(),region.right,1f)
            val source=dragState().anchorX
            view.setTerminalAnchorMask(0xffffd54f.toInt(),40)
            assertTrue(dragState().isAnchorWaiting());assertTrue(events.isEmpty())
            assertEquals(source,dragState().anchorX,0f)
            val next=SystemClock.uptimeMillis()-ViewConfiguration.getLongPressTimeout()-10L
            touch(MotionEvent.ACTION_DOWN,next,x=view.width*.8f,y=view.height*.8f)
            (field("mDragLongPress") as Runnable).run()
            assertNull(markerRegion())
            val before=events.toList();val lens=magnifier()
            view.setTerminalAnchorMask(0xff42a5f5.toInt(),100)
            assertTrue(dragState().isDragging());assertEquals(before,events);assertSame(lens,magnifier())
            assertEquals(source,dragState().anchorX,0f)
            touch(MotionEvent.ACTION_UP,next,SystemClock.uptimeMillis(),view.width*.8f,view.height*.8f)
            assertNull(markerRegion());assertEquals("0:6,3:false",events.last())
        }
    }

    @Test fun directMultilineMaskUsesVisibleMatchingFragmentsAndLeavesHoles() {
        scenario.onActivity {
            val text=Array(32){""};val widths=IntArray(32){1};val heights=IntArray(32){1}
            val xs=IntArray(32);val ys=IntArray(32)
            for(row in 1..2)for(col in 1..3) {
                val i=row*8+col;text[i]="大";widths[i]=3;heights[i]=2;xs[i]=col;ys[i]=row
            }
            text[10]="";xs[10]=0 // One fragment was overwritten.
            emulator.setDirectScreen(DirectVtScreen(8,4,text,IntArray(32){Color.WHITE},IntArray(32){Color.BLACK},IntArray(32),widths,heights,xs,ys))
            view.onScreenUpdated();view.setTerminalLongPressAnchored(true)
            val down=SystemClock.uptimeMillis()-ViewConfiguration.getLongPressTimeout()-10L
            val x=(view.getPointX(1)+view.getPointX(2))/2f
            val y=(view.getPointY(1)+view.getPointY(2))/2f
            touch(MotionEvent.ACTION_DOWN,down,x=x,y=y);(field("mDragLongPress") as Runnable).run()
            assertNull(markerRegion())
            touch(MotionEvent.ACTION_UP,down,SystemClock.uptimeMillis(),x,y)
            chooseMenu("设为拖动起点")
            val regions=markerRegions()
            assertEquals(3,regions.size)
            assertEquals(view.getPointX(1).toFloat(),regions[0].left,0f)
            assertEquals(view.getPointX(2).toFloat(),regions[0].right,0f)
            assertEquals(view.getPointX(3).toFloat(),regions[1].left,0f)
            assertEquals(view.getPointX(4).toFloat(),regions[1].right,0f)
            assertEquals(view.getPointY(2).toFloat(),regions[2].top,0f)
            assertEquals(view.getPointX(4).toFloat(),regions[2].right,0f)
            assertTrue(events.isEmpty())
            view.cancelGestureDrag();assertTrue(markerRegions().isEmpty())
        }
    }

    @Test fun anchorAdjustmentUsesTheFinalClippedCellWithoutSendingInput() {
        scenario.onActivity {
            view.setTerminalLongPressAnchored(true)
            val down=startLongPress()
            assertNull(markerRegion())
            touch(MotionEvent.ACTION_MOVE,down,SystemClock.uptimeMillis(),view.width+100f,view.height+100f)
            assertNotNull(magnifier());assertTrue(events.isEmpty());assertNull(markerRegion())
            touch(MotionEvent.ACTION_UP,down,SystemClock.uptimeMillis(),view.width+100f,view.height+100f)
            assertNull(markerRegion());chooseMenu("设为拖动起点")
            assertEquals(view.width-1f,dragState().anchorX,0f)
            assertEquals(view.height-1f,dragState().anchorY,0f)
            assertTrue(events.isEmpty());assertNull(magnifier());assertMarkerCell(7,3)
            assertFalse(view.isSelectingText)
            assertTrue(view.cancelAnchoredDrag())
            assertNull(markerRegion());assertTrue(events.isEmpty())
            startLongPress();assertTrue(dragState().isAdjustingAnchor());assertTrue(events.isEmpty())
        }
    }

    @Test fun waitingTapCancelsTheAnchorAndPreservesDoubleAndTripleClicks() {
        scenario.onActivity {
            anchorPoint()
            val base=SystemClock.uptimeMillis()
            for(offset in listOf(10L,60L,110L)) {
                touch(MotionEvent.ACTION_DOWN,base+offset)
                touch(MotionEvent.ACTION_UP,base+offset,base+offset+10)
                assertNull(markerRegion());assertNull(magnifier())
                assertFalse(dragState().hasAnchoredDrag())
            }
            assertEquals(List(3){listOf("0:3,1:true","0:3,1:false")}.flatten(),events)
        }
    }

    @Test fun waitingSwipeStillCancelsTheAnchorAndScrollsWithoutSendingAClick() {
        scenario.onActivity {
            anchorPoint()
            val base=SystemClock.uptimeMillis()
            touch(MotionEvent.ACTION_DOWN,base)
            touch(MotionEvent.ACTION_MOVE,base,base+20,y=view.height*.8f)
            assertTrue(dragState().isScrolling());assertFalse(dragState().hasAnchoredDrag())
            assertNull(markerRegion());assertNull(magnifier())
            assertTrue(events.any{it.startsWith("65:") || it.startsWith("64:")})
            touch(MotionEvent.ACTION_UP,base,base+30,y=view.height*.8f)
            assertFalse(events.any{it.startsWith("0:") || it.startsWith("32:")})
        }
    }

    @Test fun normalDoubleTapDraggingAfterCancelingTheAnchorUsesItsNewFirstCell() {
        scenario.onActivity {
            anchorPoint()
            val base=SystemClock.uptimeMillis()
            val bx=(view.getPointX(1)+view.getPointX(2))/2f
            val by=(view.getPointY(1)+view.getPointY(2))/2f
            touch(MotionEvent.ACTION_DOWN,base,x=bx,y=by)
            touch(MotionEvent.ACTION_UP,base,base+10,x=bx,y=by)
            touch(MotionEvent.ACTION_DOWN,base+50,x=bx,y=by)
            assertNotNull(magnifier());assertNull(markerRegion())
            val dx=(view.getPointX(2)-view.getPointX(1)).toFloat()
            touch(MotionEvent.ACTION_MOVE,base+50,base+60,x=bx+dx,y=by)
            touch(MotionEvent.ACTION_UP,base+50,base+70,x=bx+dx,y=by)
            assertEquals(listOf("0:1,1:true","0:1,1:false","0:1,1:true","32:2,1:true","0:2,1:false"),events)
        }
    }

    @Test fun markerOnlyAppearsAfterMenuConfirmationAndHidesDuringPressAndDragForBothGrids() {
        scenario.onActivity {
            for(fit in listOf(false,true)) {
                view.cancelGestureDrag();events.clear();view.setTerminalFit(fit)
                view.setCellWidthScale(.8f);view.setLineHeight(1.8f);view.setTerminalLongPressAnchored(true)
                fun centerX(col:Int)=(view.getPointX(col)+view.getPointX(col+1))/2f
                fun centerY(row:Int)=(view.getPointY(row)+view.getPointY(row+1))/2f
                val down=SystemClock.uptimeMillis()-ViewConfiguration.getLongPressTimeout()-10L
                touch(MotionEvent.ACTION_DOWN,down,x=centerX(2),y=centerY(1))
                (field("mDragLongPress") as Runnable).run();assertNull(markerRegion())
                touch(MotionEvent.ACTION_MOVE,down,SystemClock.uptimeMillis(),centerX(3),centerY(2))
                assertNull(markerRegion())
                touch(MotionEvent.ACTION_UP,down,SystemClock.uptimeMillis(),centerX(3),centerY(2))
                assertNull(markerRegion());chooseMenu("设为拖动起点")
                assertMarkerCell(3,2)
                val next=SystemClock.uptimeMillis()-ViewConfiguration.getLongPressTimeout()-10L
                touch(MotionEvent.ACTION_DOWN,next,x=centerX(6),y=centerY(0))
                assertNull(markerRegion())
                (field("mDragLongPress") as Runnable).run()
                assertTrue(dragState().isDragging());assertNull(markerRegion())
                touch(MotionEvent.ACTION_UP,next,SystemClock.uptimeMillis(),centerX(6),centerY(0))
                assertNull(markerRegion());assertNull(magnifier())
            }
        }
    }

    @Test fun anchorCancellationAndBackConsumeOnceWithoutChangingTheSavedMode() {
        scenario.onActivity {
            anchorPoint()
            val time=SystemClock.uptimeMillis()
            assertTrue(view.onKeyPreIme(KeyEvent.KEYCODE_BACK,KeyEvent(time,time,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_BACK,0)))
            assertTrue(view.onKeyPreIme(KeyEvent.KEYCODE_BACK,KeyEvent(time,time,KeyEvent.ACTION_UP,KeyEvent.KEYCODE_BACK,0)))
            assertFalse(view.cancelAnchoredDrag());assertTrue(events.isEmpty())
            startLongPress();assertTrue(dragState().isAdjustingAnchor());assertTrue(events.isEmpty())
        }
    }

    @Test fun anchorStagesClearOnGeometryReportingAndLifecycleInterruptions() {
        scenario.onActivity {
            val interruptions=listOf<()->Unit>(
                {view.clearFocus();view.requestFocus()},
                {view.setTerminalGestureDrag(false)},
                {view.setTerminalLongPressAnchored(false)},
                {view.setTerminalMultiTapExpansionDp(7)},
                {view.setTextSize(28)},
                {append("\u001b[?1002l");view.onScreenUpdated()},
                {view.onWindowFocusChanged(false)},
                {view.dispatchWindowVisibilityChanged(View.GONE)},
                {touch(MotionEvent.ACTION_POINTER_DOWN,SystemClock.uptimeMillis())},
                {touch(MotionEvent.ACTION_CANCEL,SystemClock.uptimeMillis())},
                {touch(MotionEvent.ACTION_DOWN,SystemClock.uptimeMillis(),source=InputDevice.SOURCE_MOUSE)}
            )
            for(interrupt in interruptions) {
                view.cancelGestureDrag();events.clear();view.setTerminalGestureDrag(true)
                view.setTerminalMultiTapExpansionDp(0);view.setTextSize(20)
                append("\u001b[?1002h");view.dispatchWindowVisibilityChanged(View.VISIBLE);view.requestFocus()
                anchorPoint();interrupt()
                assertFalse(dragState().hasAnchoredDrag());assertNull(magnifier())
                assertFalse(events.any{it=="cancel"}) // Local anchors never press the remote button.
            }
        }
    }

    @Test fun interruptingFormalAnchoredDragReleasesExactlyOnce() {
        scenario.onActivity {
            anchorPoint()
            val down=SystemClock.uptimeMillis()-ViewConfiguration.getLongPressTimeout()-10L
            touch(MotionEvent.ACTION_DOWN,down,x=view.width*.8f,y=view.height*.8f)
            (field("mDragLongPress") as Runnable).run()
            assertEquals(listOf("0:3,1:true","32:6,3:true"),events)
            assertTrue(view.cancelAnchoredDrag());assertFalse(view.cancelAnchoredDrag())
            touch(MotionEvent.ACTION_UP,down,SystemClock.uptimeMillis(),view.width*.8f,view.height*.8f)
            assertEquals(listOf("0:3,1:true","32:6,3:true","cancel"),events)
            assertNull(magnifier())
        }
    }

    @Test fun longPressShowsBeforeMovementAndReleasePreservesMouseSequence() {
        scenario.onActivity {
            val down = startLongPress()
            val lens = magnifier()
            assertTrue(events.isEmpty());assertFalse(dragState().isDragging())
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

    private fun lensFloat(lens:Any,name:String)=lens.javaClass.getDeclaredField(name).apply{isAccessible=true}.getFloat(lens)
    private fun lensField(lens:Any,name:String):Any?=lens.javaClass.getDeclaredField(name).apply{isAccessible=true}.get(lens)

    private fun assertNativeHotspot(lens:Any,sampleX:Float,sampleY:Float) {
        if(android.os.Build.VERSION.SDK_INT<29)return
        val platform=lensField(lens,"magnifier") as Magnifier
        val source=platform.sourcePosition!!
        val overlay=lensField(lens,"overlay")!!
        val location=IntArray(2);view.getLocationInWindow(location)
        fun hotspot(name:String)=overlay.javaClass.getDeclaredField(name).apply{isAccessible=true}.getFloat(overlay)
        assertEquals((location[0]+sampleX-source.x)*platform.width/platform.sourceWidth,hotspot("hotspotX"),.01f)
        assertEquals((location[1]+sampleY-source.y)*platform.height/platform.sourceHeight,hotspot("hotspotY"),.01f)
    }

    private fun awaitLegacySettled(lens:Any) {
        val deadline=SystemClock.uptimeMillis()+5000
        var settled=false
        while(SystemClock.uptimeMillis()<deadline && !settled) {
            scenario.onActivity {
                val content=lensField(lens,"content")!!
                val frame=content.javaClass.getDeclaredField("frame").apply{isAccessible=true}.get(content)
                val inFlight=lensField(lens,"inFlight") as Boolean
                val dirty=lensField(lens,"dirty") as Boolean
                settled=frame!=null && !inFlight && !dirty
            }
            if(!settled)SystemClock.sleep(20)
        }
        assertTrue("Legacy lens did not finish the latest queued copy",settled)
    }

    private fun assertLegacyCenteredHotspot(lens:Any) {
        val content=lensField(lens,"content")!!
        val overlay=content.javaClass.getDeclaredField("overlay").apply{isAccessible=true}.get(content)
        val destination=content.javaClass.getDeclaredField("destination").apply{isAccessible=true}.get(content) as android.graphics.RectF
        fun hotspot(name:String)=overlay.javaClass.getDeclaredField(name).apply{isAccessible=true}.getFloat(overlay)
        // A centered crop rounds its source origin to the nearest pixel.
        val tolerance=lensFloat(lens,"zoom")*.51f+.01f
        assertEquals(destination.centerX(),hotspot("hotspotX"),tolerance)
        assertEquals(destination.centerY(),hotspot("hotspotY"),tolerance)
    }

    private fun assertLegacyOriginHotspot(lens:Any,sampleX:Float,sampleY:Float) {
        val content=lensField(lens,"content")!!
        val overlay=content.javaClass.getDeclaredField("overlay").apply{isAccessible=true}.get(content)
        val destination=content.javaClass.getDeclaredField("destination").apply{isAccessible=true}.get(content) as android.graphics.RectF
        val location=IntArray(2);view.getLocationInWindow(location)
        val visible=android.graphics.Rect();assertTrue(view.getLocalVisibleRect(visible))
        val sourceLeft=maxOf(0,location[0]+visible.left)
        val sourceTop=maxOf(0,location[1]+visible.top)
        val zoom=lensFloat(lens,"zoom")
        fun hotspot(name:String)=overlay.javaClass.getDeclaredField(name).apply{isAccessible=true}.getFloat(overlay)
        assertEquals(destination.left+(location[0]+sampleX-sourceLeft)*zoom,hotspot("hotspotX"),.01f)
        assertEquals(destination.top+(location[1]+sampleY-sourceTop)*zoom,hotspot("hotspotY"),.01f)
        assertTrue("Edge sampling must not force the white point to the lens center",
            hotspot("hotspotX")<destination.centerX() && hotspot("hotspotY")<destination.centerY())
    }

    @Test fun subSlopWhitePointFollowsSamplingInBothLensesWhileMouseOperationStaysHeld() {
        for(legacy in listOf(false,true)) {
            if(!legacy && android.os.Build.VERSION.SDK_INT<29)continue
            lateinit var lens:Any
            var ax=0f;var ay=0f;var bx=0f;var by=0f;var step=0f;var down=0L
            scenario.onActivity {
                view.cancelGestureDrag();events.clear();view.setTerminalMultiTapExpansionDp(3)
                ax=(view.getPointX(2)+view.getPointX(3))/2f
                ay=(view.getPointY(1)+view.getPointY(2))/2f
                bx=view.getPointX(3)+1f;by=view.getPointY(2)+1f
                val base=SystemClock.uptimeMillis();down=base+50
                touch(MotionEvent.ACTION_DOWN,base,x=ax,y=ay)
                touch(MotionEvent.ACTION_UP,base,base+10,x=ax,y=ay)
                touch(MotionEvent.ACTION_DOWN,down,x=bx,y=by)
                if(legacy)useLegacyLens()
                touch(MotionEvent.ACTION_MOVE,down,down+10,x=bx,y=by)
                lens=magnifier()!!
                step=ViewConfiguration.get(view.context).scaledTouchSlop*.25f
            }
            if(legacy)awaitLegacySettled(lens)
            // Consecutive reversals also exercise queued PixelCopy follow-ups.
            for((index,direction) in listOf(1f,-1f,0f).withIndex()) {
                scenario.onActivity {
                    touch(MotionEvent.ACTION_MOVE,down,down+20+index*2,x=bx+step*direction,y=by-step*direction)
                    touch(MotionEvent.ACTION_MOVE,down,down+21+index*2,x=bx+step*direction*.5f,y=by-step*direction*.5f)
                    val sampleX=ax+step*direction*.5f;val sampleY=ay-step*direction*.5f
                    assertEquals(sampleX,lensFloat(lens,"x"),.01f);assertEquals(sampleY,lensFloat(lens,"y"),.01f)
                    assertEquals(ax,dragState().targetX,.01f);assertEquals(ay,dragState().targetY,.01f)
                    assertEquals(listOf("0:2,1:true","0:2,1:false","0:2,1:true"),events)
                    if(!legacy)assertNativeHotspot(lens,sampleX,sampleY)
                    else {
                        assertEquals(bx+step*direction*.5f,lensFloat(lens,"fingerX"),.01f)
                        assertEquals(by-step*direction*.5f,lensFloat(lens,"fingerY"),.01f)
                    }
                }
                if(legacy) {
                    awaitLegacySettled(lens)
                    scenario.onActivity {assertLegacyCenteredHotspot(lens)}
                }
            }
            scenario.onActivity {
                val distance=ViewConfiguration.get(view.context).scaledTouchSlop*1.5f
                touch(MotionEvent.ACTION_MOVE,down,down+30,x=bx+distance,y=by)
                assertEquals(ax+distance,lensFloat(lens,"x"),.01f)
                assertEquals(ax+distance,dragState().targetX,.01f)
                assertEquals(4,events.size);assertTrue(events.last().startsWith("32:"))
                if(!legacy)assertNativeHotspot(lens,ax+distance,ay)
            }
            if(legacy) {
                awaitLegacySettled(lens)
                scenario.onActivity {assertLegacyCenteredHotspot(lens)}
            }
            scenario.onActivity {
                val distance=ViewConfiguration.get(view.context).scaledTouchSlop*1.5f
                touch(MotionEvent.ACTION_UP,down,down+40,x=bx+distance,y=by)
                assertNull(magnifier())
                (field("mRefreshDragMagnifier") as Runnable).run();assertNull(magnifier())
            }
        }
    }

    @Test fun subSlopWhitePointMarksTheClampedSampleAtTheViewportEdge() {
        for(legacy in listOf(false,true)) {
            if(!legacy && android.os.Build.VERSION.SDK_INT<29)continue
            lateinit var lens:Any
            var sampleX=0f;var sampleY=0f;var touchX=0f;var touchY=0f;var down=0L
            scenario.onActivity {
                view.cancelGestureDrag();events.clear();view.setTerminalFit(false);view.setTextSize(8)
                val ax=(view.getPointX(0)+view.getPointX(1))/2f
                val ay=(view.getPointY(0)+view.getPointY(1))/2f
                val base=SystemClock.uptimeMillis();down=base+50
                touch(MotionEvent.ACTION_DOWN,base,x=ax,y=ay);touch(MotionEvent.ACTION_UP,base,base+10,x=ax,y=ay)
                touch(MotionEvent.ACTION_DOWN,down,x=ax,y=ay)
                val operationX=dragState().targetX;val operationY=dragState().targetY
                if(legacy)useLegacyLens()
                val delta=ViewConfiguration.get(view.context).scaledTouchSlop*.5f
                touchX=ax-delta;touchY=ay-delta
                touch(MotionEvent.ACTION_MOVE,down,down+10,x=touchX,y=touchY)
                lens=magnifier()!!
                sampleX=(operationX-delta).coerceAtLeast(0f);sampleY=(operationY-delta).coerceAtLeast(0f)
                assertEquals(sampleX,lensFloat(lens,"x"),.01f);assertEquals(sampleY,lensFloat(lens,"y"),.01f)
                assertEquals(operationX,dragState().targetX,.01f);assertEquals(operationY,dragState().targetY,.01f)
                assertEquals(3,events.size)
                if(!legacy)assertNativeHotspot(lens,sampleX,sampleY)
            }
            if(legacy) {
                awaitLegacySettled(lens)
                scenario.onActivity {assertLegacyOriginHotspot(lens,sampleX,sampleY)}
            }
            scenario.onActivity {
                touch(MotionEvent.ACTION_UP,down,down+20,x=touchX,y=touchY)
                assertEquals("0:0,0:false",events.last());assertNull(magnifier())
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
