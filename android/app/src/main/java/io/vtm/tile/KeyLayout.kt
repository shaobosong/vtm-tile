package io.vtm.tile

import org.json.JSONArray
import org.json.JSONObject

data class Shortcut(val id:String,val label:String,val vk:Int=0,val keyId:Int=0,val text:String="")
object ShortcutKeys {
    // Stable catalogue order; the keyboard deck owns its separate spatial layout.
    val all=buildList {
        fun symbols(chars:String) {chars.forEach {c->
            val id=when(c){'/'->"slash";'-'->"minus";'|'->"pipe";else->"symbol-${c.code}"}
            add(Shortcut(id,c.toString(),text=c.toString()))
        }}
        add(Shortcut("esc","Esc",27,18,"\u001b"))
        addAll((1..12).map{Shortcut("f$it","F$it",111+it,106+it*2)})
        symbols("`~!@#\$%^&*()-_=+")
        add(Shortcut("tab","Tab",9,24,"\t"))
        symbols("[]{}\\|")
        symbols(";:'\"")
        add(Shortcut("enter","Enter",13,36,"\r"))
        add(Shortcut("shift","Shift"))
        symbols(",.<>/?")
        add(Shortcut("ctrl","Ctrl"));add(Shortcut("alt","Alt"))
        add(Shortcut("space","␣",32,20," "));add(Shortcut("backspace","⌫",8,22,"\b"))
        add(Shortcut("insert","Ins",45,74));add(Shortcut("home","Home",36,44));add(Shortcut("page_up","PgUp",33,38))
        add(Shortcut("delete","⌦",46,76));add(Shortcut("end","End",35,42));add(Shortcut("page_down","PgDn",34,40))
        add(Shortcut("up","↑",38,48));add(Shortcut("left","←",37,46));add(Shortcut("down","↓",40,52));add(Shortcut("right","→",39,50))
        add(Shortcut("disconnect","断开"));add(Shortcut("paste","粘贴"));add(Shortcut("trackpad","触摸板"));add(Shortcut("keyboard","键盘"))
    }
    val byId=all.associateBy{it.id}
}
data class KeyLayout(val scroll:Boolean=false,val rows:List<List<String>> = defaultRows) {
    fun encode():String=JSONObject().put("version",1).put("scroll",scroll).put("rows",JSONArray().also{a->rows.forEach{a.put(JSONArray(it))}}).toString()
    fun normalized():KeyLayout {
        val clean=rows.map{row->row.filter{it in ShortcutKeys.byId}}.filter{it.isNotEmpty()}
        return if(clean.isEmpty())KeyLayout() else copy(rows=clean)
    }
    companion object {
        val legacyRows=listOf(listOf("keyboard","ctrl","alt","shift","esc","tab"),listOf("left","up","down","right","paste","disconnect"))
        val previousRows=listOf(listOf("esc","slash","minus","pipe","home","up","end","page_up"),listOf("keyboard","tab","ctrl","alt","shift","left","down","right","page_down"))
        val defaultRows=listOf(listOf("esc","alt","delete","home","up","end","page_up","pipe"),listOf("tab","ctrl","shift","left","down","right","page_down","keyboard"))
        fun decode(raw:String?):KeyLayout=runCatching {
            val o=JSONObject(raw?:error("missing"));require(o.getInt("version")==1)
            val rows=o.getJSONArray("rows")
            val layout=KeyLayout(o.optBoolean("scroll"),List(rows.length()){r->val row=rows.getJSONArray(r);List(row.length()){row.getString(it)}})
            if((!layout.scroll && layout.rows==legacyRows)||(layout.scroll && layout.rows==previousRows))KeyLayout() else layout.normalized()
        }.getOrDefault(KeyLayout())
    }
}

/** US physical-key symbol mapping, used by the shortcut bar. Unicode commits remain untouched. */
fun shiftedAscii(text:String):String {
    if(text.length!=1)return text
    val c=text[0]
    val plain="`1234567890-=[]\\;',./"
    val shifted="~!@#$%^&*()_+{}|:\"<>?"
    val index=plain.indexOf(c)
    return when {c in 'a'..'z'->c.uppercaseChar().toString();index>=0->shifted[index].toString();else->text}
}
