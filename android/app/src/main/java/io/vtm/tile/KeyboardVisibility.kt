package io.vtm.tile

/** Session intent and observed IME visibility are separate; only the focused host issues effects. */
internal class KeyboardVisibility(
    private val state:WorkspaceKeyboardState,
    private val apply:(Boolean,Long)->Unit
) {
    private var attached=false
    private var focused=false
    private var allowed=false
    private var unsubscribe:(()->Unit)?=null
    private var pending:Boolean?=null
    private var confirmedShown=false
    private val observer:(Boolean)->Unit={refresh()}
    var generation=0L
        private set
    val ownsState get()=state.isObservedBy(observer)
    val active get()=attached && focused && ownsState
    val enabled get()=active && allowed && state.shown

    fun attach(focused:Boolean,allowed:Boolean) {
        attached=true
        this.allowed=allowed
        focusChanged(focused)
    }
    fun focusChanged(value:Boolean) {
        generation++
        focused=value
        pending=null;confirmedShown=false
        unsubscribe?.invoke();unsubscribe=null
        if(attached && focused) {
            unsubscribe=state.observe(observer)
        }
    }
    fun interactionChanged(value:Boolean) {
        if(allowed==value)return
        allowed=value
        refresh()
    }
    fun toggle() {
        if(!attached || !allowed)return
        // Advance intent even while the previous platform animation is still in flight.
        state.toggle()
    }
    private fun refresh() {
        if(!active)return
        generation++
        pending=allowed && state.shown
        confirmedShown=false
        apply(pending==true,generation)
    }
    fun isCurrent(id:Long,show:Boolean)=active && generation==id && (allowed && state.shown)==show
    fun observe(actual:Boolean,settled:Boolean) {
        if(!active)return
        if(!settled)return
        if(pending==actual) {
            pending=null
            confirmedShown=actual && allowed && state.shown
        } else if(!actual && pending==null && confirmedShown && allowed && state.shown) {
            // A settled external dismissal, not a stale hide while a new show is pending.
            confirmedShown=false
            state.hide()
        }
    }
    fun detach() {
        generation++
        attached=false;focused=false
        pending=null;confirmedShown=false
        unsubscribe?.invoke();unsubscribe=null
    }
}
