package io.vtm.tile

import org.junit.Assert.*
import org.junit.Test

class ConnectionKeepAliveTest {
    @Test fun onlyRunningEnabledConnectionsHoldLockAndUpdatesAreIdempotent() {
        var acquisitions=0
        var releases=0
        val protection=ConnectionKeepAlive({acquisitions++},{releases++})
        protection.update(true,false)
        protection.update(false,true)
        protection.close()
        assertEquals(0,acquisitions);assertEquals(0,releases)
        protection.update(true,true)
        protection.update(true,true)
        assertEquals(1,acquisitions)
        protection.update(false,true)
        assertEquals(1,releases)
        protection.update(true,true)
        protection.update(true,false)
        protection.close()
        assertEquals(2,acquisitions);assertEquals(2,releases)
    }
    @Test fun destructionOrStartupFailureReleasesOnceAndAllowsNextConnection() {
        var held=false
        val protection=ConnectionKeepAlive({check(!held);held=true},{check(held);held=false})
        protection.update(true,true)
        protection.close()
        protection.close()
        assertFalse(held)
        protection.update(true,true)
        assertTrue(held)
        protection.close()
        assertFalse(held)
    }
    @Test fun failedAcquisitionDoesNotLeaveControllerMarkedHeld() {
        var attempts=0
        val protection=ConnectionKeepAlive({if(attempts++==0)throw SecurityException("denied")},{})
        try{protection.update(true,true);fail("expected denial")}catch(_:SecurityException){}
        protection.update(true,true)
        assertEquals(2,attempts)
        protection.close()
    }
}
