package io.vtm.tile

import android.content.Context
import java.util.UUID
import com.termux.view.AnchorMaskStyle

const val DEFAULT_REPEAT_HZ=10

data class WorkspaceSettingsValue(val theme:String="system",val font:Float=12f,val layout:KeyLayout=KeyLayout(),val repeatHz:Int=DEFAULT_REPEAT_HZ,val background:WorkspaceBackground=WorkspaceBackground(),val terminalFit:Boolean=false,val fontFile:String?=null,val fontName:String?=null,val keepAlive:Boolean=false,val terminalGestureDrag:Boolean=false,val keepScreenOn:Boolean=false,val fontFiles:List<String> = emptyList(),val cellWidth:Float=1f,val terminalInputMode:TerminalInputMode=TerminalInputMode.DIRECT,val trackpad:TrackpadSettings=TrackpadSettings(),val lineHeight:Float=DEFAULT_LINE_HEIGHT,val terminalMultiTapExpansionDp:Int=0,val terminalSelectionExtraDelimiters:String="",val terminalLongPressMode:TerminalLongPressMode=TerminalLongPressMode.DIRECT,val terminalAnchorMaskColor:Int=AnchorMaskStyle.DEFAULT_COLOR,val terminalAnchorMaskTransparencyPercent:Int=AnchorMaskStyle.DEFAULT_TRANSPARENCY)

class WorkspaceSettingsStore(context:Context) {
    val preferences=context.getSharedPreferences("appearance",Context.MODE_PRIVATE)
    private val legacy=context.getSharedPreferences("shortcuts",Context.MODE_PRIVATE)
    fun load()=WorkspaceSettingsValue(preferences.getString("theme","system")?:"system",normalizedFontSize(preferences.getFloat("font",12f)),KeyLayout.decode(preferences.getString("layout",null)?:legacy.getString("layout",null)),preferences.getInt("repeatHz",DEFAULT_REPEAT_HZ).coerceIn(1,30),WorkspaceBackground(preferences.getString("backgroundMode","none")?:"none",preferences.getInt("backgroundColor",0xFF000000.toInt()),preferences.getString("backgroundImage",null),preferences.getFloat("backgroundDim",if(preferences.getString("backgroundImage",null)!=null)0f else .4f)).normalized(),preferences.getBoolean("terminalFit",false),preferences.getString("fontFile",null),preferences.getString("fontName",null),preferences.getBoolean("keepAlive",false),preferences.getBoolean("terminalGestureDrag",false),preferences.getBoolean("keepScreenOn",false),runCatching { val a=org.json.JSONArray(preferences.getString("fontFiles","[]"));List(a.length()){a.getString(it)} }.getOrDefault(emptyList()),preferences.getFloat("cellWidth",1f).let{if(it.isFinite())it.coerceIn(.75f,1.5f)else 1f},TerminalInputMode.decode(preferences.getString("terminalInputMode",null)),TrackpadSettings.decode(preferences.getString("trackpad",null)),normalizedLineHeight(preferences.getFloat("lineHeight",DEFAULT_LINE_HEIGHT)),preferences.getInt("terminalMultiTapExpansionDp",0).coerceIn(0,48),preferences.getString("terminalSelectionExtraDelimiters","")?:"",TerminalLongPressMode.decode(preferences.getString("terminalLongPressMode",null)),AnchorMaskStyle.color(preferences.getInt("terminalAnchorMaskColor",AnchorMaskStyle.DEFAULT_COLOR)),AnchorMaskStyle.transparency(preferences.getInt("terminalAnchorMaskTransparencyPercent",AnchorMaskStyle.DEFAULT_TRANSPARENCY)))
    fun save(value:WorkspaceSettingsValue) {
        val background=value.background.normalized()
        val editor=preferences.edit()
        val lineHeight=normalizedLineHeight(value.lineHeight)
        editor.putString("terminalSelectionExtraDelimiters",value.terminalSelectionExtraDelimiters)
        editor.putString("terminalLongPressMode",value.terminalLongPressMode.storedValue)
        editor.putInt("terminalAnchorMaskColor",AnchorMaskStyle.color(value.terminalAnchorMaskColor)).putInt("terminalAnchorMaskTransparencyPercent",AnchorMaskStyle.transparency(value.terminalAnchorMaskTransparencyPercent))
        editor.putFloat("lineHeight",lineHeight).putInt("terminalMultiTapExpansionDp",value.terminalMultiTapExpansionDp.coerceIn(0,48))
        editor.putString("trackpad",value.trackpad.encode()).putString("terminalInputMode",value.terminalInputMode.storedValue).putString("fontFiles",org.json.JSONArray(value.fontFiles).toString()).putFloat("cellWidth",value.cellWidth.let{if(it.isFinite())it.coerceIn(.75f,1.5f)else 1f}).putBoolean("keepScreenOn",value.keepScreenOn).putBoolean("terminalGestureDrag",value.terminalGestureDrag).putBoolean("keepAlive",value.keepAlive).putString("fontFile",value.fontFile).putString("fontName",value.fontName).putBoolean("terminalFit",value.terminalFit).putString("backgroundMode",background.mode).putInt("backgroundColor",background.color).putString("backgroundImage",background.image).putFloat("backgroundDim",background.dim).putString("theme",value.theme).putFloat("font",normalizedFontSize(value.font)).putString("layout",value.layout.normalized().encode()).putInt("repeatHz",value.repeatHz.coerceIn(1,30)).apply()
    }
}

