package io.vtm.tile

import kotlin.math.abs
import kotlin.math.hypot

/** Gesture logic independent of Android, with pointer IDs retained across multi-touch frames. */
internal class TrackpadState(
    private val slop: Float,
    private val doubleSlop: Float,
    private val longTimeout: Long,
    private val doubleTimeout: Long,
    private val output: Output
) {
    data class Point(val id: Int, val x: Float, val y: Float)
    interface Output {
        fun pointer(x: Float, y: Float)
        fun mouse(button: Int, x: Float, y: Float, pressed: Boolean)
        fun cancelMouse()
        fun scale(factor: Float)
        fun scaleBegin() {}
        fun scaleEnd() {}
        fun dragging(active: Boolean) {}
    }
    private enum class Gesture { IDLE, SINGLE, PAIR, SCROLL_X, SCROLL_Y, SCALE, SUPPRESSED }
    private var gesture = Gesture.IDLE
    var x = 0f; private set
    var y = 0f; private set
    private var width = 0f
    private var height = 0f
    private var initialized = false
    private var start = Point(0, 0f, 0f)
    private var previous = start
    private var downTime = 0L
    private var moved = false
    private var leftDown = false
    val isDragging get() = leftDown
    var scrollDirection = TrackpadScrollDirection.NATURAL
    private var lastTap: Point? = null
    private var lastTapTime = Long.MIN_VALUE
    private var pairStart = emptyList<Point>()
    private var pairCenter = start
    private var pairSpan = 0f
    private var scaleSpan = 0f
    private var rightEligible = false
    private var remainder = 0f
    var cellWidth = 1f
    var cellHeight = 1f

    fun resize(width: Float, height: Float) {
        if (width <= 0f || height <= 0f) return
        this.width = width; this.height = height
        if (!initialized) { x = width / 2; y = height / 2; initialized = true }
        x = x.coerceIn(0f, (width - 1).coerceAtLeast(0f))
        y = y.coerceIn(0f, (height - 1).coerceAtLeast(0f))
        output.pointer(x, y)
    }

    fun down(point: Point, time: Long) {
        endScale()
        release()
        gesture = Gesture.SINGLE
        start = point; previous = point; downTime = time; moved = false
        val tap = lastTap
        if (tap != null && time - lastTapTime in 0..doubleTimeout && distance(tap, point) <= doubleSlop) {
            press()
        }
        lastTap = null
    }

    fun longPress(time: Long) {
        if (gesture == Gesture.SINGLE && !moved && !leftDown && time - downTime >= longTimeout) press()
    }

    fun addFinger(points: List<Point>) {
        val eligible = gesture == Gesture.SINGLE && !moved && !leftDown &&
            points.firstOrNull { it.id == start.id }?.let { distance(start, it) <= slop } == true
        release()
        lastTap = null
        if (points.size != 2 || gesture != Gesture.SINGLE) { suppress(); return }
        gesture = Gesture.PAIR
        pairStart = points.toList()
        pairCenter = center(points)
        pairSpan = distance(points[0], points[1])
        scaleSpan = pairSpan
        rightEligible = eligible
        remainder = 0f
    }

    fun move(points: List<Point>, time: Long) {
        when (gesture) {
            Gesture.SINGLE -> {
                val point = points.singleOrNull()?.takeIf { it.id == start.id } ?: run { suppress(); return }
                // A delayed frame cannot turn movement into a long press.
                if (distance(start, point) > slop) moved = true
                if (moved || leftDown) {
                    x = (x + point.x - previous.x).coerceIn(0f, (width - 1).coerceAtLeast(0f))
                    y = (y + point.y - previous.y).coerceIn(0f, (height - 1).coerceAtLeast(0f))
                    previous = point
                    output.pointer(x, y)
                    output.mouse(32, x, y, true)
                } else longPress(time)
            }
            Gesture.PAIR, Gesture.SCROLL_X, Gesture.SCROLL_Y, Gesture.SCALE -> movePair(points)
            else -> Unit
        }
    }

    private fun movePair(points: List<Point>) {
        if (points.size != 2 || points.map { it.id }.toSet() != pairStart.map { it.id }.toSet()) { suppress(); return }
        val current = center(points)
        val span = distance(points[0], points[1])
        if (points.any { p -> distance(pairStart.first { it.id == p.id }, p) > slop }) rightEligible = false
        if (gesture == Gesture.PAIR) {
            val dx = current.x - pairCenter.x; val dy = current.y - pairCenter.y
            if (pairSpan > 0f && abs(span - pairSpan) > slop && abs(span / pairSpan - 1f) > .1f) {
                gesture = Gesture.SCALE; rightEligible = false
                output.scaleBegin()
            } else if (hypot(dx, dy) > slop) {
                gesture = if (abs(dx) > abs(dy)) Gesture.SCROLL_X else Gesture.SCROLL_Y
                rightEligible = false
            }
        }
        when (gesture) {
            Gesture.SCALE -> {
                if (scaleSpan > 0f && span > 0f) output.scale(span / scaleSpan)
                scaleSpan = span
            }
            Gesture.SCROLL_X, Gesture.SCROLL_Y -> {
                val horizontal = gesture == Gesture.SCROLL_X
                remainder -= if (horizontal) current.x - pairCenter.x else current.y - pairCenter.y
                val unit = (if (horizontal) cellWidth else cellHeight).coerceAtLeast(1f)
                val steps = (remainder / unit).toInt()
                remainder -= steps * unit
                val button = if (horizontal) { if (steps > 0) 67 else 66 } else { if (steps > 0) 65 else 64 }
                repeat(abs(steps)) { output.mouse(scrollDirection.wheel(button), x, y, true) }
                pairCenter = current
            }
            else -> Unit
        }
    }

    /** Called on the first lift of a pair; the remaining finger is suppressed until all lift. */
    fun lift(time: Long, final: Boolean) {
        endScale()
        when (gesture) {
            Gesture.SINGLE -> {
                if (final) {
                    longPress(time)
                    if (leftDown) release()
                    else if (!moved) { click(0); lastTap = start; lastTapTime = time }
                }
            }
            Gesture.PAIR -> if (rightEligible && time - downTime < longTimeout) click(2)
            else -> Unit
        }
        release()
        gesture = if (final) Gesture.IDLE else Gesture.SUPPRESSED
    }

    fun cancel() {
        endScale()
        if (leftDown) { output.cancelMouse(); leftDown = false; output.dragging(false) }
        gesture = Gesture.SUPPRESSED
        lastTap = null; rightEligible = false; remainder = 0f
    }

    private fun endScale() { if(gesture==Gesture.SCALE)output.scaleEnd() }
    private fun suppress() { endScale(); release(); gesture = Gesture.SUPPRESSED; lastTap = null; rightEligible = false }
    private fun press() { leftDown = true; output.mouse(0, x, y, true); output.dragging(true) }
    private fun release() { if (leftDown) { output.mouse(0, x, y, false); leftDown = false; output.dragging(false) } }
    private fun click(button: Int) { output.mouse(button, x, y, true); output.mouse(button, x, y, false) }
    private fun distance(a: Point, b: Point) = hypot(a.x - b.x, a.y - b.y)
    private fun center(points: List<Point>) = Point(-1, (points[0].x + points[1].x) / 2, (points[0].y + points[1].y) / 2)
}
