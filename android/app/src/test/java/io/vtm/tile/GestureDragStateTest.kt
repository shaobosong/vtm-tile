package io.vtm.tile

import com.termux.view.GestureDragState
import com.termux.view.TapRegion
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
        f.state.longPress(500);assertFalse(f.state.isDragging());assertTrue(f.events.isEmpty())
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
            val f=Fixture();f.state.down(10f,10f,0);f.state.longPress(500);f.state.move(30f,10f)
            if(multi)f.state.multi() else f.state.cancel()
            assertFalse(f.state.isDragging())
            f.state.move(80f,80f);f.state.longPress(1000);f.state.up(80f,80f,1100);f.state.cancel()
            assertEquals(listOf("10.0,10.0:down","30.0,10.0:move","30.0,10.0:up"),f.events)
            f.state.down(80f,80f,1200);assertEquals(3,f.events.size)
        }
    }

    @Test fun zeroExpansionAcceptsTheWholeCellAndExcludesItsRightAndBottomEdges() {
        val f=Fixture();val cell=TapRegion(0f,0f,16f,40f)
        f.state.down(1f,1f,0,cell,0f);f.state.up(1f,1f,20,cell)
        f.state.down(15.9f,39.9f,100,cell,0f)
        assertTrue(f.state.isDragging());assertEquals("8.0,20.0:down",f.events.last())
        f.state.up(15.9f,39.9f,120,cell)
        f.state.down(16f,10f,200,TapRegion(16f,0f,32f,40f),0f)
        assertFalse(f.state.isDragging());assertEquals(4,f.events.size)
    }

    @Test fun outwardDistanceIsEuclideanRatherThanACellCountOrExpandedBox() {
        val cell=TapRegion(10f,20f,30f,80f)
        for((x,y,expected) in listOf(Triple(35f,50f,true),Triple(20f,85f,true),
            Triple(33f,84f,true),Triple(34f,84f,false),Triple(36f,50f,false))) {
            val f=Fixture();f.state.down(20f,50f,0,cell,5f);f.state.up(20f,50f,20,cell)
            f.state.down(x,y,100,cell,5f)
            assertEquals(expected,f.state.isDragging())
            if(expected)assertEquals("20.0,50.0:down",f.events.last())
        }
    }

    @Test fun alignedDoubleAndTripleClicksHoldTheirFirstCellDespiteNeighborJitter() {
        val f=Fixture();val cell=TapRegion(30f,20f,40f,30f)
        f.state.down(34f,24f,0,cell,8f);f.state.up(34f,24f,20,cell)
        for((time,x,y) in listOf(Triple(100L,45f,35f),Triple(200L,25f,15f))) {
            val other=TapRegion(x-5,y-5,x+5,y+5)
            f.state.down(x,y,time,other,8f)
            assertEquals(35f,f.state.targetX,0f);assertEquals(25f,f.state.targetY,0f)
            val count=f.events.size;f.state.move(x+4,y+1);assertEquals(count,f.events.size)
            f.state.up(x+5,y+1,time+20,other)
        }
        assertEquals(listOf("34.0,24.0:down","34.0,24.0:up",
            "35.0,25.0:down","35.0,25.0:up","35.0,25.0:down","35.0,25.0:up"),f.events)
    }

    @Test fun theFirstActualReleasedCellBecomesTheAnchor() {
        val f=Fixture();val first=TapRegion(0f,10f,10f,20f);val actual=TapRegion(10f,10f,20f,20f)
        f.state.down(9f,15f,0,first,0f);f.state.up(11f,15f,20,actual)
        f.state.down(17f,15f,100,actual,0f)
        assertTrue(f.state.isDragging());assertEquals("15.0,15.0:down",f.events.last())
        f.state.up(18f,15f,120,actual);assertEquals("15.0,15.0:up",f.events.last())
    }

    @Test fun oneFixedRegionPreventsWalkingTheChainAcrossTheGrid() {
        val f=Fixture();val a=TapRegion(30f,20f,40f,30f);val b=TapRegion(40f,20f,50f,30f)
        val c=TapRegion(50f,20f,60f,30f);val d=TapRegion(60f,20f,70f,30f)
        f.state.down(35f,25f,0,a,6f);f.state.up(35f,25f,20,a)
        f.state.down(45f,25f,100,b,6f);f.state.up(45f,25f,120,b)
        assertEquals("35.0,25.0:up",f.events.last())
        f.state.down(55f,25f,200,c,6f);assertFalse(f.state.isDragging())
        f.state.up(55f,25f,220,c);f.state.down(65f,25f,300,d,6f)
        assertEquals("55.0,25.0:down",f.events.last())
    }

    @Test fun draggingFollowsRelativeDisplacementAndEndsTheChain() {
        val f=Fixture();val a=TapRegion(30f,20f,40f,30f);val b=TapRegion(40f,30f,50f,40f)
        f.state.down(35f,25f,0,a,8f);f.state.up(35f,25f,20,a)
        f.state.down(45f,35f,100,b,8f);f.state.move(65f,45f);f.state.up(66f,45f,150,b)
        assertEquals(listOf("35.0,25.0:down","55.0,35.0:move","56.0,35.0:up"),f.events.takeLast(3))
        f.state.down(66f,45f,200,b,8f);assertFalse(f.state.isDragging())
    }

    @Test fun timeoutCancelAndMultipleFingersEndTheRegionChainAndReleaseOnce() {
        val a=TapRegion(30f,20f,40f,30f);val b=TapRegion(40f,20f,50f,30f)
        for(end in 0..2) {
            val f=Fixture();f.state.down(35f,25f,0,a,6f);f.state.up(35f,25f,20,a)
            if(end==0){f.state.down(45f,25f,321,b,6f);assertFalse(f.state.isDragging());continue}
            f.state.down(45f,25f,100,b,6f)
            if(end==1)f.state.cancel() else f.state.multi()
            f.state.cancel();f.state.up(45f,25f,150,b)
            assertEquals(listOf("35.0,25.0:down","35.0,25.0:up"),f.events.takeLast(2))
            f.state.down(45f,25f,200,b,6f);assertFalse(f.state.isDragging())
        }
    }

    @Test fun firstLongPressStillUsesTheActualPressPosition() {
        val f=Fixture();val a=TapRegion(30f,20f,40f,30f)
        f.state.down(34f,24f,0,a,8f);f.state.longPress(500)
        assertTrue(f.events.isEmpty())
        f.state.move(45f,35f);f.state.up(45f,35f,600,a)
        assertEquals("34.0,24.0:down",f.events.first())
        assertEquals(listOf("45.0,35.0:move","45.0,35.0:up"),f.events.takeLast(2))
    }

    @Test fun unboundedRawTouchCannotBeAdmittedByViewportClamping() {
        val f=Fixture();val a=TapRegion(0f,0f,10f,20f)
        f.state.down(5f,10f,0,a,48f);f.state.up(5f,10f,20,a)
        f.state.down(-1000f,10f,100,a,48f);assertFalse(f.state.isDragging())
    }

    @Test fun stationaryLongPressRequestsMenuAtReleaseWithoutMouseEventsOrClickChain() {
        val f=Fixture();f.state.down(10f,10f,0);f.state.longPress(500)
        assertTrue(f.state.needsMagnifier());assertFalse(f.state.isDragging())
        f.state.move(13f,12f);f.state.up(14f,12f,600)
        assertTrue(f.state.hasMenuRequest());assertFalse(f.state.hasAnchor())
        assertFalse(f.state.needsMagnifier());assertTrue(f.events.isEmpty())
        assertEquals(14f,f.state.anchorX,0f);assertEquals(12f,f.state.anchorY,0f)
        assertFalse(f.state.confirmMenuAnchor(1))
        f.state.dismissMenu();f.state.down(14f,12f,650)
        assertFalse(f.state.isDragging());assertTrue(f.events.isEmpty())
    }

    @Test fun crossingSlopOnlyAtReleaseStillEmitsACompleteDrag() {
        val f=Fixture();f.state.down(10f,10f,0);f.state.longPress(500);f.state.up(30f,40f,600)
        assertEquals(listOf("10.0,10.0:down","30.0,40.0:move","30.0,40.0:up"),f.events)
        assertFalse(f.state.hasMenuRequest())
    }

    @Test fun returningToStartAfterDraggingNeverRequestsMenu() {
        val f=Fixture();f.state.down(10f,10f,0);f.state.longPress(500)
        f.state.move(30f,40f);f.state.move(10f,10f);f.state.up(10f,10f,700)
        assertFalse(f.state.hasMenuRequest());assertEquals("10.0,10.0:up",f.events.last())
    }

    @Test fun interruptingLocalLongPressNeverReleasesAnUnpressedButtonOrShowsMenu() {
        for(multi in listOf(false,true)) {
            val f=Fixture();f.state.down(10f,10f,0);f.state.longPress(500)
            if(multi)f.state.multi()else f.state.cancel()
            f.state.up(10f,10f,600);assertTrue(f.events.isEmpty())
            assertFalse(f.state.hasMenuRequest());assertFalse(f.state.needsMagnifier())
        }
    }
}
