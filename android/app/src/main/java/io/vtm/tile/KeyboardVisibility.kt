package io.vtm.tile

/** Session intent and observed IME visibility are separate; only the focused host issues effects. */
internal class KeyboardVisibility(
    private val state:WorkspaceKeyboardState,
    private val visible:()->Boolean?,
    private val apply:(Boolean,Long)->Unit
) {
    private var attached=false
    private var focused=false
    private var allowed=false
    private var unsubscribe:(()->Unit)?=null
    private var lastVisible:Boolean?=null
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
        // A popup can already have hidden the IME when window-focus loss is delivered.
        // Keep the last visibility observed while we controlled this window.
        if(focused && !value && lastVisible==null)lastVisible=visible()
        generation++
        focused=value
        pending=null;confirmedShown=false
        unsubscribe?.invoke();unsubscribe=null
        if(attached && focused) {
            lastVisible=visible()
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
        // A VTM -> IME request is explicit, even while the old IME hide is animating.
        if(state.mode==WorkspaceInputMode.VTM){state.request(true);return}
        val actual=if(focused)visible() else lastVisible
        state.request(!(actual ?: state.shown))
    }
    fun showVtm() {if(attached && allowed)state.showVtm()}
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
        lastVisible=actual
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
        pending=null;confirmedShown=false;lastVisible=null
        unsubscribe?.invoke();unsubscribe=null
    }
}
