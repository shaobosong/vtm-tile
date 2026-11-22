package io.vtm.tile

import org.junit.Assert.*
import org.junit.Test

class TrackpadStateTest {
    private class Replay : TrackpadState.Output {
        data class Mouse(val button: Int, val x: Float, val y: Float, val pressed: Boolean)
        val events = mutableListOf<Mouse>()
        val scales = mutableListOf<Float>()
        val scaleLifecycle = mutableListOf<String>()
        val dragging = mutableListOf<Boolean>()
        var cancels = 0
        val state = TrackpadState(8f, 40f, 500, 300, this).apply { resize(400f, 200f); cellWidth = 10f; cellHeight = 20f }
        fun p(x: Float, y: Float = 30f, id: Int = 0) = TrackpadState.Point(id, x, y)
        fun down(time: Long = 0) = state.down(p(30f), time)
        fun pair() { down(); state.addFinger(listOf(p(30f), p(70f, id = 1))) }
        fun movePair(dx: Float, dy: Float = 0f) = state.move(listOf(p(30f + dx, 30f + dy), p(70f + dx, 30f + dy, 1)), 100)
        override fun pointer(x: Float, y: Float) = Unit
        override fun mouse(button: Int, x: Float, y: Float, pressed: Boolean) { events.add(Mouse(button, x, y, pressed)) }
        override fun cancelMouse() { cancels++ }
        override fun scale(factor: Float) { scales.add(factor);scaleLifecycle.add("scale") }
        override fun scaleBegin() { scaleLifecycle.add("begin") }
        override fun scaleEnd() { scaleLifecycle.add("end") }
        override fun dragging(active: Boolean) { dragging.add(active) }
        fun codes() = events.map { it.button }
    }

    @Test fun traditionalDirectionReversesEveryWheelCodeWithoutChangingAxisOrFractions() {
        for (direction in TrackpadScrollDirection.entries) {
            val r = Replay(); r.state.scrollDirection = direction; r.pair()
            r.movePair(-15f); r.movePair(-21f, -40f); r.movePair(0f, -80f)
            assertEquals(listOf(67, 67, 66, 66).map(direction::wheel), r.codes())
            val vertical = Replay(); vertical.state.scrollDirection = direction; vertical.pair()
            vertical.movePair(0f, -25f); vertical.movePair(0f, -41f); vertical.movePair(0f, 0f)
            assertEquals(listOf(65, 65, 64, 64).map(direction::wheel), vertical.codes())
            assertTrue(r.dragging.isEmpty());assertTrue(vertical.dragging.isEmpty())
        }
    }

    @Test fun dragCallbacksStartWithoutMotionAndEveryReleasePathClearsOnce() {
        for (ending in listOf("up", "cancel", "multitouch", "new-down")) {
            val r = Replay(); r.down(); r.state.longPress(500)
            assertTrue(r.state.isDragging); assertEquals(listOf(true), r.dragging)
            when (ending) {
                "up" -> r.state.lift(600, true)
                "cancel" -> r.state.cancel()
                "multitouch" -> r.state.addFinger(listOf(r.p(30f), r.p(70f, id = 1)))
                else -> r.down(1000)
            }
            assertFalse(r.state.isDragging); r.state.cancel()
            assertEquals(listOf(true, false), r.dragging)
        }
    }

    @Test fun ordinaryClickAndRightTapDoNotAnnounceDragButSecondTapHoldDoes() {
        val r = Replay(); r.down(); r.state.lift(40, true)
        assertTrue(r.dragging.isEmpty())
        r.down(100); assertEquals(listOf(true), r.dragging)
        r.state.lift(150, true); assertEquals(listOf(true, false), r.dragging)
        val pair = Replay(); pair.pair(); pair.state.lift(100, false)
        assertTrue(pair.dragging.isEmpty())
    }

    @Test fun movementIsRelativeAndLiftingRepositionsFingerWithoutClicking() {
        val r = Replay(); r.down()
        r.state.move(listOf(r.p(50f, 40f)), 100)
        assertEquals(220f, r.state.x); assertEquals(110f, r.state.y)
        r.state.lift(120, true)
        r.state.down(r.p(300f, 160f), 1000)
        r.state.move(listOf(r.p(280f, 150f)), 1100)
        r.state.lift(1120, true)
        assertEquals(200f, r.state.x); assertEquals(100f, r.state.y)
        assertEquals(listOf(32, 32), r.codes())
    }

    @Test fun smallJitterRemainsAClickAtThePointerAndDoubleClickBalancesEdges() {
        val r = Replay(); r.down()
        r.state.move(listOf(r.p(32f)), 20); r.state.lift(40, true)
        r.state.down(r.p(31f), 100); r.state.lift(150, true)
        assertEquals(listOf(0, 0, 0, 0), r.codes())
        assertEquals(listOf(true, false, true, false), r.events.map { it.pressed })
        assertTrue(r.events.all { it.x == 200f && it.y == 100f })
    }

    @Test fun longPressAndSecondTapBothSupportLeftDrag() {
        for (double in listOf(false, true)) {
            val r = Replay()
            if (double) { r.down(); r.state.lift(40, true); r.events.clear(); r.down(100) }
            else { r.down(); r.state.longPress(500) }
            r.state.move(listOf(r.p(60f)), 650); r.state.lift(700, true)
            assertEquals(listOf(0, 32, 0), r.codes())
            assertEquals(listOf(true, true, false), r.events.map { it.pressed })
            assertEquals(230f, r.events.last().x)
        }
    }

    @Test fun lateMovingFrameCannotCreateLongPress() {
        val r = Replay(); r.down(); r.state.move(listOf(r.p(70f)), 800); r.state.longPress(900); r.state.lift(950, true)
        assertEquals(listOf(32), r.codes())
    }

