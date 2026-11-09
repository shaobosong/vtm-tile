package io.vtm.tile

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp

@Composable private fun SettingsTitle(){Column{Text("工作区设置",style=MaterialTheme.typography.titleLarge);Text("让常用操作触手可及",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)}}
@Composable private fun SettingsHistoryAction(redo:Boolean,enabled:Boolean,hz:Int,onClick:()->Unit,allowed:()->Boolean) {
        RepeatIconButton(if(redo)"重做" else "撤销",enabled,hz,onClick,allowed) {
            val ink=LocalContentColor.current
            Canvas(Modifier.size(24.dp)) {
                scale(size.width/24f,size.height/24f,pivot=androidx.compose.ui.geometry.Offset.Zero) {
                    scale(if(redo)-1f else 1f,1f,pivot=androidx.compose.ui.geometry.Offset(12f,12f)) {
                        val path=Path().apply{moveTo(8f,7f);lineTo(3f,12f);lineTo(8f,17f);moveTo(3f,12f);lineTo(14f,12f);cubicTo(21f,12f,22f,20f,16f,21f)}
                        drawPath(path,ink,style=Stroke(1.8f))
                    }
                }
            }
        }
    }
@Composable private fun SettingsHistoryActions(history:SettingsDraftHistory) {
    Row(verticalAlignment=Alignment.CenterVertically) {
        SettingsHistoryAction(false,history.canUndo,history.current.repeatHz,history::undo,{history.canUndo})
        SettingsHistoryAction(true,history.canRedo,history.current.repeatHz,history::redo,{history.canRedo})
    }
}
@Composable internal fun SettingsHeader(history:SettingsDraftHistory) {
    val measure=rememberTextMeasurer()
    val density=LocalDensity.current
    val titleWidth=with(density){measure.measure(AnnotatedString("工作区设置"),MaterialTheme.typography.titleLarge).size.width.toDp()}
    BoxWithConstraints(Modifier.fillMaxWidth().padding(start=24.dp,end=12.dp,top=12.dp,bottom=8.dp)) {
        if(maxWidth>=titleWidth+96.dp+8.dp)Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){SettingsTitle();SettingsHistoryActions(history)}
        else Column {SettingsTitle();Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End){SettingsHistoryActions(history)}}
    }
}
