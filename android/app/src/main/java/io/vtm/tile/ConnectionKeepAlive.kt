package io.vtm.tile

/** Owned by the connection service; acquiring/releasing must run on its main thread. */
internal class ConnectionKeepAlive(private val acquire:()->Unit,private val release:()->Unit) {
    private var held=false
    fun update(enabled:Boolean,running:Boolean) {
        val needed=enabled && running
        if(needed==held)return
        if(needed)acquire() else release()
        held=needed
    }
    fun close()=update(false,false)
}
