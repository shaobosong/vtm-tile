package io.vtm.tile

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Test
import org.junit.Assert.assertTrue

class AppColorsTest {
    private fun contrast(a:Color,b:Color):Float {
        val x=a.luminance();val y=b.luminance()
        return (maxOf(x,y)+0.05f)/(minOf(x,y)+0.05f)
    }
    @Test fun readableTextOnSelectedCardsSurfacesAndPrimaryButtons() {
        for(dark in listOf(false,true)) {
            val c=workspaceColors(dark)
            for((fg,bg) in listOf(c.onSecondaryContainer to c.secondaryContainer,c.onSurface to c.surface,c.onSurfaceVariant to c.surfaceContainerLow,c.onPrimary to c.primary,c.error to c.surface)) {
                assertTrue("Text contrast below 4.5 for dark=$dark",contrast(fg,bg)>=4.5f)
            }
        }
    }
}
