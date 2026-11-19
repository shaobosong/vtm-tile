package io.vtm.tile

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

enum class TerminalLongPressMode(val storedValue:String,val label:String) {
    DIRECT("direct","直接拖动"), ANCHORED("anchored","锚定拖动");

    companion object {
        fun decode(value:String?)=entries.firstOrNull{it.storedValue==value}?:DIRECT
    }
}

@Composable internal fun WorkspaceLongPressSettings(history:SettingsDraftHistory,bitmap:android.graphics.Bitmap?) {
    val mode=history.current.terminalLongPressMode
    Column(Modifier.fillMaxWidth().testTag("long-press-settings"),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Text("长按方式",Modifier.weight(1f),style=MaterialTheme.typography.titleSmall)
            TextButton(onClick={history.edit{it.copy(terminalLongPressMode=TerminalLongPressMode.DIRECT)}},
                modifier=Modifier.testTag("long-press-reset")){Text("恢复默认")}
        }
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            TerminalLongPressMode.entries.forEach { item ->
                FilterChip(mode==item,{history.edit{it.copy(terminalLongPressMode=item)}},label={Text(item.label)},
                    modifier=Modifier.testTag("long-press-${item.storedValue}"))
            }
        }
        Text(if(mode==TerminalLongPressMode.DIRECT)"长按后直接拖动，松手完成；连击拖动保持原有操作"
            else "首次长按微调起点，半透明遮罩标出起点字符，松手锚定；再次长按从起点拖到手指位置，随后跟随，松手完成。轻点取消锚定并正常点击，连击沿用原有操作；返回或滚屏也可取消",
            style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        if(mode==TerminalLongPressMode.ANCHORED) WorkspaceAnchorMaskSettings(history,bitmap)
    }
}
