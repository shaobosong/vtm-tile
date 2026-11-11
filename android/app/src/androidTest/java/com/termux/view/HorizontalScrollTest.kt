package com.termux.view

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.test.platform.app.InstrumentationRegistry
import com.termux.terminal.TerminalEmulator
import com.termux.terminal.TerminalOutput
import io.vtm.tile.TermuxCallbacks
import org.junit.Assert.*
import org.junit.Test

/** Process-free gesture replay; never attaches a terminal session or SSH connection. */
class HorizontalScrollTest {
    private class Replay {
        val events = mutableListOf<List<Int>>()
        val view = TerminalView(InstrumentationRegistry.getInstrumentation().targetContext, null)
        val listener = view.mGestureRecognizer.mListener
        var time = SystemClock.uptimeMillis()
        val output = object : TerminalOutput() {
            override fun write(data: ByteArray, offset: Int, count: Int) = fail("Unexpected ANSI output")
            override fun titleChanged(old: String?, new: String?) {}
            override fun onCopyTextToClipboard(text: String) {}
            override fun onPasteTextFromClipboard() {}
            override fun onBell() {}
            override fun onColorsChanged() {}
        }
        init {
            val client = TermuxCallbacks()
            view.setTerminalViewClient(client)
            view.setTextSize(20)
            view.mEmulator = TerminalEmulator(output, 40, 10, 10, 20, 100, client)
            val enable = "\u001b[?1002h".toByteArray()
            view.mEmulator.append(enable, enable.size)
            view.directInput = object : TerminalView.DirectInput {
                override fun mouse(button: Int, x: Int, y: Int, pressed: Boolean) {
                    assertTrue(pressed)
                    events.add(listOf(button, x, y))
                }
                override fun text(cp: Int, ctrl: Boolean, alt: Boolean, shift: Boolean) = Unit
                override fun key(code: Int, mods: Int) = fail("Unexpected key event")
                override fun cancelMouse() = Unit
                override fun resize(columns: Int, rows: Int) = Unit
                override fun paste(text: String) = Unit
            }
            view.setTerminalFit(true)
            view.layout(0, 0, 400, 200) // 10 px columns, 20 px rows.
            down()
        }
        fun down() { time += 1000; listener.onDown(200f, 100f) }
        fun event(action: Int = MotionEvent.ACTION_MOVE, x: Float = 150f, y: Float = 90f): MotionEvent =
            MotionEvent.obtain(time, time + 100, action, x, y, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
        fun scroll(dx: Float, dy: Float, x: Float = 150f, y: Float = 90f) {
            val e = event(x = x, y = y)
            try { listener.onScroll(e, dx, dy) } finally { e.recycle() }
        }
        fun codes() = events.map { it[0] }
    }

    @Test fun diagonalLocksOneAxisAndHorizontalCannotFlingVertically() = onMain {
        val r = Replay()
        r.scroll(20f, 20f)
        assertEquals(listOf(67, 67), r.codes())
        r.scroll(-10f, 60f, 190f, 20f)
        assertEquals(listOf(67, 67, 66), r.codes())
        assertEquals(1, r.events.map { it.drop(1) }.distinct().size)
        val e = r.event(MotionEvent.ACTION_UP)
        try { r.listener.onFling(e, 1000f, 2000f) } finally { e.recycle() }
        assertTrue(r.view.mScroller.isFinished)
        r.down(); r.events.clear()
        r.scroll(30f, 40f, 190f, 50f)
        r.scroll(60f, -20f, 100f, 90f)
        assertEquals(listOf(65, 65, 64), r.codes())
        r.down(); r.events.clear()
        r.scroll(20f, 20f, 160f, 60f)
        assertEquals(listOf(65), r.codes()) // Tie goes to vertical in pixel space.
    }

    @Test fun fractionalColumnsReverseAndNeverLeakIntoNextGesture() = onMain {
        val r = Replay()
        r.scroll(6f, 0f); assertTrue(r.events.isEmpty())
        r.scroll(6f, 0f); assertEquals(listOf(67), r.codes())
        r.scroll(-12f, 0f); assertEquals(listOf(67, 66), r.codes())
        r.scroll(9f, 0f)
        val e = r.event(MotionEvent.ACTION_UP)
        try { r.listener.onUp(e) } finally { e.recycle() }
        r.down(); r.events.clear(); r.scroll(2f, 0f)
        assertTrue(r.events.isEmpty())
        r.view.setTerminalFit(false); r.view.setTerminalFit(true)
        r.down(); r.scroll(10f, 0f)
        assertEquals(listOf(67), r.codes())
    }

    @Test fun cancelMultitouchAndFocusLossSuppressUntilNextDown() = onMain {
        val r = Replay()
        for (action in listOf(MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN)) {
            r.down(); r.scroll(9f, 0f); r.events.clear()
            val e = r.event(action)
            try { r.view.onTouchEvent(e) } finally { e.recycle() }
            r.scroll(20f, 0f); assertTrue(r.events.isEmpty())
            r.down(); r.scroll(10f, 0f); assertEquals(listOf(67), r.codes())
        }
        r.down(); r.events.clear(); r.view.onWindowFocusChanged(false)
        r.scroll(20f, 0f); assertTrue(r.events.isEmpty())
        r.down(); r.scroll(10f, 0f); assertEquals(listOf(67), r.codes())
        assertNull(r.view.mTermSession)
    }

    @Test fun touchDispatchProducesOnlyHorizontalWheelAndMouseDragStaysMotion() = onMain {
        val r = Replay()
        val start = SystemClock.uptimeMillis()
        for ((action, elapsed, x) in listOf(
            Triple(MotionEvent.ACTION_DOWN, 0L, 200f),
            Triple(MotionEvent.ACTION_MOVE, 100L, 140f),
            Triple(MotionEvent.ACTION_MOVE, 200L, 100f),
            Triple(MotionEvent.ACTION_UP, 300L, 100f))) {
            val e = MotionEvent.obtain(start, start + elapsed, action, x, 100f, 0)
            e.source = InputDevice.SOURCE_TOUCHSCREEN
            try { r.view.onTouchEvent(e) } finally { e.recycle() }
        }
        assertTrue(r.events.isNotEmpty())
        assertTrue(r.codes().all { it == 67 })
        assertTrue(r.view.mScroller.isFinished)
        r.down(); r.events.clear()
        val mouse = r.event().apply { source = InputDevice.SOURCE_MOUSE }
        try { r.listener.onScroll(mouse, 20f, 20f) } finally { mouse.recycle() }
        assertEquals(listOf(32), r.codes())
        r.down(); r.events.clear()
        val disable = "\u001b[?1002l".toByteArray()
        r.view.mEmulator.append(disable, disable.size)
        r.scroll(40f, 0f)
        assertTrue(r.events.isEmpty())
    }

    private fun onMain(block: () -> Unit) =
        InstrumentationRegistry.getInstrumentation().runOnMainSync(block)
}
