package io.vtm.tile

import kotlin.math.*

/** HSV math is independent of Android so grayscale and round trips can be tested on the JVM. */
data class BackgroundHsv(val hue:Float=0f,val saturation:Float=0f,val value:Float=0f) {
    fun color():Int {
        val h=((hue%360+360)%360)/60
        val c=value*saturation
        val x=c*(1-abs(h%2-1))
        val m=value-c
        val (r,g,b)=when(h.toInt()) {
            0->Triple(c,x,0f);1->Triple(x,c,0f);2->Triple(0f,c,x)
            3->Triple(0f,x,c);4->Triple(x,0f,c);else->Triple(c,0f,x)
        }
        fun byte(v:Float)=((v+m)*255).roundToInt().coerceIn(0,255)
        return (0xFF shl 24) or (byte(r) shl 16) or (byte(g) shl 8) or byte(b)
    }
    fun withColor(color:Int):BackgroundHsv {
        val r=((color shr 16) and 255)/255f
        val g=((color shr 8) and 255)/255f
        val b=(color and 255)/255f
        val max=maxOf(r,g,b);val min=minOf(r,g,b);val delta=max-min
        val nextHue=when {
            delta==0f->hue
            max==r->((g-b)/delta*60+360)%360
            max==g->(b-r)/delta*60+120
            else->(r-g)/delta*60+240
        }
        return BackgroundHsv(nextHue,if(max==0f)saturation else delta/max,max)
    }
    fun at(x:Float,y:Float)=copy(hue=((atan2(y,x)*180/PI).toFloat()+360)%360,saturation=sqrt(x*x+y*y).coerceIn(0f,1f))
}

val backgroundPresets=listOf(
    "纯黑" to 0xFF000000.toInt(),"炭灰" to 0xFF1E1E1E.toInt(),
    "石墨" to 0xFF282C34.toInt(),"深蓝" to 0xFF0F172A.toInt(),
    "墨青" to 0xFF002B36.toInt(),"暖白" to 0xFFF5F2EB.toInt(),
    "主题色" to 0xFF101613.toInt()
)
