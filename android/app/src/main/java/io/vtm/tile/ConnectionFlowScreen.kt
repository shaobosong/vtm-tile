package io.vtm.tile

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** One modal owns the connection task. Its buttons never scroll with the content. */
@Composable
internal fun ConnectionFlowScreen(attempt:ConnectionAttempt,stage:ConnectionStage,ready:Boolean,
    authentication:AuthenticationRequest?,hostKey:HostKeyRequest?,onCancel:()->Unit,onRetry:()->Unit,
    onAuthenticate:(AuthenticationRequest,List<String>?)->Unit,
    onTrust:(HostKeyRequest,Boolean)->Unit) {
    val values=remember(authentication){mutableStateListOf<String>().apply{repeat(authentication?.prompts?.size ?: 0){add("")}}}
    DisposableEffect(authentication){onDispose{values.clear()}}
    val context=LocalContext.current
    val ended=attempt.phase==ConnectionPhase.FINISHED
    val scrollState=remember(attempt.generation,ended){androidx.compose.foundation.ScrollState(0)}
    val title=when {
        ended->"连接已结束"
        hostKey!=null->"核对服务器身份"
        authentication!=null->authentication.title
        else->"正在连接"
    }
    Dialog(onDismissRequest=onCancel,properties=DialogProperties(dismissOnClickOutside=false,usePlatformDefaultWidth=false)) {
        BoxWithConstraints(Modifier.padding(24.dp),contentAlignment=androidx.compose.ui.Alignment.Center) {
            Surface(Modifier.widthIn(max=560.dp).fillMaxWidth().heightIn(max=if(ended)minOf(maxHeight,(maxHeight+48.dp)*.8f) else maxHeight),shape=MaterialTheme.shapes.extraLarge,
                color=MaterialTheme.colorScheme.surfaceContainerHigh) {
                Column(Modifier.padding(if(ended)16.dp else 24.dp),verticalArrangement=Arrangement.spacedBy(if(ended)8.dp else 16.dp)) {
                    Text(title,style=MaterialTheme.typography.headlineSmall,maxLines=2,overflow=TextOverflow.Ellipsis)
                    if(ended) {
                        Text(attempt.profile?.name.orEmpty(),style=MaterialTheme.typography.titleMedium,maxLines=2,overflow=TextOverflow.Ellipsis)

                    }
                    Column(Modifier.weight(1f,fill=false).verticalScroll(scrollState).testTag("connection-dialog-content"),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                        if(!ended)Text(attempt.profile?.name.orEmpty(),style=MaterialTheme.typography.titleMedium,maxLines=2,overflow=TextOverflow.Ellipsis)
                        when {
                            ended -> SelectionContainer {Text(attempt.reason?.takeIf{it.isNotBlank()} ?: "未提供技术详情",softWrap=true)}
                            hostKey!=null -> {
                                Text("${hostKey.info.role.label}：${hostKey.info.host}:${hostKey.info.port}",color=MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("请通过可信渠道核对服务器指纹。",style=MaterialTheme.typography.bodyMedium)
                                SelectionContainer {Text("${hostKey.info.host}:${hostKey.info.port}\n${hostKey.info.keyType}\n${hostKey.info.fingerprint}")}
                            }
                            authentication!=null -> {
                                authentication.endpoint?.let { Text("${authentication.role.label}：$it",color=MaterialTheme.colorScheme.onSurfaceVariant) }
                                if(authentication.message.isNotBlank())Text(authentication.message)
                                authentication.prompts.forEachIndexed { index,label ->
                                    OutlinedTextField(values[index],{values[index]=it},label={Text(label)},modifier=Modifier.fillMaxWidth(),singleLine=true,
                                        visualTransformation=if(authentication.echo[index])VisualTransformation.None else PasswordVisualTransformation(),
                                        keyboardOptions=if(authentication.echo[index])KeyboardOptions.Default else KeyboardOptions(keyboardType=KeyboardType.Password,autoCorrectEnabled=false))
                                }
                            }
                            else -> {
                                LinearProgressIndicator(Modifier.fillMaxWidth())
                                Text(when(stage){
                                    ConnectionStage.CONNECTING->"正在建立 SSH 连接"
                                    ConnectionStage.HOST_KEY->"正在核对服务器身份"
                                    ConnectionStage.AUTHENTICATION->"正在完成身份认证"
                                    ConnectionStage.OPENING->"正在打开远端工作区"
                                    ConnectionStage.ACTIVE->"正在显示工作区"
                                },style=MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                    if(ended) {
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End,verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
                            TextButton(enabled=!attempt.reason.isNullOrBlank(),onClick={
                                (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("连接诊断",attempt.reason.orEmpty()))
                            }){Text("复制")}
                        }
                    }
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End,verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
                        when {
                            ended -> {
                                TextButton(onClick=onCancel){Text("返回首页")}
                                TextButton(enabled=ready,onClick=onRetry){Text("重新连接")}
                            }
                            else -> {
                                TextButton(onClick=onCancel){Text("取消连接")}
                                if(hostKey!=null)TextButton(onClick={onTrust(hostKey,true)}){Text("信任并继续")}
                                else if(authentication!=null)TextButton(onClick={onAuthenticate(authentication,values.toList())}){Text("继续")}
                            }
                        }
                    }
                }
            }
        }
    }
}
