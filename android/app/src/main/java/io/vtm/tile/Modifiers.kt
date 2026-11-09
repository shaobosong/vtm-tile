package io.vtm.tile

import androidx.compose.runtime.*

/** 0 off, 1 armed for the next key operation, 2 locked until tapped again. */
class Modifiers {
    var ctrl by mutableIntStateOf(0)
    var alt by mutableIntStateOf(0)
    var shift by mutableIntStateOf(0)
    val mask get()=(if(ctrl!=0)1 else 0) or (if(alt!=0)4 else 0) or (if(shift!=0)16 else 0)
    fun consume(){if(ctrl==1)ctrl=0;if(alt==1)alt=0;if(shift==1)shift=0}
    fun clear(){ctrl=0;alt=0;shift=0}
    fun state(id:String)=when(id){"ctrl"->ctrl;"alt"->alt;"shift"->shift;else->0}
    fun set(id:String,value:Int){when(id){"ctrl"->ctrl=value;"alt"->alt=value;"shift"->shift=value}}
}
