package io.vtm.tile

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import com.termux.terminal.TerminalEmulator
import com.termux.terminal.TerminalOutput
import com.termux.terminal.TextStyle
import com.termux.view.TerminalRenderer
import com.termux.view.GridGeometry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Draws recorded cell shapes onto bitmaps without a session or PTY. */
class DirectVtRenderingTest {
    @Test fun fitBoxLinesJoinAcrossSnappedCellEdges() {
        val emulator = emulator()
        for (size in listOf(16, 27, 37)) for (glyph in listOf("─", "│")) {
            val grid = DirectVtScreen(4, 3, Array(12) { glyph }, IntArray(12) { Color.CYAN },
                IntArray(12) { Color.BLACK }, IntArray(12), IntArray(12) { 1 },
                IntArray(12) { 1 }, IntArray(12) { 1 }, IntArray(12) { 1 })
            emulator.setDirectScreen(grid)
            val bitmap = Bitmap.createBitmap(257, 139, Bitmap.Config.ARGB_8888)
            TerminalRenderer(size, Typeface.MONOSPACE).render(emulator, Canvas(bitmap), 0, -1, -1, -1, -1, 257, 139, true)
            if (glyph == "─") for (row in 0..2) {
                val top = GridGeometry.edge(row, 139, 3)
                val bottom = GridGeometry.edge(row + 1, 139, 3)
                assertTrue("Horizontal line must join every column (size=$size row=$row)",
                    (top until bottom).any { y -> (0 until 257).all { x -> bitmap.getPixel(x, y) == Color.CYAN } })
            } else for (col in 0..3) {
                val left = GridGeometry.edge(col, 257, 4)
                val right = GridGeometry.edge(col + 1, 257, 4)
                assertTrue("Vertical line must join every row (size=$size col=$col)",
                    (left until right).any { x -> (0 until 139).all { y -> bitmap.getPixel(x, y) == Color.CYAN } })
            }
            bitmap.recycle()
        }
    }

    @Test fun fitDefaultBackgroundPreservesCustomBackdrop() {
        val grid = DirectVtScreen(4, 3, Array(12) { "" }, IntArray(12) { Color.WHITE },
            IntArray(12) { Color.BLACK }, IntArray(12), IntArray(12) { 1 },
            IntArray(12) { 1 }, IntArray(12), IntArray(12))
        val emulator = emulator().apply { setDirectScreen(grid) }
        val bitmap = Bitmap.createBitmap(257, 139, Bitmap.Config.ARGB_8888)
        for (custom in listOf(false, true)) {
            bitmap.eraseColor(Color.MAGENTA)
            val renderer = TerminalRenderer(27, Typeface.MONOSPACE).apply { customBackground = custom }
            renderer.render(emulator, Canvas(bitmap), 0, -1, -1, -1, -1, 257, 139, true)
            for (y in 0 until 139) for (x in 0 until 257) {
                assertEquals(if (custom) Color.MAGENTA else Color.BLACK, bitmap.getPixel(x, y))
            }
        }
        bitmap.recycle()
    }

