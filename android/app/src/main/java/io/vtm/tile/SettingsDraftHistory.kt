package io.vtm.tile

import androidx.compose.runtime.*
import com.termux.view.AnchorMaskStyle

data class SettingsDraftSnapshot(val theme:String,val font:Float,val repeatHz:Int,val scroll:Boolean,val editor:EditableLayout,val background:WorkspaceBackground=WorkspaceBackground(),val terminalFit:Boolean=false,val fontFile:String?=null,val fontName:String?=null,val keepAlive:Boolean=false,val terminalGestureDrag:Boolean=false,val keepScreenOn:Boolean=false,val fontFiles:List<String> = emptyList(),val cellWidth:Float=1f,val terminalInputMode:TerminalInputMode=TerminalInputMode.DIRECT,val trackpad:TrackpadSettings=TrackpadSettings(),val lineHeight:Float=DEFAULT_LINE_HEIGHT,val terminalMultiTapExpansionDp:Int=0,val terminalSelectionExtraDelimiters:String="",val terminalLongPressMode:TerminalLongPressMode=TerminalLongPressMode.DIRECT,val terminalAnchorMaskColor:Int=AnchorMaskStyle.DEFAULT_COLOR,val terminalAnchorMaskTransparencyPercent:Int=AnchorMaskStyle.DEFAULT_TRANSPARENCY) {
    constructor(value:WorkspaceSettingsValue):this(value.theme,value.font,value.repeatHz,value.layout.scroll,EditableLayout(value.layout),value.background,value.terminalFit,value.fontFile,value.fontName,value.keepAlive,value.terminalGestureDrag,value.keepScreenOn,value.fontFiles,value.cellWidth,value.terminalInputMode,value.trackpad,value.lineHeight,value.terminalMultiTapExpansionDp,value.terminalSelectionExtraDelimiters,value.terminalLongPressMode,value.terminalAnchorMaskColor,value.terminalAnchorMaskTransparencyPercent)
    val value get()=WorkspaceSettingsValue(theme,font,editor.export(scroll),repeatHz,background,terminalFit,fontFile,fontName,keepAlive,terminalGestureDrag,keepScreenOn,fontFiles,cellWidth,terminalInputMode,trackpad,lineHeight,terminalMultiTapExpansionDp,terminalSelectionExtraDelimiters,terminalLongPressMode,terminalAnchorMaskColor,terminalAnchorMaskTransparencyPercent)
}

/** Logical availability is independent of short-lived gesture transactions. */
class SettingsDraftHistory(value:WorkspaceSettingsValue) {
    var current by mutableStateOf(SettingsDraftSnapshot(value))
        private set
    private val past=mutableStateListOf<SettingsDraftSnapshot>()
    private val future=mutableStateListOf<SettingsDraftSnapshot>()
    private var start by mutableStateOf<SettingsDraftSnapshot?>(null)
    var activeTransaction by mutableStateOf<Long?>(null)
        private set
    private var sequence=0L
    val busy get()=activeTransaction!=null
    private val changed get()=start?.value?.let{it!=current.value}?:false
    val canUndo get()=past.isNotEmpty() || changed
    val canRedo get()=future.isNotEmpty() && !changed
    fun isActive(token:Long?)=token!=null && token==activeTransaction
    fun edit(change:(SettingsDraftSnapshot)->SettingsDraftSnapshot) {
        commit()
        val next=change(current)
        if(next.value==current.value)return
        past.add(current);future.clear();current=next
    }
    fun begin():Long {
        activeTransaction?.let{return it}
        start=current
        val token=++sequence
        activeTransaction=token
        return token
    }
    fun preview(token:Long,change:(SettingsDraftSnapshot)->SettingsDraftSnapshot) {
        if(isActive(token))current=change(current)
    }
    fun commit(token:Long?=activeTransaction) {
        if(!isActive(token))return
        val before=start?:return
        if(before.value!=current.value){past.add(before);future.clear()}else current=before
        start=null;activeTransaction=null
    }
    fun cancel(token:Long?=activeTransaction) {
        if(!isActive(token))return
        start?.let{current=it};start=null;activeTransaction=null
    }
    fun undo(){commit();if(past.isNotEmpty()){future.add(current);current=past.removeAt(past.lastIndex)}}
    fun redo(){commit();if(future.isNotEmpty()){past.add(current);current=future.removeAt(future.lastIndex)}}
    fun finish():WorkspaceSettingsValue {commit();return current.value}
}
