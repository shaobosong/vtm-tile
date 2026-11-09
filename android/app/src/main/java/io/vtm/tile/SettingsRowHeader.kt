package io.vtm.tile

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable internal fun SettingsRowHeader(index:Int,total:Int,enabled:Boolean,handle:Modifier,onUp:()->Unit,onDown:()->Unit,onRemove:()->Unit) {
    @Composable fun actions() {
        TextButton(onClick=onUp,enabled=enabled && index>0){Text("上移")}
        TextButton(onClick=onDown,enabled=enabled && index<total-1){Text("下移")}
        TextButton(onClick=onRemove,enabled=enabled){Text("删除")}
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val narrow=maxWidth<320.dp
        Column {
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                Text("⋮⋮",handle.padding(end=12.dp),color=MaterialTheme.colorScheme.outline)
                Text("第 ${index+1} 行",Modifier.weight(1f),style=MaterialTheme.typography.titleSmall)
                if(!narrow)actions()
            }
            if(narrow)Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End){actions()}
        }
    }
}

@Composable internal fun CompactSettingsRow(row:EditableRow,scroll:Boolean,handle:Modifier=Modifier) {
    Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically) {
        Text("⋮⋮",handle.padding(end=12.dp),color=MaterialTheme.colorScheme.outline)
        Box(Modifier.weight(1f).heightIn(min=40.dp)) {
            ShortcutBar(KeyLayout(scroll,listOf(row.keys.map{it.key})),androidx.compose.runtime.remember{Modifiers()},onKey={},enabled=false)
        }
    }
}