data class EditableKey(val key:String,val id:String=UUID.randomUUID().toString())
data class EditableRow(val keys:List<EditableKey>,val id:String=UUID.randomUUID().toString())
data class EditableLayout(val rows:List<EditableRow>) {
    constructor(layout:KeyLayout):this(layout.rows.map{EditableRow(it.map{key->EditableKey(key)})})
    fun export(scroll:Boolean)=KeyLayout(scroll,rows.map{it.keys.map{key->key.key}})
    fun replace(id:String,key:String)=copy(rows=rows.map{it.copy(keys=it.keys.map{k->if(k.id==id)k.copy(key=key)else k})})
    fun remove(id:String)=copy(rows=rows.map{it.copy(keys=it.keys.filter{k->k.id!=id})})
    fun add(row:String,key:String)=copy(rows=rows.map{if(it.id==row)it.copy(keys=it.keys+EditableKey(key))else it})
    fun moveRow(id:String,before:String?):EditableLayout {
        val row=rows.find{it.id==id}?:return this
        if(before==id || (before!=null && rows.none{it.id==before}))return this
        val remaining=rows.filter{it.id!=id}.toMutableList()
        val index=remaining.indexOfFirst{it.id==before}.let{if(it<0)remaining.size else it}
        remaining.add(index,row)
        return copy(rows=remaining)
    }
    fun moveRowUp(id:String):EditableLayout {
        val index=rows.indexOfFirst{it.id==id}
        if(index<=0)return this
        return moveRow(id,rows[index-1].id)
    }
    fun moveRowDown(id:String):EditableLayout {
        val index=rows.indexOfFirst{it.id==id}
        if(index<0 || index>=rows.lastIndex)return this
        return moveRow(id,rows.getOrNull(index+2)?.id)
    }
    fun move(id:String,row:String,before:String?):EditableLayout {
        val key=rows.flatMap{it.keys}.find{it.id==id}?:return this
        if(rows.none{it.id==row} || before==id)return this
        val removed=remove(id)
        return removed.copy(rows=removed.rows.map{
            if(it.id!=row)it else {
                val index=it.keys.indexOfFirst{k->k.id==before}.let{i->if(i<0)it.keys.size else i}
                it.copy(keys=it.keys.toMutableList().apply{add(index,key)})
            }
        })
    }
}

fun Shortcut.repeats()=id !in setOf("ctrl","alt","shift","keyboard","paste","disconnect","trackpad")

suspend fun repeatShortcut(hz:Int,emit:()->Unit) {
    repeatAction(hz,{true},emit)
}

suspend fun repeatAction(hz:Int,allowed:()->Boolean,emit:()->Unit) {
    val interval=1000L/hz.coerceIn(1,30)
    while(allowed()){emit();if(!allowed())return;kotlinx.coroutines.delay(interval)}
}

internal val WorkspaceSettingsValue.fontIds get()=fontFiles.ifEmpty{listOfNotNull(fontFile)}
