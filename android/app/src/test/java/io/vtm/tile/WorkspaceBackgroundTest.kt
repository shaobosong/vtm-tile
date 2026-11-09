package io.vtm.tile

import org.junit.Assert.*
import org.junit.Test

class WorkspaceBackgroundTest {
    @Test fun defaultsAndInvalidValuesAreSafe() {
        assertEquals("none",WorkspaceSettingsValue().background.mode)
        assertEquals("none",WorkspaceBackground("unknown").normalized().mode)
        assertEquals(0xFF123456.toInt(),WorkspaceBackground("color",0x123456).normalized().color)
        assertEquals(0xFFAABBCC.toInt(),parseBackgroundColor("#aAbBcC"))
        listOf("red","#123","#12345678","#gggggg","123456").forEach{assertNull(parseBackgroundColor(it))}
    }
    @Test fun backgroundHistoryAndSaveKeepAllFields() {
        val original=WorkspaceSettingsValue(theme="dark",font=18f)
        val history=SettingsDraftHistory(original)
        val color=WorkspaceBackground("color",0xFF123456.toInt())
        val image=color.copy(mode="image",image="test-image.png")
        history.edit{it.copy(background=color)}
        history.edit{it.copy(background=image)}
        history.undo();assertEquals(color,history.current.background)
        history.undo();assertEquals(original,history.current.value)
        history.redo();history.redo()
        assertEquals(original.copy(background=image),history.finish())
        assertEquals(original.background,SettingsDraftHistory(original).finish().background)
    }
}
