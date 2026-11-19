package com.termux.view;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class GlyphFitLineHeightTest {
    @Test public void baselineOutsideShortCellNeverMirrorsFallbackGlyph() {
        assertEquals(0f, GlyphFit.scale(12f, 9f, -7f, 20f, -18f, 4f), 0f);
        assertEquals(0f, GlyphFit.scale(12f, -2f, 4f, 20f, -18f, 4f), 0f);
    }

    @Test public void ordinaryCellStillFitsEachSideOfBaseline() {
        assertEquals(.5f, GlyphFit.scale(12f, 9f, 3f, 20f, -18f, 4f), .0001f);
    }
}
