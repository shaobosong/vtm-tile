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
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsAnimationCompat

/** Owns window IME effects; inset acknowledgements never substitute for the user's intent. */
internal class WorkspaceKeyboardController(
    private val editor:View,
    val state:WorkspaceKeyboardState,
    private val readAllowed:()->Boolean={true},
    private val cancelGesture:()->Boolean={false}
) {
    private var attached=false
    private var window:Window?=null
    private var originalMode=0
    private var appliedMode:Int?=null
    private var back:Any?=null
    private var pendingShow:Runnable?=null
    private var confirmation:Runnable?=null
    private val animations=mutableSetOf<WindowInsetsAnimationCompat>()
    private var dismissMenu:(()->Unit)?=null
    private val imm get()=editor.context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
    private val visibility=KeyboardVisibility(state,::applyState)
    val enabled get()=visibility.enabled

    private fun imeVisible()=ViewCompat.getRootWindowInsets(editor)?.isVisible(WindowInsetsCompat.Type.ime())

    fun attach() {
        if(attached)return
        attached=true
        window=findActivity(editor.context)?.window
        originalMode=window?.attributes?.softInputMode?:0
        ViewCompat.setOnApplyWindowInsetsListener(editor) {_,insets->
            visibility.observe((ViewCompat.getRootWindowInsets(editor)?:insets).isVisible(WindowInsetsCompat.Type.ime()),false)
            confirmVisibility()
            insets
        }
        ViewCompat.setWindowInsetsAnimationCallback(editor,object:WindowInsetsAnimationCompat.Callback(WindowInsetsAnimationCompat.Callback.DISPATCH_MODE_CONTINUE_ON_SUBTREE) {
            override fun onPrepare(animation:WindowInsetsAnimationCompat) {
                if(animation.typeMask and WindowInsetsCompat.Type.ime()!=0)animations.add(animation)
            }
            override fun onProgress(insets:WindowInsetsCompat,runningAnimations:MutableList<WindowInsetsAnimationCompat>):WindowInsetsCompat {
                visibility.observe(insets.isVisible(WindowInsetsCompat.Type.ime()),false)
                return insets
            }
            override fun onEnd(animation:WindowInsetsAnimationCompat) {
                animations.remove(animation)
                confirmVisibility()
            }
        })
        visibility.attach(editor.hasWindowFocus(),readAllowed())
        updateBackCallback()
    }

    fun toggle() {
        interactionChanged()
        if(animations.isEmpty())recordImeHeight()
        visibility.toggle()
        updateBackCallback()
    }

    fun setMenuDismissHandler(handler:(()->Unit)?) {
        dismissMenu=handler
        updateBackCallback()
    }

    private fun recordImeHeight() {
        val insets=ViewCompat.getRootWindowInsets(editor)?:return
        if(!insets.isVisible(WindowInsetsCompat.Type.ime()))return
        val height=(insets.getInsets(WindowInsetsCompat.Type.ime()).bottom-insets.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.navigationBars()).bottom).coerceAtLeast(0)
        val config=editor.resources.configuration
        state.recordImeHeight(config.screenWidthDp,config.screenHeightDp,height)
    }

    fun interactionChanged() {
        visibility.interactionChanged(readAllowed())
        updateBackCallback()
    }

    private fun cancelCallbacks() {
        pendingShow?.let {editor.removeCallbacks(it)};pendingShow=null
        confirmation?.let {editor.removeCallbacks(it)};confirmation=null
    }

    private fun applyState(show:Boolean,generation:Long) {
        cancelCallbacks()
        val host=window?:return
        if(!editor.isAttachedToWindow || !editor.hasWindowFocus())return
        val mode=if(show)LayoutParams.SOFT_INPUT_STATE_UNCHANGED else LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
        appliedMode=(originalMode and LayoutParams.SOFT_INPUT_MASK_STATE.inv()) or mode
        host.setSoftInputMode(appliedMode!!)
        val controller=WindowCompat.getInsetsController(host,editor)
        if(show) {
            // Enable the editor and establish its input connection before scheduling the IME.
            if(editor.requestFocus()) {
                imm.restartInput(editor)
                val request=Runnable {
                    if(visibility.isCurrent(generation,true) && editor.isAttachedToWindow && editor.hasWindowFocus()) {
                        controller.show(WindowInsetsCompat.Type.ime())
                        confirmVisibility()
                    }
                }
                pendingShow=request
                editor.post(request)
            }
        } else {
            // Submit the window hide before restartInput removes the editor's input connection.
            controller.hide(WindowInsetsCompat.Type.ime())
            imm.restartInput(editor)
            confirmVisibility()
        }
        updateBackCallback()
    }

    private fun confirmVisibility() {
        confirmation?.let {editor.removeCallbacks(it)};confirmation=null
        if(!visibility.active || animations.isNotEmpty())return
        val generation=visibility.generation
        val confirm=Runnable {
            if(visibility.active && visibility.generation==generation && editor.hasWindowFocus() && animations.isEmpty()) {
                imeVisible()?.let {
                    if(it && readAllowed() && state.shown){recordImeHeight();state.finishImeTransition()}
                    visibility.observe(it,true)
                }
                updateBackCallback()
            }
        }
        confirmation=confirm
        editor.post(confirm)
    }

    fun focusChanged(focused:Boolean) {
        cancelCallbacks()
        animations.clear()
        visibility.interactionChanged(readAllowed())
        visibility.focusChanged(focused)
        updateBackCallback()
    }

    private fun handlesBack()=visibility.active && readAllowed() && (dismissMenu!=null || state.mode!=WorkspaceInputMode.HIDDEN || imeVisible()==true)
    fun backBeforeIme(event:KeyEvent):Boolean {
        if(!handlesBack())return false
        if(event.action==KeyEvent.ACTION_UP && !event.isCanceled)handleBack()
        return true
    }
    private fun handleBack(){if(cancelGesture())return;val dismiss=dismissMenu;if(dismiss!=null)dismiss()else state.request(false)}
    private fun updateBackCallback() {
        if(Build.VERSION.SDK_INT<33)return
        val dispatcher=window?.onBackInvokedDispatcher?:return
        val needed=handlesBack() && editor.hasWindowFocus()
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
        val restorePolicy=visibility.ownsState || !state.hasObserver
        attached=false
        dismissMenu=null
        cancelCallbacks();animations.clear()
        visibility.detach()
        updateBackCallback()
        ViewCompat.setOnApplyWindowInsetsListener(editor,null)
        ViewCompat.setWindowInsetsAnimationCallback(editor,null)
        if(restorePolicy && window?.attributes?.softInputMode==appliedMode)window?.setSoftInputMode(originalMode)
        window=null;appliedMode=null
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
