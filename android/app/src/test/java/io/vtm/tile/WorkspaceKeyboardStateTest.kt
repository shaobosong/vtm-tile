package io.vtm.tile

import org.junit.Assert.*
import org.junit.Test

class WorkspaceKeyboardStateTest {
    @Test fun rapidTogglesAndUserDismissalHaveOneSourceOfTruth() {
        val state=WorkspaceKeyboardState()
        val effects=mutableListOf<Boolean>()
        state.observe{effects.add(it)}
        state.toggle();state.toggle();state.toggle();state.hide();state.hide()
        assertEquals(listOf(false,true,false,true,false),effects)
        assertFalse(state.shown)
    }
    @Test fun recreatedHostReceivesIntentAndOldHostCannotRemoveItsSubscription() {
        val state=WorkspaceKeyboardState()
        val old=mutableListOf<Boolean>();val fresh=mutableListOf<Boolean>()
        val removeOld=state.observe{old.add(it)}
        state.toggle()
        val removeFresh=state.observe{fresh.add(it)}
        removeOld()
        state.hide()
        assertEquals(listOf(false,true),old)
        assertEquals(listOf(true,false),fresh)
        removeFresh()
        state.toggle()
        assertEquals(listOf(true,false),fresh)
        assertTrue(state.shown)
    }
    @Test fun unboundIntentCanBeReversedBeforeAWindowBecomesAvailable() {
        val state=WorkspaceKeyboardState()
        state.toggle();state.hide()
        val effects=mutableListOf<Boolean>()
        state.observe{effects.add(it)}
        assertEquals(listOf(false),effects)
    }

    @Test fun explicitRetryReachesTheHostEvenWhenTheIntentDidNotChange() {
        val state=WorkspaceKeyboardState()
        val effects=mutableListOf<Boolean>()
        state.observe{effects.add(it)}
        state.request(false)
        state.request(false)
        assertEquals(listOf(false,false,false),effects)
        state.hide() // Passive cleanup is still idempotent.
        assertEquals(3,effects.size)
    }
}
