package io.vtm.tile

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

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

@Composable internal fun CompactSettingsRow(row:EditableRow,scroll:Boolean,handle:Modifier=Modifier,previewWidth:Dp?=null,repeatHz:Int=DEFAULT_REPEAT_HZ) {
    Layout(modifier=Modifier.fillMaxWidth().padding(12.dp),content={
        Text("⋮⋮",handle.padding(end=12.dp),color=MaterialTheme.colorScheme.outline)
        ShortcutLayoutPreview(KeyLayout(scroll,listOf(row.keys.map{it.key})),repeatHz,previewWidth,enabled=false)
    }) { measurables,constraints->
        val grip=measurables[0].measure(constraints.copy(minWidth=0,minHeight=0))
        val available=(constraints.maxWidth-grip.width).coerceAtLeast(0)
        val preview=measurables[1].measure(Constraints.fixedWidth(available))
        val scale=shortcutPreviewScale(available,previewWidth?.roundToPx() ?: available)
        val firstLineHeight=40.dp.toPx()*scale
        // Leave room for an unscaled grip even when the first key line is shorter.
        val previewY=((grip.height-firstLineHeight)/2).coerceAtLeast(0f).roundToInt()
        val gripY=(previewY+(firstLineHeight-grip.height)/2).roundToInt()
        val minHeight=if(row.keys.isEmpty())40.dp.roundToPx()else 0
        val height=constraints.constrainHeight(maxOf(minHeight,previewY+preview.height,gripY+grip.height))
        layout(constraints.maxWidth,height) {
            grip.placeRelative(0,gripY)
            preview.placeRelative(grip.width,previewY)
        }
    }
}
