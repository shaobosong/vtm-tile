package io.vtm.tile

import android.view.MotionEvent
import androidx.compose.material3.Slider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.pointer.motionEventSpy
import androidx.compose.ui.platform.LocalView

/** Slider labels share the background dimmer's title / value / trailing reset layout. */
@Composable internal fun SettingsSliderHeader(title:String,value:String,onReset:()->Unit,modifier:Modifier=Modifier,titleColor:Color=Color.Unspecified) {
    Row(modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        Text(title,Modifier.weight(1f),style=MaterialTheme.typography.titleSmall,color=titleColor)
        Text(value,style=MaterialTheme.typography.labelLarge)
        TextButton(onClick=onReset){Text("恢复默认")}
    }
}

/** A gesture owns a token; undo/save invalidates it so late frames cannot overwrite recovery. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable internal fun SettingsDraftSlider(history:SettingsDraftHistory,value:Float,onValue:(SettingsDraftSnapshot,Float)->SettingsDraftSnapshot,range:ClosedFloatingPointRange<Float>,steps:Int,modifier:Modifier=Modifier,colors:androidx.compose.material3.SliderColors=androidx.compose.material3.SliderDefaults.colors(
    // Keep discrete snapping and accessibility steps while presenting a clean track.
    activeTickColor=Color.Transparent,inactiveTickColor=Color.Transparent,
    disabledActiveTickColor=Color.Transparent,disabledInactiveTickColor=Color.Transparent
)) {
    var physical by remember{mutableStateOf(false)}
    var canceled by remember{mutableStateOf(false)}
    var token by remember{mutableStateOf<Long?>(null)}
    val view=LocalView.current
    val finish=remember(history){Runnable{if(!physical && !canceled)history.commit(token)}}
    val resetCancel=remember{Runnable{canceled=false}}
    Slider(value,onValueChange={v->
        if(!canceled) {
            if(!physical && !history.isActive(token))token=history.begin()
            token?.let{t->history.preview(t){onValue(it,v)}}
        }
    },onValueChangeFinished={if(!canceled)history.commit(token)},valueRange=range,steps=steps,colors=colors,
        modifier=modifier.motionEventSpy{event->when(event.actionMasked) {
            MotionEvent.ACTION_DOWN->{view.removeCallbacks(finish);view.removeCallbacks(resetCancel);physical=true;canceled=false;token=history.begin()}
            MotionEvent.ACTION_UP->{physical=false;view.post(finish)}
            MotionEvent.ACTION_CANCEL->{physical=false;canceled=true;history.cancel(token);view.removeCallbacks(finish);view.post(resetCancel)}
        }})
    DisposableEffect(history,view){onDispose{view.removeCallbacks(finish);view.removeCallbacks(resetCancel);history.cancel(token)}}
}
