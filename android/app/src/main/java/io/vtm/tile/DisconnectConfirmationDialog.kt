package io.vtm.tile

import androidx.compose.material3.*
import androidx.compose.runtime.Composable

@Composable
internal fun DisconnectConfirmationDialog(onDismiss:()->Unit,onConfirm:()->Unit) {
    AlertDialog(onDismissRequest=onDismiss,
        title={Text("断开连接？")},
        text={Text("确定要断开当前工作区连接吗？")},
        dismissButton={TextButton(onClick=onDismiss){Text("取消")}},
        confirmButton={TextButton(onClick=onConfirm){Text("断开连接",color=MaterialTheme.colorScheme.error)}})
}
