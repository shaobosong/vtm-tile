package io.vtm.tile

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.ActionMode
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.PopupWindow
import androidx.activity.ComponentActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.termux.terminal.TerminalEmulator
import com.termux.terminal.TerminalOutput
import com.termux.view.TerminalView as TermuxView
import com.termux.view.textselection.TextSelectionCursorController
import com.termux.view.textselection.TextSelectionHandleView
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Attached Views only. No workspace, SSH connection, TerminalSession or native process. */
class DirectVtViewRegressionTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private class SelectionHost(context: Context) : FrameLayout(context) {
        var selectionCallback: ActionMode.Callback2? = null
        override fun startActionModeForChild(originalView: View, callback: ActionMode.Callback, type: Int): ActionMode? {
            selectionCallback = callback as? ActionMode.Callback2
            return super.startActionModeForChild(originalView, callback, type)
        }
    }

    private fun emulator(grid: DirectVtScreen): TerminalEmulator {
        val output = object : TerminalOutput() {
            override fun write(data: ByteArray, offset: Int, count: Int) = Unit
            override fun titleChanged(old: String?, new: String?) = Unit
            override fun onCopyTextToClipboard(text: String) = Unit
            override fun onPasteTextFromClipboard() = Unit
            override fun onBell() = Unit
            override fun onColorsChanged() = Unit
        }
        return TerminalEmulator(output, grid.columns, grid.rows, 10, 20, grid.rows, TermuxCallbacks()).also {
            it.setDirectScreen(grid)
        }
    }

    private val input = object : TermuxView.DirectInput {
        override fun text(cp: Int, ctrl: Boolean, alt: Boolean, shift: Boolean) = Unit
        override fun key(code: Int, modifiers: Int) = Unit
        override fun mouse(button: Int, x: Int, y: Int, pressed: Boolean) = Unit
        override fun cancelMouse() = Unit
        override fun resize(columns: Int, rows: Int) = Unit
        override fun paste(text: String) = Unit
    }

    private fun grid(blocks: Boolean = false): DirectVtScreen {
        val columns = if (blocks) 7 else 8
        val rows = if (blocks) 5 else 4
        val n = columns * rows
        return DirectVtScreen(columns, rows,
            Array(n) { if (blocks) "█" else when (it) { 10 -> "a"; 11 -> "b"; 20, 21 -> "中"; else -> "" } },
            IntArray(n) { Color.CYAN }, IntArray(n) { Color.rgb(40, 20, 70) }, IntArray(n),
            IntArray(n) { if (!blocks && it in 20..21) 2 else 1 }, IntArray(n) { 1 },
            IntArray(n) { if (!blocks && it == 21) 2 else 1 }, IntArray(n) { 1 })
    }

    private fun attach(activity: ComponentActivity, grid: DirectVtScreen): Pair<SelectionHost, TermuxView> {
        val host = SelectionHost(activity)
        activity.addContentView(host, ViewGroup.LayoutParams(-1, -1))
        val view = TermuxView(activity, null).apply {
            isFocusable = true
            isFocusableInTouchMode = true
            setTerminalViewClient(TermuxCallbacks())
            setTextSize(27)
            setTerminalFit(true)
            attachDirectScreen(emulator(grid), input)
        }
        // A nonzero host offset catches accidental local/window coordinate mixing.
        host.addView(view, FrameLayout.LayoutParams(257, 239).apply { leftMargin = 31; topMargin = 47 })
        return host to view
    }

    private fun field(target: Any, name: String): Any? {
        var type: Class<*>? = target.javaClass
        while (type != null) {
            try { return type.getDeclaredField(name).apply { isAccessible = true }.get(target) }
            catch (_: NoSuchFieldException) { type = type.superclass }
        }
        error("Missing field $name")
    }

    private fun handles(view: TermuxView): List<TextSelectionHandleView> {
        val controller = field(view, "mTextSelectionCursorController")!!
        return listOf("mStartHandle", "mEndHandle").map { field(controller, it) as TextSelectionHandleView }
    }

    private fun selectBeforeFirstPopupLayout(view: TermuxView) {
        val time = SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(time, time, MotionEvent.ACTION_DOWN,
            view.getPointX(2) + 3f, view.getPointY(1) + 3f, 0)
        try { view.startTextSelectionMode(event) } finally { event.recycle() }
        assertTrue(view.isSelectingText)
        // Reproduce the render/update between showAtLocation and popup's first layout.
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        bitmap.recycle()
        for (handle in handles(view)) {
            val popup = field(handle, "mHandle") as PopupWindow
            assertTrue(popup.isShowing)
            assertEquals(handle.handleWidth, popup.width)
            assertEquals(handle.handleHeight, popup.height)
            assertTrue(popup.width > 0 && popup.height > 0)
        }
    }

    private fun assertVisibleHandles(view: TermuxView) {
        for (handle in handles(view)) {
            assertTrue(handle.isShowing)
            assertEquals(handle.handleWidth, handle.width)
            assertEquals(handle.handleHeight, handle.height)
            val bounds = Rect()
            assertTrue("Handle must have visible pixels after layout", handle.getGlobalVisibleRect(bounds))
            assertTrue(bounds.width() > 0 && bounds.height() > 0)
        }
    }

    @Test fun firstSelectionHasSizedVisibleHandlesAcrossDragCancelResizeAndDetach() {
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            lateinit var host: SelectionHost
            lateinit var view: TermuxView
            scenario.onActivity { (attach(it, grid())).also { pair -> host = pair.first; view = pair.second } }
            instrumentation.waitForIdleSync()
            scenario.onActivity { selectBeforeFirstPopupLayout(view) }
            instrumentation.waitForIdleSync()
            scenario.onActivity {
                assertVisibleHandles(view)
                val controller = field(view, "mTextSelectionCursorController") as TextSelectionCursorController
                val content = Rect()
                host.selectionCallback!!.onGetContentRect(controller.actionMode, view, content)
                assertEquals(view.getPointX(2), content.left)
                assertEquals(view.getPointX(4), content.right)
                assertEquals(view.getPointY(1), content.top)
                val end = handles(view)[1]
                val now = SystemClock.uptimeMillis()
                val dx = (view.getPointX(5) - view.getPointX(4)).toFloat()
                val dy = 1f + end.handleHeight * .3f // Compensate the handle's finger offset.
                for ((index, action) in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP).withIndex()) {
                    val touch = MotionEvent.obtain(now, now + index * 16L, action,
                        if (index == 0) 0f else dx, if (index == 0) 0f else dy, 0)
                    try { assertTrue(end.onTouchEvent(touch)) } finally { touch.recycle() }
                }
                assertFalse(end.isDragging)
                val selectors = IntArray(4)
                controller.getSelectors(selectors)
                // End in the second fragment of 中: expand to the whole wide character.
                assertEquals(5, selectors[3])
                host.selectionCallback!!.onGetContentRect(controller.actionMode, view, content)
                assertEquals(0, content.left)
                assertEquals(view.width, content.right)
                view.stopTextSelectionMode(true)
                assertFalse(view.isSelectingText)
                assertTrue(handles(view).none { it.isShowing })
                selectBeforeFirstPopupLayout(view)
                // IME/viewport resize does not replace the emulator or selection buffer.
                view.layoutParams = (view.layoutParams as FrameLayout.LayoutParams).apply { width = 251; height = 193 }
            }
            instrumentation.waitForIdleSync()
            scenario.onActivity {
                assertVisibleHandles(view)
                view.setTerminalFit(false)
                view.setTerminalFit(true)
                val oldHandles = handles(view)
                host.removeView(view)
                assertFalse(view.isSelectingText)
                assertTrue(oldHandles.none { it.isShowing })
                (host.parent as ViewGroup).removeView(host)
            }
        }
    }

    @Test @SdkSuppress(minSdkVersion = 29)
    fun hardwareCanvasBlocksCoverNonDivisibleViewport() {
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            lateinit var host: SelectionHost
            lateinit var view: TermuxView
            scenario.onActivity { attach(it, grid(true)).also { pair -> host = pair.first; view = pair.second } }
            instrumentation.waitForIdleSync()
            for (size in listOf(16, 27, 37)) {
                val committed = CountDownLatch(1)
                scenario.onActivity {
                    assertTrue("This regression must exercise the GPU canvas", view.isHardwareAccelerated)
                    view.setTextSize(size)
                    view.viewTreeObserver.registerFrameCommitCallback { committed.countDown() }
                    view.invalidate()
                }
                assertTrue("GPU frame was not committed", committed.await(5, TimeUnit.SECONDS))
                val copied = CountDownLatch(1)
                var result = -1
                val bitmap = Bitmap.createBitmap(257, 239, Bitmap.Config.ARGB_8888)
                scenario.onActivity { activity ->
                    val location = IntArray(2)
                    view.getLocationInWindow(location)
                    val rect = Rect(location[0], location[1], location[0] + view.width, location[1] + view.height)
                    PixelCopy.request(activity.window, rect, bitmap, { result = it; copied.countDown() }, Handler(Looper.getMainLooper()))
                }
                assertTrue(copied.await(5, TimeUnit.SECONDS))
                assertEquals(PixelCopy.SUCCESS, result)
                for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) {
                    assertEquals("GPU seam size=$size at $x,$y", Color.CYAN, bitmap.getPixel(x, y))
                }
                bitmap.recycle()
            }
            scenario.onActivity { (host.parent as ViewGroup).removeView(host) }
        }
    }
}
