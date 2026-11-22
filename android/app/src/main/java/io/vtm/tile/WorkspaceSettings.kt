package io.vtm.tile

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.animateBounds
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private data class Picker(val row:String,val replace:String?=null)
private sealed interface SettingsDrag {
    val id:String
    data class Key(override val id:String):SettingsDrag
    data class Row(override val id:String):SettingsDrag
}
private data class DropTarget(val row:String,val key:String?,val bounds:Rect)

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable fun WorkspaceSettings(value:WorkspaceSettingsValue,onSave:(WorkspaceSettingsValue)->Unit,onDismiss:()->Unit,previewWidth:Dp?=null,terminalViewport:androidx.compose.ui.unit.IntSize?=null) {
    val history=remember{SettingsDraftHistory(value)}
    val draft=history.current.value
    val previewBitmap=rememberTerminalPreviewBackground(draft.background)
    val editor=history.current.editor
    var fontLoading by remember{mutableStateOf(false)}
    var cursorLoading by remember{mutableStateOf(false)}
    var picker by remember{mutableStateOf<Picker?>(null)}
    var dragToken by remember{mutableStateOf<Long?>(null)}
    var dragged by remember{mutableStateOf<SettingsDrag?>(null)}
    var dragTop by remember{mutableFloatStateOf(0f)}
    var dragPointerY by remember{mutableFloatStateOf(0f)}
    var grabOffset by remember{mutableFloatStateOf(0f)}
    val handles=remember{mutableStateMapOf<SettingsDrag,Rect>()}
    val rowBounds=remember{mutableStateMapOf<String,Rect>()}
    var dragBounds by remember{mutableStateOf(Rect.Zero)}
    val density=LocalDensity.current
    val edge=with(density){56.dp.toPx()}
    val pixelsPerSecond=with(density){480.dp.toPx()}
    val targets=remember{mutableStateMapOf<String,DropTarget>()}
    val list=rememberScrollState()
    val scope=rememberCoroutineScope()
    var revealRow by remember{mutableStateOf<String?>(null)}
    var viewport by remember{mutableStateOf(Rect.Zero)}
    fun editLayout(change:(EditableLayout)->EditableLayout) {
        val token=dragToken
        if(dragged!=null && token!=null)history.preview(token){it.copy(editor=change(it.editor))}
        else history.edit{it.copy(editor=change(it.editor))}
    }
    LaunchedEffect(history.activeTransaction){if(dragToken!=null && !history.isActive(dragToken))dragged=null}
    fun anchorGhost(centerY:Float) {
        if(dragged==null)return
        val localCenter=centerY-dragTop
        val top=dragPointerY-localCenter-grabOffset
        if(abs(top-dragTop)>.5f)dragTop=top
    }
    fun dragCenter()=dragTop+dragBounds.height/2
    fun moveDrag() {
        val subject=dragged?:return
        val id=subject.id
        val dragY=dragCenter()
        if(subject is SettingsDrag.Row) {
            val target=rowBounds.filter{it.key!=id && it.value.height>0f}.minByOrNull{abs(it.value.center.y-dragY)}?:return
            val remaining=editor.rows.filter{it.id!=id}
            val index=remaining.indexOfFirst{it.id==target.key}
            val before=if(dragY<target.value.center.y)target.key else remaining.getOrNull(index+1)?.id
            editLayout{it.moveRow(id,before)}
            return
        }
        val target=targets.filter{it.key!=id && it.value.bounds.height>0f}.values.minByOrNull{abs(it.bounds.center.y-dragY)}?:return
        val keys=editor.rows.find{it.id==target.row}?.keys?.filter{it.id!=id}?:return
        val index=keys.indexOfFirst{it.id==target.key}
        val before=if(target.key==null)null else if(dragY<target.bounds.center.y)target.key else keys.getOrNull(index+1)?.id
        editLayout{it.move(id,target.row,before)}
    }
    val moveCurrent by rememberUpdatedState{moveDrag()}
    LaunchedEffect(dragged) {
        var previous=withFrameNanos{it}
        while(dragged!=null) {
            val now=withFrameNanos{it}
            val dt=((now-previous)/1_000_000_000f).coerceAtMost(.05f);previous=now
            val direction=when{dragCenter()<viewport.top+edge->-1;dragCenter()>viewport.bottom-edge->1;else->0}
            if(direction!=0){list.scrollBy(direction*pixelsPerSecond*dt);moveCurrent()}
        }
    }
    val dark=draft.theme=="dark" || (draft.theme=="system" && isSystemInDarkTheme())
    MaterialTheme(colorScheme=workspaceColors(dark)) {
    Dialog(onDismissRequest=onDismiss,properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(Modifier.widthIn(max=640.dp).fillMaxWidth(.94f).fillMaxHeight(.92f),shape=RoundedCornerShape(28.dp),color=MaterialTheme.colorScheme.surface) {
            Column {
                SettingsHeader(history)
                HorizontalDivider()
                Box(Modifier.weight(1f).clipToBounds()) {
                LookaheadScope {
                val rowsLookahead=this
                Column(modifier=Modifier.fillMaxSize().onGloballyPositioned{viewport=it.boundsInRoot()}.testTag("settings-list").pointerInput(Unit) {
                    // Capture dragging outside the scrolling content so its coordinates stay viewport-relative.
                    awaitEachGesture {
                        val down=awaitFirstDown(requireUnconsumed=false,pass=PointerEventPass.Initial)
                        val position=down.position+viewport.topLeft
                        val id=handles.entries.firstOrNull{it.value.contains(position)}?.key
                        val bounds=when(id){is SettingsDrag.Key->targets[id.id]?.bounds;is SettingsDrag.Row->rowBounds[id.id];null->null}
                        if(id!=null && bounds!=null && !history.busy) {
                            down.consume();revealRow=null;val token=history.begin();dragToken=token;dragged=id;dragBounds=bounds;dragTop=bounds.top;dragPointerY=position.y;grabOffset=position.y-(handles[id]?.center?.y?:position.y)
                            var released=false
                            try {
                                while(true) {
                                    if(!history.isActive(token))break
                                    val event=awaitPointerEvent(PointerEventPass.Initial)
                                    val change=event.changes.find{it.id==down.id}?:break
                                    if(!change.pressed){released=true;break}
                                    dragTop+=change.positionChange().y;dragPointerY+=change.positionChange().y;change.consume();moveCurrent()
                                }
                            } finally {
                                val subject=dragged
                                if(released)history.commit(token)else history.cancel(token)
                                dragged=null;dragToken=null
                                if(subject is SettingsDrag.Row) {
                                    revealRow=subject.id
                                }
                            }
                        }
                    }
                }.verticalScroll(list).padding(20.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
                        Column(verticalArrangement=Arrangement.spacedBy(16.dp)) {
                            Text("主题",style=MaterialTheme.typography.titleSmall,color=MaterialTheme.colorScheme.primary)
                            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {listOf("system" to "跟随系统","light" to "浅色","dark" to "深色").forEach{(id,label)->FilterChip(draft.theme==id,{history.edit{it.copy(theme=id)}},label={Text(label)})}}
                            HorizontalDivider()
                            WorkspaceTerminalAppearanceSettings(history,onLoading={fontLoading=it},bitmap=previewBitmap)
                            HorizontalDivider()
                            Row(verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text("终端完整平铺",style=MaterialTheme.typography.titleSmall,color=MaterialTheme.colorScheme.primary);Text("拉伸文字与单元格，使终端内容铺满显示区域",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)};Switch(draft.terminalFit,{history.edit{state->state.copy(terminalFit=it)}},modifier=Modifier.testTag("terminal-fit-switch"))}
                            HorizontalDivider()
                            Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                                Text("终端操作模式",style=MaterialTheme.typography.titleSmall,color=MaterialTheme.colorScheme.primary)
                                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                    TerminalInputMode.entries.forEach { mode ->
                                        FilterChip(draft.terminalInputMode==mode,{history.edit{it.copy(terminalInputMode=mode)}},label={Text(mode.label)},modifier=Modifier.testTag("input-mode-${mode.storedValue}"))
                                    }
                                }
                                Text(if(draft.terminalInputMode==TerminalInputMode.TRACKPAD)"单指移动鼠标，轻点左键，长按或双击按住拖动；双指轻点右键、滑动滚屏、捏合调整字号" else "轻点操作终端，单指滑动滚屏，双指捏合调整字号",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            WorkspaceTrackpadSettings(history,onLoading={cursorLoading=it})
                            if(draft.terminalInputMode==TerminalInputMode.DIRECT) {
                                Row(verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text("长按与连击拖动",style=MaterialTheme.typography.titleSmall,color=MaterialTheme.colorScheme.primary);Text("开启后可选择直接拖动或锚定拖动，长按选点后松手可使用系统菜单，选点和拖动时显示放大镜；关闭时长按选区，可在菜单中发送。普通滑动仍滚屏",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)};Switch(draft.terminalGestureDrag,{history.edit{state->state.copy(terminalGestureDrag=it)}},modifier=Modifier.testTag("terminal-gesture-drag-switch"))}
                                if(draft.terminalGestureDrag) {
                                    WorkspaceLongPressSettings(history,previewBitmap)
                                    WorkspaceMultiTapSettings(history,terminalViewport)
                                } else WorkspaceSelectionBoundarySettings(history)
                            }
                            HorizontalDivider()
                            WorkspaceKeepAliveSettings(history)
                            HorizontalDivider()
                            Row(verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text("保持屏幕常亮",style=MaterialTheme.typography.titleSmall,color=MaterialTheme.colorScheme.primary);Text("仅在前台工作区已连接时生效",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)};Switch(draft.keepScreenOn,{history.edit{state->state.copy(keepScreenOn=it)}},modifier=Modifier.testTag("keep-screen-on-switch"))}
                            HorizontalDivider()
                            SettingsSliderHeader("快捷键长按","${draft.repeatHz}次/秒",{history.edit{it.copy(repeatHz=DEFAULT_REPEAT_HZ)}},Modifier.testTag("repeat-rate-row"),titleColor=MaterialTheme.colorScheme.primary)
                            SettingsDraftSlider(history,draft.repeatHz.toFloat(),{state,v->state.copy(repeatHz=v.roundToInt())},1f..30f,28,Modifier.testTag("repeat-slider"))
                            RepeatPreview(draft.repeatHz)
                            HorizontalDivider(Modifier.testTag("repeat-layout-divider"))
                            Row(Modifier.fillMaxWidth().testTag("shortcut-layout-row"),verticalAlignment=Alignment.CenterVertically){Text("快捷键布局",Modifier.weight(1f),style=MaterialTheme.typography.titleSmall,color=MaterialTheme.colorScheme.primary);TextButton(onClick={history.edit{it.copy(scroll=false,editor=EditableLayout(KeyLayout()))}},enabled=dragged==null){Text("恢复默认")}}
                            Row(verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text("每行独立横向滚动",style=MaterialTheme.typography.titleSmall);Text(if(draft.layout.scroll)"保留分行，滑动查看更多按键" else "固定多行，窄屏自动换行",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)};Switch(draft.layout.scroll,{history.edit{state->state.copy(scroll=it)}})}
                            Text("实时预览",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                            Box(Modifier.clip(RoundedCornerShape(16.dp)).testTag("shortcut-preview")){ShortcutLayoutPreview(editor.export(draft.layout.scroll),draft.repeatHz,previewWidth,trackpadEnabled=draft.terminalInputMode==TerminalInputMode.TRACKPAD)}
                            Text("拖动左侧 ⋮⋮ 调整按键位置，可跨行插入。",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    editor.rows.forEachIndexed {r,row->key(row.id) {
                        val requester=remember{BringIntoViewRequester()}
                        LaunchedEffect(revealRow) {
                            if(revealRow==row.id) {
                                withFrameNanos{}
                                requester.bringIntoView()
                            }
                        }
                        val rowActive=(dragged as? SettingsDrag.Row)?.id==row.id
                        val rowHandle=Modifier.onGloballyPositioned{handles[SettingsDrag.Row(row.id)]=it.boundsInRoot()}.semantics{contentDescription="拖动快捷行 ${r+1}"}
                        DisposableEffect(row.id){onDispose{rowBounds.remove(row.id);handles.remove(SettingsDrag.Row(row.id))}}
                        Card(Modifier.animateBounds(rowsLookahead).animateContentSize(finishedListener={_,_->
                            if(revealRow==row.id)scope.launch{requester.bringIntoView();revealRow=null}
                        }).onGloballyPositioned{rowBounds[row.id]=it.boundsInRoot()}.testTag("settings-row-$r"),colors=CardDefaults.cardColors(containerColor=if(rowActive)MaterialTheme.colorScheme.primary.copy(alpha=.12f)else MaterialTheme.colorScheme.surfaceContainerLow),shape=RoundedCornerShape(16.dp)) {
                            if(dragged is SettingsDrag.Row) {
                                if(rowActive)Box(Modifier.testTag("row-drop-target")) {
                                    // Keep the measured slot while only the floating copy is visible.
                                    Box(Modifier.graphicsLayer{alpha=0f}.clearAndSetSemantics{}) {
                                        CompactSettingsRow(row,draft.layout.scroll,rowHandle,previewWidth,draft.repeatHz)
                                    }
                                }
                                else CompactSettingsRow(row,draft.layout.scroll,rowHandle,previewWidth,draft.repeatHz)
                            }
                            else {
                            LookaheadScope {
                            val lookahead=this
                            Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                                Box(Modifier.bringIntoViewRequester(requester)) {
                                SettingsRowHeader(r,editor.rows.size,dragged==null,rowHandle,
                                    onUp={editLayout{it.moveRowUp(row.id)}},onDown={editLayout{it.moveRowDown(row.id)}},
                                    onRemove={editLayout{it.copy(rows=it.rows.filter{entry->entry.id!=row.id})}})
                                }
                                row.keys.forEach {entry->key(entry.id) {
                                    val active=(dragged as? SettingsDrag.Key)?.id==entry.id
                                    var menu by remember{mutableStateOf(false)}
                                    val insertionColor=MaterialTheme.colorScheme.primary
                                    DisposableEffect(entry.id){onDispose{targets.remove(entry.id);handles.remove(SettingsDrag.Key(entry.id))}}
                                    Row(Modifier.animateBounds(lookahead).fillMaxWidth().heightIn(min=52.dp)
                                        .onGloballyPositioned{targets[entry.id]=DropTarget(row.id,entry.id,it.boundsInRoot())}
                                        .clip(RoundedCornerShape(10.dp)).background(if(active)insertionColor.copy(alpha=.12f)else MaterialTheme.colorScheme.surface)
                                        .padding(start=12.dp),verticalAlignment=Alignment.CenterVertically) {
                                        Text("⋮⋮",color=MaterialTheme.colorScheme.outline,modifier=Modifier
                                            .onGloballyPositioned{handles[SettingsDrag.Key(entry.id)]=it.boundsInRoot()}
                                            .semantics{contentDescription="拖动按键 ${ShortcutKeys.byId[entry.key]?.label}"}
                                            .graphicsLayer{alpha=if(active)0f else 1f}.padding(end=12.dp))
                                        Box(Modifier.weight(1f).graphicsLayer{alpha=if(active)0f else 1f}){ShortcutContent(ShortcutKeys.byId.getValue(entry.key),style=MaterialTheme.typography.bodyMedium)}
                                Box(Modifier.graphicsLayer{alpha=if(active)0f else 1f}) {
                                    TextButton(onClick={menu=true},enabled=dragged==null){Text("编辑")}
                                    DropdownMenu(menu,{menu=false}) {
                                        fun move(toRow:EditableRow,index:Int){editLayout{it.move(entry.id,toRow.id,toRow.keys.filter{it.id!=entry.id}.getOrNull(index)?.id)};menu=false}
                                        DropdownMenuItem({Text("更换按键")},{menu=false;picker=Picker(row.id,entry.id)})
                                        val index=row.keys.indexOf(entry)
                                        DropdownMenuItem({Text("向前移")},{move(row,index-1)},enabled=index>0)
                                        DropdownMenuItem({Text("向后移")},{move(row,index+1)},enabled=index<row.keys.lastIndex)
                                        DropdownMenuItem({Text("移到上一行")},{move(editor.rows[r-1],editor.rows[r-1].keys.size)},enabled=r>0)
                                        DropdownMenuItem({Text("移到下一行")},{move(editor.rows[r+1],0)},enabled=r<editor.rows.lastIndex)
                                        DropdownMenuItem({Text("移除按键")},{editLayout{it.remove(entry.id)};menu=false})
                                    }
                                }
                                    }
                                }}
                                DisposableEffect(row.id){onDispose{targets.remove("add-${row.id}")}}
                                TextButton(onClick={picker=Picker(row.id)},enabled=dragged==null,modifier=Modifier.fillMaxWidth().onGloballyPositioned{targets["add-${row.id}"]=DropTarget(row.id,null,it.boundsInRoot())}){Text("＋ 添加按键")}
                            }
                            }
                            }
                        }
                    }}
                        Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center) {
                            TextButton(onClick={editLayout{it.copy(rows=it.rows+EditableRow(emptyList()))}},enabled=dragged==null){Text("＋ 添加一行")}
                        }
                }
                }
                dragged?.let{subject->
                    val shape=RoundedCornerShape(if(subject is SettingsDrag.Row)16.dp else 10.dp)
                    val base=Modifier.offset{IntOffset((dragBounds.left-viewport.left).roundToInt(),(dragTop-viewport.top).roundToInt())}
                        .width(with(density){dragBounds.width.toDp()}).shadow(8.dp,shape)
                        .background(MaterialTheme.colorScheme.secondaryContainer,shape)
                    if(subject is SettingsDrag.Row) {
                        editor.rows.find{it.id==subject.id}?.let{row->
                            Box(base.onGloballyPositioned{val h=it.size.height.toFloat();if(h!=dragBounds.height)dragBounds=dragBounds.copy(bottom=dragBounds.top+h)}.testTag("dragged-row-preview")) {
                                CompactSettingsRow(row,draft.layout.scroll,Modifier.onGloballyPositioned{anchorGhost(it.localToRoot(androidx.compose.ui.geometry.Offset.Zero).y+it.size.height/2f)},previewWidth,draft.repeatHz)
                            }
                        }
                    } else {
                        val entry=editor.rows.flatMap{it.keys}.find{it.id==subject.id}
                        Row(base.height(with(density){dragBounds.height.toDp()}).padding(start=12.dp),verticalAlignment=Alignment.CenterVertically) {
                            Text("⋮⋮",color=MaterialTheme.colorScheme.outline,modifier=Modifier.onGloballyPositioned{anchorGhost(it.localToRoot(androidx.compose.ui.geometry.Offset.Zero).y+it.size.height/2f)}.padding(end=12.dp))
                            Box(Modifier.weight(1f)){entry?.let{ShortcutContent(ShortcutKeys.byId.getValue(it.key),style=MaterialTheme.typography.bodyMedium)}}
                            Text("编辑",color=MaterialTheme.colorScheme.primary,modifier=Modifier.padding(horizontal=16.dp))
                        }
                    }
                }
                }
                HorizontalDivider()
                Row(Modifier.fillMaxWidth().padding(16.dp),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                    Button(enabled=!fontLoading && !cursorLoading,onClick={onSave(history.finish().let{it.copy(layout=it.layout.normalized())});onDismiss()},modifier=Modifier.weight(2f).heightIn(min=48.dp)){Text("保存")}
                    OutlinedButton(onClick=onDismiss,modifier=Modifier.weight(1f).heightIn(min=48.dp)){Text("取消")}
                }
            }
        }
    }
    picker?.let{selection->
        key(selection) {
            KeyboardPicker(editor.rows.indexOfFirst{it.id==selection.row}+1,selection.replace!=null,
                initialKey=selection.replace?.let{id->editor.rows.flatMap{it.keys}.find{it.id==id}?.key},
                onConfirm={keys->editLayout{layout->
                    if(selection.replace==null)keys.fold(layout){updated,key->updated.add(selection.row,key.id)}
                    else layout.replace(selection.replace,keys.single().id)
                }},
                onDismiss={picker=null},referenceWidth=previewWidth)
        }
    }
    }
}
