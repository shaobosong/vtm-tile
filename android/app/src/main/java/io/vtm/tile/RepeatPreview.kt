package io.vtm.tile

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner

/** One bounded round, followed by an explicit one-second pause. */
data class RepeatPreviewFrame(val phase:Int=0,val sample:String="") {
    fun next():RepeatPreviewFrame {
        val pattern="Aa0123456789"
        if(sample.length>=24)return this
        return RepeatPreviewFrame((phase+1)%pattern.length,sample+pattern[phase])
    }
}

suspend fun cycleRepeatPreview(hz:Int,emit:(RepeatPreviewFrame)->Unit) {
    val interval=1000L/hz.coerceIn(1,30)
    while(true) {
        var frame=RepeatPreviewFrame()
        emit(frame)
        repeat(24){kotlinx.coroutines.delay(interval);frame=frame.next();emit(frame)}
        kotlinx.coroutines.delay(1000)
    }
}

@Composable internal fun RepeatPreview(hz:Int) {
    var frame by remember(hz){mutableStateOf(RepeatPreviewFrame())}
    var visible by remember{mutableStateOf(false)}
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val view=LocalView.current
    var focused by remember(view){mutableStateOf(view.hasWindowFocus())}
    DisposableEffect(view) {
        val listener=android.view.ViewTreeObserver.OnWindowFocusChangeListener{focused=it}
        view.viewTreeObserver.addOnWindowFocusChangeListener(listener)
        onDispose{if(view.viewTreeObserver.isAlive)view.viewTreeObserver.removeOnWindowFocusChangeListener(listener)}
    }
    LaunchedEffect(hz,visible,focused,lifecycle) {
        if(visible && focused && lifecycle.isAtLeast(Lifecycle.State.RESUMED))cycleRepeatPreview(hz){frame=it}
    }
    Text("${frame.sample}▏",Modifier.fillMaxWidth().height(24.dp).testTag("repeat-preview")
        .onGloballyPositioned{visible=it.boundsInWindow().let{b->b.width>0f && b.height>0f}}
        .clearAndSetSemantics{contentDescription="自动重复预览，每秒 $hz 次"},
        maxLines=1,overflow=TextOverflow.Clip,style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
}