    @Test fun fitBackgroundsBlocksAndSelectedCellsCoverEveryPixel() {
        val columns = 7
        val rows = 5
        val count = columns * rows
        val foreground = Color.rgb(30, 170, 220)
        val background = Color.rgb(200, 90, 40)
        for (size in listOf(16, 27, 37)) for (custom in listOf(false, true)) {
            val renderer = TerminalRenderer(size, Typeface.MONOSPACE).apply { customBackground = custom }
            for (shape in listOf("", "█")) for (matrix in listOf(1, 2)) {
                val grid = DirectVtScreen(columns, rows, Array(count) { shape },
                    IntArray(count) { foreground }, IntArray(count) { background },
                    IntArray(count) { if (it % 2 == 0) TextStyle.CHARACTER_ATTRIBUTE_INVERSE else 0 },
                    IntArray(count) { matrix }, IntArray(count) { matrix },
                    IntArray(count) { (it % columns) % matrix + 1 },
                    IntArray(count) { (it / columns) % matrix + 1 })
                val output = object : TerminalOutput() {
                    override fun write(data: ByteArray, offset: Int, count: Int) = Unit
                    override fun titleChanged(old: String?, new: String?) = Unit
                    override fun onCopyTextToClipboard(text: String) = Unit
                    override fun onPasteTextFromClipboard() = Unit
                    override fun onBell() = Unit
                    override fun onColorsChanged() = Unit
                }
                val emulator = TerminalEmulator(output, columns, rows, 10, 20, rows, TermuxCallbacks())
                emulator.setDirectScreen(grid)
                val bitmap = Bitmap.createBitmap(257, 139, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(Color.MAGENTA)
                renderer.render(emulator, Canvas(bitmap), 0, 1, 3, 2, 4, 257, 139, true)
                for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) {
                    val col = GridGeometry.cellAt(x.toFloat(), bitmap.width, columns)
                    val row = GridGeometry.cellAt(y.toFloat(), bitmap.height, rows)
                    val selected = row in 1..3 && col >= (if (row == 1) 2 else 0) && col <= (if (row == 3) 4 else columns - 1)
                    val inverse = selected xor ((row * columns + col) % 2 == 0)
                    val expected = if ((shape == "█") xor inverse) foreground else background
                    assertEquals("size=$size custom=$custom shape=$shape matrix=$matrix at $x,$y", expected, bitmap.getPixel(x, y))
                }
                bitmap.recycle()
            }
        }
    }
    private fun screen(
        glyphs: Array<String>,
        offsetX: IntArray,
        offsetY: IntArray
    ) = DirectVtScreen(
        4, 3, glyphs, IntArray(12) { Color.WHITE },
        IntArray(12) { if (it == 6) Color.BLUE else Color.BLACK },
        IntArray(12) { if (it < 2) TextStyle.CHARACTER_ATTRIBUTE_BOLD else 0 },
        IntArray(12) { 2 }, IntArray(12) { 1 }, offsetX, offsetY
    )

    private fun emulator(): TerminalEmulator {
        val output = object : TerminalOutput() {
            override fun write(data: ByteArray, offset: Int, count: Int) = Unit
            override fun titleChanged(old: String?, new: String?) = Unit
            override fun onCopyTextToClipboard(text: String) = Unit
            override fun onPasteTextFromClipboard() = Unit
            override fun onBell() = Unit
            override fun onColorsChanged() = Unit
        }
        return TerminalEmulator(output, 4, 3, 10, 20, 3, TermuxCallbacks())
    }

    @Test fun stripsAndClearedRowsMatchBlankCellsAtBothScales() {
        val emulator = emulator()
        val populated = arrayOf("中", "中", "", "", "", "", "中", "中", "中", "", "", "")
        val offsetX = intArrayOf(1, 2, 0, 0, 0, 0, 0, 2, 2, 0, 0, 0)
        val offsetY = intArrayOf(1, 1, 0, 0, 0, 0, 1, 0, 1, 0, 0, 0)
        val actual = screen(populated, offsetX, offsetY)
        val expected = screen(populated.copyOf().also { it[6] = ""; it[7] = "" }, offsetX, offsetY)
        val blank = screen(Array(12) { "" }, IntArray(12), IntArray(12))
        val scrolled = screen(
            Array(12) { if (it == 4 || it == 5) "中" else "" },
            IntArray(12) { when (it) { 4 -> 1; 5 -> 2; else -> 0 } },
            IntArray(12) { if (it == 4 || it == 5) 1 else 0 }
        )
        val renderer = TerminalRenderer(27, Typeface.MONOSPACE)

        for (fit in listOf(false, true)) {
            val bitmap = Bitmap.createBitmap(127, 131, Bitmap.Config.ARGB_8888)
            val reference = Bitmap.createBitmap(127, 131, Bitmap.Config.ARGB_8888)
            fun render(screen: DirectVtScreen, target: Bitmap) {
                emulator.setDirectScreen(screen)
                renderer.render(emulator, Canvas(target), 0, 1, 1, 3, 3, target.width, target.height, fit)
            }
            render(actual, bitmap)
            render(expected, reference)
            assertTrue("Stripe text must not paint ink (fit=$fit)", bitmap.sameAs(reference))
            render(blank, reference)
            assertFalse("Valid glyph fragments must remain visible (fit=$fit)", bitmap.sameAs(reference))
            render(scrolled, bitmap)
            val firstRowHeight = if (fit) bitmap.height / 3 else renderer.fontLineSpacing
            for (y in 0 until firstRowHeight) {
                for (x in 0 until bitmap.width) {
                    assertTrue("Scrolled row must be blank (fit=$fit)", bitmap.getPixel(x, y) == Color.BLACK)
                }
            }
            render(blank, bitmap)
            assertTrue("A cleared frame must erase previous ink (fit=$fit)", bitmap.sameAs(reference))
        }
    }

