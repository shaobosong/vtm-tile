package io.vtm.tile

import com.termux.view.GestureDragState
import com.termux.view.TapRegion
import org.junit.Assert.*
import org.junit.Test

/** Pure state transitions: no timers, Android view or workspace process. */
class AnchoredDragStateTest {
    private class Fixture {
        val events=mutableListOf<String>()
        val state=GestureDragState(8f,40f,500,300,object:GestureDragState.Output {
            override fun mouse(x:Float,y:Float,pressed:Boolean,moved:Boolean) {
                events.add("$x,$y:${if(moved)"move" else if(pressed)"down" else "up"}")
            }
            override fun cancel(x:Float,y:Float){events.add("cancel")}
        }).apply{setLongPressAnchored(true)}
        fun down(x:Float,y:Float,t:Long)=state.down(x,y,t,TapRegion(0f,0f,20f,40f),0f)
        fun select() {
            down(10f,20f,0);state.longPress(500)
            state.move(30f,40f);state.up(31f,41f,600)
            assertTrue(state.hasMenuRequest());assertTrue(state.confirmMenuAnchor(1))
        }
        fun drag() {select();down(200f,300f,10_000);state.longPress(10_500)}
    }

    @Test fun firstLongPressOnlyAdjustsLocallyAndReleaseWaitsForMenuConfirmation() {
        val f=Fixture();f.down(10f,20f,0)
        f.state.longPress(499);assertFalse(f.state.needsMagnifier())
        f.state.longPress(500)
        assertTrue(f.state.isAdjustingAnchor());assertTrue(f.state.needsMagnifier());assertFalse(f.state.isDragging())
        f.state.move(70f,80f)
        assertEquals(70f,f.state.targetX,0f);assertEquals(80f,f.state.targetY,0f)
        f.state.up(72f,82f,800)
        assertTrue(f.state.hasMenuRequest());assertFalse(f.state.hasAnchor())
        assertFalse(f.state.confirmMenuAnchor(0));assertFalse(f.state.confirmMenuAnchor(4))
        assertTrue(f.state.confirmMenuAnchor(1))
        assertTrue(f.state.isAnchorWaiting());assertTrue(f.state.hasAnchor());assertFalse(f.state.needsMagnifier())
        assertEquals(72f,f.state.anchorX,0f);assertEquals(82f,f.state.anchorY,0f)
        assertTrue(f.events.isEmpty())
    }

    @Test fun secondLongPressPressesAtAThenImmediatelyMovesToBAndFollowsTheFinger() {
        val f=Fixture();f.select()
        f.down(200f,300f,1_000_000) // Neither the double-tap timeout nor its spatial radius applies.
        assertTrue(f.events.isEmpty());assertFalse(f.state.needsMagnifier())
        f.state.longPress(1_000_499);assertTrue(f.events.isEmpty())
        f.state.longPress(1_000_500);f.state.longPress(1_000_600)
        assertTrue(f.state.isDragging());assertTrue(f.state.needsMagnifier())
        assertEquals(listOf("31.0,41.0:down","200.0,300.0:move"),f.events)
        f.state.move(201f,302f);f.state.up(203f,304f,1_000_700)
        assertEquals(listOf("31.0,41.0:down","200.0,300.0:move","201.0,302.0:move","203.0,304.0:up"),f.events)
        assertFalse(f.state.hasAnchoredDrag());assertFalse(f.state.needsMagnifier())
        f.down(203f,304f,1_000_750);assertFalse(f.state.isDragging())
        f.state.longPress(1_001_250);assertTrue(f.state.isAdjustingAnchor())
        assertEquals(4,f.events.size)
    }

    @Test fun waitingTapCancelsTheAnchorAndClicksAtItsActualReleasedCell() {
        val f=Fixture();f.select()
        val b=TapRegion(100f,100f,120f,140f)
        f.state.down(109f,125f,1000,b,0f)
        assertTrue(f.state.isAnchorPending());assertTrue(f.events.isEmpty())
        f.state.up(111f,125f,1020,b)
        assertFalse(f.state.hasAnchoredDrag());assertFalse(f.state.needsMagnifier())
        assertEquals(listOf("111.0,125.0:down","111.0,125.0:up"),f.events)
        f.state.down(117f,133f,1100,b,0f)
        assertTrue(f.state.isDragging());assertFalse(f.state.hasAnchoredDrag())
        assertEquals("110.0,120.0:down",f.events.last())
    }

