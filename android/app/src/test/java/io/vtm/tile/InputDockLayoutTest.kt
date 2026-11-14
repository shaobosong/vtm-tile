package io.vtm.tile

import org.junit.Assert.*
import org.junit.Test

class InputDockLayoutTest {
    @Test fun imeAndPanelShareOneBottomAllocationDuringHideAnimation() {
        assertEquals(InputDockLayout(280,280),inputDockLayout(600,200,280,0,true,80))
        assertEquals(InputDockLayout(300,300),inputDockLayout(600,300,300,0,true,80))
    }
    @Test fun vtmToImeHandoffKeepsTerminalHeightUntilImeAcknowledges() {
        assertEquals(InputDockLayout(280,0),inputDockLayout(600,0,280,280,false,80))
        assertEquals(InputDockLayout(280,0),inputDockLayout(600,100,280,280,false,80))
        assertEquals(InputDockLayout(300,0),inputDockLayout(600,300,280,280,false,80))
        assertEquals(InputDockLayout(300,0),inputDockLayout(600,300,280,0,false,80))
    }
    @Test fun panelShrinksInLandscapeAndReservesTerminalSpace() {
        assertEquals(InputDockLayout(120,120),inputDockLayout(200,0,280,0,true,80))
        assertEquals(InputDockLayout(0,0),inputDockLayout(60,0,280,0,true,80))
    }
    @Test fun hiddenModeHasNoSyntheticPanelOrHandoffPadding() {
        assertEquals(InputDockLayout(0,0),inputDockLayout(600,0,280,0,false,80))
        assertEquals(InputDockLayout(200,0),inputDockLayout(600,200,280,0,false,80))
    }
    @Test fun oldOrientationHandoffCannotExceedCurrentWindow() {
        assertEquals(InputDockLayout(120,0),inputDockLayout(200,0,280,500,false,80))
    }
}