    @Test fun wideCursorCoversBothCellsAndClearsWhenRemoved() {
        val glyphs = Array(12) { if (it < 2) "中" else "" }
        val offsetX = IntArray(12) { if (it < 2) it + 1 else 0 }
        val offsetY = IntArray(12) { if (it < 2) 1 else 0 }
        val normal = screen(glyphs, offsetX, offsetY)
        val blockColor = Color.rgb(40, 100, 210)
        val block = screen(glyphs, offsetX, offsetY).apply {
            bg[0] = blockColor
            bg[1] = blockColor
        }
        val underline = screen(glyphs, offsetX, offsetY).apply {
            effects[0] = effects[0] or TextStyle.CHARACTER_ATTRIBUTE_UNDERLINE
            effects[1] = effects[1] or TextStyle.CHARACTER_ATTRIBUTE_UNDERLINE
        }
        val emulator = emulator()
        val renderer = TerminalRenderer(27, Typeface.MONOSPACE)
        val actual = Bitmap.createBitmap(128, 120, Bitmap.Config.ARGB_8888)
        val reference = Bitmap.createBitmap(128, 120, Bitmap.Config.ARGB_8888)
        fun render(screen: DirectVtScreen, target: Bitmap) {
            emulator.setDirectScreen(screen)
            renderer.render(emulator, Canvas(target), 0, -1, -1, -1, -1, target.width, target.height, true)
        }
        render(normal, reference)
        render(block, actual)
        assertEquals(blockColor, actual.getPixel(1, 1))
        assertEquals(blockColor, actual.getPixel(33, 1))
        render(underline, actual)
        val underlineRow = (0 until 40).firstOrNull { y ->
            actual.getPixel(1, y) != reference.getPixel(1, y) &&
                actual.getPixel(33, y) != reference.getPixel(33, y)
        }
        assertTrue("Underline should be visible at the same height across both cells", underlineRow != null)
        render(normal, actual)
        assertTrue("Clearing the cursor should restore both cells", actual.sameAs(reference))
    }

    @Test fun dimUsesTheEffectiveForegroundWithBoldAndInverse() {
        val foreground = Color.rgb(240, 210, 180)
        val background = Color.rgb(120, 90, 60)
        val dim = TextStyle.CHARACTER_ATTRIBUTE_DIM
        val glyphs = Array(12) { if (it < 4) "█" else "" }
        val style = IntArray(12)
        style[1] = dim
        style[2] = dim or TextStyle.CHARACTER_ATTRIBUTE_BOLD
        style[3] = dim or TextStyle.CHARACTER_ATTRIBUTE_INVERSE
        val grid = DirectVtScreen(
            4, 3, glyphs, IntArray(12) { foreground }, IntArray(12) { background },
            style, IntArray(12) { 1 }, IntArray(12) { 1 },
            IntArray(12) { 1 }, IntArray(12) { 1 }
        )
        val emulator = emulator()
        emulator.setDirectScreen(grid)
        val renderer = TerminalRenderer(27, Typeface.MONOSPACE)
        val bitmap = Bitmap.createBitmap(128, 120, Bitmap.Config.ARGB_8888)
        renderer.render(emulator, Canvas(bitmap), 0, -1, -1, -1, -1, bitmap.width, bitmap.height, true)
        val expected = listOf(foreground, Color.rgb(160, 140, 120), Color.rgb(160, 140, 120), Color.rgb(80, 60, 40))
        for ((column, color) in expected.withIndex()) {
            assertEquals("Cell ${column + 1}", color, bitmap.getPixel(column * 32 + 16, 20))
        }
    }
}
