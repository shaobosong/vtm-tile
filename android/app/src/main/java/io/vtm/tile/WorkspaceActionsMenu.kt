package io.vtm.tile

import androidx.compose.foundation.layout.Box
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.PopupProperties

internal class WorkspaceMenuState {
    var expanded by mutableStateOf(false)
    fun dismiss(){expanded=false}
}

/** A host-sized touch shield consumes outside taps without moving input focus. */
@Composable internal fun WorkspaceMenuShield(state:WorkspaceMenuState,modifier:Modifier=Modifier) {
    if(state.expanded)Box(modifier.testTag("workspace-menu-shield").semantics{
        onClick(label="关闭更多操作"){state.dismiss();true}
    }.pointerInput(state){
        awaitEachGesture{
            awaitFirstDown(requireUnconsumed=false).consume()
            do {
                val event=awaitPointerEvent()
                event.changes.forEach{it.consume()}
            }while(event.changes.any{it.pressed})
            state.dismiss()
        }
    })
}

/** Fixed workspace actions, independent of the user's editable shortcut layout. */
@Composable internal fun WorkspaceActionsMenu(
    enabled:Boolean=true,onToggleKeyboard:()->Unit,onPaste:()->Unit,onSettings:()->Unit,
    onDetails:()->Unit,onDisconnect:()->Unit,trackpadEnabled:Boolean=false,onToggleTrackpad:()->Unit={},
    state:WorkspaceMenuState=remember{WorkspaceMenuState()}
) {
    LaunchedEffect(enabled){if(!enabled)state.dismiss()}
    BackHandler(enabled=state.expanded && enabled){state.dismiss()}
    Box {
        IconButton(enabled=enabled,onClick={state.expanded=!state.expanded},modifier=Modifier.semantics{contentDescription="更多操作"}) {
            Text("⋮",fontSize=24.sp,color=MaterialTheme.colorScheme.onSurface)
        }
        DropdownMenu(state.expanded && enabled,{state.dismiss()},
            properties=PopupProperties(focusable=false,dismissOnClickOutside=false)) {
            DropdownMenuItem({Text("切换键盘")},{state.dismiss();onToggleKeyboard()})
            DropdownMenuItem({Text(if(trackpadEnabled)"切换为直接触控" else "切换为触摸板")},{state.dismiss();onToggleTrackpad()})
            DropdownMenuItem({Text("粘贴")},{state.dismiss();onPaste()})
            DropdownMenuItem({Text("设置")},{state.dismiss();onSettings()})
            DropdownMenuItem({Text("连接详情")},{state.dismiss();onDetails()})
            HorizontalDivider()
            DropdownMenuItem({Text("断开连接",color=MaterialTheme.colorScheme.error)},{state.dismiss();onDisconnect()})
        }
    }
}
