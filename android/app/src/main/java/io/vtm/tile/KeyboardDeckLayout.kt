package io.vtm.tile

internal data class KeyboardDeckRow(val cells:List<String?>,val sectionStart:Boolean=false)

/** Shared vertical catalogue; each logical row uses the same column wrapping. */
internal object KeyboardDeckLayout {
    fun rows(columns:Int=6):List<KeyboardDeckRow> {
        require(columns in 1..6)
        val rows=mutableListOf<KeyboardDeckRow>()
        fun add(ids:List<String?>,section:Boolean=false) {
            ids.chunked(columns).forEachIndexed{index,chunk->
                rows.add(KeyboardDeckRow(chunk+List(columns-chunk.size){null},section && index==0))
            }
        }
        add(listOf("esc","tab","enter","ctrl","alt","shift"))
        add(listOf("space","insert","page_up","home","up","end"),true)
        add(listOf("backspace","delete","page_down","left","down","right"))
        add((1..12).map{"f"+it},true)
        val symbols=ShortcutKeys.all.filter{it.isTextInput}.map{it.id}+listOf("paste","trackpad","keyboard","disconnect")
        val symbolColumns=if(columns==1)1 else columns/2*2
        symbols.chunked(symbolColumns).forEachIndexed{index,chunk->add(chunk,index==0)}
        return rows
    }
}
