package io.vtm.tile

/** Logical Win32 virtual keys, never Android/Linux scan codes. */
internal object DirectKeys {
    /** Committed keyboard text is key input; imeinput is treated as paste by the remote terminal. */
    fun text(text:String,mods:Int,send:(Int,String,Int,Int,Int)->Unit) {
        text.codePoints().forEach { cp ->
            val vk=virtual(cp)
            val value=control(cp,mods)
            send(vk,value,mods,1,0)
            send(vk,value,mods,0,0)
            send(0,"",0,0,0)
        }
    }
    fun namedText(key:Int,mods:Int):String=when(key){
        13->if(mods and 1!=0)"\n" else "\r"
        9->"\t";8->if(mods and 1!=0)"\u007f" else "\b";27->"\u001b"
        else->""
    }
    fun virtual(code:Int):Int=when(code){
        in 65..90->code;in 97..122->code-32;in 48..57->code;32->32
        33->49;64->50;35->51;36->52;37->53;94->54;38->55;42->56;40->57;41->48
        59,58->186;61,43->187;44,60->188;45,95->189;46,62->190;47,63->191
        96,126->192;91,123->219;92,124->220;93,125->221;39,34->222
        else->0
    }
    fun control(code:Int,mods:Int):String {
        val value=if(mods and 1==0)code else when(code){
            in 97..122->code-96;in 64..95->code-64;32,50->0
            in 51..55->code-51+27;56,63->127;47->31;else->code
        }
        return String(Character.toChars(value))
    }
}
