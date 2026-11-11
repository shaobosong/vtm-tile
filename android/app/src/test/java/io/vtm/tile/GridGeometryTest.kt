package io.vtm.tile

import com.termux.view.GridGeometry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GridGeometryTest {
    @Test fun everyPixelBelongsToExactlyItsPaintedCell() {
        for (extent in listOf(127, 257, 1081, 2347)) {
            for (cells in listOf(3, 4, 17, 43, 81)) {
                assertEquals(0, GridGeometry.edge(0, extent, cells))
                assertEquals(extent, GridGeometry.edge(cells, extent, cells))
                for (cell in 0 until cells) {
                    val left = GridGeometry.edge(cell, extent, cells)
                    val right = GridGeometry.edge(cell + 1, extent, cells)
                    assertTrue(right > left)
                    for (pixel in left until right) {
                        assertEquals(cell, GridGeometry.cellAt(pixel.toFloat(), extent, cells))
                        assertEquals(cell, GridGeometry.cellAt(pixel + .999f, extent, cells))
                    }
                }
                assertEquals(-1, GridGeometry.cellAt(-.01f, extent, cells))
                assertEquals(cells, GridGeometry.cellAt(extent.toFloat(), extent, cells))
            }
        }
    }

    @Test fun clippedMatrixEdgesExtrapolateBeyondTheViewport() {
        assertEquals(-32, GridGeometry.edge(-1, 127, 4))
        assertEquals(0, GridGeometry.edge(0, 127, 4))
        assertEquals(32, GridGeometry.edge(1, 127, 4))
        assertEquals(64, GridGeometry.edge(2, 127, 4))
        assertEquals(159, GridGeometry.edge(5, 127, 4))
    }
}
