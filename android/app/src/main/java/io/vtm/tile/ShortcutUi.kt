package io.vtm.tile

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.Dp

@OptIn(ExperimentalFoundationApi::class)
@Composable fun ShortcutButton(key:Shortcut,modifier:Modifier=Modifier,state:Int=0,click:()->Unit,hold:(()->Unit)?=null,repeatHz:Int=10,repeatable:Boolean=false,enabled:Boolean=true,height:Dp=40.dp,active:Boolean=false,keyboardMode:WorkspaceInputMode=WorkspaceInputMode.HIDDEN) {
    val background by animateColorAsState(if(state==2 || active)MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,label="modifier highlight")
    Box(modifier.height(height).background(background)
        .semantics {role=Role.Button;contentDescription=key.accessibleLabel;stateDescription=when(key.id){
            "trackpad"->if(active)"已开启" else "已关闭"
            "keyboard"->when(keyboardMode){WorkspaceInputMode.HIDDEN->"输入区已收起";WorkspaceInputMode.IME->"系统键盘已展开";WorkspaceInputMode.VTM->"VTM 面板已展开"}
            else->when(state){1->"单次";2->"锁定";else->"未选中"}
        }}
        .shortcutPress(enabled,repeatHz,repeatable,click,hold,clickLabel=if(key.id=="keyboard"){
            if(keyboardMode==WorkspaceInputMode.IME)"切换至 VTM 按键面板" else "打开系统键盘"
        }else null),contentAlignment=Alignment.Center) {
        Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){
            val ink=if(active)MaterialTheme.colorScheme.onSecondaryContainer else when(state){2->MaterialTheme.colorScheme.onSecondaryContainer;1->MaterialTheme.colorScheme.primary;else->MaterialTheme.colorScheme.onSurface}
            ShortcutContent(key,color=ink,decorative=true,keyboardMode=keyboardMode)
        }
        // The indicator occupies a fixed corner, so state changes never move the label.
        if(state!=0 || active)Box(Modifier.align(Alignment.TopEnd).padding(top=8.dp,end=6.dp).size(4.dp).background(MaterialTheme.colorScheme.primary,RoundedCornerShape(2.dp)))
    }
}

@Composable fun ShortcutBar(layout:KeyLayout,modifiers:Modifiers,onKey:(Shortcut)->Unit,modifier:Modifier=Modifier,repeatHz:Int=10,enabled:Boolean=true,trackpadEnabled:Boolean=false,keyboardMode:WorkspaceInputMode=WorkspaceInputMode.HIDDEN) {
    val platformConfiguration=LocalViewConfiguration.current
    val compactConfiguration=remember(platformConfiguration){object:ViewConfiguration by platformConfiguration {
        override val minimumTouchTargetSize=DpSize.Zero
    }}
    // Compact adjacent keys must not acquire overlapping expanded touch areas.
    CompositionLocalProvider(LocalViewConfiguration provides compactConfiguration){
    Surface(modifier.fillMaxWidth(),color=MaterialTheme.colorScheme.surfaceContainerLow,tonalElevation=1.dp) {
        Column {
            layout.rows.filter{it.isNotEmpty()}.forEachIndexed {rowIndex,row->
                if(rowIndex>0)HorizontalDivider(thickness=1.dp,color=MaterialTheme.colorScheme.outlineVariant.copy(alpha=.4f))
                val keys=row.mapNotNull{ShortcutKeys.byId[it]}
                fun keyWidth(key:Shortcut)=if(key.label.length>5)56.dp else 40.dp
                @Composable fun button(key:Shortcut,m:Modifier){
                    Box(m) {
                        ShortcutKey(key,modifiers,onKey,Modifier.fillMaxWidth(),repeatHz,enabled,trackpadEnabled=trackpadEnabled,keyboardMode=keyboardMode)
                    }
                }
                if(layout.scroll){
                    val scroll=rememberScrollState()
                    Box {
                        ClickableScrollRow(scroll,Modifier.fillMaxWidth().testTag("shortcut-row-$rowIndex")){keys.forEach{key->button(key,Modifier.width(keyWidth(key)))}}
                        val edge=MaterialTheme.colorScheme.surfaceContainerLow
                        if(scroll.canScrollForward)Box(Modifier.align(Alignment.CenterEnd).width(12.dp).height(40.dp).background(Brush.horizontalGradient(listOf(Color.Transparent,edge))))
                        if(scroll.canScrollBackward)Box(Modifier.align(Alignment.CenterStart).width(12.dp).height(40.dp).background(Brush.horizontalGradient(listOf(edge,Color.Transparent))))
                    }
                } else BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val lines=mutableListOf<MutableList<Shortcut>>();var used=0.dp
                    keys.forEach{key->if(lines.isEmpty()||used+keyWidth(key)>maxWidth){lines.add(mutableListOf());used=0.dp};lines.last().add(key);used+=keyWidth(key)}
                    Column {lines.forEach{chunk->Row(Modifier.fillMaxWidth()){
                        chunk.forEach{button(it,Modifier.weight(1f))}
                    }}}
                }
            }
        }
    }
}
}
