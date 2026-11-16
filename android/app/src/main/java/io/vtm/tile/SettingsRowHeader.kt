package io.vtm.tile

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

private enum class SettingsRowAction(val label:String) { UP("上移"), DOWN("下移"), REMOVE("删除") }
private val settingsRowActionSize=40.dp

@Composable private fun SettingsRowActionButton(action:SettingsRowAction,enabled:Boolean,onClick:()->Unit) {
    IconButton(onClick=onClick,enabled=enabled,modifier=Modifier.size(settingsRowActionSize).semantics{contentDescription=action.label}) {
        val ink=LocalContentColor.current
        Canvas(Modifier.size(18.dp)) {
            scale(size.width/24f,size.height/24f,pivot=Offset.Zero) {
                val path=Path().apply {
                    if(action==SettingsRowAction.REMOVE) {
                        moveTo(4f,6f);lineTo(20f,6f)
                        moveTo(9f,6f);lineTo(9f,3f);lineTo(15f,3f);lineTo(15f,6f)
                        moveTo(6f,6f);lineTo(7f,21f);lineTo(17f,21f);lineTo(18f,6f)
                        moveTo(10f,10f);lineTo(10f,17f)
                        moveTo(14f,10f);lineTo(14f,17f)
                    } else {
                        moveTo(12f,20f);lineTo(12f,4f)
                        moveTo(5f,11f);lineTo(12f,4f);lineTo(19f,11f)
                    }
                }
                scale(1f,if(action==SettingsRowAction.DOWN)-1f else 1f,pivot=Offset(12f,12f)) {
                    drawPath(path,ink,style=Stroke(1.8f))
                }
            }
        }
    }
}

@Composable internal fun SettingsRowHeader(index:Int,total:Int,enabled:Boolean,handle:Modifier,onUp:()->Unit,onDown:()->Unit,onRemove:()->Unit) {
    @Composable fun actions() {
        val platform=LocalViewConfiguration.current
        val compact=remember(platform){object:ViewConfiguration by platform {
            override val minimumTouchTargetSize=DpSize(settingsRowActionSize,settingsRowActionSize)
        }}
        // Keep adjacent compact buttons from acquiring overlapping expanded touch areas.
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides settingsRowActionSize,LocalViewConfiguration provides compact) {
            SettingsRowActionButton(SettingsRowAction.UP,enabled && index>0,onUp)
            SettingsRowActionButton(SettingsRowAction.DOWN,enabled && index<total-1,onDown)
            SettingsRowActionButton(SettingsRowAction.REMOVE,enabled,onRemove)
        }
    }
    val title="第 ${index+1} 行"
    val measure=rememberTextMeasurer()
    val density=LocalDensity.current
    val gripWidth=with(density){measure.measure(AnnotatedString("⋮⋮"),MaterialTheme.typography.bodyLarge).size.width.toDp()}
    val titleWidth=with(density){measure.measure(AnnotatedString(title),MaterialTheme.typography.titleSmall).size.width.toDp()}
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val narrow=maxWidth<gripWidth+12.dp+titleWidth+8.dp+settingsRowActionSize*SettingsRowAction.entries.size
        Column {
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                Text("⋮⋮",handle.padding(end=12.dp),style=MaterialTheme.typography.bodyLarge,color=MaterialTheme.colorScheme.outline)
                Text(title,Modifier.weight(1f).padding(end=8.dp),style=MaterialTheme.typography.titleSmall)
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