    @Test fun clicksDoubleAndTripleClicksAfterAnchorMatchTheOrdinaryClickPathExactly() {
        val f=Fixture();f.select();val baseline=Fixture()
        val b=TapRegion(100f,100f,120f,140f)
        for((time,x,y) in listOf(Triple(1000L,109f,125f),Triple(1100L,117f,133f),Triple(1200L,101f,101f))) {
            for(state in listOf(f.state,baseline.state)) {
                state.down(x,y,time,b,0f);state.move(x+1,y+1);state.up(x+1,y+1,time+20,b)
            }
            assertEquals(baseline.events,f.events);assertFalse(f.state.hasAnchoredDrag())
        }
        assertEquals(6,f.events.size)
        assertEquals(listOf("110.0,120.0:down","110.0,120.0:up"),f.events.takeLast(2))
    }

    @Test fun subsequentDoubleTapDragRetainsDpAlignmentAndRelativeMotion() {
        val f=Fixture();f.select();val baseline=Fixture()
        val b=TapRegion(100f,100f,120f,140f);val neighbor=TapRegion(120f,140f,140f,180f)
        for(state in listOf(f.state,baseline.state)) {
            state.down(109f,125f,1000,b,8f);state.up(109f,125f,1020,b)
            state.down(125f,145f,1100,neighbor,8f)
            state.move(129f,146f) // Under-slop jitter must not emit a drag.
            state.move(145f,155f);state.up(145f,155f,1200,neighbor)
        }
        assertEquals(baseline.events,f.events)
        assertEquals(listOf("110.0,120.0:down","130.0,130.0:move","130.0,130.0:up"),f.events.takeLast(3))
        assertFalse(f.state.hasAnchoredDrag())
    }

    @Test fun timeoutAndOutOfRangeAfterTheFirstTapRetainNormalClickBoundaries() {
        for((time,x) in listOf(1400L to 110f,1100L to 121f)) {
            val f=Fixture();f.select();val b=TapRegion(100f,100f,120f,140f)
            f.state.down(109f,125f,1000,b,0f);f.state.up(109f,125f,1020,b)
            f.state.down(x,125f,time,b,0f)
            assertFalse(f.state.isDragging());assertEquals(2,f.events.size)
            f.state.up(x,125f,time+20,b)
            assertEquals("$x,125.0:up",f.events.last())
        }
    }

    @Test fun pixelBasedClicksAlsoEstablishANewChainAfterLeavingAnAnchor() {
        val f=Fixture();f.select()
        f.state.down(100f,100f,1000);f.state.up(101f,101f,1020)
        assertFalse(f.state.hasAnchoredDrag())
        f.state.down(120f,100f,1100)
        assertTrue(f.state.isDragging());assertEquals("120.0,100.0:down",f.events.last())
    }

    @Test fun waitingSwipeClearsTheAnchorAndContinuesAsTheSameScrollGesture() {
        val f=Fixture();f.select();f.down(100f,100f,1000)
        f.state.move(100f,109f)
        assertTrue(f.state.isScrolling());assertFalse(f.state.hasAnchoredDrag())
        f.state.longPress(1500);f.state.up(100f,200f,1600)
        assertTrue(f.state.isScrolling());assertTrue(f.events.isEmpty())
        f.down(10f,20f,2000);f.state.longPress(2500)
        assertTrue(f.state.isAdjustingAnchor())
    }

    @Test fun swipingBeforeTheFirstLongPressNeverCreatesAnAnchor() {
        val f=Fixture();f.down(10f,20f,0);f.state.move(10f,40f)
        f.state.longPress(500);f.state.up(10f,80f,600)
        assertTrue(f.state.isScrolling());assertFalse(f.state.hasAnchoredDrag());assertTrue(f.events.isEmpty())
    }

    @Test fun cancelAndMultipleFingersClearEveryStageAndCancelRemoteDragExactlyOnce() {
        for(stage in 0..3)for(multi in listOf(false,true)) {
            val f=Fixture()
            if(stage==0){f.down(10f,20f,0);f.state.longPress(500)}else f.select()
            if(stage>=2)f.down(200f,300f,1000)
            if(stage==3)f.state.longPress(1500)
            val before=f.events.toList()
            if(multi)f.state.multi() else f.state.cancel()
            f.state.cancel();f.state.move(500f,500f);f.state.longPress(2000);f.state.up(500f,500f,2100)
            assertEquals(before+if(stage==3)listOf("cancel")else emptyList(),f.events)
            assertFalse(f.state.hasAnchoredDrag());assertFalse(f.state.needsMagnifier())
            f.down(200f,300f,2200);assertFalse(f.state.isDragging())
        }
    }

