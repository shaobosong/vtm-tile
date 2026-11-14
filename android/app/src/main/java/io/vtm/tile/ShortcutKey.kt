package io.vtm.tile

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** One input behavior for the custom bar, preview and docked VTM panel. */
@Composable internal fun ShortcutKey(key:Shortcut,modifiers:Modifiers,onKey:(Shortcut)->Unit,modifier:Modifier=Modifier,hz:Int=DEFAULT_REPEAT_HZ,enabled:Boolean=true,onKeyboardHold:()->Unit={},height:Dp=40.dp,trackpadEnabled:Boolean=false,keyboardPanelActive:Boolean=false) {
    val isModifier=key.id in listOf("ctrl","alt","shift")
    ShortcutButton(key,modifier,modifiers.state(key.id),click={
        if(isModifier)modifiers.set(key.id,if(modifiers.state(key.id)==0)1 else 0)else onKey(key)
    },hold=when{isModifier->{{modifiers.set(key.id,2)}};key.id=="keyboard"->onKeyboardHold;else->null},
        repeatHz=hz,repeatable=key.repeats(),enabled=enabled,height=height,
        active=key.id=="trackpad" && trackpadEnabled || key.id=="keyboard" && keyboardPanelActive)
}
