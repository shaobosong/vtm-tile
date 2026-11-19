package io.vtm.tile

import org.junit.Assert.*
import org.junit.Test

class LineHeightSettingsTest {
    @Test fun missingAndInvalidValuesUseFixedDefaultWhileExplicitValuesAreBounded() {
        assertEquals(1.2f,WorkspaceSettingsValue().lineHeight)
        assertEquals(1.2f,normalizedLineHeight(null))
        for(value in listOf(Float.NaN,Float.POSITIVE_INFINITY,Float.NEGATIVE_INFINITY))
            assertEquals(1.2f,normalizedLineHeight(value))
        assertEquals(.1f,normalizedLineHeight(-1f))
        assertEquals(10f,normalizedLineHeight(11f))
        assertEquals(1.2f,normalizedLineHeight(1.2f))
    }

    @Test fun sliderGestureAndResetEachHaveOneHistoryEntryAndLeaveSavedValueUntouched() {
        val saved=WorkspaceSettingsValue()
        val history=SettingsDraftHistory(saved)
        val token=history.begin()
        history.preview(token){it.copy(lineHeight=1.2f)}
        history.preview(token){it.copy(lineHeight=1.8f)}
        history.commit(token)
        assertEquals(1.8f,history.finish().lineHeight)
        assertEquals(DEFAULT_LINE_HEIGHT,saved.lineHeight)
        history.undo()
        assertEquals(saved,history.current.value)
        assertFalse(history.canUndo)
        history.redo()
        history.edit{it.copy(lineHeight=DEFAULT_LINE_HEIGHT)}
        assertEquals(DEFAULT_LINE_HEIGHT,history.finish().lineHeight)
        history.undo()
        assertEquals(1.8f,history.current.lineHeight)
        history.redo()
        assertEquals(saved,history.finish())
    }

    @Test fun canceledGestureCannotChangeSavedOrRestoredDraft() {
        val saved=WorkspaceSettingsValue(lineHeight=1.4f)
        val history=SettingsDraftHistory(saved)
        val token=history.begin()
        history.preview(token){it.copy(lineHeight=2f)}
        history.cancel(token)
        history.preview(token){it.copy(lineHeight=3f)}
        assertEquals(saved,history.finish())
        assertFalse(history.canUndo)
    }
}
