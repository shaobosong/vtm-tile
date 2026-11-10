package com.termux.view.textselection;

import com.termux.terminal.TerminalBuffer;
import org.junit.Test;
import static org.junit.Assert.*;

public class SelectionEndTest {
    @Test public void bothCellsOfWideCharactersSelectTheirLastCell() {
        String line = "a中e\u0301文😀";
        int[] expected = {0, 2, 2, 3, 5, 5, 7, 7};
        for (int x = 0; x < expected.length; x++)
            assertEquals("column " + x, expected[x],
                TextSelectionCursorController.getValidSelectionEndX(line, x));
    }

    @Test public void asciiSpacesAndEmptyRowsKeepTheirColumn() {
        for (String line : new String[]{"", "abc", " a  中"}) {
            for (int x = 0; x < 4; x++)
                assertEquals(x, TextSelectionCursorController.getValidSelectionEndX(line, x));
        }
    }

    @Test public void fullRowIsNeededWhenTargetIsFirstCellOfNonInitialWideCharacter() {
        TerminalBuffer screen = new TerminalBuffer(8, 8, 2);
        screen.setChar(0, 0, 'a', 0L);
        screen.setChar(1, 0, '中', 0L);
        screen.setChar(3, 0, '文', 0L);
        assertEquals("a", screen.getSelectedText(0, 0, 1, 0));
        String line = screen.getSelectedText(0, 0, 7, 0);
        assertEquals(2, TextSelectionCursorController.getValidSelectionEndX(line, 1));
        assertEquals("a中", screen.getSelectedText(0, 0,
            TextSelectionCursorController.getValidSelectionEndX(line, 1), 0));
        assertEquals(4, TextSelectionCursorController.getValidSelectionEndX(line, 3));
    }
}
