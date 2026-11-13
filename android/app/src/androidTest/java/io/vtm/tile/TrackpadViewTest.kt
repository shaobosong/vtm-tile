package io.vtm.tile

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.test.platform.app.InstrumentationRegistry
import com.termux.terminal.TerminalEmulator
import com.termux.terminal.TerminalOutput
import org.junit.Assert.*
import org.junit.Test
import com.termux.view.TerminalView as TermuxView

/** View/input replay only: no SSH connection, JNI client or workspace process. */
class TrackpadViewTest {
    private class Replay(mode: TerminalInputMode = TerminalInputMode.TRACKPAD) {
        data class Mouse(val button: Int, val x: Int, val y: Int, val pressed: Boolean)
        val events = mutableListOf<Mouse>()
        var cancels = 0
        var scaled = 1f
        val view = TermuxView(InstrumentationRegistry.getInstrumentation().targetContext, null)
        val controller = TrackpadController(view, {}, { scaled *= it })
        var time = SystemClock.uptimeMillis()
        var downTime = time
        init {
            val client = TermuxCallbacks()
            val output = object : TerminalOutput() {
                override fun write(data: ByteArray, offset: Int, count: Int) = fail("Unexpected ANSI output")
                override fun titleChanged(old: String?, new: String?) = Unit
                override fun onCopyTextToClipboard(text: String) = Unit
                override fun onPasteTextFromClipboard() = Unit
                override fun onBell() = Unit
                override fun onColorsChanged() = Unit
            }
            view.setTerminalViewClient(client); view.setTextSize(20)
            view.mEmulator = TerminalEmulator(output, 40, 10, 10, 20, 100, client)
            view.directInput = object : TermuxView.DirectInput {
                override fun mouse(button: Int, x: Int, y: Int, pressed: Boolean) { events.add(Mouse(button, x, y, pressed)) }
                override fun cancelMouse() { cancels++ }
                override fun text(cp: Int, ctrl: Boolean, alt: Boolean, shift: Boolean) = fail("Unexpected text")
                override fun key(code: Int, mods: Int) = fail("Unexpected key")
                override fun paste(text: String) = fail("Unexpected paste")
                override fun resize(columns: Int, rows: Int) = Unit
            }
            view.setTerminalFit(true); view.layout(0, 0, 400, 200)
            controller.configure(mode, true)
        }
        fun touch(action: Int, vararg xy: Pair<Float, Float>, mouse: Boolean = false): Boolean {
            time += 30
            if (action == MotionEvent.ACTION_DOWN) downTime = time
            val props = Array(xy.size) { index -> MotionEvent.PointerProperties().apply { id = index; toolType = if (mouse) MotionEvent.TOOL_TYPE_MOUSE else MotionEvent.TOOL_TYPE_FINGER } }
            val coords = Array(xy.size) { index -> MotionEvent.PointerCoords().apply { x = xy[index].first; y = xy[index].second; pressure = 1f; size = 1f } }
            val event = MotionEvent.obtain(downTime, time, action, xy.size, props, coords, 0, 0, 1f, 1f, 0, 0, if (mouse) InputDevice.SOURCE_MOUSE else InputDevice.SOURCE_TOUCHSCREEN, 0)
            return try { controller.touch(event) } finally { event.recycle() }
        }
        fun point(x: Float, y: Float = 30f) = x to y
        fun pair() {
            touch(MotionEvent.ACTION_DOWN, point(30f))
            touch(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), point(30f), point(90f))
        }
        fun cursorBitmap() = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888).also { controller.draw(Canvas(it)) }
    }

    private fun onMain(block: () -> Unit) = InstrumentationRegistry.getInstrumentation().runOnMainSync(block)

    @Test fun firstEnableCentersInCurrentViewportAndModeToggleRetainsPosition() = onMain {
        val r = Replay(TerminalInputMode.DIRECT)
        try {
            r.controller.updateGeometry()
            r.view.layout(0, 0, 600, 300)
            r.controller.configure(TerminalInputMode.TRACKPAD, true)
            r.touch(MotionEvent.ACTION_DOWN, r.point(20f)); r.touch(MotionEvent.ACTION_UP, r.point(20f))
            assertEquals(20,r.events.last().x);assertEquals(5,r.events.last().y)
            r.time += 1000
            r.touch(MotionEvent.ACTION_DOWN, r.point(20f));r.touch(MotionEvent.ACTION_MOVE, r.point(50f));r.touch(MotionEvent.ACTION_UP,r.point(50f))
            r.controller.configure(TerminalInputMode.DIRECT,true);r.controller.configure(TerminalInputMode.TRACKPAD,true)
            r.touch(MotionEvent.ACTION_DOWN,r.point(20f));r.touch(MotionEvent.ACTION_UP,r.point(20f))
            assertEquals(22,r.events.last().x);assertEquals(5,r.events.last().y)
        } finally { r.controller.cancel() }
    }

    @Test fun relativeMovementClickAndCursorShareFittedCoordinates() = onMain {
        val r = Replay()
        try {
            r.touch(MotionEvent.ACTION_DOWN, r.point(20f))
            r.touch(MotionEvent.ACTION_MOVE, r.point(60f, 50f))
            r.touch(MotionEvent.ACTION_UP, r.point(60f, 50f))
            r.time += 1000
            r.touch(MotionEvent.ACTION_DOWN, r.point(10f))
            r.touch(MotionEvent.ACTION_UP, r.point(10f))
            assertTrue(r.events.all { it.x == 24 && it.y == 6 })
            assertEquals(listOf(0, 0), r.events.takeLast(2).map { it.button })
            val bitmap = r.cursorBitmap()
            try { assertTrue(Color.alpha(bitmap.getPixel(241, 122)) > 0) } finally { bitmap.recycle() }
        } finally { r.controller.cancel() }
    }

    @Test fun rightClickAndScrollStayAtCursorAndNeverLeakSingleFingerInput() = onMain {
        val r = Replay()
        try {
            r.pair()
            r.touch(MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), r.point(30f), r.point(90f))
            r.touch(MotionEvent.ACTION_MOVE, r.point(120f))
            r.touch(MotionEvent.ACTION_UP, r.point(120f))
            assertEquals(listOf(2, 2), r.events.map { it.button })
            r.events.clear(); r.time += 1000; r.pair()
            r.touch(MotionEvent.ACTION_MOVE, r.point(-30f), r.point(30f))
            r.touch(MotionEvent.ACTION_CANCEL, r.point(-30f), r.point(30f))
            assertTrue(r.events.isNotEmpty()); assertTrue(r.events.all { it.button == 67 && it.x == 20 && it.y == 5 })
        } finally { r.controller.cancel() }
    }

    @Test fun pinchIsExclusiveAndPhysicalMousePassesThroughAndHidesCursor() = onMain {
        val r = Replay()
        try {
            r.pair()
            r.touch(MotionEvent.ACTION_MOVE, r.point(0f), r.point(120f))
            assertEquals(2f, r.scaled); assertTrue(r.events.isEmpty())
            assertFalse(r.touch(MotionEvent.ACTION_DOWN, r.point(20f), mouse = true))
            val bitmap = r.cursorBitmap()
            try { assertEquals(0, bitmap.getPixel(201, 102)) } finally { bitmap.recycle() }
            r.touch(MotionEvent.ACTION_DOWN, r.point(20f))
            val visible = r.cursorBitmap()
            try { assertTrue(Color.alpha(visible.getPixel(201, 102)) > 0) } finally { visible.recycle() }
        } finally { r.controller.cancel() }
    }

    @Test fun cancellationAndModeChangeReleaseSecondTapDrag() = onMain {
        val r = Replay()
        try {
            r.touch(MotionEvent.ACTION_DOWN, r.point(20f)); r.touch(MotionEvent.ACTION_UP, r.point(20f))
            r.touch(MotionEvent.ACTION_DOWN, r.point(20f))
            assertTrue(r.events.last().pressed)
            r.controller.configure(TerminalInputMode.DIRECT, true)
            assertEquals(1, r.cancels)
            assertFalse(r.touch(MotionEvent.ACTION_MOVE, r.point(80f)))
            r.controller.cancel(); assertEquals(1, r.cancels)
        } finally { r.controller.cancel() }
    }

    @Test fun unfittedCoordinatesFollowRendererAfterFontAndViewportChanges() = onMain {
        val r = Replay()
        try {
            r.view.setTerminalFit(false)
            r.controller.configure(TerminalInputMode.TRACKPAD, false)
            r.view.setTextSize(24); r.controller.updateGeometry()
            r.touch(MotionEvent.ACTION_DOWN, r.point(20f)); r.touch(MotionEvent.ACTION_UP, r.point(20f))
            val bitmap = r.cursorBitmap()
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            val first = pixels.indexOfFirst { Color.alpha(it) > 0 }
            bitmap.recycle()
            assertTrue(first >= 0)
            val x = (first % 400).toFloat(); val y = (first / 400).toFloat()
            val event = MotionEvent.obtain(0, 0, MotionEvent.ACTION_MOVE, x, y, 0)
            val cell = try { r.view.getColumnAndRow(event, false) } finally { event.recycle() }
            // The stroke can extend one density unit above the hotspot.
            assertTrue(kotlin.math.abs(r.events.last().x - cell[0]) <= 1)
            assertTrue(kotlin.math.abs(r.events.last().y - cell[1]) <= 1)
        } finally { r.controller.cancel() }
    }
}
