package io.vtm.tile

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.termux.view.AnchorMaskStyle
import kotlin.math.roundToInt

private val anchorMaskPresets=listOf(
    "青色" to AnchorMaskStyle.DEFAULT_COLOR,"黄色" to 0xffffd54f.toInt(),"蓝色" to 0xff42a5f5.toInt(),
    "绿色" to 0xff66bb6a.toInt(),"红色" to 0xffef5350.toInt(),"白色" to 0xffffffff.toInt(),"黑色" to 0xff000000.toInt())

@Composable internal fun WorkspaceAnchorMaskSettings(history:SettingsDraftHistory,bitmap:android.graphics.Bitmap?) {
    val value=history.current
    Column(Modifier.fillMaxWidth().testTag("anchor-mask-settings"),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Text("锚点遮罩",Modifier.weight(1f),style=MaterialTheme.typography.titleSmall)
            TextButton(onClick={history.edit{it.copy(terminalAnchorMaskColor=AnchorMaskStyle.DEFAULT_COLOR,
                terminalAnchorMaskTransparencyPercent=AnchorMaskStyle.DEFAULT_TRANSPARENCY)}},
                modifier=Modifier.testTag("anchor-mask-reset")){Text("恢复默认")}
        }
        SettingsColorEditor(history,"anchor-mask","遮罩颜色",anchorMaskPresets,{it.terminalAnchorMaskColor},
            {state,color->state.copy(terminalAnchorMaskColor=AnchorMaskStyle.color(color))})
        SettingsSliderHeader("遮罩透明度","${value.terminalAnchorMaskTransparencyPercent}%",
            {history.edit{it.copy(terminalAnchorMaskTransparencyPercent=AnchorMaskStyle.DEFAULT_TRANSPARENCY)}},
            Modifier.testTag("anchor-mask-transparency-row"))
        SettingsDraftSlider(history,value.terminalAnchorMaskTransparencyPercent.toFloat(),
            {state,v->state.copy(terminalAnchorMaskTransparencyPercent=v.roundToInt())},0f..100f,99,
            Modifier.fillMaxWidth().testTag("anchor-mask-transparency"))
        Text("0% 完全不透明，100% 完全透明；遮罩覆盖整个字符，放大镜操作白点保持原有指示",
            style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        WorkspaceTerminalPreview(value.value,bitmap,TerminalPreviewMode.ANCHOR_MASK)
    }
}

