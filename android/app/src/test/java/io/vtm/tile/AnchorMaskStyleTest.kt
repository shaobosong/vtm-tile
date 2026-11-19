package io.vtm.tile

import com.termux.view.AnchorMaskStyle
import org.junit.Assert.*
import org.junit.Test

class AnchorMaskStyleTest {
    @Test fun defaultCyanIsExactlyTwentyFivePercentOpacityAndRgbHasNoHiddenAlpha() {
        assertEquals(0xff00bcd4.toInt(),AnchorMaskStyle.DEFAULT_COLOR)
        assertEquals(75,AnchorMaskStyle.DEFAULT_TRANSPARENCY)
        assertEquals(0x4000bcd4,AnchorMaskStyle.argb(AnchorMaskStyle.DEFAULT_COLOR,75))
        assertEquals(0xff123456.toInt(),AnchorMaskStyle.color(0x12123456))
        assertEquals(0x40123456,AnchorMaskStyle.argb(0x12123456,75))
    }
    @Test fun transparencyEndpointsAndInvalidPercentagesHaveUnambiguousAlpha() {
        assertEquals(0xff123456.toInt(),AnchorMaskStyle.argb(0x123456,0))
        assertEquals(0x00123456,AnchorMaskStyle.argb(0x123456,100))
        assertEquals(0,AnchorMaskStyle.transparency(-1));assertEquals(100,AnchorMaskStyle.transparency(101))
        assertEquals(0xff123456.toInt(),AnchorMaskStyle.argb(0x123456,-20))
        assertEquals(0x00123456,AnchorMaskStyle.argb(0x123456,120))
    }
}
