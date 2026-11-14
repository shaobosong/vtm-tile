package io.vtm.tile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** All choices stay local until confirmation; selection never executes a live key. */
@Composable internal fun KeyboardPicker(
    rowNumber:Int,replacing:Boolean,initialKey:String?=null,
    onConfirm:(List<Shortcut>)->Unit,onDismiss:()->Unit,referenceWidth:Dp?=null
) {
    var selected by remember(replacing,initialKey){
        mutableStateOf(initialKey?.takeIf{replacing && it in ShortcutKeys.byId}?.let{listOf(it)}?:emptyList())
    }
    var confirmed by remember{mutableStateOf(false)}
    val metrics=rememberKeyboardDeckMetrics()
    // Read the containing workspace before creating the narrower dialog window.
    val density=LocalDensity.current
    val window=LocalWindowInfo.current.containerSize
    val sourceWidth=referenceWidth?:with(density){window.width.toDp()}
    val geometry=remember(sourceWidth,metrics){keyboardDeckGeometry(sourceWidth,metrics)}
    Dialog(onDismissRequest=onDismiss,properties=DialogProperties(usePlatformDefaultWidth=false)){
        Box(Modifier.fillMaxWidth().padding(16.dp),contentAlignment=Alignment.Center){
            Surface(Modifier.widthIn(max=480.dp).fillMaxWidth().testTag("keyboard-picker-dialog"),
                shape=RoundedCornerShape(28.dp),color=MaterialTheme.colorScheme.surfaceContainerLow){
                Column(Modifier.padding(vertical=16.dp)){
                    Row(Modifier.fillMaxWidth().padding(horizontal=16.dp),verticalAlignment=Alignment.CenterVertically){
                        Text(if(replacing)"更换按键" else "添加按键",Modifier.weight(1f),style=MaterialTheme.typography.titleLarge)
                        Text("第 $rowNumber 行",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    KeyboardDeck(metrics,Modifier.fillMaxWidth().heightIn(max=280.dp).weight(1f,fill=false),contentTag="key-picker",geometry=geometry){shortcut,modifier->
                        val checked=shortcut.id in selected
                        val selection=if(replacing)Modifier.selectable(checked,role=Role.RadioButton,onClick={selected=listOf(shortcut.id)})
                            else Modifier.toggleable(checked,role=Role.Checkbox,onValueChange={
                                selected=if(shortcut.id in selected)selected-shortcut.id else selected+shortcut.id
                            })
                        Box(modifier.clip(RoundedCornerShape(4.dp))
                            .background(if(checked)MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                            .then(selection).semantics{contentDescription=shortcut.accessibleLabel;this.selected=checked},
                            contentAlignment=Alignment.Center){
                            ShortcutContent(shortcut,color=if(checked)MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,decorative=true)
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal=16.dp),verticalAlignment=Alignment.CenterVertically){
                        Text("已选择 ${selected.size} 个",Modifier.weight(1f).semantics{liveRegion=LiveRegionMode.Polite},
                            style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton(onClick=onDismiss){Text("取消")}
                        TextButton(enabled=selected.isNotEmpty() && !confirmed,onClick={
                            if(!confirmed && selected.isNotEmpty()){
                                confirmed=true
                                onConfirm(selected.map{ShortcutKeys.byId.getValue(it)})
                                onDismiss()
                            }
                        }){Text("完成")}
                    }
                }
            }
        }
    }
}
