package io.vtm.tile

import org.junit.Assert.*
import org.junit.Test

class KeyboardVisibilityTest {
    @Test fun vtmRequestsHideAndInvalidatesEveryQueuedImeShow() {
        val host=Host();host.attach();host.visibility.toggle()
        val old=host.requests.last()
        host.visibility.toggle()
        assertEquals(WorkspaceInputMode.VTM,host.state.mode)
        assertFalse(host.requests.last().first);assertFalse(host.visibility.enabled)
        assertFalse(host.visibility.isCurrent(old.second,true))
        host.visibility.observe(false,true)
        assertEquals(WorkspaceInputMode.VTM,host.state.mode)
    }
    @Test fun toggleFromVtmExplicitlyShowsImeEvenIfItsPreviousHideHasNotFinished() {
        val host=Host();host.attach();host.actual=true
        host.state.showVtm();host.visibility.toggle()
        assertEquals(WorkspaceInputMode.IME,host.state.mode)
        assertTrue(host.requests.last().first)
    }
    @Test fun vtmSurvivesFocusAndModalInteractionChangesWithoutOpeningIme() {
        val host=Host();host.attach();host.state.showVtm()
        host.visibility.focusChanged(false);host.visibility.focusChanged(true)
        host.visibility.interactionChanged(false);host.visibility.interactionChanged(true)
        assertEquals(WorkspaceInputMode.VTM,host.state.mode)
        assertTrue(host.requests.all{!it.first})
    }
    private class Host(val state:WorkspaceKeyboardState=WorkspaceKeyboardState()) {
        var actual:Boolean?=false
        val requests=mutableListOf<Pair<Boolean,Long>>()
        val visibility=KeyboardVisibility(state,{show,id->requests+=show to id})
        fun attach()=visibility.attach(true,true)
        fun finish() {
            actual=requests.last().first
            visibility.observe(actual!!,true)
        }
    }

    @Test fun lateImeHideCannotOverrideTheNextExplicitSwitch() {
        val host=Host();host.attach()
        host.visibility.toggle();host.finish()
        assertTrue(host.actual!!)
        host.visibility.toggle() // Hide is pending, but VTM is already the target.
        assertFalse(host.state.shown)
        assertEquals(WorkspaceInputMode.VTM,host.state.mode)
        assertTrue(host.actual!!)
        val count=host.requests.size
        host.visibility.toggle()
        assertTrue(host.state.shown)
        assertEquals(count+1,host.requests.size)
        assertTrue(host.requests.last().first)
        host.visibility.observe(false,true) // Old hide acknowledgement.
        assertTrue(host.state.shown)
        host.finish()
        assertTrue(host.actual!!)
    }

    @Test fun rapidClicksAdvanceIntentBeforeInsetsOrShowAcknowledgementsArrive() {
        val host=Host();host.attach()
        host.visibility.toggle();host.visibility.toggle()
        assertEquals(WorkspaceInputMode.VTM,host.state.mode)
        assertFalse(host.actual!!)
        assertFalse(host.requests.last().first)
        host.actual=null
        host.visibility.toggle()
        assertTrue(host.state.shown)
        assertTrue(host.requests.last().first)
    }

    @Test fun newerHideAndDetachInvalidateQueuedShow() {
        val host=Host();host.attach()
        host.visibility.toggle()
        val show=host.requests.last()
        host.state.request(false)
        assertFalse(host.visibility.isCurrent(show.second,true))
        val hide=host.requests.last()
        assertTrue(host.visibility.isCurrent(hide.second,false))
        host.visibility.detach()
        assertFalse(host.visibility.isCurrent(hide.second,false))
    }

    @Test fun staleHiddenInsetsCannotCancelAPendingShowButSystemDismissalCan() {
        val host=Host();host.attach()
        host.visibility.toggle()
        host.visibility.observe(false,true)
        assertTrue(host.state.shown)
        host.finish()
        host.visibility.observe(false,false) // Animation has not finished.
        assertTrue(host.state.shown)
        host.actual=false
        host.visibility.observe(false,true)
        assertFalse(host.state.shown)
        assertFalse(host.requests.last().first)
    }

    @Test fun blockedInteractionHidesEffectivelyAndRestoresTheUserIntent() {
        val host=Host();host.attach()
        host.visibility.toggle();host.finish()
        host.visibility.interactionChanged(false)
        assertFalse(host.visibility.enabled)
        assertFalse(host.requests.last().first)
        host.finish()
        assertTrue(host.state.shown)
        host.visibility.interactionChanged(true)
        assertTrue(host.visibility.enabled)
        assertTrue(host.requests.last().first)
        host.finish()
        assertTrue(host.actual!!)
    }

    @Test fun focusRecoveryAppliesIntentWithoutIssuingCommandsIntoAnotherWindow() {
        val host=Host();host.attach()
        host.visibility.toggle();host.finish()
        host.visibility.focusChanged(false)
        val count=host.requests.size
        host.state.request(false)
        assertEquals(count,host.requests.size)
        host.visibility.focusChanged(true)
        assertFalse(host.requests.last().first)
    }

    @Test fun unfocusedSwitchAdvancesSavedModeAndAppliesOnFocusRecovery() {
        val host=Host();host.attach()
        host.visibility.toggle();host.finish()
        host.actual=false // Popup activation hides the IME before the focus callback arrives.
        host.visibility.focusChanged(false)
        host.visibility.toggle()
        assertFalse(host.state.shown)
        assertEquals(WorkspaceInputMode.VTM,host.state.mode)
        host.visibility.focusChanged(true)
        assertFalse(host.requests.last().first)
        host.finish()
        assertFalse(host.actual!!)
    }

    @Test fun replacementHostOwnsEffectsAndOldDetachCannotUnsubscribeIt() {
        val state=WorkspaceKeyboardState()
        val old=Host(state);old.attach();old.visibility.toggle()
        val queued=old.requests.last()
        val fresh=Host(state);fresh.attach()
        assertFalse(old.visibility.isCurrent(queued.second,true))
        old.visibility.detach()
        state.request(false)
        assertFalse(fresh.requests.last().first)
        assertTrue(fresh.visibility.ownsState)
    }
}
