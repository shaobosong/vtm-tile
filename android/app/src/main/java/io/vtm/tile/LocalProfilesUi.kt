package io.vtm.tile

import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable fun LocalProfilesPanel(store:LocalProfileStore,enabled:Boolean,unavailable:String?,onLaunch:(LocalProfile)->Unit) {
    var state by remember{mutableStateOf(store.load())}
    var editor by remember{mutableStateOf<LocalProfile?>(null)}
    var deleting by remember{mutableStateOf<LocalProfile?>(null)}
    var error by remember{mutableStateOf<String?>(null)}
    fun update(action:()->LocalProfiles) { runCatching(action).onSuccess{state=it;error=null}.onFailure{error=it.message ?: "无法保存配置集"} }
    LaunchedEffect(store){update{store.select(state.selectedId)}}
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("SSH 工作区",style=MaterialTheme.typography.titleLarge)
            Text("选择适合当前任务的配置",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton(enabled=enabled,onClick={editor=LocalProfile()}){Text("新建")}
    }
    state.items.forEach { profile->
        var menu by remember(profile.id){mutableStateOf(false)}
        val selected=profile.id==state.selectedId
        Card(Modifier.fillMaxWidth().testTag("local-profile-card-${profile.id}"),shape=MaterialTheme.shapes.large,
            colors=CardDefaults.cardColors(containerColor=if(selected)MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                contentColor=if(selected)MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface)) {
            Row(Modifier.fillMaxWidth().heightIn(min=80.dp).selectable(selected=selected,enabled=enabled,role=Role.RadioButton,onClick={update{store.select(profile.id)}}).padding(start=8.dp,end=8.dp),verticalAlignment=Alignment.CenterVertically){
                RadioButton(selected,null,enabled=enabled,modifier=Modifier.padding(12.dp))
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                    Text(profile.name,style=MaterialTheme.typography.titleMedium,maxLines=1,overflow=TextOverflow.Ellipsis)
                    Text(if(profile.host.isBlank()) "待填写 SSH 目标" else "${profile.user}@${profile.host}:${profile.port}",style=MaterialTheme.typography.bodySmall,maxLines=1,overflow=TextOverflow.Ellipsis)
                }
                Box {
                    IconButton(enabled=enabled,onClick={menu=true},modifier=Modifier.semantics{contentDescription="管理配置集 ${profile.name}"}){Text("⋮",style=MaterialTheme.typography.headlineSmall)}
                    DropdownMenu(menu,{menu=false}) {
                        DropdownMenuItem({Text("编辑")},{menu=false;editor=profile.copy(environment=profile.environment.toList())})
                        DropdownMenuItem({Text("复制")},{menu=false;update{store.copyProfile(profile)}})
                        DropdownMenuItem({Text("删除")},{menu=false;deleting=profile},enabled=state.items.size>1)
                    }
                }
            }
        }
    }
    Button(modifier=Modifier.fillMaxWidth().heightIn(min=52.dp).testTag("local-profile-launch"),enabled=enabled && unavailable==null && state.selected.connectionErrors().isEmpty(),onClick={
            val snapshot=state.selected.copy(environment=state.selected.environment.toList())
            runCatching{store.select(snapshot.id)}.onSuccess{state=it;onLaunch(snapshot)}.onFailure{error=it.message}
    }){Text("连接工作区")}
    Text(unavailable ?: "通过 SSH 连接远端 VTM；断开后保留远端会话。",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
    error?.let{Text(it,color=MaterialTheme.colorScheme.error)}
    editor?.let { draft-> LocalProfileEditor(draft,onDismiss={editor=null},onSave={profile->
        runCatching{store.save(profile)}.onSuccess{state=it;editor=null;error=null}.exceptionOrNull()?.message
    },store=store) }
    deleting?.let{profile->AlertDialog(onDismissRequest={deleting=null},title={Text("删除「${profile.name}」？")},text={Text("删除此连接及导入的私钥，保留其他连接与主机信任记录。")},confirmButton={TextButton(onClick={update{store.delete(profile.id)};deleting=null}){Text("删除")}},dismissButton={TextButton(onClick={deleting=null}){Text("取消")}})}
}

