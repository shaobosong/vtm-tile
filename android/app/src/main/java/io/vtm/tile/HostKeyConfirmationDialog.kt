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
internal fun HostKeyConfirmationForm(info:HostKeyInfo,onAnswer:(Boolean)->Unit) {
    Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text("首次连接此${info.role.label}",style=androidx.compose.material3.MaterialTheme.typography.titleLarge)
        Text("请通过可信渠道核对以下指纹。信任后保存服务器身份，后续连接无需重复确认。")
        SelectionContainer {Text("服务器：${info.host}\n端口：${info.port}\n密钥类型：${info.keyType}\n指纹：${info.fingerprint}")}
        androidx.compose.material3.Button(onClick={onAnswer(true)}){Text("信任并继续")}
        TextButton(onClick={onAnswer(false)}){Text("取消连接")}
    }
}
