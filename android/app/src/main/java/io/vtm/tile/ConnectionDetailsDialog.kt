package io.vtm.tile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun ConnectionDetailsDialog(profile:Profile,onDismiss:()->Unit) {
    AlertDialog(onDismissRequest=onDismiss,title={Text("连接详情")},text={
        SelectionContainer {
            Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Text(profile.name,style=MaterialTheme.typography.titleMedium)
                Text("服务器：${profile.host}\n端口：${profile.port}\n用户：${profile.user}")
                profile.jumpHost?.let { Text("跳板机：${it.user}@${it.host}:${it.port}\n连接路径：跳板机 → 目标服务器") }
                Text("远端 VTM 路径：${profile.vtmPathLabel()}",softWrap=true)
                Text("远端会话 pin：${profile.pinLabel()}",softWrap=true)
            }
        }
    },confirmButton={TextButton(onClick=onDismiss){Text("完成")}})
}
