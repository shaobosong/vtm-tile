package io.vtm.tile

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.pow

class PinchFontScaleTest {
    private fun ratio(steps:Double)=1.08.pow(steps).toFloat()

    @Test fun legacySizesRoundClampAndRejectNonFiniteValues() {
        for((input,expected) in listOf(12.49f to 12f,13.56f to 14f,13.5f to 14f,-10f to 8f,40f to 24f,
            Float.MAX_VALUE to 24f,Float.NaN to 12f,Float.POSITIVE_INFINITY to 12f,Float.NEGATIVE_INFINITY to 12f)) {
            assertEquals(expected,normalizedFontSize(input),0f)
        }
        assertEquals(12f,normalizedFontSize(null),0f)
    }

    @Test fun smallFramesAccumulateInsteadOfRoundingAwayMovement() {
        val scale=PinchFontScale().apply { begin(12f) }
        repeat(40) { assertEquals(12,scale.scale(1.001f)) }
        repeat(20) { scale.scale(1.001f) }
        assertEquals(13,scale.scale(1.00001f))
    }

    @Test fun monotonicPinchesGiveTheSameSizeRegardlessOfFrameCount() {
        for(total in listOf(.5,.8,1.3,2.0)) {
            val expected=PinchFontScale().apply { begin(12f) }.scale(total.toFloat())
            for(frames in listOf(10,100,500)) {
                val scale=PinchFontScale().apply { begin(12f) }
                var actual:Int?=null
                repeat(frames) { actual=scale.scale(total.pow(1.0/frames).toFloat()) }
                assertEquals("total=$total frames=$frames",expected,actual)
            }
        }
    }

    @Test fun relativeSpacingHasTheSameSensitivityAtEveryStartingSize() {
        for(size in 9..23) {
            val scale=PinchFontScale().apply { begin(size.toFloat()) }
            assertEquals(size+1,scale.scale(ratio(1.0)))
            scale.begin(size.toFloat())
            assertEquals(size-1,scale.scale(ratio(-1.0)))
        }
    }

    @Test fun hysteresisKeepsBoundaryJitterFromAlternatingSizes() {
        val scale=PinchFontScale().apply { begin(12f) }
        assertEquals(12,scale.scale(ratio(.64)))
        assertEquals(13,scale.scale(ratio(.02)))
        assertEquals(13,scale.scale(ratio(-.16)))
        repeat(20) {
            assertEquals(13,scale.scale(ratio(.01)))
            assertEquals(13,scale.scale(ratio(-.01)))
        }
        assertEquals(12,scale.scale(ratio(-.16)))
        assertEquals(12,scale.scale(ratio(.16)))
        assertEquals(13,scale.scale(ratio(.16)))
    }

    @Test fun largeFramesCrossSeveralStepsWithOneResult() {
        val scale=PinchFontScale().apply { begin(12f) }
        assertEquals(18,scale.scale(ratio(6.0)))
        assertEquals(10,scale.scale(ratio(-8.0)))
    }

    @Test fun clampedEdgesDiscardOvershootSoReversingRespondsImmediately() {
        val scale=PinchFontScale().apply { begin(12f) }
        assertEquals(24,scale.scale(1000f))
        repeat(5) { assertEquals(24,scale.scale(2f)) }
        assertEquals(23,scale.scale(ratio(-1.0)))
        assertEquals(8,scale.scale(.00001f))
        repeat(5) { assertEquals(8,scale.scale(.5f)) }
        assertEquals(9,scale.scale(ratio(1.0)))
    }

    @Test fun endingAndNewGesturesDiscardFractionalRemainders() {
        val scale=PinchFontScale()
        assertNull(scale.scale(1.08f))
        scale.begin(12f)
        assertEquals(12,scale.scale(ratio(.6)))
        scale.end();scale.end()
        assertNull(scale.scale(1.08f))
        scale.begin(12f)
        assertEquals(12,scale.scale(ratio(.1)))
        scale.begin(18.6f)
        assertEquals(19,scale.scale(ratio(.1)))
    }

    @Test fun invalidAndStationaryFramesDoNotChangeStateOrRenewTheHud() {
        val scale=PinchFontScale().apply { begin(12f) }
        for(factor in listOf(0f,-1f,Float.NaN,Float.POSITIVE_INFINITY,Float.NEGATIVE_INFINITY,1f))assertNull(scale.scale(factor))
        assertEquals(13,scale.scale(1.08f))
    }
}
