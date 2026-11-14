package io.vtm.tile

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.*

/** Keep standard Material feedback/semantics; only the held-input behavior is custom. */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.shortcutPress(enabled:Boolean,hz:Int,repeatable:Boolean,click:()->Unit,hold:(()->Unit)?,repeatAllowed:()->Boolean={true},clickLabel:String?=null)=composed {
    val source=remember{MutableInteractionSource()}
    val pressed by source.collectIsPressedAsState()
    val scope=rememberCoroutineScope()
    val onClick by rememberUpdatedState(click)
    val onHold by rememberUpdatedState(hold)
    val currentHz by rememberUpdatedState(hz)
    val canRepeat by rememberUpdatedState(repeatAllowed)
    val view=LocalView.current
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    var task by remember{mutableStateOf<Job?>(null)}
    LaunchedEffect(pressed){if(!pressed){task?.cancel();task=null}}
    DisposableEffect(view,lifecycle,enabled) {
        fun cancel(){task?.cancel();task=null}
        val focus=android.view.ViewTreeObserver.OnWindowFocusChangeListener{if(!it)cancel()}
        val observer=LifecycleEventObserver{_,event->if(event==Lifecycle.Event.ON_PAUSE)cancel()}
        view.viewTreeObserver.addOnWindowFocusChangeListener(focus);lifecycle.addObserver(observer)
        onDispose{cancel();if(view.viewTreeObserver.isAlive)view.viewTreeObserver.removeOnWindowFocusChangeListener(focus);lifecycle.removeObserver(observer)}
    }
    combinedClickable(interactionSource=source,indication=LocalIndication.current,enabled=enabled,
        onClickLabel=clickLabel,onClick={onClick()},onLongClick={
            if(onHold!=null)onHold?.invoke()
            else if(repeatable && pressed) {
                task?.cancel()
                val rate=currentHz
                task=scope.launch(start=CoroutineStart.UNDISPATCHED){repeatAction(rate,{canRepeat()}){onClick()}}
            } else onClick()
        })
}
