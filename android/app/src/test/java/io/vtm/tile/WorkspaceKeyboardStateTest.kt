package io.vtm.tile

import org.junit.Assert.*
import org.junit.Test

class WorkspaceKeyboardStateTest {
    @Test fun clicksOpenImeThenAlternateWithVtmUntilExplicitDismissal() {
        val state=WorkspaceKeyboardState()
        assertEquals(WorkspaceInputMode.HIDDEN,state.mode)
        repeat(4){
            state.toggle();assertEquals(WorkspaceInputMode.IME,state.mode)
            state.toggle();assertEquals(WorkspaceInputMode.VTM,state.mode)
        }
        state.hide();assertEquals(WorkspaceInputMode.HIDDEN,state.mode)
        state.toggle();assertEquals(WorkspaceInputMode.IME,state.mode)
    }
    @Test fun vtmAndImeAreMutuallyExclusiveAndExplicitOpenAlwaysLeavesVtm() {
        val state=WorkspaceKeyboardState()
        state.showVtm();assertEquals(WorkspaceInputMode.VTM,state.mode);assertFalse(state.shown)
        state.showVtm();assertEquals(WorkspaceInputMode.VTM,state.mode)
        state.toggle();assertEquals(WorkspaceInputMode.IME,state.mode);assertTrue(state.shown)
        state.showVtm();state.request(true);assertEquals(WorkspaceInputMode.IME,state.mode)
        state.showVtm();state.hide();assertEquals(WorkspaceInputMode.HIDDEN,state.mode)
    }
    @Test fun sameImeProjectionStillNotifiesTheHostWhenVtmIsRequested() {
        val state=WorkspaceKeyboardState();val events=mutableListOf<Boolean>()
        state.observe{events.add(it)}
        state.showVtm()
        assertEquals(listOf(false,false),events)
    }
    @Test fun windowSpecificImeHeightsAndHandoffStaySessionOwned() {
        val state=WorkspaceKeyboardState()
        state.recordImeHeight(360,800,300)
        assertEquals(300,state.imeHeight(360,800));assertNull(state.imeHeight(800,360))
        state.recordPanelHeight(280);state.showVtm();state.request(true)
        assertEquals(280,state.imeTransitionHeight)
        state.finishImeTransition();assertEquals(0,state.imeTransitionHeight)
        state.showVtm();state.request(true);state.hide();assertEquals(0,state.imeTransitionHeight)
        assertEquals(WorkspaceInputMode.HIDDEN,WorkspaceKeyboardState().mode)
    }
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
