package io.vtm.tile

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay

@Composable
internal fun ConnectionEndedDialog(name:String,reason:String,ready:Boolean,onExit:()->Unit,onReconnect:()->Unit) {
    var remaining by remember(ready){mutableIntStateOf(5)}
    var submitted by remember{mutableStateOf(false)}
    val reconnect by rememberUpdatedState(onReconnect)
    fun reconnectOnce() {
        if(ready && !submitted){submitted=true;reconnect()}
    }
    LaunchedEffect(ready,submitted) {
        if(ready && !submitted) {
            while(remaining>0){delay(1000);remaining--}
            reconnectOnce()
        }
    }
    AlertDialog(
        onDismissRequest={},
        properties=DialogProperties(dismissOnBackPress=false,dismissOnClickOutside=false),
        title={Text("连接已结束")},
        text={Text("$name\n$reason",Modifier.verticalScroll(rememberScrollState()))},
        confirmButton={TextButton(enabled=ready && !submitted,onClick=::reconnectOnce){Text(if(ready && !submitted)"重新连接（${remaining}s）" else "重新连接")}},
        dismissButton={TextButton(enabled=!submitted,onClick={if(!submitted){submitted=true;onExit()}}){Text("退出")}}
    )
}
