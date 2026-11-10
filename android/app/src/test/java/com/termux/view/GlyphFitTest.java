package com.termux.view;

import org.junit.Test;
import static org.junit.Assert.*;

public class GlyphFitTest {
    @Test public void squareAndCircleRemainProportionalInNarrowCells() {
        float scale = GlyphFit.scale(8, 16, 4, 16, -12, 4);
        assertEquals(0.5f, scale, 0.0001f);
        assertTrue(16 * scale <= 20);
        assertEquals(8, 16 * scale, 0.0001f);
    }
    @Test public void tallGlyphAlsoFitsAndNarrowGlyphIsNeverEnlarged() {
        assertEquals(0.25f, GlyphFit.scale(8, 16, 4, 16, -64, 16), 0.0001f);
        assertEquals(1f, GlyphFit.scale(8, 16, 4, 4, -8, 2), 0.0001f);
        assertEquals(0.5f, GlyphFit.scale(8, 16, 4, 16, 0, 0), 0.0001f);
        assertEquals(1f, GlyphFit.scale(8, 16, 4, 0, 0, 0), 0.0001f);
    }
    @Test public void brailleKeepsItsPositionRelativeToBaseline() {
        // Noto Sans Symbols 2 metrics at 100 px: equal height, different dot rows.
        float upper = GlyphFit.scale(60, 80, 20, 70, -69.9f, -5.9f);
        float lower = GlyphFit.scale(60, 80, 20, 70, -44.9f, 19.1f);
        assertEquals(6f / 7, upper, 0.0001f);
        assertEquals(upper, lower, 0.0001f);
        assertEquals(25 * upper, (-44.9f * lower) - (-69.9f * upper), 0.0001f);
    }
    @Test public void eachSideOfBaselineMustFitIndependently() {
        // Total height fits the cell, but the descender exceeds its available space.
        assertEquals(0.25f, GlyphFit.scale(8, 16, 4, 16, -4, 16), 0.0001f);
        assertEquals(0.25f, GlyphFit.scale(8, 4, 16, 16, -16, 4), 0.0001f);
        assertEquals(0f, GlyphFit.scale(8, 20, 0, 16, -4, 16), 0.0001f);
    }
}
