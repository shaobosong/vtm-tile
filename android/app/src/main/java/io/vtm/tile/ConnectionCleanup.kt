package io.vtm.tile

import java.io.Closeable

/** Called on the service thread; detached resources are closed off that thread exactly once. */
internal class ConnectionCleanup(private val dispatch:(()->Unit)->Unit) {
    private var started=false
    fun close(vararg resources:Closeable?) {
        if(started)return
        started=true
        val detached=resources.filterNotNull()
        if(detached.isEmpty())return
        dispatch {detached.forEach {resource->runCatching {resource.close()}}}
    }
}
