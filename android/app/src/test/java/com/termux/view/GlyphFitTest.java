package com.termux.view;

import org.junit.Test;
import static org.junit.Assert.*;

public class GlyphFitTest {
    @Test public void squareAndCircleRemainProportionalInNarrowCells() {
        float scale = GlyphFit.scale(8, 20, 16, 16);
        assertEquals(0.5f, scale, 0.0001f);
        assertTrue(16 * scale <= 20);
        assertEquals(8, 16 * scale, 0.0001f);
    }
    @Test public void tallGlyphAlsoFitsAndNarrowGlyphIsNeverEnlarged() {
        assertEquals(0.25f, GlyphFit.scale(8, 20, 16, 80), 0.0001f);
        assertEquals(1f, GlyphFit.scale(8, 20, 4, 10), 0.0001f);
        assertEquals(0.5f, GlyphFit.scale(8, 20, 16, 0), 0.0001f);
    }
}
