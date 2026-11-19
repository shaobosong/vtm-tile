package io.vtm.tile

import com.termux.view.GestureDragState
import org.junit.Assert.*
import org.junit.Test

class GestureDragStateTest {
    private class Fixture {
        val events=mutableListOf<String>()
        val state=GestureDragState(8f,40f,500,300){x,y,pressed,moved->events.add("$x,$y:${if(moved) "move" else if(pressed) "down" else "up"}")}
        fun tap(t:Long,x:Float=10f){state.down(x,10f,t);state.up(x,10f,t+20)}
    }
    @Test fun swipeOnlyScrollsAndCancelsLongPress() {
        val f=Fixture();f.state.down(10f,10f,0);f.state.move(10f,30f)
        f.state.longPress(500);f.state.up(10f,60f,600)
        assertFalse(f.state.isDragging())
        assertTrue(f.state.isScrolling());assertTrue(f.events.isEmpty())
        f.state.down(10f,10f,650);assertTrue(f.events.isEmpty())
    }
    @Test fun longPressStartsAtOriginalPositionAndReleases() {
        val f=Fixture();f.state.down(10f,10f,0);f.state.move(12f,10f)
        f.state.longPress(499);assertTrue(f.events.isEmpty());assertFalse(f.state.isDragging())
        f.state.longPress(500);assertTrue(f.state.isDragging())
        f.state.move(30f,40f);assertTrue(f.state.isDragging());f.state.up(35f,40f,700)
        assertFalse(f.state.isDragging())
        assertEquals(listOf("10.0,10.0:down","30.0,40.0:move","35.0,40.0:up"),f.events)
    }
    @Test fun repeatedClicksCanImmediatelyDragAndDraggingBreaksChain() {
        val f=Fixture();f.tap(0);assertFalse(f.state.isDragging())
        for(t in listOf(100L,200L,300L)) {
            val n=f.events.size;f.state.down(10f,10f,t);assertEquals(n+1,f.events.size)
            assertTrue(f.state.isDragging());f.state.up(10f,10f,t+20);assertFalse(f.state.isDragging())
        }
        f.state.down(10f,10f,400);f.state.move(60f,10f);f.state.up(60f,10f,450)
        assertEquals("60.0,10.0:move",f.events[f.events.lastIndex-1])
        assertEquals("60.0,10.0:up",f.events.last())
        f.state.down(60f,10f,500);assertEquals(11,f.events.size)
    }
    @Test fun timeoutOrDistanceBreaksChain() {
        for((t,x) in listOf(321L to 10f,100L to 51f)) {
            val f=Fixture();f.tap(0);f.state.down(x,10f,t);assertEquals(2,f.events.size)
        }
    }
    @Test fun multiAndCancelReleaseOnceAndSuppressRemainder() {
        for(multi in listOf(false,true)) {
            val f=Fixture();f.state.down(10f,10f,0);f.state.longPress(500)
            if(multi)f.state.multi() else f.state.cancel()
            assertFalse(f.state.isDragging())
            f.state.move(80f,80f);f.state.longPress(1000);f.state.up(80f,80f,1100);f.state.cancel()
            assertEquals(listOf("10.0,10.0:down","10.0,10.0:up"),f.events)
            f.state.down(80f,80f,1200);assertEquals(2,f.events.size)
        }
    }
}
