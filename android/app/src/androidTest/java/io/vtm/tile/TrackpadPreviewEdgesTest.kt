package io.vtm.tile

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import kotlin.math.abs
import kotlin.math.roundToInt

/** Pixel replay only, with no terminal session, native client or remote process. */
class TrackpadPreviewEdgesTest {
    @get:Rule val compose = createComposeRule()

    @Test fun sharedCheckerboardCoversItsBoundsWithoutPaintingOutsideThem() {
        for (density in listOf(1f, 1.5f, 2.625f)) for (background in listOf(AndroidColor.BLACK, AndroidColor.WHITE)) {
            for ((widthDp, heightDp) in listOf(120f to 96f, 125f to 101f)) {
                val width = (widthDp * density).roundToInt(); val height = (heightDp * density).roundToInt()
                val inset = 8
                val bitmap = Bitmap.createBitmap(width + 2 * inset, height + 2 * inset, Bitmap.Config.ARGB_8888)
                try {
                    bitmap.eraseColor(background)
                    val canvas = Canvas(bitmap.asImageBitmap())
                    canvas.save(); canvas.translate(inset.toFloat(), inset.toFloat())
                    // Deliberately omit clipping: the shared painter must bound its own last tiles.
                    CanvasDrawScope().draw(Density(density), LayoutDirection.Ltr, canvas, Size(width.toFloat(), height.toFloat())) { checkerboard() }
                    canvas.restore()
                    val pixels = IntArray(bitmap.width * bitmap.height)
                    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                    for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) {
                        val pixel = pixels[y * bitmap.width + x]
                        val inside = x in inset until inset + width && y in inset until inset + height
                        if (!inside && pixel != background) fail("Checkerboard overflow at $x,$y; density=$density, size=$width,$height")
                        if (inside && (AndroidColor.alpha(pixel) != 255 || AndroidColor.red(pixel) !in 170..224 ||
                            AndroidColor.red(pixel) != AndroidColor.green(pixel) || AndroidColor.red(pixel) != AndroidColor.blue(pixel))) {
                            fail("Checkerboard has an uncovered pixel at $x,$y; density=$density, size=$width,$height")
                        }
                    }
                } finally { bitmap.recycle() }
            }
        }
    }

    @Test fun actualPreviewHasOpaqueEdgesAndLeavesSurroundingDarkAndLightBackgroundUntouched() {
        var density by mutableFloatStateOf(1f)
        var width by mutableFloatStateOf(120f)
        var background by mutableStateOf(Color.Black)
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(density)) {
                Box(Modifier.size((width + 24).dp, 120.dp).background(background).testTag("preview-background")) {
                    Box(Modifier.padding(12.dp)) { TrackpadCursorPreview(TrackpadSettings(), null, false) }
                }
            }
        }
        for (sampleDensity in listOf(1f, 1.5f, 2.625f)) for (sampleWidth in listOf(120f, 125f)) for (sampleBackground in listOf(Color.Black, Color.White)) {
            compose.runOnIdle { density = sampleDensity; width = sampleWidth; background = sampleBackground }
            val parent = compose.onNodeWithTag("preview-background")
            val parentBounds = parent.fetchSemanticsNode().boundsInRoot
            val previewBounds = compose.onNodeWithTag("trackpad-cursor-preview").fetchSemanticsNode().boundsInRoot
            val left = (previewBounds.left - parentBounds.left).roundToInt()
            val top = (previewBounds.top - parentBounds.top).roundToInt()
            val right = (previewBounds.right - parentBounds.left).roundToInt()
            val bottom = (previewBounds.bottom - parentBounds.top).roundToInt()
            val pixels = parent.captureToImage().toPixelMap()
            for (y in 0 until pixels.height) for (x in 0 until pixels.width) {
                val pixel = pixels[x, y]
                val inside = x in left until right && y in top until bottom
                if (!inside) {
                    if (abs(pixel.red - sampleBackground.red) > .01f || abs(pixel.green - sampleBackground.green) > .01f ||
                        abs(pixel.blue - sampleBackground.blue) > .01f || pixel.alpha < .99f) fail("Preview overflow at $x,$y; density=$sampleDensity")
                } else if (x == right - 1 || y == bottom - 1 || x == left || y == top) {
                    if (pixel.alpha < .99f || pixel.red !in 0.66f..0.89f || abs(pixel.red - pixel.green) > .01f ||
                        abs(pixel.red - pixel.blue) > .01f) fail("Preview edge exposes background at $x,$y; density=$sampleDensity")
                }
            }
        }
    }
}
