package io.vtm.tile

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*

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
    Column(Modifier.testTag("font-settings"),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Text("终端字体",style=MaterialTheme.typography.titleSmall,color=MaterialTheme.colorScheme.primary)
        Text(if(draft.fontFile==null)"默认等宽字体" else draft.fontName?:"自定义字体")
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            TextButton(onClick={picker.launch(arrayOf("*/*"))},enabled=!loading,modifier=Modifier.testTag("font-import")){Text(if(loading)"正在导入…" else "导入字体")}
            TextButton(onClick={history.edit{it.copy(fontFile=null,fontName=null,fontFiles=emptyList())};error=null},enabled=!loading && draft.fontFile!=null,modifier=Modifier.testTag("font-reset")){Text("恢复默认")}
        }
        error?.let{Text(it,color=MaterialTheme.colorScheme.error)}
        Text("单元格宽度：%.2f".format(draft.cellWidth))
        SettingsDraftSlider(history,draft.cellWidth,{v,w->v.copy(cellWidth=kotlin.math.round(w*100)/100)},.75f..1.5f,74)
        TextButton(onClick={history.edit{it.copy(cellWidth=1f)}}){Text("恢复默认宽度")}
    }
}