    @Test fun pairTapIsRightClickAndRemainingFingerIsSuppressed() {
        val r = Replay(); r.pair(); r.state.lift(100, false)
        r.state.move(listOf(r.p(200f)), 120); r.state.lift(150, true)
        assertEquals(listOf(2, 2), r.codes())
        assertEquals(listOf(true, false), r.events.map { it.pressed })
        assertEquals(200f, r.state.x)
    }

    @Test fun addingFingerToDragReleasesLeftWithoutRightClick() {
        val r = Replay(); r.down(); r.state.longPress(500)
        r.state.addFinger(listOf(r.p(30f), r.p(70f, id = 1))); r.state.lift(510, false); r.state.lift(530, true)
        assertEquals(listOf(0, 0), r.codes()); assertFalse(r.events.last().pressed)
    }

    @Test fun horizontalWheelAccumulatesFractionsReversesAndLocksAxis() {
        val r = Replay(); r.pair()
        r.movePair(-15f); r.movePair(-19f); r.movePair(-21f, -40f); r.movePair(0f, -80f)
        assertEquals(listOf(67, 67, 66, 66), r.codes())
        assertTrue(r.events.all { it.x == 200f && it.y == 100f })
        r.state.lift(200, false); r.state.lift(250, true)
        assertEquals(4, r.events.size)
    }

    @Test fun equalTranslationLocksVerticalAndNewGestureDropsRemainder() {
        val r = Replay(); r.pair(); r.movePair(-25f, -25f)
        assertEquals(listOf(65), r.codes())
        r.state.lift(200, false); r.state.lift(210, true)
        r.events.clear(); r.pair(); r.movePair(0f, -16f)
        assertTrue(r.events.isEmpty())
    }

    @Test fun pinchCannotScrollAndScrollCannotBecomePinch() {
        val r = Replay(); r.pair()
        r.state.move(listOf(r.p(20f), r.p(80f, id = 1)), 100)
        r.movePair(-50f)
        assertEquals(2, r.scales.size); assertEquals(1.5f, r.scales.first())
        assertTrue(r.events.isEmpty())
        val scroll = Replay(); scroll.pair(); scroll.movePair(-20f)
        scroll.state.move(listOf(scroll.p(-40f), scroll.p(80f, id = 1)), 110)
        assertTrue(scroll.scales.isEmpty()); assertTrue(scroll.events.all { it.button in 66..67 })
        assertTrue(scroll.scaleLifecycle.isEmpty())
    }

    @Test fun everyPinchTerminationEndsExactlyOnceAndTheNextGestureStartsFresh() {
        for(ending in listOf("lift","cancel","third-finger","new-down","lost-pointer")) {
            val r=Replay();r.pair()
            r.state.move(listOf(r.p(20f),r.p(80f,id=1)),100)
            assertEquals(listOf("begin","scale"),r.scaleLifecycle)
            when(ending) {
                "lift" -> { r.state.lift(200,false);r.state.lift(220,true) }
                "cancel" -> r.state.cancel()
                "third-finger" -> r.state.addFinger(listOf(r.p(20f),r.p(80f,id=1),r.p(100f,id=2)))
                "new-down" -> r.down(250)
                "lost-pointer" -> r.state.move(listOf(r.p(20f),r.p(80f,id=3)),200)
            }
            r.state.cancel();r.state.cancel()
            assertEquals(ending,listOf("begin","scale","end"),r.scaleLifecycle)
            r.pair();r.state.move(listOf(r.p(20f),r.p(80f,id=1)),300)
            assertEquals(listOf("begin","scale","end","begin","scale"),r.scaleLifecycle)
        }
    }

    @Test fun pointerIdsCanReorderWithoutChangingPinchOrScroll() {
        val r = Replay(); r.pair()
        r.state.move(listOf(r.p(50f, id = 1), r.p(10f)), 100)
        assertEquals(listOf(67, 67), r.codes())
    }

    @Test fun thirdFingerAndCancellationSuppressEverythingUntilNewDown() {
        val r = Replay(); r.pair()
        r.state.addFinger(listOf(r.p(30f), r.p(70f, id = 1), r.p(100f, id = 2)))
        r.movePair(-80f); r.state.lift(100, false); r.state.lift(110, true)
        assertTrue(r.events.isEmpty())
        r.down(1000); r.state.longPress(1500); r.state.cancel(); r.state.cancel()
        r.state.lift(1600, true); assertEquals(1, r.cancels)
        assertEquals(listOf(0), r.codes())
        r.down(2000); r.state.lift(2050, true)
        assertEquals(listOf(0, 0, 0), r.codes())
    }

    @Test fun resizeClampsPointerAndFingerMovementCanRecoverFromEdges() {
        val r = Replay(); r.down(); r.state.move(listOf(r.p(1000f, -1000f)), 100)
        assertEquals(399f, r.state.x); assertEquals(0f, r.state.y)
        r.state.move(listOf(r.p(990f, -990f)), 110)
        assertEquals(389f, r.state.x); assertEquals(10f, r.state.y)
        r.state.resize(100f, 5f)
        assertEquals(99f, r.state.x); assertEquals(4f, r.state.y)
    }

    @Test fun longPairHoldDoesNotClickAndSmallSpanDoesNotDivideByZero() {
        val r = Replay(); r.pair(); r.state.lift(600, false); assertTrue(r.events.isEmpty())
        r.state.lift(610, true); r.down(1000)
        r.state.addFinger(listOf(r.p(30f), r.p(30f, id = 1)))
        r.state.move(listOf(r.p(30f), r.p(70f, id = 1)), 1100)
        assertTrue(r.scales.isEmpty())
    }
}
