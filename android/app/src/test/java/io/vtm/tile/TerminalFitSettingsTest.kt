package io.vtm.tile

import org.junit.Assert.*
import org.junit.Test

class TerminalFitSettingsTest {
    @Test fun fitDefaultsOffAndParticipatesInDraftHistory() {
        val original=WorkspaceSettingsValue()
        assertFalse(original.terminalFit)
        val history=SettingsDraftHistory(original)
        history.edit{it.copy(terminalFit=true)}
        assertTrue(history.finish().terminalFit)
        assertFalse(original.terminalFit)
        history.undo();assertEquals(original,history.finish())
        history.redo();assertTrue(history.finish().terminalFit)
        history.edit{it.copy(font=18f)}
        assertTrue(history.finish().terminalFit)
        val token=history.begin()
        history.preview(token){it.copy(terminalFit=false)}
        history.cancel(token)
        assertTrue(history.finish().terminalFit)
    }
}
