package io.vtm.tile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.*
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

internal data class InputDockLayout(val occupied:Int,val panel:Int)

internal fun inputDockLayout(available:Int,ime:Int,desired:Int,handoff:Int,showPanel:Boolean,minimumTerminal:Int):InputDockLayout {
    val panel=if(showPanel)minOf(desired,(available-minimumTerminal).coerceAtLeast(0)) else 0
    return InputDockLayout(maxOf(ime,panel,handoff.coerceAtMost((available-minimumTerminal).coerceAtLeast(0))).coerceIn(0,available.coerceAtLeast(0)),panel)
}

/** Occupies the same bottom region as the IME instead of drawing over the terminal. */
@Composable internal fun WorkspaceInputDock(
    state:WorkspaceKeyboardState,availableHeight:androidx.compose.ui.unit.Dp,
    interactive:Boolean,enabled:Boolean,modifiers:Modifiers,hz:Int,onKey:(Shortcut)->Unit,trackpadEnabled:Boolean=false,dismissMenu:(()->Unit)?=null
) {
    val density=LocalDensity.current
    val config=LocalConfiguration.current
    val ime=(WindowInsets.ime.getBottom(density)-WindowInsets.navigationBars.getBottom(density)).coerceAtLeast(0)
    val desired=state.imeHeight(config.screenWidthDp,config.screenHeightDp)?:with(density){280.dp.roundToPx()}
    val show=interactive && state.mode==WorkspaceInputMode.VTM
    val layout=with(density){inputDockLayout(availableHeight.roundToPx(),ime,desired,state.imeTransitionHeight,show,80.dp.roundToPx())}
    SideEffect{if(show)state.recordPanelHeight(layout.panel)}
    // An IME may be unavailable (for example with a hardware keyboard); never keep an empty hold forever.
    LaunchedEffect(state.mode,state.imeTransitionHeight){
        if(state.mode==WorkspaceInputMode.IME && state.imeTransitionHeight>0){delay(1500);state.finishImeTransition()}
    }
    BackHandler(enabled=show && enabled){if(dismissMenu!=null)dismissMenu()else state.hide()}
    Box(Modifier.fillMaxWidth().height(with(density){layout.occupied.toDp()}).testTag("workspace-input-dock")){
        if(show && layout.panel>0)WorkspaceVtmPanel(modifiers,hz,onKey,Modifier.height(with(density){layout.panel.toDp()}),enabled,trackpadEnabled)
    }
}

@Composable internal fun WorkspaceVtmPanel(modifiers:Modifiers,hz:Int,onKey:(Shortcut)->Unit,modifier:Modifier=Modifier,enabled:Boolean=true,trackpadEnabled:Boolean=false) {
    val metrics=rememberKeyboardDeckMetrics()
    Surface(modifier.fillMaxWidth().testTag("vtm-key-panel"),color=MaterialTheme.colorScheme.surfaceContainerLow){
        Column{
            HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant.copy(alpha=.4f))
            KeyboardDeck(metrics,Modifier.weight(1f)){key,cell->
                ShortcutKey(key,modifiers,onKey,cell,hz,enabled,height=metrics.height,trackpadEnabled=trackpadEnabled,keyboardMode=WorkspaceInputMode.VTM)
            }
        }
    }
}