    @Test fun changingModeCancelsButReapplyingTheSameSettingDoesNotInterrupt() {
        val f=Fixture();f.select();f.state.setLongPressAnchored(true)
        assertTrue(f.state.isAnchorWaiting());assertTrue(f.events.isEmpty())
        f.down(200f,300f,1000);f.state.longPress(1500)
        f.state.setLongPressAnchored(true);assertTrue(f.state.isDragging())
        f.state.setLongPressAnchored(false);f.state.setLongPressAnchored(false)
        assertEquals("cancel",f.events.last());assertEquals(3,f.events.size)
        assertFalse(f.state.hasAnchoredDrag())
        f.down(10f,20f,2000);f.state.longPress(2500)
        assertEquals(3,f.events.size) // Direct long press remains local until movement.
        f.state.move(30f,20f);assertEquals("10.0,20.0:down",f.events[3])
    }

    @Test fun cancelingALocalAnchorKeepsTheChosenLongPressMode() {
        val f=Fixture();f.select();f.state.cancel()
        f.down(50f,60f,1000);f.state.longPress(1500)
        assertTrue(f.state.isAdjustingAnchor());assertTrue(f.events.isEmpty())
    }

    @Test fun unanchoredClicksAndDpAlignedRepeatedDraggingKeepTheirExistingBehavior() {
        val f=Fixture();f.down(10f,20f,0);f.state.up(10f,20f,20)
        f.down(15f,30f,100)
        assertTrue(f.state.isDragging());assertFalse(f.state.hasAnchoredDrag())
        assertEquals("10.0,20.0:down",f.events.last()) // Original cell center.
        f.state.longPress(600);assertFalse(f.state.isAdjustingAnchor())
        f.state.move(35f,40f);f.state.up(35f,40f,700)
        assertEquals(listOf("30.0,30.0:move","30.0,30.0:up"),f.events.takeLast(2))
    }

    @Test fun secondLongPressUsesTheLatestSmallJitterPositionAsB() {
        val f=Fixture();f.select();f.down(200f,300f,1000);f.state.move(202f,303f)
        f.state.longPress(1500)
        assertEquals(listOf("31.0,41.0:down","202.0,303.0:move"),f.events)
    }

    @Test fun excessiveMotionAtReleaseCancelsTheWaitingGestureWithoutClicking() {
        val f=Fixture();f.select();f.down(100f,100f,1000);f.state.up(120f,100f,1100)
        assertTrue(f.state.isScrolling());assertFalse(f.state.hasAnchoredDrag());assertTrue(f.events.isEmpty())
    }

    @Test fun doubleAndTripleAnchorConfirmationStaysLocalAndHoldsOnlyTheLastPress() {
        for(clicks in 1..3) {
            val f=Fixture();f.down(10f,20f,0);f.state.longPress(500);f.state.up(31f,41f,600)
            assertTrue(f.state.confirmMenuAnchor(clicks));assertTrue(f.events.isEmpty())
            assertFalse(f.state.hasMenuRequest());assertTrue(f.state.isAnchorWaiting())
            f.down(200f,300f,1000);f.state.longPress(1500);f.state.longPress(1600)
            val leading=List(clicks-1){listOf("31.0,41.0:down","31.0,41.0:up")}.flatten()
            assertEquals(leading+listOf("31.0,41.0:down","200.0,300.0:move"),f.events)
            f.state.up(210f,310f,1700)
            assertEquals("210.0,310.0:up",f.events.last());assertFalse(f.state.hasMenuRequest())
            assertFalse(f.state.hasAnchoredDrag())
        }
    }

    @Test fun dismissingMenuNeverCreatesAnAnchorOrChainsTheNextPress() {
        val f=Fixture();f.down(10f,20f,0);f.state.longPress(500);f.state.up(10f,20f,600)
        f.state.dismissMenu();assertFalse(f.state.hasAnchoredDrag());assertTrue(f.events.isEmpty())
        f.down(10f,20f,650);assertFalse(f.state.isDragging());f.state.up(10f,20f,670)
        assertEquals(listOf("10.0,20.0:down","10.0,20.0:up"),f.events)
    }
}
