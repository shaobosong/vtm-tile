package com.termux.view

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import org.junit.Assert.*
import org.junit.Test

class DragMagnifierOverlayTest {
    @Test fun borderAndTinyBlackOutlinedWhiteDotRemainVisibleOnBothBackgrounds() {
        for (background in listOf(Color.BLACK, Color.WHITE)) {
            val bitmap = Bitmap.createBitmap(480, 320, Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(bitmap)
                canvas.drawColor(background)
                val overlay = DragMagnifierOverlay(4f)
                overlay.setBounds(0, 0, 480, 320)
                overlay.setHotspot(240.5f, 160.5f)
                overlay.draw(canvas)
                assertEquals(Color.WHITE, bitmap.getPixel(240, 160))
                assertEquals(Color.BLACK, bitmap.getPixel(245, 160))
                assertEquals(background, bitmap.getPixel(247, 160))
                assertEquals(background, bitmap.getPixel(264, 160))
                assertNotEquals(background, bitmap.getPixel(240, if (background == Color.BLACK) 6 else 1))
            } finally { bitmap.recycle() }
        }
    }

    @Test fun edgeSamplingPlacesDotAtActualHotspotAndLeavesRoundedCornersTransparent() {
        val bitmap = Bitmap.createBitmap(120, 80, Bitmap.Config.ARGB_8888)
        try {
            val overlay = DragMagnifierOverlay(1f)
            overlay.setBounds(0, 0, 120, 80)
            overlay.setHotspot(12.5f, 30.5f)
            overlay.draw(Canvas(bitmap))
            assertEquals(Color.WHITE, bitmap.getPixel(12, 30))
            assertEquals(Color.TRANSPARENT, bitmap.getPixel(15, 30))
            assertEquals(Color.TRANSPARENT, bitmap.getPixel(60, 40))
            assertEquals(Color.TRANSPARENT, bitmap.getPixel(0, 0))
        } finally { bitmap.recycle() }
    }
}
