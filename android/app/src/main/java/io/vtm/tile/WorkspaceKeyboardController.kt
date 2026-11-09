package io.vtm.tile

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.view.KeyEvent
import android.view.View
import android.view.Window
import android.view.WindowManager.LayoutParams
import android.view.inputmethod.InputMethodManager
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/** The only owner of workspace IME effects. It has no knowledge of individual dialogs. */
internal class WorkspaceKeyboardController(private val editor:View,val state:WorkspaceKeyboardState,private val beforeBack:()->Boolean={false}) {
    private var attached=false
    val enabled get()=attached && state.shown
    private val imm get()=editor.context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
    private var window:Window?=null
    private var originalMode=0
    private var unsubscribe:(()->Unit)?=null
    private var observedVisible=false
    private var back:Any?=null
    private val show=Runnable {
        if(enabled && editor.isAttachedToWindow && editor.hasWindowFocus() && editor.requestFocus())
            imm.showSoftInput(editor,0)
    }
    private val confirmDismissal=Runnable {
        if(enabled && observedVisible && editor.hasWindowFocus() &&
            ViewCompat.getRootWindowInsets(editor)?.isVisible(WindowInsetsCompat.Type.ime())==false)
            state.hide()
    }
    fun attach() {
        if(attached)return
        attached=true
        window=findActivity(editor.context)?.window
        originalMode=window?.attributes?.softInputMode?:0
        ViewCompat.setOnApplyWindowInsetsListener(editor) {_,insets ->
            val visible=(ViewCompat.getRootWindowInsets(editor)?:insets).isVisible(WindowInsetsCompat.Type.ime())
            if(editor.hasWindowFocus()) {
                if(visible && !state.shown)imm.hideSoftInputFromWindow(editor.windowToken,0)
                // A completed dismissal while this window owns input is a user/system close.
                // Transient disappearance while another window owns input is not a close.
                editor.removeCallbacks(confirmDismissal)
                if(!visible && observedVisible && state.shown)editor.post(confirmDismissal)
                if(visible)observedVisible=state.shown
            }
            insets
        }
        unsubscribe=state.observe {applyState()}
    }
    private fun applyState() {
        if(!attached)return
        editor.removeCallbacks(show)
        editor.removeCallbacks(confirmDismissal)
        val mode=if(state.shown)LayoutParams.SOFT_INPUT_STATE_UNCHANGED else LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
        window?.setSoftInputMode((originalMode and LayoutParams.SOFT_INPUT_MASK_STATE.inv()) or mode)
        // Re-evaluate the editor gate before issuing an IME request.
        imm.restartInput(editor)
        if(state.shown) {
            if(editor.hasWindowFocus()) {editor.requestFocus();editor.post(show)}
        } else {
            observedVisible=false
            imm.hideSoftInputFromWindow(editor.windowToken,0)
        }
        updateBackCallback()
    }
    fun focusChanged(focused:Boolean) {
        observedVisible=false
        editor.removeCallbacks(show)
        editor.removeCallbacks(confirmDismissal)
        if(focused)applyState() else updateBackCallback()
    }
    fun backBeforeIme(event:KeyEvent):Boolean {
        if(!enabled)return false
        if(event.action==KeyEvent.ACTION_UP && !event.isCanceled)handleBack()
        return true
    }
    private fun handleBack(){if(!beforeBack())state.hide()}
    private fun updateBackCallback() {
        if(Build.VERSION.SDK_INT<33)return
        val dispatcher=window?.onBackInvokedDispatcher?:return
        val needed=enabled && editor.hasWindowFocus()
        if(needed && back==null) {
            val callback=OnBackInvokedCallback {handleBack()}
            back=callback
            dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_OVERLAY,callback)
        } else if(!needed && back!=null) {
            dispatcher.unregisterOnBackInvokedCallback(back as OnBackInvokedCallback)
            back=null
        }
    }
    fun detach() {
        if(!attached)return
        attached=false
        editor.removeCallbacks(show)
        editor.removeCallbacks(confirmDismissal)
        unsubscribe?.invoke();unsubscribe=null
        updateBackCallback()
        ViewCompat.setOnApplyWindowInsetsListener(editor,null)
        window?.setSoftInputMode(originalMode)
        window=null
        observedVisible=false
    }
    private fun findActivity(context:Context):Activity? {
        var current=context
        while(current is ContextWrapper) {
            if(current is Activity)return current
            current=current.baseContext
        }
        return null
    }
}
