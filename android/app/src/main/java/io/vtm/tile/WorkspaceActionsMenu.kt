package io.vtm.tile

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.sp

/** Fixed workspace actions, independent of the user's editable shortcut layout. */
@Composable internal fun WorkspaceActionsMenu(
    enabled:Boolean=true,onToggleKeyboard:()->Unit,onPaste:()->Unit,onSettings:()->Unit,
    onDetails:()->Unit,onDisconnect:()->Unit,trackpadEnabled:Boolean=false,onToggleTrackpad:()->Unit={}
) {
    var expanded by remember {mutableStateOf(false)}
    Box {
        IconButton(enabled=enabled,onClick={expanded=true},modifier=Modifier.semantics{contentDescription="更多操作"}) {
            Text("⋮",fontSize=24.sp,color=MaterialTheme.colorScheme.onSurface)
        }
        DropdownMenu(expanded && enabled,{expanded=false}) {
            DropdownMenuItem({Text("切换键盘")},{expanded=false;onToggleKeyboard()})
            DropdownMenuItem({Text(if(trackpadEnabled)"切换为直接触控" else "切换为触摸板")},{expanded=false;onToggleTrackpad()})
            DropdownMenuItem({Text("粘贴")},{expanded=false;onPaste()})
            DropdownMenuItem({Text("设置")},{expanded=false;onSettings()})
            DropdownMenuItem({Text("连接详情")},{expanded=false;onDetails()})
            HorizontalDivider()
            DropdownMenuItem({Text("断开连接",color=MaterialTheme.colorScheme.error)},{expanded=false;onDisconnect()})
        }
    }
}
