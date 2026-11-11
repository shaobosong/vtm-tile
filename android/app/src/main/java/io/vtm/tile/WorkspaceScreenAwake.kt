package io.vtm.tile

import android.view.Window
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

@Composable internal fun WorkspaceScreenAwake(window:Window,enabled:Boolean) {
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    DisposableEffect(window,lifecycle,enabled) {
        fun update() {
            if(enabled && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        val observer=LifecycleEventObserver{_,_->update()}
        lifecycle.addObserver(observer)
        update()
        onDispose {
            lifecycle.removeObserver(observer)
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
}
