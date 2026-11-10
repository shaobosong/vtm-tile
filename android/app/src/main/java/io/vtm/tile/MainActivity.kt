package io.vtm.tile

import android.os.Bundle
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.text.input.PasswordVisualTransformation
import org.json.JSONArray
import org.json.JSONObject

class MainActivity:ComponentActivity() {
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        if(android.os.Build.VERSION.SDK_INT>=33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED) requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),1)
        WorkspaceFonts(this).prune(WorkspaceSettingsStore(this).load().fontFile)
        setContent {
            val store=remember{WorkspaceSettingsStore(this)}
            var settings by remember{mutableStateOf(store.load())}
            DisposableEffect(store) {
                val listener=android.content.SharedPreferences.OnSharedPreferenceChangeListener{_,_->settings=store.load()}
                store.preferences.registerOnSharedPreferenceChangeListener(listener)
                onDispose{store.preferences.unregisterOnSharedPreferenceChangeListener(listener)}
            }
            val theme=settings.theme
            val dark=theme=="dark"||(theme=="system"&&isSystemInDarkTheme())
            SideEffect {
                androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window,false)
                window.statusBarColor=android.graphics.Color.TRANSPARENT;window.navigationBarColor=android.graphics.Color.TRANSPARENT
                androidx.core.view.WindowCompat.getInsetsController(window,window.decorView).apply{isAppearanceLightStatusBars=!dark;isAppearanceLightNavigationBars=!dark}
            }
            MaterialTheme(colorScheme=workspaceColors(dark)) {
                Surface(Modifier.fillMaxSize()) {App(settings,store)}
            }
        }
    }
    @Composable private fun App(settings:WorkspaceSettingsValue,store:WorkspaceSettingsStore) {
        var showSettings by remember{mutableStateOf(false)}
        var showDetails by remember{mutableStateOf(false)}
        val keyLayout=settings.layout
        val localStore=remember {
            val store=LocalProfileStore(java.io.File(filesDir,"local-profiles"))
            val migration=getSharedPreferences("ssh-migration",MODE_PRIVATE)
            if(!migration.getBoolean("done",false))runCatching {
                val old=JSONArray(getSharedPreferences("profiles",MODE_PRIVATE).getString("items","[]"))
                for(i in 0 until old.length()) {
                    val o=old.getJSONObject(i)
                    val remotePin=Regex("(?:^|\\s)-p\\s+([A-Za-z0-9_.-]+)").find(o.optString("command"))?.groupValues?.get(1).orEmpty()
                    store.save(LocalProfile(id="legacy-remote-$i",name=o.optString("name","SSH"),host=o.getString("host"),user=o.getString("user"),port=o.optInt("port",22),remotePin=remotePin))
                }
                migration.edit().putBoolean("done",true).apply()
            }
            store
        }
        var terminal by remember {mutableStateOf<TerminalView?>(null)}
        val modifiers=remember{Modifiers()}
        val attempt=Workspace.attempt
        LaunchedEffect(attempt.generation,attempt.phase){modifiers.clear();if(attempt.phase==ConnectionPhase.FINISHED){showDetails=false}}
        LaunchedEffect(Workspace.connected){if(!Workspace.connected){modifiers.clear();showDetails=false}}
        BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
        val maxBarHeight=(maxHeight*.35f).coerceAtLeast(81.dp)
        Column(Modifier.fillMaxSize().padding(if(Workspace.connected) 0.dp else 24.dp)) {
            if(Workspace.connected)ServerHeader(Workspace.profile,onDetails={showDetails=true}){
                WorkspaceActionsMenu(
                    onToggleKeyboard={terminal?.toggleKeyboard()},
                    onPaste={val clip=getSystemService(android.content.ClipboardManager::class.java).primaryClip;clip?.getItemAt(0)?.coerceToText(this@MainActivity)?.let{terminal?.paste(it.toString())}},
                    onSettings={showSettings=true},onDetails={showDetails=true},
                    onDisconnect={Workspace.disconnect(this@MainActivity)}
                )
            } else Row(Modifier.fillMaxWidth().padding(vertical=8.dp),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
                Column(Modifier.weight(1f)){
                    Text("VTM Tile",style=if(Workspace.connected)MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineLarge)
                    Text(Workspace.status,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant,maxLines=if(Workspace.connected)1 else Int.MAX_VALUE,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
                TextButton(onClick={showSettings=true}){Text("设置")}
            }
            if(Workspace.connected) {
                key(attempt.generation) { AndroidView(factory={TerminalView(it,Workspace.keyboardState).also {terminal=it}},update={Workspace.revision;it.terminal.setTerminalFit(settings.terminalFit);it.terminal.setTerminalGestureDrag(settings.terminalGestureDrag);it.bind(Workspace.session);it.setFontSize(settings.font,false);it.setFontFile(settings.fontFile);it.setWorkspaceBackground(settings.background);it.modifierState=modifiers},modifier=Modifier.weight(1f).fillMaxWidth().clipToBounds()) }
                ShortcutBar(keyLayout,modifiers,onKey={key->when(key.id){
                    "keyboard"->terminal?.toggleKeyboard()
                    "paste"->{val clip=getSystemService(android.content.ClipboardManager::class.java).primaryClip;clip?.getItemAt(0)?.coerceToText(this@MainActivity)?.let{terminal?.paste(it.toString())}}
                    "disconnect"->Workspace.disconnect(this@MainActivity)
                    else->if(key.isTextInput)terminal?.text(key.text) else terminal?.special(key.vk,key.keyId,key.text)
                }},modifier=Modifier.heightIn(max=maxBarHeight).verticalScroll(rememberScrollState()),repeatHz=settings.repeatHz,enabled=!showSettings && !showDetails && attempt.phase==ConnectionPhase.RUNNING,onDismissHandlerChanged={terminal?.beforeKeyboardBack=it})
            } else Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                val localReason=LocalConnection.unavailable(this@MainActivity)
                LocalProfilesPanel(localStore,!Workspace.busy,localReason){profile->
                    Workspace.connect(this@MainActivity,profile)
                }
                if(Workspace.busy)TextButton(onClick={Workspace.disconnect(this@MainActivity)}){Text("取消连接")}
            }
        }
        if(showSettings){
            WorkspaceSettings(settings,onSave={store.save(it);modifiers.clear();showSettings=false},onDismiss={showSettings=false},previewWidth=maxWidth)
        }
        }
        Workspace.hostKeyRequest?.let { request ->
            HostKeyConfirmationDialog(request.info) { allow ->
                if(Workspace.hostKeyRequest===request){
                    request.answer(allow)
                    Workspace.hostKeyRequest=null
                }
            }
        }
        if(showDetails && Workspace.connected)Workspace.profile?.let{p->AlertDialog(onDismissRequest={showDetails=false},title={Text("连接详情")},text={androidx.compose.foundation.text.selection.SelectionContainer{Column(verticalArrangement=Arrangement.spacedBy(12.dp)){
            Text(p.name,style=MaterialTheme.typography.titleMedium)
            Text("服务器：${p.host}\n端口：${p.port}\n用户：${p.user}")
            Text("连接命令",style=MaterialTheme.typography.labelMedium);Text(p.command)
        }}},confirmButton={TextButton(onClick={showDetails=false}){Text("完成")}})}
        // Settings keep their draft and focus until explicitly saved or dismissed.
        if(attempt.phase==ConnectionPhase.FINISHED && !showSettings) {
            key(attempt.generation) {
                ConnectionEndedDialog(attempt.profile?.name.orEmpty(),attempt.reason.orEmpty(),!Workspace.busy,
                    onExit={Workspace.disconnect(this@MainActivity)},
                    onReconnect={if(Workspace.attempt.generation==attempt.generation && Workspace.attempt.phase==ConnectionPhase.FINISHED && !Workspace.busy && !showSettings)attempt.profile?.let{Workspace.connect(this@MainActivity,it)}})
            }
        }

    }
}
