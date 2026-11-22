package io.vtm.tile

import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.core.graphics.withSave
import kotlinx.coroutines.*
import com.termux.view.TerminalView as TermuxView

/** Application-owned touch routing and cursor. Physical mouse events remain with Termux. */
internal class TrackpadController(
    private val terminal: TermuxView,
    private val invalidate: () -> Unit,
    private val scale: (Float) -> Unit,
    private val scaleBegin: () -> Unit = {},
    private val scaleEnd: () -> Unit = {}
) {
    private val configuration = ViewConfiguration.get(terminal.context)
    private val handler = Handler(Looper.getMainLooper())
    private val longPress = Runnable { state.longPress(SystemClock.uptimeMillis()) }
    private var enabled = false
    private var visible = false
    private var fit = false
    private var accepting = false
    private var geometry = emptyList<Any>()
    private val cursorRenderer = TrackpadCursorRenderer()
    private var settings = TrackpadSettings()
    private val images = TrackpadCursorImages(terminal.context)
    private val imageScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var imageJob: Job? = null
    private var requestedImage: String? = null
    private var bitmap: android.graphics.Bitmap? = null
    private var markerImageJob: Job? = null
    private var requestedMarkerImage: String? = null
    private var markerBitmap: android.graphics.Bitmap? = null
    private val state = TrackpadState(
        configuration.scaledTouchSlop.toFloat(), configuration.scaledDoubleTapSlop.toFloat(),
        ViewConfiguration.getLongPressTimeout().toLong(), ViewConfiguration.getDoubleTapTimeout().toLong(),
        object : TrackpadState.Output {
            override fun pointer(x: Float, y: Float) = invalidate()
            override fun mouse(button: Int, x: Float, y: Float, pressed: Boolean) {
                val emulator = terminal.mEmulator ?: return
                val cell = cellAt(x, y)
                terminal.directInput?.mouse(button, cell[0].coerceIn(0, emulator.mColumns - 1), cell[1].coerceIn(0, emulator.mRows - 1), pressed)
            }
            override fun cancelMouse() { terminal.directInput?.cancelMouse() }
            override fun scale(factor: Float) { scale.invoke(factor); updateGeometry() }
            override fun scaleBegin() = scaleBegin.invoke()
            override fun scaleEnd() = scaleEnd.invoke()
            override fun dragging(active: Boolean) = invalidate()
        }
    )

    fun configure(mode: TerminalInputMode, fit: Boolean, settings: TrackpadSettings = TrackpadSettings()) {
        val value = settings.normalized()
        if (this.settings != value) {
            if (this.settings.scrollDirection != value.scrollDirection) cancel()
            this.settings = value
            state.scrollDirection = value.scrollDirection
            invalidate()
        }
        loadCursor(value.image)
        loadMarker(value.dragMarker.image)
        val next = mode == TerminalInputMode.TRACKPAD
        if (next != enabled || fit != this.fit) {
            cancel()
            terminal.cancelGestureDrag()
            val now = SystemClock.uptimeMillis()
            val event = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, 0f, 0f, 0)
            try { terminal.onTouchEvent(event) } finally { event.recycle() }
            if (next) terminal.stopTextSelectionMode(true)
            enabled = next; this.fit = fit
            visible = next
            updateGeometry()
            invalidate()
        }
    }

    private fun loadCursor(id: String?) {
        if (requestedImage == id) return
        requestedImage = id
        imageJob?.cancel(); bitmap = null
        if (id != null) imageJob = imageScope.launch {
            val loaded = withContext(Dispatchers.IO) { images.load(id) }
            if (requestedImage == id) { bitmap = loaded; invalidate() }
        }
        invalidate()
    }

    private fun loadMarker(id: String?) {
        if (requestedMarkerImage == id) return
        requestedMarkerImage = id
        markerImageJob?.cancel(); markerBitmap = null
        if (id != null) markerImageJob = imageScope.launch {
            val loaded = withContext(Dispatchers.IO) { images.load(id) }
            if (requestedMarkerImage == id) { markerBitmap = loaded; invalidate() }
        }
        invalidate()
    }

    fun attach() { loadCursor(settings.image); loadMarker(settings.dragMarker.image) }

    fun dispose() {
        cancel(); imageJob?.cancel(); markerImageJob?.cancel(); imageScope.coroutineContext.cancelChildren()
        requestedImage = null; bitmap = null; requestedMarkerImage = null; markerBitmap = null
    }

    fun updateGeometry() {
        if (!enabled) return
        val emulator = terminal.mEmulator ?: return
        val renderer = terminal.mRenderer ?: return
        if (terminal.width <= 0 || terminal.height <= 0) return
        val next = listOf(terminal.width, terminal.height, emulator.mColumns, emulator.mRows, renderer, fit)
        if (geometry == next) return
        geometry = next
        state.cellWidth = if (fit) terminal.width / emulator.mColumns.toFloat() else renderer.fontWidth
        state.cellHeight = if (fit) terminal.height / emulator.mRows.toFloat() else renderer.fontLineSpacing.toFloat()
        val width = minOf(terminal.width.toFloat(), state.cellWidth * emulator.mColumns)
        // Use the view's own row mapping, including the unfitted renderer's top offset.
        var height = terminal.height
        if (!fit && cellAt(0f, (height - 1).toFloat())[1] >= emulator.mRows) {
            var low = 0; var high = height
            while (low < high) {
                val middle = (low + high) / 2
                if (cellAt(0f, middle.toFloat())[1] >= emulator.mRows) high = middle else low = middle + 1
            }
            height = low
        }
        state.resize(width, height.toFloat())
    }

    private fun cellAt(x: Float, y: Float): IntArray {
        val event = MotionEvent.obtain(0, 0, MotionEvent.ACTION_MOVE, x, y, 0)
        return try { terminal.getColumnAndRow(event, false) } finally { event.recycle() }
    }

    fun touch(event: MotionEvent): Boolean {
        if (event.isFromSource(InputDevice.SOURCE_MOUSE)) { physicalMouse(); return false }
        if (!enabled || !event.isFromSource(InputDevice.SOURCE_TOUCHSCREEN)) return false
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            terminal.requestFocus()
            terminal.cancelGestureDrag()
            terminal.stopTextSelectionMode(true)
            visible = true; accepting = true
            updateGeometry()
        }
        if (!accepting) return true
        val points = List(event.pointerCount) { TrackpadState.Point(event.getPointerId(it), event.getX(it), event.getY(it)) }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                state.down(points[0], event.eventTime)
                handler.removeCallbacks(longPress)
                handler.postAtTime(longPress, event.downTime + ViewConfiguration.getLongPressTimeout())
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                handler.removeCallbacks(longPress)
                state.addFinger(points)
            }
            MotionEvent.ACTION_MOVE -> {
                updateGeometry()
                state.move(points, event.eventTime)
            }
            MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP -> {
                handler.removeCallbacks(longPress)
                state.move(points, event.eventTime)
                state.lift(event.eventTime, event.actionMasked == MotionEvent.ACTION_UP)
                if (event.actionMasked == MotionEvent.ACTION_UP) accepting = false
            }
            MotionEvent.ACTION_CANCEL -> cancel()
        }
        return true
    }

    fun physicalMouse() {
        cancel()
        if (visible) { visible = false; invalidate() }
    }

    fun cancel() {
        handler.removeCallbacks(longPress)
        state.cancel()
        accepting = false
    }

    fun draw(canvas: Canvas) {
        if (!enabled || !visible || terminal.mEmulator == null || terminal.width <= 0 || terminal.height <= 0) return
        canvas.withSave {
            clipRect(0, 0, terminal.width, terminal.height)
            cursorRenderer.draw(this, state.x, state.y, terminal.resources.displayMetrics.density, settings, bitmap, state.isDragging, markerBitmap)
        }
    }
}
