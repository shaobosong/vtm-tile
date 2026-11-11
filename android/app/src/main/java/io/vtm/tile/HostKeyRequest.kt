package io.vtm.tile

import java.util.concurrent.CountDownLatch

internal class HostKeyRequest(val info:HostKeyInfo) {
    private val ready=CountDownLatch(1)
    @Volatile private var accepted=false
    @Synchronized fun answer(allow:Boolean) {
        if(ready.count!=0L){accepted=allow;ready.countDown()}
    }
    fun await():Boolean {ready.await();return accepted}
}
