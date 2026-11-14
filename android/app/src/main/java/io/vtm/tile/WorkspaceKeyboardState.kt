package io.vtm.tile

/** Session-owned user intent. Window focus and transient IME visibility never toggle it. */
class WorkspaceKeyboardState {
    var shown=false
        private set
    private var observer:((Boolean)->Unit)?=null
    fun toggle()=set(!shown)
    fun hide()=set(false)
    /** An explicit command must reach the host even when a previous command did not take effect. */
    internal fun request(value:Boolean) {
        shown=value
        observer?.invoke(value)
    }
    internal fun isObservedBy(callback:(Boolean)->Unit)=observer===callback
    internal val hasObserver get()=observer!=null
    private fun set(value:Boolean) {
        if(shown==value)return
        shown=value
        observer?.invoke(value)
    }
    fun observe(callback:(Boolean)->Unit):()->Unit {
        observer=callback
        callback(shown)
        return {if(observer===callback)observer=null}
    }
}