@Composable fun LocalProfileEditor(initial:LocalProfile,onDismiss:()->Unit,onSave:(LocalProfile)->String?,store:LocalProfileStore?=null) {
    val context=androidx.compose.ui.platform.LocalContext.current
    var draft by remember(initial.id){mutableStateOf(initial)}
    var port by remember(initial.id){mutableStateOf(initial.port.toString())}
    var attempted by remember{mutableStateOf(false)}
    var failure by remember{mutableStateOf<String?>(null)}
    var imported by remember{mutableStateOf<ByteArray?>(null)}
    var remove by remember{mutableStateOf(false)}
    val importer=androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null)runCatching {
            context.contentResolver.openInputStream(uri)!!.use{input->
                val output=java.io.ByteArrayOutputStream();val buffer=ByteArray(4096)
                while(true){val n=input.read(buffer);if(n<0)break;require(output.size()+n<=1024*1024){"私钥超过 1 MB"};output.write(buffer,0,n)}
                require(output.size()>0){"私钥为空"};imported?.fill(0);imported=output.toByteArray();remove=false
            }
        }.onFailure{failure=it.message}
    }
    DisposableEffect(Unit){onDispose{imported?.fill(0)}}
    val errors=if(attempted)draft.connectionErrors() else emptyMap()
    Dialog(onDismissRequest=onDismiss,properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(Modifier.fillMaxSize().systemBarsPadding().imePadding(),color=MaterialTheme.colorScheme.surface) {
            Box(Modifier.fillMaxSize(),contentAlignment=Alignment.TopCenter) {
            Column(Modifier.widthIn(max=720.dp).fillMaxWidth().fillMaxHeight()) {
                Column(Modifier.padding(24.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                    Text("SSH 连接配置",style=MaterialTheme.typography.headlineSmall)
                    Text("连接远端 VTM，保存后下次连接生效",style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal=16.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
                    ProfileSection("连接目标","远端需已安装 vtm-tile 并允许 SSH 执行。") {
                        OutlinedTextField(draft.name,{draft=draft.copy(name=it)},label={Text("配置名称")},isError="name" in errors,modifier=Modifier.fillMaxWidth().testTag("local-profile-name"),singleLine=true)
                        ProfileError(errors["name"])
                        OutlinedTextField(draft.host,{draft=draft.copy(host=it)},label={Text("服务器地址")},isError="host" in errors,modifier=Modifier.fillMaxWidth(),singleLine=true)
                        ProfileError(errors["host"])
                        OutlinedTextField(draft.user,{draft=draft.copy(user=it)},label={Text("用户名")},isError="user" in errors,modifier=Modifier.fillMaxWidth(),singleLine=true)
                        ProfileError(errors["user"])
                        OutlinedTextField(port,{port=it;draft=draft.copy(port=it.toIntOrNull()?:0)},label={Text("SSH 端口")},isError="port" in errors,modifier=Modifier.fillMaxWidth(),singleLine=true)
                        ProfileError(errors["port"])
                        OutlinedTextField(draft.remotePin,{draft=draft.copy(remotePin=it)},label={Text("远端会话 pin（可选）")},supportingText={Text("留空连接远端默认会话")},isError="remotePin" in errors,modifier=Modifier.fillMaxWidth(),singleLine=true)
                        ProfileError(errors["remotePin"])
                    }
                    ProfileSection("认证方式","密码和私钥口令在连接画面中输入，不保存。") {
                        Row(verticalAlignment=Alignment.CenterVertically){RadioButton(!draft.keyAuth,{draft=draft.copy(keyAuth=false)});Text("交互式密码")}
                        Row(verticalAlignment=Alignment.CenterVertically){RadioButton(draft.keyAuth,{draft=draft.copy(keyAuth=true)});Text("导入私钥")}
                        if(draft.keyAuth) {
                            Text("导入后，私钥在保存配置时写入应用私有目录，可随时移除。",style=MaterialTheme.typography.bodySmall)
                            Text(if(imported!=null)"已选择私钥，保存后生效" else if(!remove && store?.keyFile(draft)?.isFile==true)"已保存私钥" else "尚未导入私钥")
                            OutlinedButton(onClick={importer.launch(arrayOf("*/*"))}){Text("选择私钥文件")}
                            TextButton(onClick={imported?.fill(0);imported=null;remove=true}){Text("移除私钥")}
                        }
                    }
                    ProfileSection("启动命令","SSH 端口用于连接服务器；pin 用于选择远端会话。") {
                        Text(SshLaunch.preview(draft),style=MaterialTheme.typography.bodyMedium.copy(fontFamily=FontFamily.Monospace))
                    }
                    Spacer(Modifier.height(8.dp))
                }
                HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
                failure?.let{Text(it,Modifier.padding(horizontal=16.dp),color=MaterialTheme.colorScheme.error)}
                if(errors.isNotEmpty())Text("请检查上方标记的配置项",Modifier.padding(horizontal=16.dp),color=MaterialTheme.colorScheme.error)
                Row(Modifier.fillMaxWidth().padding(16.dp),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                    Button(onClick={
                        attempted=true
                        if(draft.connectionErrors().isEmpty()) {
                            failure=runCatching {
                                if(draft.keyAuth)require(imported!=null || (!remove && store?.keyFile(draft)?.isFile==true)){"请先导入私钥"}
                                if(imported!=null)store?.saveKey(draft,imported!!)
                                if(remove)store?.removeKey(draft)
                                onSave(draft)
                            }.getOrElse{it.message ?: "保存失败"}
                        }
                    },modifier=Modifier.weight(2f).heightIn(min=48.dp).testTag("local-profile-save")){Text("保存")}
                    OutlinedButton(onClick=onDismiss,modifier=Modifier.weight(1f).heightIn(min=48.dp)){Text("取消")}
                }
            }
            }
        }
    }
}
@Composable private fun ProfileSection(title:String,description:String,content:@Composable ColumnScope.()->Unit) {
    Card(Modifier.fillMaxWidth(),shape=MaterialTheme.shapes.large,colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text(title,style=MaterialTheme.typography.titleMedium)
            Text(description,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            content()
        }
    }
}
@Composable private fun ProfileError(error:String?) {error?.let{Text(it,color=MaterialTheme.colorScheme.error)}}
