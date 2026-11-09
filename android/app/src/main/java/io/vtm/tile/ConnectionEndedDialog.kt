package io.vtm.tile

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.DialogProperties

@Composable
internal fun ConnectionEndedDialog(name:String,reason:String,ready:Boolean,onExit:()->Unit,onReconnect:()->Unit) {
    AlertDialog(
        onDismissRequest={},
        properties=DialogProperties(dismissOnBackPress=false,dismissOnClickOutside=false),
        title={Text("连接已结束")},
        text={Text("$name\n$reason",Modifier.verticalScroll(rememberScrollState()))},
        confirmButton={TextButton(enabled=ready,onClick=onReconnect){Text("重新连接")}},
        dismissButton={TextButton(onClick=onExit){Text("退出")}}
    )
}
