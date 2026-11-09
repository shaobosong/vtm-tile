package io.vtm.tile

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import androidx.compose.ui.draw.clip
import kotlin.math.roundToInt

@Composable fun WorkspaceBackgroundSettings(history:SettingsDraftHistory) {
    val context=LocalContext.current
    val images=remember{WorkspaceBackgroundImages(context)}
    val scope=rememberCoroutineScope()
    val background=history.current.background
    val palette=remember{com.termux.terminal.TerminalColors().mCurrentColors}
    var loading by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf<String?>(null)}
    val currentHistory by rememberUpdatedState(history)
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()){uri->
        if(uri!=null)scope.launch {
            loading=true;error=null
            var imported:String?=null
            var accepted=false
            try {
                withContext(Dispatchers.IO){imported=images.import(uri)}
                currentHistory.edit{it.copy(background=it.background.copy(mode="image",image=imported))}
                accepted=true
            } catch(e:CancellationException){throw e}
            catch(e:Exception){error="图片读取失败，请选择其他图片"}
            finally {
                loading=false
                if(!accepted)withContext(NonCancellable+Dispatchers.IO){images.delete(imported)}
            }
        }
    }
    DisposableEffect(Unit) {
        onDispose{images.prune(WorkspaceSettingsStore(context).load().background.image)}
    }
    val bitmap by produceState<android.graphics.Bitmap?>(null,background.image) {
        value=null
        value=withContext(Dispatchers.IO){images.load(background.image)}
    }
    Column(verticalArrangement=Arrangement.spacedBy(8.dp),modifier=Modifier.testTag("background-settings")) {
        Text("工作域背景",style=MaterialTheme.typography.titleSmall,color=MaterialTheme.colorScheme.primary)
        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            listOf("none" to "默认","color" to "纯色","image" to "自定义图片").forEach{(mode,label)->
                FilterChip(background.mode==mode,{
                    history.edit{it.copy(background=it.background.copy(mode=mode))};error=null
                },enabled=!loading,label={Text(label)})
            }
        }
        if(background.mode=="color")BackgroundColorEditor(history)
        if(background.mode=="image") {
            TextButton(modifier=Modifier.align(androidx.compose.ui.Alignment.End),onClick={picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))},enabled=!loading) {
                Text(if(loading)"正在读取图片…" else if(background.image==null)"选择图片" else "更换图片")
            }
            if(background.image!=null && bitmap==null)Text("图片不可用或正在读取，请稍候或重新选择",style=MaterialTheme.typography.bodySmall)
        }
        error?.let{Text(it,color=MaterialTheme.colorScheme.error)}
        Box(Modifier.fillMaxWidth().height(140.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
            .background(if(background.mode=="color")Color(background.color) else Color.Black).testTag("background-preview")) {
            if(background.mode=="image")bitmap?.let {
                Image(it.asImageBitmap(),null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha=background.normalized().dim)))
            }
            Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(5.dp)) {
                Text("user@workspace ~",color=Color(palette[com.termux.terminal.TextStyle.COLOR_INDEX_FOREGROUND]),fontFamily=androidx.compose.ui.text.font.FontFamily.Monospace)
                Text("✓ 已连接 · Ready",color=Color(palette[2]),fontFamily=androidx.compose.ui.text.font.FontFamily.Monospace)
                Text("! 工作域背景预览",color=Color(palette[3]),fontFamily=androidx.compose.ui.text.font.FontFamily.Monospace)
                Text("$ ▋",color=Color(palette[com.termux.terminal.TextStyle.COLOR_INDEX_FOREGROUND]),fontFamily=androidx.compose.ui.text.font.FontFamily.Monospace)
            }
        }
        if(background.mode=="image" && bitmap!=null) {
            Row(Modifier.fillMaxWidth(),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
                Text("背景压暗",Modifier.weight(1f),style=MaterialTheme.typography.titleSmall)
                Text("${(background.dim*100).roundToInt()}%",style=MaterialTheme.typography.labelLarge)
                TextButton(onClick={history.edit{it.copy(background=it.background.copy(dim=.4f))}}){Text("恢复推荐")}
            }
            SettingsDraftSlider(history,background.dim,{state,v->state.copy(background=state.background.copy(dim=v))},0f..1f,0,
                Modifier.fillMaxWidth().testTag("background-dim"))
        }
        Text("仅替换终端默认底色，程序设置的背景色仍会显示。保存后生效。",style=MaterialTheme.typography.bodySmall)
    }
}
