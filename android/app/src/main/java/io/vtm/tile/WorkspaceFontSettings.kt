package io.vtm.tile

import android.graphics.Typeface
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*

@Composable internal fun WorkspaceFontSettings(history:SettingsDraftHistory,onLoading:(Boolean)->Unit) {
    val context=LocalContext.current
    val fonts=remember{WorkspaceFonts(context)}
    val scope=rememberCoroutineScope()
    val draft=history.current
    var loading by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf<String?>(null)}
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null && !loading)scope.launch {
            loading=true;onLoading(true);error=null
            var imported:Pair<String,String>?=null
            var accepted=false
            try {
                withContext(Dispatchers.IO){imported=fonts.import(uri)}
                val result=imported!!
                history.edit{it.copy(fontFile=result.first,fontName=result.second)}
                accepted=true
            } catch(e:CancellationException){throw e}
            catch(e:Exception){error="字体导入失败：${e.message?:"请重新选择 TTF/OTF 文件"}"}
            finally {
                loading=false;onLoading(false)
                if(!accepted)withContext(NonCancellable+Dispatchers.IO){fonts.delete(imported?.first)}
            }
        }
    }
    DisposableEffect(Unit){onDispose{fonts.prune(WorkspaceSettingsStore(context).load().fontFile)}}
    val face by produceState<Typeface?>(null,draft.fontFile) {
        value=null
        value=withContext(Dispatchers.IO){fonts.load(draft.fontFile)}
    }
    Column(Modifier.testTag("font-settings"),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Text("终端字体",style=MaterialTheme.typography.titleSmall,color=MaterialTheme.colorScheme.primary)
        Text(if(draft.fontFile==null)"默认等宽字体" else draft.fontName?:"自定义字体")
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            TextButton(onClick={picker.launch(arrayOf("*/*"))},enabled=!loading,modifier=Modifier.testTag("font-import")){Text(if(loading)"正在导入…" else "导入字体")}
            TextButton(onClick={history.edit{it.copy(fontFile=null,fontName=null)};error=null},enabled=!loading && draft.fontFile!=null,modifier=Modifier.testTag("font-reset")){Text("恢复默认")}
        }
        error?.let{Text(it,color=MaterialTheme.colorScheme.error)}
        if(draft.fontFile!=null && face==null)Text("字体正在读取或不可用；不可用时使用默认字体，请重新导入。",style=MaterialTheme.typography.bodySmall)
        Text("Aa 中文 0123456789\nIl1O0 {} [] <> / \\ |\n+-----+-----+\n| abc | 123 |\n+-----+-----+",fontFamily=FontFamily(face?:Typeface.MONOSPACE),fontSize=draft.font.sp,modifier=Modifier.testTag("font-preview"))
        Text("支持 TTF/OTF，最大 200 MiB。推荐使用等宽字体，其他字体可能出现对齐异常。保存后生效。",style=MaterialTheme.typography.bodySmall)
    }
}
