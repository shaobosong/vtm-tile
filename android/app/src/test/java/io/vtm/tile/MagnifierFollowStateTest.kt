package io.vtm.tile

import com.termux.view.GestureDragState
import com.termux.view.TapRegion
import org.junit.Assert.*
import org.junit.Test

/** Sampling may move before touch slop; the remotely held operation must not. */
class MagnifierFollowStateTest {
    private class Fixture {
        val events=mutableListOf<String>()
        val state=GestureDragState(8f,40f,500,300){x,y,pressed,moved->
            events.add("$x,$y:${if(moved)"move" else if(pressed)"down" else "up"}")
        }
        val a=TapRegion(30f,20f,40f,30f)
        val b=TapRegion(40f,30f,50f,40f)
        fun first() {state.down(34f,24f,0,a,8f);state.up(34f,24f,20,a)}
        fun second() {first();state.down(45f,35f,100,b,8f)}
    }
    private fun assertSample(state:GestureDragState,x:Float,y:Float) {
        assertEquals(x,state.magnifierX,.0001f);assertEquals(y,state.magnifierY,.0001f)
    }
    private fun assertOperation(state:GestureDragState,x:Float,y:Float) {
        assertEquals(x,state.targetX,.0001f);assertEquals(y,state.targetY,.0001f)
    }

    @Test fun subSlopMotionAndReturnUpdateSamplingWithoutEmittingMouseMoves() {
        val f=Fixture();f.second()
        for((dx,dy) in listOf(.1f to 0f,2f to 1f,-2f to -1f,0f to 0f)) {
            f.state.move(45f+dx,35f+dy)
            assertSample(f.state,35f+dx,25f+dy);assertOperation(f.state,35f,25f)
            assertEquals(3,f.events.size);assertEquals("35.0,25.0:down",f.events.last())
        }
        f.state.up(47f,36f,120,f.b)
        assertEquals("35.0,25.0:up",f.events.last());assertEquals(4,f.events.size)
        assertFalse(f.state.needsMagnifier());assertSample(f.state,35f,25f)
    }

    @Test fun crossingTouchSlopIsContinuousAndKeepsOriginalRelativeDragSequence() {
        val f=Fixture();f.second()
        f.state.move(53f,35f) // Exactly 8 px still belongs to click jitter.
        assertSample(f.state,43f,25f);assertOperation(f.state,35f,25f);assertEquals(3,f.events.size)
        val previous=f.state.magnifierX
        f.state.move(53.01f,35f)
        assertEquals(.01f,f.state.magnifierX-previous,.0001f)
        assertEquals(f.state.magnifierX,f.state.targetX,0f)
        assertEquals(4,f.events.size);assertTrue(f.events.last().endsWith(":move"))
        f.state.move(65f,45f);f.state.up(66f,45f,150,f.b)
        assertEquals(listOf("55.0,35.0:move","56.0,35.0:up"),f.events.takeLast(2))
        f.state.down(66f,45f,200,f.b,8f);assertFalse(f.state.isDragging())
        assertSample(f.state,66f,45f)
    }

    @Test fun doubleAndTripleClicksStayFixedAndEachPressRestartsTheSamplingOrigin() {
        val f=Fixture();f.first()
        for((time,x,y) in listOf(Triple(100L,45f,35f),Triple(200L,25f,15f))) {
            f.state.down(x,y,time,f.b,8f);assertSample(f.state,35f,25f)
            f.state.move(x+3,y-2)
            assertSample(f.state,38f,23f);assertOperation(f.state,35f,25f)
            f.state.up(x+3,y-2,time+20,f.b)
        }
        assertEquals(listOf("34.0,24.0:down","34.0,24.0:up","35.0,25.0:down","35.0,25.0:up",
            "35.0,25.0:down","35.0,25.0:up"),f.events)
    }

    @Test fun cancelAndMultipleFingersResetSamplingWithoutExtraRelease() {
        for(multi in listOf(false,true)) {
            val f=Fixture();f.second();f.state.move(48f,37f);assertSample(f.state,38f,27f)
            if(multi)f.state.multi() else f.state.cancel()
            f.state.cancel();assertFalse(f.state.needsMagnifier())
            assertSample(f.state,f.state.targetX,f.state.targetY)
            assertEquals(4,f.events.size);assertEquals("35.0,25.0:up",f.events.last())
            f.state.down(80f,90f,200,f.b,8f);assertSample(f.state,80f,90f)
            assertFalse(f.state.isDragging())
        }
    }

    @Test fun ordinaryLongPressAnchoredDragAndLegacyPixelsKeepSamplingTheirActualTargets() {
        val legacy=Fixture().state
        legacy.down(10f,10f,0);legacy.up(10f,10f,20)
        legacy.down(12f,10f,100);legacy.move(14f,11f)
        assertSample(legacy,legacy.targetX,legacy.targetY)
        val direct=Fixture().state
        direct.down(10f,10f,0);direct.longPress(500);direct.move(12f,11f)
        assertSample(direct,12f,11f);assertOperation(direct,12f,11f)
        val anchored=Fixture().state.apply{setLongPressAnchored(true)}
        anchored.down(10f,20f,0);anchored.longPress(500);anchored.move(30f,40f)
        assertSample(anchored,30f,40f);anchored.up(30f,40f,600)
        anchored.down(100f,120f,1000);anchored.longPress(1500);anchored.move(101f,122f)
        assertSample(anchored,101f,122f);assertOperation(anchored,101f,122f)
    }
}
