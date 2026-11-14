package io.vtm.tile

import androidx.compose.runtime.*

enum class WorkspaceInputMode { HIDDEN, IME, VTM }

/** Session-owned user intent. Window focus and transient IME visibility never toggle it. */
class WorkspaceKeyboardState {
    var mode by mutableStateOf(WorkspaceInputMode.HIDDEN)
        private set
    val shown get()=mode==WorkspaceInputMode.IME
    var imeTransitionHeight by mutableIntStateOf(0)
        private set
    private var panelHeight=0
    private val imeHeights=mutableMapOf<Pair<Int,Int>,Int>()
    private var observer:((Boolean)->Unit)?=null
    fun toggle()=requestMode(if(mode==WorkspaceInputMode.IME)WorkspaceInputMode.VTM else WorkspaceInputMode.IME)
    fun hide()=set(WorkspaceInputMode.HIDDEN)
    fun showVtm()=requestMode(WorkspaceInputMode.VTM)
    internal fun recordPanelHeight(height:Int){panelHeight=height}
    internal fun recordImeHeight(width:Int,height:Int,inset:Int){if(inset>0)imeHeights[width to height]=inset}
    internal fun imeHeight(width:Int,height:Int)=imeHeights[width to height]
    internal fun finishImeTransition(){imeTransitionHeight=0}
    /** An explicit command must reach the host even when a previous command did not take effect. */
    internal fun request(value:Boolean) {
        requestMode(if(value)WorkspaceInputMode.IME else WorkspaceInputMode.HIDDEN)
    }
    internal fun isObservedBy(callback:(Boolean)->Unit)=observer===callback
    internal val hasObserver get()=observer!=null
    private fun set(value:WorkspaceInputMode) {
        if(mode==value)return
        requestMode(value)
    }
    private fun requestMode(value:WorkspaceInputMode) {
        if(mode==WorkspaceInputMode.VTM && value==WorkspaceInputMode.IME)imeTransitionHeight=panelHeight
        else if(value!=WorkspaceInputMode.IME)imeTransitionHeight=0
        mode=value
        observer?.invoke(shown)
    }
    fun observe(callback:(Boolean)->Unit):()->Unit {
        observer=callback
        callback(shown)
        return {if(observer===callback)observer=null}
    }
}
