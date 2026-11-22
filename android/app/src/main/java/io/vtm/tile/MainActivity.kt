package io.vtm.tile

import android.os.Bundle
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.input.PasswordVisualTransformation
import org.json.JSONArray
import org.json.JSONObject

class MainActivity:ComponentActivity() {
    private var workspaceTaskId=-1
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        workspaceTaskId=taskId
        Workspace.enterTask(workspaceTaskId,savedInstanceState!=null)
        if(android.os.Build.VERSION.SDK_INT>=33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED) requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),1)
        WorkspaceFonts(this).prune(WorkspaceSettingsStore(this).load().fontIds)
        TrackpadCursorImages(this).prune(WorkspaceSettingsStore(this).load().trackpad.retainedImages)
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
    override fun onDestroy() {
        if(isFinishing && !isChangingConfigurations)Workspace.removeTask(workspaceTaskId)
        super.onDestroy()
    }
    @Composable private fun App(settings:WorkspaceSettingsValue,store:WorkspaceSettingsStore) {
        var showSettings by remember{mutableStateOf(false)}
        var showDetails by remember{mutableStateOf(false)}
        val actionsMenu=remember{WorkspaceMenuState()}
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
        val interactive=Workspace.connected && attempt.phase==ConnectionPhase.RUNNING && Workspace.direct?.screen!=null
        var disconnectGeneration by rememberSaveable{mutableStateOf<Long?>(null)}
        val showDisconnect=interactive && disconnectGeneration==attempt.generation
        fun requestDisconnect() {
            if(interactive)disconnectGeneration=attempt.generation
        }
        LaunchedEffect(interactive,attempt.generation) {
            if(!interactive || disconnectGeneration!=attempt.generation)disconnectGeneration=null
        }
        // Child editors, menus, dialogs and the IME retain their own higher-priority handlers.
        BackHandler(enabled=!showSettings && !showDetails && !showDisconnect) {
            if(terminal?.terminal?.cancelAnchoredDrag()!=true){if(interactive)requestDisconnect() else moveTaskToBack(true)}
        }
        WorkspaceScreenAwake(window,settings.keepScreenOn && interactive)
        var displayedGeneration by remember {mutableStateOf<Long?>(null)}
        val viewGeneration=if(interactive)attempt.generation else displayedGeneration
        SideEffect { if(interactive)displayedGeneration=attempt.generation else if(attempt.phase==ConnectionPhase.IDLE){displayedGeneration=null;terminal=null} }
        val allowInput=interactive && !showSettings && !showDetails && !showDisconnect
        val dismissMenu:(()->Unit)?=if(actionsMenu.expanded && allowInput)actionsMenu::dismiss else null
        val menuHost=terminal
        SideEffect{menuHost?.setMenuDismissHandler(dismissMenu)}
        fun toggleTrackpad() {
            if(allowInput)store.save(store.load().let{it.copy(terminalInputMode=it.terminalInputMode.toggled())})
        }
        fun sendKey(key:Shortcut) {
            if(!allowInput)return
            when(key.id) {
                "trackpad"->toggleTrackpad()
                "keyboard"->terminal?.toggleKeyboard()
                "paste"->{val clip=getSystemService(android.content.ClipboardManager::class.java).primaryClip;clip?.getItemAt(0)?.coerceToText(this@MainActivity)?.let{terminal?.paste(it.toString())}}
                "disconnect"->requestDisconnect()
                else->if(key.isTextInput)terminal?.text(key.text) else terminal?.special(key.vk,key.keyId,key.text)
            }
        }
        val density=LocalDensity.current
        val overlayColors=MaterialTheme.colorScheme
        val config=LocalConfiguration.current
        val keyboardState=Workspace.keyboardState
        var shortcutHeight by remember{mutableStateOf(81.dp)}
        LaunchedEffect(attempt.generation,attempt.phase){modifiers.clear();if(attempt.phase==ConnectionPhase.FINISHED){showDetails=false}}
        LaunchedEffect(Workspace.connected){if(!Workspace.connected){modifiers.clear();showDetails=false}}
        BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding()) {
        val imeHeight=with(density){(WindowInsets.ime.getBottom(this)-WindowInsets.navigationBars.getBottom(this)).coerceAtLeast(0).toDp()}
        val desired=with(density){keyboardState.imeHeight(config.screenWidthDp,config.screenHeightDp)?.toDp()}?:280.dp
        val reserved=if(interactive && keyboardState.mode==WorkspaceInputMode.VTM)desired.coerceAtMost((maxHeight-48.dp-81.dp-80.dp).coerceAtLeast(0.dp))
            else with(density){keyboardState.imeTransitionHeight.toDp()}
        val maxBarHeight=((maxHeight-maxOf(imeHeight,reserved)).coerceAtLeast(0.dp)*.35f).coerceAtLeast(81.dp)
        val inputAvailableHeight=(maxHeight-48.dp-shortcutHeight).coerceAtLeast(0.dp)
        if(attempt.phase!=ConnectionPhase.IDLE) {
            Column(Modifier.fillMaxSize()) {
                ServerHeader(Workspace.profile ?: attempt.profile?.let{Profile.from(it)},onDetails={if(allowInput)showDetails=true}) {
                    WorkspaceActionsMenu(enabled=allowInput,onToggleKeyboard={terminal?.toggleKeyboard()},
                        onPaste={val clip=getSystemService(android.content.ClipboardManager::class.java).primaryClip;clip?.getItemAt(0)?.coerceToText(this@MainActivity)?.let{terminal?.paste(it.toString())}},
                        onSettings={showSettings=true},onDetails={showDetails=true},onDisconnect={requestDisconnect()},
                        trackpadEnabled=settings.terminalInputMode==TerminalInputMode.TRACKPAD,onToggleTrackpad={toggleTrackpad()},state=actionsMenu)
                }
                key(viewGeneration) { AndroidView(factory={TerminalView(it,Workspace.keyboardState).also {terminal=it}},update={Workspace.revision;it.setInteractionAllowed(allowInput);it.setFontSizeOverlayColors(overlayColors);it.terminal.setTerminalFit(settings.terminalFit);it.terminal.setTerminalMultiTapExpansionDp(settings.terminalMultiTapExpansionDp);it.terminal.setSelectionExtraDelimiters(settings.terminalSelectionExtraDelimiters);it.terminal.setTerminalGestureDrag(settings.terminalGestureDrag);it.terminal.setTerminalLongPressAnchored(settings.terminalLongPressMode==TerminalLongPressMode.ANCHORED);it.terminal.setTerminalAnchorMask(settings.terminalAnchorMaskColor,settings.terminalAnchorMaskTransparencyPercent);if(interactive)it.bind();it.setFontSize(settings.font,false);it.setFontFamily(settings.fontIds);it.terminal.setCellWidthScale(settings.cellWidth);it.terminal.setLineHeight(settings.lineHeight);it.setWorkspaceBackground(settings.background);it.setInputMode(settings.terminalInputMode,settings.terminalFit,settings.trackpad);it.modifierState=modifiers},modifier=Modifier.weight(1f).fillMaxWidth().clipToBounds()) }
                ShortcutBar(keyLayout,modifiers,onKey=::sendKey,
                    modifier=Modifier.heightIn(max=maxBarHeight).verticalScroll(rememberScrollState()).onSizeChanged{shortcutHeight=with(density){it.height.toDp()}},
                    repeatHz=settings.repeatHz,enabled=allowInput,trackpadEnabled=settings.terminalInputMode==TerminalInputMode.TRACKPAD,
                    keyboardMode=keyboardState.mode)
                WorkspaceInputDock(keyboardState,inputAvailableHeight,interactive,allowInput,modifiers,settings.repeatHz,::sendKey,
                    trackpadEnabled=settings.terminalInputMode==TerminalInputMode.TRACKPAD,dismissMenu=dismissMenu)
            }
        } else Box(Modifier.fillMaxSize().imePadding(),contentAlignment=androidx.compose.ui.Alignment.TopCenter) {
            Column(Modifier.widthIn(max=720.dp).fillMaxSize().padding(horizontal=24.dp)) {
                if(attempt.phase==ConnectionPhase.IDLE) {
                    Row(Modifier.fillMaxWidth().padding(top=16.dp),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
                        Text("VTM Tile",Modifier.weight(1f),style=MaterialTheme.typography.headlineMedium)
                        TextButton(onClick={showSettings=true}){Text("设置")}
                    }
                    LocalProfilesPanel(localStore,!Workspace.busy,LocalConnection.unavailable(this@MainActivity)){Workspace.connect(this@MainActivity,it)}
                }
            }
        }
        if(attempt.phase!=ConnectionPhase.IDLE && !interactive && !showSettings) {
            Box(Modifier.fillMaxSize().imePadding()) {key(attempt.generation) { ConnectionFlowScreen(attempt,Workspace.stage,!Workspace.busy && Workspace.owner==null,
                    Workspace.authentication,Workspace.hostKeyRequest,
                    onCancel={Workspace.disconnect(this@MainActivity)},
                    onRetry={attempt.profile?.let { original ->
                        val latest=localStore.load().items.firstOrNull{it.id==original.id} ?: original
                        Workspace.connect(this@MainActivity,latest)
                    }},
                    onAuthenticate={request,values->if(Workspace.authentication===request){request.answer(values);Workspace.authentication=null;if(values==null)Workspace.disconnect(this@MainActivity)}},
                    onTrust={request,allow->if(Workspace.hostKeyRequest===request){request.answer(allow);Workspace.hostKeyRequest=null;if(!allow)Workspace.disconnect(this@MainActivity)}})
            }}
        }
        WorkspaceMenuShield(actionsMenu,Modifier.matchParentSize())
        if(showSettings){
            val previewViewport=remember { terminal?.terminal?.let { view ->
                if(view.width>0 && view.height>0)androidx.compose.ui.unit.IntSize(view.width,view.height) else null
            } }
            WorkspaceSettings(settings,onSave={store.save(it);modifiers.clear();showSettings=false},onDismiss={showSettings=false},previewWidth=maxWidth,terminalViewport=previewViewport)
        }
        }
        if(showDetails && Workspace.connected)Workspace.profile?.let{profile->
            ConnectionDetailsDialog(profile){showDetails=false}
        }
        if(showDisconnect)DisconnectConfirmationDialog(onDismiss={
            if(disconnectGeneration==attempt.generation)disconnectGeneration=null
        },onConfirm={
            val requested=attempt.generation
            val pending=disconnectGeneration==requested
            if(pending)disconnectGeneration=null
            // A queued click from an old dialog must never disconnect a newer attempt.
            val current=Workspace.attempt
            if(pending && requested==current.generation && current.phase==ConnectionPhase.RUNNING &&
                Workspace.connected && Workspace.direct?.screen!=null)Workspace.disconnect(this@MainActivity)
        })

    }
}
