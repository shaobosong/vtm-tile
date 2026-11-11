package io.vtm.tile

import org.junit.Assert.*
import org.junit.Test

class DirectKeysTextTest {
    private data class Event(val vk:Int,val text:String,val mods:Int,val state:Int,val payload:Int)
    private fun events(text:String,mods:Int=0):List<Event> {
        val result=mutableListOf<Event>()
        DirectKeys.text(text,mods){vk,value,mask,state,payload->result.add(Event(vk,value,mask,state,payload))}
        return result
    }

    @Test fun committedTextUsesPairedKeysInsteadOfPaste() {
        val input="jkq?AZ09 !中e\u0301\uD83D\uDE00"
        val result=events(input)
        assertTrue(result.all{it.payload==0})
        val presses=result.filter{it.state==1}
        assertEquals(input,presses.joinToString(""){it.text})
        assertEquals(listOf(74,75,81,191,65,90,48,57,32,49,0,69,0,0),presses.map{it.vk})
        assertEquals(presses.size*3,result.size)
        result.chunked(3).forEach { (down,up,reset)->
            assertEquals(down.copy(state=0),up)
            assertEquals(Event(0,"",0,0,0),reset)
        }
    }

    @Test fun modifiersAndControlAliasesStayDistinct() {
        for((text,vk,value) in listOf(Triple("j",74,"\n"),Triple("i",73,"\t"),Triple("m",77,"\r"))) {
            assertEquals(Event(vk,value,1,1,0),events(text,1).first())
        }
        assertEquals(Event(74,"j",4,1,0),events("j",4).first())
        assertEquals(Event(74,"J",16,1,0),events("J",16).first())
        assertEquals("\r",DirectKeys.namedText(13,0))
        assertEquals("\t",DirectKeys.namedText(9,0))
        assertTrue(events("").isEmpty())
    }
}
