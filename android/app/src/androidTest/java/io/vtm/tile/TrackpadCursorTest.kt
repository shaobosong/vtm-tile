package io.vtm.tile

import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.UUID

/** Local assets and raster replay only; never starts a terminal or remote workspace. */
class TrackpadCursorTest {
    @Test fun boundedImportPreservesTransparencyAndUndoAssetsUntilPruned() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(base.cacheDir, "cursor-test-${UUID.randomUUID()}").apply { mkdirs() }
        val context = object : ContextWrapper(base) { override fun getFilesDir() = File(root, "files") }
        val images = TrackpadCursorImages(context)
        val original = File(root, "original.png")
        try {
            val source = Bitmap.createBitmap(1200, 600, Bitmap.Config.ARGB_8888)
            source.eraseColor(Color.TRANSPARENT); Canvas(source).drawColor(Color.TRANSPARENT)
            val paint = android.graphics.Paint().apply { color = Color.MAGENTA }
            Canvas(source).drawRect(600f, 300f, 1200f, 600f, paint)
            original.outputStream().use { assertTrue(source.compress(Bitmap.CompressFormat.PNG, 100, it)) }; source.recycle()
            val first = images.import(Uri.fromFile(original))
            val second = images.import(Uri.fromFile(original))
            val discarded = images.import(Uri.fromFile(original))
            assertNotEquals(first, second)
            assertTrue(images.file(first)!!.isFile); assertTrue(images.file(second)!!.isFile)
            val loaded = images.load(first)!!
            try {
                assertEquals(512, loaded.width); assertEquals(256, loaded.height)
                assertEquals(0, Color.alpha(loaded.getPixel(0, 0)))
                assertEquals(Color.MAGENTA, loaded.getPixel(loaded.width - 1, loaded.height - 1))
            } finally { loaded.recycle() }
            images.prune(setOf(first, second))
            assertTrue(images.file(first)!!.isFile); assertTrue(images.file(second)!!.isFile)
            assertFalse(images.file(discarded)!!.exists())
            images.prune(setOf(first))
            assertTrue(images.file(first)!!.isFile); assertFalse(images.file(second)!!.exists())
            assertNull(images.file("../original.png"))
            images.prune(null); assertNull(images.load(first))
            File(root, "large.png").apply { outputStream().use { it.write(ByteArray(TrackpadCursorImages.MAX_BYTES + 1)) } }.let { large ->
                try { images.import(Uri.fromFile(large)); fail("Oversized image accepted") } catch (_: IllegalArgumentException) {}
            }
            original.writeText("invalid png")
            try { images.import(Uri.fromFile(original)); fail("Corrupt image accepted") } catch (_: Exception) {}
            assertTrue(File(context.filesDir, "trackpad-cursors").listFiles().isNullOrEmpty())
        } finally { root.deleteRecursively() }
    }

    @Test fun opaqueCursorCoversMarkerWhileTransparentPixelsExposeIt() {
        val renderer = TrackpadCursorRenderer()
        val cursor = Bitmap.createBitmap(21, 21, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.MAGENTA) }
        val marker = Bitmap.createBitmap(12, 12, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.CYAN) }
        val target = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        val settings = TrackpadSettings(cursorStyle = TrackpadCursorStyle.CUSTOM, hotspotX = .5f, hotspotY = .5f,
            dragMarker = DragMarkerSettings(style = DragMarkerStyle.CUSTOM))
        try {
            renderer.draw(Canvas(target), 50f, 50f, 1f, settings, cursor, true, marker)
            assertEquals(Color.MAGENTA, target.getPixel(50, 50))
            cursor.eraseColor(Color.TRANSPARENT); target.eraseColor(Color.TRANSPARENT)
            renderer.draw(Canvas(target), 50f, 50f, 1f, settings, cursor, true, marker)
            assertEquals(Color.CYAN, target.getPixel(50, 50))
            target.eraseColor(Color.TRANSPARENT)
            renderer.draw(Canvas(target), 50f, 50f, 1f, settings, cursor, false, marker)
            assertEquals(Color.TRANSPARENT, target.getPixel(50, 50))
        } finally { cursor.recycle(); marker.recycle(); target.recycle() }
    }

    @Test fun markerScalingAndImageAlignmentDoNotMoveTrueHotspot() {
        val renderer = TrackpadCursorRenderer()
        val cursor = Bitmap.createBitmap(21, 21, Bitmap.Config.ARGB_8888)
        val marker = Bitmap.createBitmap(12, 12, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.CYAN) }
        val target = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888)
        try {
            for (size in listOf(50, 100, 200)) {
                target.eraseColor(Color.TRANSPARENT)
                val settings = TrackpadSettings(cursorStyle = TrackpadCursorStyle.CUSTOM, sizePercent = 200,
                    dragMarker = DragMarkerSettings(DragMarkerStyle.CUSTOM, size, anchorX = .25f, anchorY = .75f))
                renderer.draw(Canvas(target), 80f, 80f, 1f, settings, cursor, true, marker)
                val geometry = dragMarkerGeometry(settings.dragMarker, 1f, 12, 12)
                val left = (80 - geometry.hotspotX).toInt(); val top = (80 - geometry.hotspotY).toInt()
                assertEquals(Color.CYAN, target.getPixel(80, 80))
                assertEquals(Color.CYAN, target.getPixel(left + 1, top + 1))
                assertEquals(Color.TRANSPARENT, target.getPixel((80 - geometry.hotspotX - 2).toInt(), 80))
            }
        } finally { cursor.recycle(); marker.recycle(); target.recycle() }
    }

    @Test fun markerStylesAreDistinctAndMissingImageFallsBackToRingWithoutCenterPoint() {
        val renderer = TrackpadCursorRenderer()
        val cursor = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)
        fun pixels(style: DragMarkerStyle): IntArray {
            val target = Bitmap.createBitmap(80, 80, Bitmap.Config.ARGB_8888)
            try {
                renderer.draw(Canvas(target), 40f, 40f, 1f,
                    TrackpadSettings(cursorStyle = TrackpadCursorStyle.CUSTOM, dragMarker = DragMarkerSettings(style)), cursor, true)
                return IntArray(6400).also { target.getPixels(it, 0, 80, 0, 0, 80, 80) }
            } finally { target.recycle() }
        }
        try {
            val ring = pixels(DragMarkerStyle.RING)
            assertEquals(Color.TRANSPARENT, ring[40 * 80 + 40])
            assertArrayEquals(ring, pixels(DragMarkerStyle.CUSTOM))
            val builtins = DragMarkerStyle.entries.filter { it != DragMarkerStyle.CUSTOM }.map(::pixels)
            for (i in builtins.indices) for (j in 0 until i) assertFalse(builtins[i].contentEquals(builtins[j]))
        } finally { cursor.recycle() }
    }

    @Test fun markerStaysAtTrueHotspotAndKeepsItsSizeWhenCustomCursorScales() {
        val renderer = TrackpadCursorRenderer()
        val custom = Bitmap.createBitmap(20, 10, Bitmap.Config.ARGB_8888)
        try {
            for (percent in listOf(50, 100, 200)) {
                val target = Bitmap.createBitmap(220, 220, Bitmap.Config.ARGB_8888)
                val settings = TrackpadSettings(cursorStyle = TrackpadCursorStyle.CUSTOM, sizePercent = percent, hotspotX = .75f, hotspotY = .5f)
                try {
                    renderer.draw(Canvas(target), 100f, 100f, 1f, settings, custom, false)
                    assertEquals(0, target.getPixel(100, 100))
                    renderer.draw(Canvas(target), 100f, 100f, 1f, settings, custom, true)
                    assertEquals(Color.TRANSPARENT, target.getPixel(100, 100))
                    assertTrue(Color.alpha(target.getPixel(106, 100)) > 0)
                    assertEquals(0, target.getPixel(109, 100))
                } finally { target.recycle() }
            }
        } finally { custom.recycle() }
    }

    @Test fun builtinsRenderAndMissingCustomImageUsesWhiteArrow() {
        val renderer = TrackpadCursorRenderer()
        fun pixels(style: TrackpadCursorStyle): IntArray {
            val bitmap = Bitmap.createBitmap(80, 80, Bitmap.Config.ARGB_8888)
            try {
                renderer.draw(Canvas(bitmap), 30f, 30f, 1f, TrackpadSettings(cursorStyle = style), null, false)
                return IntArray(6400).also { bitmap.getPixels(it, 0, 80, 0, 0, 80, 80) }
            } finally { bitmap.recycle() }
        }
        val white = pixels(TrackpadCursorStyle.WHITE_ARROW)
        for (style in TrackpadCursorStyle.entries) assertTrue(pixels(style).any { Color.alpha(it) > 0 })
        assertArrayEquals(white, pixels(TrackpadCursorStyle.CUSTOM))
        assertFalse(white.contentEquals(pixels(TrackpadCursorStyle.BLACK_ARROW)))
        assertFalse(white.contentEquals(pixels(TrackpadCursorStyle.OUTLINE_ARROW)))
        assertFalse(white.contentEquals(pixels(TrackpadCursorStyle.CROSSHAIR)))
    }
}
