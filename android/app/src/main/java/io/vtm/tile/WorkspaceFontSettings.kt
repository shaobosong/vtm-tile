package io.vtm.tile

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.*
import kotlin.math.roundToInt

@Composable internal fun WorkspaceFontSettings(history:SettingsDraftHistory,onLoading:(Boolean)->Unit) {
    val context=LocalContext.current
    val fonts=remember{WorkspaceFonts(context)}
    val scope=rememberCoroutineScope()
    val draft=history.current
    var loading by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf<String?>(null)}
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()){uris->
        if(uris.isNotEmpty() && !loading)scope.launch {
            loading=true;onLoading(true);error=null
            var imported:Pair<List<String>,String>?=null
            var accepted=false
            try {
                withContext(Dispatchers.IO){imported=fonts.importFamily(uris,draft.value.fontIds)}
                val result=imported!!
                history.edit{it.copy(fontFile=result.first.firstOrNull(),fontName=result.second,fontFiles=result.first)}
                accepted=true
            } catch(e:CancellationException){throw e}
            catch(e:Exception){error="字体导入失败：${e.message?:"请重新选择 TTF/OTF 文件"}"}
            finally {
                loading=false;onLoading(false)
                if(!accepted)withContext(NonCancellable+Dispatchers.IO){imported?.first?.filter{it !in draft.value.fontIds}?.forEach{fonts.delete(it)}}
            }
        }
    }
    DisposableEffect(Unit){onDispose{fonts.prune(WorkspaceSettingsStore(context).load().fontIds)}}
    Column(Modifier.fillMaxWidth().testTag("font-settings"),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().testTag("font-title-row"),verticalAlignment=Alignment.CenterVertically) {
            Text("字体",Modifier.weight(1f),style=MaterialTheme.typography.titleSmall,color=MaterialTheme.colorScheme.primary)
            TextButton(onClick={history.edit{it.copy(fontFile=null,fontName=null,fontFiles=emptyList())};error=null},enabled=!loading && draft.fontFile!=null,modifier=Modifier.testTag("font-reset")){Text("恢复默认")}
        }
        Row(Modifier.fillMaxWidth().testTag("font-name-row"),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            Text(if(draft.fontFile==null)"默认等宽字体" else draft.fontName?:"自定义字体",Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium,maxLines=2,overflow=TextOverflow.Ellipsis)
            TextButton(onClick={picker.launch(arrayOf("*/*"))},enabled=!loading,modifier=Modifier.testTag("font-import")){Text(if(loading)"正在导入…" else "导入字体")}
        }
        error?.let{Text(it,color=MaterialTheme.colorScheme.error)}
        SettingsSliderHeader("字号",draft.font.roundToInt().toString(),{history.edit{it.copy(font=12f)}},Modifier.testTag("font-size-row"),titleColor=MaterialTheme.colorScheme.primary)
        SettingsDraftSlider(history,draft.font,{state,v->state.copy(font=normalizedFontSize(v))},8f..24f,15,Modifier.testTag("font-slider"))
        SettingsSliderHeader("单元格宽度","%.2f".format(draft.cellWidth),{history.edit{it.copy(cellWidth=1f)}},Modifier.testTag("cell-width-row"),titleColor=MaterialTheme.colorScheme.primary)
        SettingsDraftSlider(history,draft.cellWidth,{v,w->v.copy(cellWidth=kotlin.math.round(w*100)/100)},.75f..1.5f,74,Modifier.testTag("cell-width-slider"))
        SettingsSliderHeader("行高","%.2f".format(draft.lineHeight),{history.edit{it.copy(lineHeight=DEFAULT_LINE_HEIGHT)}},Modifier.testTag("line-height-row"),titleColor=MaterialTheme.colorScheme.primary)
        SettingsDraftSlider(history,draft.lineHeight,{state,v->state.copy(lineHeight=kotlin.math.round(v*10)/10)},MIN_LINE_HEIGHT..MAX_LINE_HEIGHT,98,Modifier.testTag("line-height-slider"))
        Text("按字号倍数设置行高，默认 1.20。",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
