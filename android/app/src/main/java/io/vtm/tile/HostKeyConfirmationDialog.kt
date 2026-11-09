package io.vtm.tile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun HostKeyConfirmationDialog(info:HostKeyInfo,onAnswer:(Boolean)->Unit) {
    AlertDialog(
        onDismissRequest={onAnswer(false)},
        title={Text("首次连接此服务器")},
        text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text("尚未保存此服务器的身份信息。请通过可信渠道核对指纹后再继续。")
            SelectionContainer {Text("服务器：${info.host}\n端口：${info.port}\n密钥类型：${info.keyType}\n指纹：${info.fingerprint}")}
            Text("信任后将保存主机密钥，再次连接无需确认。")
        }},
        confirmButton={TextButton(onClick={onAnswer(true)}){Text("信任并连接")}},
        dismissButton={TextButton(onClick={onAnswer(false)}){Text("取消")}}
    )
}
